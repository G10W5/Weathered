package com.weathered.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.weathered.client.ClientWeatherState;
import com.weathered.client.ShaderCompat;
import com.weathered.common.config.WeatheredConfig;
import com.weathered.common.weather.FrontKind;
import com.weathered.common.weather.SimplexNoise2D;
import com.weathered.common.weather.WeatherCell;
import com.weathered.common.weather.WeatherSample;
import com.weathered.common.weather.WeatherType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiConsumer;

/**
 * Volumetric multi-stratum cloud and atmospheric weather renderer.
 *
 * <p>Key visual guarantees:
 * <ul>
 *   <li><b>Zero camera-rotation cloud spinning</b>: vertical billows use a camera-rotation-independent
 *       world-up-anchored basis (zero dependence on mouse yaw/pitch) and overhead/End cloud decks use
 *       true world-space horizontal multi-layer strata.</li>
 *   <li><b>Iris shaderpack &amp; Vanilla support</b>: renders inside {@code addWeatherPass} (post-deferred
 *       {@code RAIN_SNOW}/{@code gbuffers_weather} stage via {@link WeatherRenderTypes}) on MC 26.1.2 &amp; 26.2,
 *       and via {@link SubmitNodeCollector} (native OIT) on MC 26.3.</li>
 *   <li><b>Seamless Cosmic Aurora</b>: uses horizontally-periodic {@code aurora_curtain.png} with continuous
 *       flowing UVs and smooth per-vertex end fade (zero segment gaps).</li>
 * </ul>
 */
public final class LocalizedCloudRenderer {
    private static final Identifier TEX_PUFF_ATLAS = Identifier.fromNamespaceAndPath("weathered", "textures/environment/cloud_puff_atlas.png");
    private static final Identifier TEX_CIRRUS = Identifier.fromNamespaceAndPath("weathered", "textures/environment/cloud_wisp_cirrus.png");
    private static final Identifier TEX_RAIN_SHAFT = Identifier.fromNamespaceAndPath("weathered", "textures/environment/rain_shaft.png");
    private static final Identifier TEX_AURORA = Identifier.fromNamespaceAndPath("weathered", "textures/environment/aurora_curtain.png");
    private static final Identifier TEX_WHITE = Identifier.fromNamespaceAndPath("weathered", "textures/misc/white.png");

    private static final int FULL_BRIGHT = 0x00F000F0;

    @FunctionalInterface
    private interface DrawSink {
        void draw(RenderType rt, BiConsumer<PoseStack.Pose, VertexConsumer> drawer);
    }

    private static final class CloudPuff {
        float x, y, z;
        float radiusX, radiusY;
        float rollRad;
        float r, g, b, a;
        float distSq;
        int tile;              // 0..1 fair-weather cumulus, 2..3 billowing storm puff
        boolean flipU;         // horizontal UV mirror for 8 distinct organic silhouettes
        boolean horizontal;    // true = fixed world-XZ horizontal deck quad (never rotates with camera!)
        long sortKey;          // deterministic tie-breaker prevents frame-to-frame sort popping
    }

    private static final List<CloudPuff> PUFF_BUFFER = new ArrayList<>(1280);
    private static final List<CloudPuff> PUFF_POOL = new ArrayList<>(1536);
    private static int poolCursor = 0;

    private static final Comparator<CloudPuff> BACK_TO_FRONT = (a, b) -> {
        int cmp = Float.compare(b.distSq, a.distSq);
        return cmp != 0 ? cmp : Long.compare(a.sortKey, b.sortKey);
    };

    private LocalizedCloudRenderer() {
    }

    private static CloudPuff allocPuff(
            float rx, float ry, float rz,
            float radiusX, float radiusY, float rollRad,
            float r, float g, float b, float a,
            int tile, boolean flipU, boolean horizontal, long sortKey
    ) {
        CloudPuff p;
        if (poolCursor < PUFF_POOL.size()) {
            p = PUFF_POOL.get(poolCursor);
        } else {
            p = new CloudPuff();
            PUFF_POOL.add(p);
        }
        poolCursor++;
        p.x = rx;
        p.y = ry;
        p.z = rz;
        p.radiusX = radiusX;
        p.radiusY = radiusY;
        p.rollRad = rollRad;
        p.r = clamp01(r);
        p.g = clamp01(g);
        p.b = clamp01(b);
        p.a = clamp01(a);
        p.distSq = rx * rx + ry * ry + rz * rz;
        p.tile = tile & 3;
        p.flipU = flipU;
        p.horizontal = horizontal;
        p.sortKey = sortKey;
        return p;
    }

    /**
     * Immediate post-deferred weather-pass rendering for MC 26.1.2 &amp; 26.2 (full Vanilla + Iris shaderpack support).
     */
    public static void renderImmediate(PoseStack poseStack, LevelRenderState renderState) {
        final PoseStack.Pose pose = poseStack.last();
        renderInternal(renderState, (rt, fn) -> WeatherRenderTypes.drawImmediate(rt, pose, fn));
    }

    /**
     * Deferred collector submission for MC 26.3 (native RenderPearl OIT).
     */
    public static void submit(PoseStack poseStack, LevelRenderState renderState, SubmitNodeCollector collector) {
        renderInternal(renderState, (rt, fn) -> collector.submitCustomGeometry(poseStack, rt, fn::accept));
    }

    private static void renderInternal(LevelRenderState renderState, DrawSink sink) {
        WeatheredConfig config = WeatheredConfig.get();
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (!config.enabled || level == null || renderState == null || renderState.cameraRenderState == null) {
            return;
        }
        if (!ShaderCompat.shouldRenderLocalizedStormVisuals()) {
            return;
        }

        CameraRenderState camState = renderState.cameraRenderState;
        Vec3 camPos = camState.pos;
        if (camPos == null) {
            return;
        }

        boolean doubleSidedPipeline = WeatherRenderTypes.isShaderWeatherPipelineActive();
        float partialTick = ClientWeatherState.resolveRenderPartialTick(mc);
        float time = ClientWeatherState.interpolatedAnimTicks(partialTick);
        double driftX = ClientWeatherState.interpolatedCloudDriftX(partialTick);
        double driftZ = ClientWeatherState.interpolatedCloudDriftZ(partialTick);
        double windDirX = ClientWeatherState.smoothedWindDirX();
        double windDirZ = ClientWeatherState.smoothedWindDirZ();

        List<WeatherCell> cells = ClientWeatherState.cellsFor(level);
        WeatherSample local = ClientWeatherState.sampleAt(level, camPos.x, camPos.y, camPos.z, partialTick);
        float densityScale = Math.max(0.1f, config.cloudDensity);

        // Camera forward vector used ONLY for frustum culling behind camera (never for puff rotation!)
        Vector3f camForward = new Vector3f(0.0f, 0.0f, -1.0f);
        Quaternionf orient = camState.orientation;
        if (orient != null) {
            orient.transform(camForward);
        }

        float sunAngle = renderState.skyRenderState != null ? renderState.skyRenderState.sunAngle : 0.4f;
        Vector3f sunDir = new Vector3f((float) -Math.sin(sunAngle), (float) Math.cos(sunAngle), 0.09f).normalize();
        AtmospherePalette palette = computeAtmospherePalette(sunDir.y, local);

        poolCursor = 0;
        PUFF_BUFFER.clear();

        if (level.dimension() == Level.OVERWORLD) {
            boolean highAlt = ShaderCompat.shouldRenderHighAltitudeClouds();

            if (highAlt) {
                sink.draw(WeatherRenderTypes.resolve(TEX_CIRRUS), (pose, vc) ->
                        renderCirrusAndAnvilCaps(pose, vc, camPos, cells, driftX, driftZ, windDirX, windDirZ,
                                partialTick, palette, densityScale, doubleSidedPipeline));

                collectFairWeatherCumulus(camPos, camForward, cells, driftX, driftZ, partialTick, sunDir, palette,
                        densityScale, config.volumetricCloudQuality);
            }

            collectOverworldStormSupercells(camPos, camForward, cells, time, partialTick, sunDir, palette, densityScale, config);
            collectCreepingGroundMist(level, camPos, camForward, driftX, driftZ, partialTick, palette, densityScale);

            sink.draw(WeatherRenderTypes.resolve(TEX_RAIN_SHAFT), (pose, vc) ->
                    renderFeatheredStormCurtains(pose, vc, level, camPos, cells, local, partialTick, palette, densityScale, doubleSidedPipeline));

            float drizzleWeight = ClientWeatherState.interpolatedWeatherWeight(WeatherType.DRIZZLE, partialTick);
            if (drizzleWeight >= 0.04f && sunDir.y > 0.06f) {
                final float fw = drizzleWeight;
                sink.draw(WeatherRenderTypes.resolve(TEX_WHITE), (pose, vc) ->
                        renderDoubleSunshowerRainbow(pose, vc, fw, sunDir, doubleSidedPipeline));
            }
        } else if (level.dimension() == Level.NETHER) {
            collectNetherVolcanicClouds(level, camPos, camForward, driftX, driftZ, partialTick, densityScale, config.volumetricCloudQuality);
        } else if (level.dimension() == Level.END) {
            collectEndStormAndVoidClouds(camPos, camForward, partialTick, time, densityScale, config.volumetricCloudQuality);

            float auroraWeight = ClientWeatherState.interpolatedWeatherWeight(WeatherType.COSMIC_AURORA, partialTick);
            if (auroraWeight > 0.01f) {
                final float aw = auroraWeight;
                sink.draw(WeatherRenderTypes.resolve(TEX_AURORA), (pose, vc) ->
                        renderEndAuroraCurtains(pose, vc, camPos, aw, time, densityScale, doubleSidedPipeline));
            }

            if (!ClientWeatherState.activeArcs().isEmpty()) {
                sink.draw(WeatherRenderTypes.resolve(TEX_WHITE), (pose, vc) ->
                        renderEnderStormArcs(pose, vc, camPos, doubleSidedPipeline));
            }
        }

        if (!PUFF_BUFFER.isEmpty()) {
            PUFF_BUFFER.sort(BACK_TO_FRONT);
            final List<CloudPuff> snapshot = new ArrayList<>(PUFF_BUFFER);
            sink.draw(WeatherRenderTypes.resolve(TEX_PUFF_ATLAS), (pose, vc) ->
                    emitCloudPuffs(pose, vc, snapshot, doubleSidedPipeline));
        }
    }

    private record AtmospherePalette(
            float topR, float topG, float topB,
            float baseR, float baseG, float baseB,
            float rimR, float rimG, float rimB,
            float sunVisibility,
            float goldenHour
    ) {
    }

    private static AtmospherePalette computeAtmospherePalette(float sunY, WeatherSample local) {
        float day = smoothstep(-0.14f, 0.26f, sunY);
        float golden = (float) Math.exp(-Math.pow((sunY - 0.04) / 0.21, 2.0));
        float stormDarken = local.type() == WeatherType.CLEAR
                ? 0.0f
                : Math.min(0.72f, local.intensity() * local.type().severity() * 0.56f);

        float topR = lerp(0.32f, 1.00f, day);
        float topG = lerp(0.39f, 0.995f, day);
        float topB = lerp(0.56f, 0.98f, day);

        topR = lerp(topR, 1.00f, golden * 0.68f);
        topG = lerp(topG, 0.72f, golden * 0.62f);
        topB = lerp(topB, 0.50f, golden * 0.66f);

        float baseR = lerp(0.14f, 0.78f, day);
        float baseG = lerp(0.19f, 0.85f, day);
        float baseB = lerp(0.32f, 0.94f, day);

        baseR = lerp(baseR, 0.56f, golden * 0.60f);
        baseG = lerp(baseG, 0.43f, golden * 0.60f);
        baseB = lerp(baseB, 0.58f, golden * 0.60f);

        float rimR = lerp(0.60f, 1.00f, day);
        float rimG = lerp(0.70f, 0.96f, day);
        float rimB = lerp(0.92f, 0.88f, day);
        rimR = lerp(rimR, 1.00f, golden);
        rimG = lerp(rimG, 0.76f, golden);
        rimB = lerp(rimB, 0.44f, golden);

        float darken = 1.0f - stormDarken;
        float baseDamp = Math.max(0.14f, 1.0f - stormDarken * 1.18f);
        return new AtmospherePalette(
                topR * darken, topG * darken, topB * darken,
                baseR * baseDamp, baseG * baseDamp, baseB * Math.max(0.16f, 1.0f - stormDarken * 1.10f),
                rimR, rimG, rimB,
                day * Math.max(0.08f, 1.0f - stormDarken * 0.85f),
                golden
        );
    }

    private static void renderCirrusAndAnvilCaps(
            PoseStack.Pose pose, VertexConsumer vc, Vec3 camPos, List<WeatherCell> cells,
            double baseDriftX, double baseDriftZ, double dirX, double dirZ,
            float partialTick, AtmospherePalette pal, float densityScale, boolean doubleSidedPipeline
    ) {
        double sideX = -dirZ;
        double sideZ = dirX;
        double driftX = baseDriftX * 1.55;
        double driftZ = baseDriftZ * 1.55;
        int grid = 156;
        int bx = (int) Math.floor((camPos.x - driftX) / grid);
        int bz = (int) Math.floor((camPos.z - driftZ) / grid);

        for (int gx = bx - 3; gx <= bx + 3; gx++) {
            for (int gz = bz - 3; gz <= bz + 3; gz++) {
                double n = SimplexNoise2D.noise(0x71A2B3C4L, gx * 0.45, gz * 0.45);
                if (n < 0.08) continue;
                double wx = gx * grid + driftX + SimplexNoise2D.noise(0x112233L, gx, gz) * 42.0;
                double wz = gz * grid + driftZ + SimplexNoise2D.noise(0x445566L, gx, gz) * 42.0;
                double rx = wx - camPos.x;
                double rz = wz - camPos.z;
                double dist = Math.hypot(rx, rz);
                float horizonFade = smoothstep(540.0f, 300.0f, (float) dist);
                if (horizonFade <= 0.01f) continue;

                float y = (float) (276.0 + n * 24.0 - camPos.y);
                float halfLen = (float) (82.0 + n * 58.0);
                float halfWid = (float) (26.0 + n * 16.0);
                float alpha = (float) Math.min(0.42, (n - 0.08) * 0.56 * densityScale) * horizonFade;

                float r = lerp(pal.topR, pal.rimR, 0.35f);
                float g = lerp(pal.topG, pal.rimG, 0.35f);
                float b = lerp(pal.topB, pal.rimB, 0.35f);

                drawOrientedHorizontalQuad(pose, vc, (float) rx, y, (float) rz,
                        (float) dirX, (float) dirZ, (float) sideX, (float) sideZ,
                        halfLen, halfWid, r, g, b, alpha, doubleSidedPipeline);
            }
        }

        for (WeatherCell cell : cells) {
            float str = cell.currentStrength();
            if (str < 0.25f) continue;
            boolean severe = cell.kind() == FrontKind.SEVERE_FRONT || cell.peakIntensity() > 0.60f;
            if (!severe) continue;
            double cx = cell.interpolatedX(partialTick);
            double cz = cell.interpolatedZ(partialTick);
            double speed = Math.hypot(cell.vx(), cell.vz());
            double adx = speed > 1.0e-4 ? cell.vx() / speed : dirX;
            double adz = speed > 1.0e-4 ? cell.vz() / speed : dirZ;
            double asx = -adz;
            double asz = adx;

            double rx = (cx + adx * cell.radius() * 0.25) - camPos.x;
            double rz = (cz + adz * cell.radius() * 0.25) - camPos.z;
            double dist = Math.hypot(rx, rz);
            float horizonFade = smoothstep(860.0f, 520.0f, (float) dist);
            if (horizonFade <= 0.01f) continue;

            float y = (float) (238.0 - camPos.y);
            float halfLen = (float) Math.min(380.0, cell.radius() * 0.95);
            float halfWid = (float) Math.min(280.0, cell.radius() * 0.78);
            float alpha = Math.min(0.68f, str * 0.62f * densityScale) * horizonFade;

            drawOrientedHorizontalQuad(pose, vc, (float) rx, y, (float) rz,
                    (float) adx, (float) adz, (float) asx, (float) asz,
                    halfLen, halfWid, pal.topR * 0.62f, pal.topG * 0.66f, pal.topB * 0.74f, alpha, doubleSidedPipeline);
        }
    }

    /**
     * Stratum 2: Sculpted 3D fair-weather volumetric cumulus banks combining fixed horizontal cloud bases
     * (never spin when looking straight up) and camera-rotation-independent volumetric domes.
     */
    private static void collectFairWeatherCumulus(
            Vec3 camPos, Vector3f camForward, List<WeatherCell> cells,
            double driftX, double driftZ, float partialTick,
            Vector3f sunDir, AtmospherePalette pal, float densityScale, int quality
    ) {
        int gridRadius = quality >= 2 ? 6 : (quality == 1 ? 5 : 4);
        int lobesPerCloud = quality >= 2 ? 7 : (quality == 1 ? 5 : 4);
        double gridStep = 68.0;

        int baseGx = (int) Math.floor((camPos.x - driftX) / gridStep);
        int baseGz = (int) Math.floor((camPos.z - driftZ) / gridStep);
        float maxDrawDist = (float) ((gridRadius + 0.4) * gridStep);

        for (int gx = baseGx - gridRadius; gx <= baseGx + gridRadius; gx++) {
            for (int gz = baseGz - gridRadius; gz <= baseGz + gridRadius; gz++) {
                double n = SimplexNoise2D.fbm(0x31415926L, gx * 0.25, gz * 0.25, 3);
                if (n < 0.03) continue;

                double jitterX = SimplexNoise2D.noise(0x918273L, gx * 1.3, gz * 1.3) * 24.0;
                double jitterZ = SimplexNoise2D.noise(0x465768L, gx * 1.3, gz * 1.3) * 24.0;
                double wx = gx * gridStep + driftX + jitterX;
                double wz = gz * gridStep + driftZ + jitterZ;

                double dist = Math.hypot(wx - camPos.x, wz - camPos.z);
                float horizonFade = smoothstep(maxDrawDist, maxDrawDist * 0.58f, (float) dist);
                if (horizonFade <= 0.01f) continue;

                float stormInfluence = 0.0f;
                for (WeatherCell cell : cells) {
                    stormInfluence = Math.max(stormInfluence, cell.sampleInterpolated(wx, wz, partialTick));
                }
                float clearMask = 1.0f - smoothstep(0.32f, 0.82f, stormInfluence);
                if (clearMask <= 0.02f) continue;

                double cloudScale = 0.85 + (n - 0.03) * 1.30;
                double baseAltitude = 176.0 + SimplexNoise2D.noise(0x552211L, gx * 0.5, gz * 0.5) * 14.0;
                float clusterAlpha = (float) Math.min(0.76, (0.42 + (n - 0.03) * 0.68) * densityScale) * horizonFade * clearMask;

                // Fixed world-horizontal cloud belly (completely immune to camera rotation when looking straight up!)
                float bRx = (float) (wx - camPos.x);
                float bRy = (float) (baseAltitude - camPos.y);
                float bRz = (float) (wz - camPos.z);
                float baseRad = (float) (44.0 * cloudScale);
                if (bRx * camForward.x + bRy * camForward.y + bRz * camForward.z >= -baseRad * 1.4f) {
                    float bDist = (float) Math.sqrt(bRx * bRx + bRy * bRy + bRz * bRz);
                    float nearFade = smoothstep(8.0f, 26.0f, bDist);
                    if (nearFade > 0.01f) {
                        float[] bRgb = shadeVolumetricPuff(bRx, bRy, bRz, bDist, 0.25f, stormInfluence * 0.40f, 0.0f, sunDir, pal);
                        long baseKey = (1L << 60) | (((long) (gx & 0xFFFFF)) << 28) | (((long) (gz & 0xFFFFF)) << 8) | 0xFFL;
                        PUFF_BUFFER.add(allocPuff(bRx, bRy, bRz, baseRad, baseRad * 0.86f, (float) (n * 3.14),
                                bRgb[0], bRgb[1], bRgb[2], clusterAlpha * 0.80f * nearFade,
                                (gx + gz) & 1, ((gx + gz) & 2) != 0, true, baseKey));
                    }
                }

                for (int l = 0; l < lobesPerCloud; l++) {
                    double hHash = SimplexNoise2D.noise(0xABCD1234L + l * 79L, gx * 2.1, gz * 2.1);
                    double ang = l * 2.39996 + (gx * 0.7 + gz * 1.3);
                    double spread = l == 0 ? 0.0 : (13.0 + (l % 3) * 10.5) * cloudScale;

                    double lx = wx + Math.cos(ang) * spread;
                    double lz = wz + Math.sin(ang) * spread;
                    float heightNorm = (l == 0) ? 0.58f : (l == 1 ? 0.96f : (l < 4 ? 0.42f : 0.16f));
                    double ly = baseAltitude + heightNorm * 22.0 * cloudScale + hHash * 3.0;

                    float rx = (float) (lx - camPos.x);
                    float ry = (float) (ly - camPos.y);
                    float rz = (float) (lz - camPos.z);

                    float puffRadiusX = (float) ((l == 0 ? 36.0 : 27.0 + (hHash * 0.5 + 0.5) * 14.0) * cloudScale);
                    float puffRadiusY = puffRadiusX * (heightNorm > 0.65f ? 0.78f : 0.64f);

                    if (rx * camForward.x + ry * camForward.y + rz * camForward.z < -puffRadiusX * 1.4f) {
                        continue;
                    }

                    float puffDist = (float) Math.sqrt(rx * rx + ry * ry + rz * rz);
                    float nearFade = smoothstep(8.0f, 28.0f, puffDist);
                    // Fade vertical puffs smoothly near zenith so horizontal cloud base takes over seamlessly
                    float elev = Math.abs(ry) / Math.max(1.0f, puffDist);
                    float zenithFade = smoothstep(0.95f, 0.74f, elev);
                    float alpha = clusterAlpha * nearFade * zenithFade;
                    if (alpha <= 0.01f) continue;

                    float roll = (float) (hHash * 0.22);
                    float[] rgb = shadeVolumetricPuff(rx, ry, rz, puffDist, heightNorm, stormInfluence * 0.40f, 0.0f, sunDir, pal);

                    int tile = ((gx + gz + l) & 1);
                    boolean flipU = (((gx * 31 + gz * 17 + l) & 2) != 0);
                    long sortKey = (1L << 60) | (((long) (gx & 0xFFFFF)) << 28) | (((long) (gz & 0xFFFFF)) << 8) | (l & 0xFFL);

                    PUFF_BUFFER.add(allocPuff(rx, ry, rz, puffRadiusX, puffRadiusY, roll,
                            rgb[0], rgb[1], rgb[2], alpha, tile, flipU, false, sortKey));
                }
            }
        }
    }

    /**
     * Stratum 3: Full-footprint dark overcast storm canopy, towering cumulonimbus walls &amp; sheet lightning
     * so storms block sunlight inside and are clearly visible from outside when traveling.
     */
    private static void collectOverworldStormSupercells(
            Vec3 camPos, Vector3f camForward, List<WeatherCell> cells,
            float time, float partialTick, Vector3f sunDir, AtmospherePalette pal,
            float densityScale, WeatheredConfig config
    ) {
        int turretMultiplier = config.volumetricCloudQuality >= 2 ? 22 : (config.volumetricCloudQuality == 1 ? 16 : 10);

        for (WeatherCell cell : cells) {
            float str = cell.currentStrength();
            if (str <= 0.04f) continue;

            double cx = cell.interpolatedX(partialTick);
            double cz = cell.interpolatedZ(partialTick);
            double distToCenter = Math.hypot(cx - camPos.x, cz - camPos.z);
            double maxDist = cell.radius() + 680.0;
            if (distToCenter > maxDist) continue;
            float horizonFade = smoothstep((float) maxDist, (float) (maxDist * 0.68), (float) distToCenter);

            WeatherType ov = cell.explicitOverride();
            boolean isSand = ov == WeatherType.SANDSTORM || (cell.moisture() < 0.35f && cell.kind() == FrontKind.SEVERE_FRONT);
            boolean isSnow = ov == WeatherType.BLIZZARD;
            boolean severe = cell.kind() == FrontKind.SEVERE_FRONT || cell.peakIntensity() > 0.58f;
            boolean thunderCapable = severe && !isSand && !isSnow && config.enableCloudLightningFlashes;

            float lightningFlash = 0.0f;
            if (thunderCapable && str > 0.45f) {
                double wave = Math.sin(time * 0.19 + cell.id() * 17.3) * Math.sin(time * 0.53 + cell.id() * 7.1);
                if (wave > 0.94) {
                    lightningFlash = (float) ((wave - 0.94) / 0.06) * str * 0.95f;
                }
            }

            // A. Full-footprint world-locked dark overcast canopy (2 overlapping horizontal strata)
            double deckStep = 56.0;
            double cellCoverR = cell.radius() * 1.08;
            double minWX = Math.max(cx - cellCoverR, camPos.x - 480.0);
            double maxWX = Math.min(cx + cellCoverR, camPos.x + 480.0);
            double minWZ = Math.max(cz - cellCoverR, camPos.z - 480.0);
            double maxWZ = Math.min(cz + cellCoverR, camPos.z + 480.0);
            int gMinX = (int) Math.floor(minWX / deckStep);
            int gMaxX = (int) Math.floor(maxWX / deckStep);
            int gMinZ = (int) Math.floor(minWZ / deckStep);
            int gMaxZ = (int) Math.floor(maxWZ / deckStep);
            double baseDeckY = isSand ? Math.max(camPos.y + 26.0, 114.0) : (severe ? 142.0 : 158.0);
            float canopyBaseAlpha = Math.min(0.96f, (0.62f + str * 0.36f) * densityScale) * horizonFade;

            for (int gx = gMinX; gx <= gMaxX; gx++) {
                for (int gz = gMinZ; gz <= gMaxZ; gz++) {
                    double n = SimplexNoise2D.noise(0x98765L ^ cell.id(), gx * 0.45, gz * 0.45);
                    double wx = gx * deckStep + SimplexNoise2D.noise(0x114477L, gx, gz) * 14.0;
                    double wz = gz * deckStep + SimplexNoise2D.noise(0x225588L, gx, gz) * 14.0;
                    double distToCell = Math.hypot(wx - cx, wz - cz);
                    float fracDist = (float) (distToCell / Math.max(40.0, cell.radius()));
                    float edgeMask = smoothstep(1.08f, 0.62f, fracDist);
                    if (edgeMask <= 0.02f) continue;

                    double distToCam = Math.hypot(wx - camPos.x, wz - camPos.z);
                    float viewFade = smoothstep(500.0f, 340.0f, (float) distToCam);
                    if (viewFade <= 0.01f) continue;

                    for (int layer = 0; layer < 2; layer++) {
                        double lx = wx + (layer == 1 ? 18.0 : 0.0);
                        double lz = wz + (layer == 1 ? -16.0 : 0.0);
                        double ly = baseDeckY + (layer == 0 ? -6.0 : 12.0) + n * 5.0;
                        float rx = (float) (lx - camPos.x);
                        float ry = (float) (ly - camPos.y);
                        float rz = (float) (lz - camPos.z);
                        float rad = (layer == 0 ? 68.0f : 74.0f) + (float) ((n * 0.5 + 0.5) * 15.0);
                        if (rx * camForward.x + ry * camForward.y + rz * camForward.z < -rad * 1.4f) continue;

                        float pDist = (float) Math.sqrt(rx * rx + ry * ry + rz * rz);
                        float nearFade = smoothstep(8.0f, 22.0f, pDist);
                        float alpha = canopyBaseAlpha * (layer == 0 ? 1.0f : 0.88f) * edgeMask * viewFade * nearFade;
                        if (alpha <= 0.01f) continue;

                        float stormDepth = severe ? (layer == 0 ? 0.90f : 0.82f) : (layer == 0 ? 0.74f : 0.64f);
                        float[] rgb = shadeVolumetricPuff(rx, ry, rz, pDist, layer == 0 ? 0.08f : 0.28f,
                                stormDepth, layer == 1 ? lightningFlash * 0.35f : lightningFlash * 0.20f, sunDir, pal);

                        if (isSand) {
                            float light = 0.34f + 0.56f * pal.sunVisibility;
                            rgb[0] = lerp(rgb[0], 0.80f * light, 0.72f);
                            rgb[1] = lerp(rgb[1], 0.58f * light, 0.72f);
                            rgb[2] = lerp(rgb[2], 0.34f * light, 0.72f);
                        } else if (isSnow) {
                            float light = 0.32f + 0.62f * pal.sunVisibility;
                            rgb[0] = lerp(rgb[0], 0.76f * light, 0.52f);
                            rgb[1] = lerp(rgb[1], 0.82f * light, 0.52f);
                            rgb[2] = lerp(rgb[2], 0.90f * light, 0.52f);
                        } else {
                            // Deep brooding storm charcoal-slate tint so Downpour / Hailstorm / Fog sky looks genuinely overcast
                            float light = 0.24f + 0.44f * pal.sunVisibility;
                            float shade = layer == 0 ? 0.80f : 0.95f;
                            rgb[0] = lerp(rgb[0], 0.30f * light * shade, 0.62f);
                            rgb[1] = lerp(rgb[1], 0.35f * light * shade, 0.62f);
                            rgb[2] = lerp(rgb[2], 0.44f * light * shade, 0.62f);
                        }

                        long deckKey = (4L << 60) | (((long) (gx & 0xFFFFF)) << 28) | (((long) (gz & 0xFFFFF)) << 8) | layer;
                        PUFF_BUFFER.add(allocPuff(rx, ry, rz, rad, rad * 0.92f, (float) (n * 3.14 + layer),
                                rgb[0], rgb[1], rgb[2], alpha, 2 + ((gx + gz + layer) & 1),
                                ((gx * 3 + gz + layer) & 2) != 0, true, deckKey));
                    }
                }
            }

            // B. Towering cumulonimbus wall turrets visible from far away while traveling
            double cloudRadius = Math.min(360.0, cell.radius() * 0.85);
            double baseY = isSand ? Math.max(camPos.y + 22.0, 102.0) : (severe ? 138.0 : 158.0);
            float baseAlpha = Math.min(0.88f, (0.50f + str * 0.40f) * densityScale) * horizonFade;

            for (int i = 0; i < turretMultiplier; i++) {
                double ang = i * 2.39996 + cell.id() * 1.9 + time * 0.0008;
                double frac = i == 0 ? 0.0 : Math.sqrt((double) i / turretMultiplier);
                double lx = cx + Math.cos(ang) * cloudRadius * frac;
                double lz = cz + Math.sin(ang) * cloudRadius * frac;

                float heightNorm = i < 4 ? (0.68f + 0.30f * (1.0f - i / 4.0f)) : (float) Math.max(0.08, (1.0 - frac) * 0.70);
                double turretHeight = isSand ? 44.0 : (severe ? 96.0 : 46.0);
                double ly = baseY + heightNorm * turretHeight;

                float rx = (float) (lx - camPos.x);
                float ry = (float) (ly - camPos.y);
                float rz = (float) (lz - camPos.z);

                float radiusX = (float) (cloudRadius * (i < 3 ? 0.48 : 0.34 + (1.0 - frac) * 0.14));
                float radiusY = radiusX * (i < 4 && severe ? 0.78f : 0.58f);

                if (rx * camForward.x + ry * camForward.y + rz * camForward.z < -radiusX * 1.4f) {
                    continue;
                }

                float pDist = (float) Math.sqrt(rx * rx + ry * ry + rz * rz);
                float nearFade = smoothstep(10.0f, 34.0f, pDist);
                if (nearFade <= 0.01f) continue;

                float roll = (float) Math.sin(i * 3.1 + cell.id()) * 0.28f;
                float coreLightning = (i < 5) ? lightningFlash : lightningFlash * 0.35f;
                float stormDepth = severe ? (0.82f + str * 0.14f) : (0.62f + str * 0.16f);
                float[] rgb = shadeVolumetricPuff(rx, ry, rz, pDist, heightNorm, stormDepth, coreLightning, sunDir, pal);

                if (isSand) {
                    float light = 0.40f + 0.60f * pal.sunVisibility;
                    rgb[0] = lerp(rgb[0], 0.88f * light, 0.70f);
                    rgb[1] = lerp(rgb[1], 0.66f * light, 0.70f);
                    rgb[2] = lerp(rgb[2], 0.40f * light, 0.70f);
                } else if (isSnow) {
                    float light = 0.35f + 0.65f * pal.sunVisibility;
                    rgb[0] = lerp(rgb[0], 0.84f * light, 0.48f);
                    rgb[1] = lerp(rgb[1], 0.89f * light, 0.48f);
                    rgb[2] = lerp(rgb[2], 0.96f * light, 0.48f);
                }

                int tile = 2 + ((cell.id() + i) & 1);
                boolean flipU = (((cell.id() * 7 + i) & 2) != 0);
                boolean horizDeck = (i >= 4 && heightNorm < 0.32f);
                float elev = Math.abs(ry) / Math.max(1.0f, pDist);
                float alpha = baseAlpha * nearFade * (horizDeck ? 0.88f : smoothstep(0.95f, 0.72f, elev));
                if (alpha <= 0.01f) continue;

                long sortKey = (2L << 60) | (((long) (cell.id() & 0xFFFFFF)) << 16) | (i & 0xFFFFL);
                PUFF_BUFFER.add(allocPuff(rx, ry, rz, radiusX, horizDeck ? radiusX * 0.88f : radiusY, roll,
                        rgb[0], rgb[1], rgb[2], alpha, tile, flipU, horizDeck, sortKey));
            }
        }
    }

    /**
     * Strictly world-locked outdoor creeping ground mist (horizontal layers — never spins or enters houses).
     */
    private static void collectCreepingGroundMist(
            ClientLevel level, Vec3 camPos, Vector3f camForward,
            double driftX, double driftZ, float partialTick,
            AtmospherePalette pal, float densityScale
    ) {
        float fogW = ClientWeatherState.interpolatedWeatherWeight(WeatherType.DENSE_FOG, partialTick);
        float blizW = ClientWeatherState.interpolatedWeatherWeight(WeatherType.BLIZZARD, partialTick);
        float weight = Math.max(fogW, blizW);
        if (weight < 0.04f) return;

        boolean snow = blizW > fogW;
        float alpha = Math.min(0.24f, weight * 0.22f * densityScale);
        float day = 0.30f + 0.70f * pal.sunVisibility;
        float r = (snow ? 0.90f : 0.82f) * day;
        float g = (snow ? 0.94f : 0.86f) * day;
        float b = (snow ? 0.98f : 0.90f) * day;

        double step = 28.0;
        double mDriftX = driftX * 0.22;
        double mDriftZ = driftZ * 0.22;
        int baseGx = (int) Math.floor((camPos.x - mDriftX) / step);
        int baseGz = (int) Math.floor((camPos.z - mDriftZ) / step);

        for (int gx = baseGx - 2; gx <= baseGx + 2; gx++) {
            for (int gz = baseGz - 2; gz <= baseGz + 2; gz++) {
                double n = SimplexNoise2D.noise(0x303030L, gx * 0.75, gz * 0.75);
                if (n < -0.10) continue;
                double wx = gx * step + mDriftX + SimplexNoise2D.noise(0x313131L, gx, gz) * 9.0;
                double wz = gz * step + mDriftZ + SimplexNoise2D.noise(0x323232L, gx, gz) * 9.0;
                int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(wx), (int) Math.floor(wz));
                if (Math.abs(groundY - camPos.y) > 18.0) continue;

                float rx = (float) (wx - camPos.x);
                float rz = (float) (wz - camPos.z);
                float ry = (float) (groundY + 2.0 - camPos.y);
                float radiusX = 22.0f + (float) (n * 7.0);
                if (rx * camForward.x + ry * camForward.y + rz * camForward.z < -radiusX) continue;

                float dist = (float) Math.hypot(rx, rz);
                float fade = smoothstep(8.0f, 18.0f, dist) * smoothstep(74.0f, 44.0f, dist);
                if (fade <= 0.01f) continue;

                long key = (3L << 60) | (((long) (gx & 0xFFFFF)) << 20) | (gz & 0xFFFFFL);
                PUFF_BUFFER.add(allocPuff(rx, ry, rz, radiusX, radiusX * 0.85f, (float) (n * 3.0), r, g, b, alpha * fade,
                        (gx + gz) & 1, ((gx * 3 + gz) & 2) != 0, true, key));
            }
        }
    }

    private static void renderFeatheredStormCurtains(
            PoseStack.Pose pose, VertexConsumer vc, ClientLevel level, Vec3 camPos,
            List<WeatherCell> cells, WeatherSample local, float partialTick,
            AtmospherePalette pal, float densityScale, boolean doubleSidedPipeline
    ) {
        float dayLight = 0.28f + 0.72f * pal.sunVisibility;

        for (WeatherCell cell : cells) {
            float str = cell.currentStrength();
            if (str <= 0.14f) continue;

            double cx = cell.interpolatedX(partialTick);
            double cz = cell.interpolatedZ(partialTick);
            double dx = cx - camPos.x;
            double dz = cz - camPos.z;
            double dist = Math.hypot(dx, dz);
            double maxDist = cell.radius() + 640.0;
            double distFromEdge = dist - cell.radius() * 0.72;
            if (distFromEdge <= 25.0 || dist > maxDist) continue;

            float distFade = smoothstep((float) maxDist, (float) (maxDist * 0.68), (float) dist)
                    * smoothstep(25.0f, 110.0f, (float) distFromEdge);
            if (distFade <= 0.01f) continue;

            double nx = -dx / dist;
            double nz = -dz / dist;
            double tx = -nz;
            double tz = nx;

            WeatherType ov = cell.explicitOverride();
            boolean isSand = ov == WeatherType.SANDSTORM || (cell.moisture() < 0.35f && cell.kind() == FrontKind.SEVERE_FRONT);
            boolean isSnow = ov == WeatherType.BLIZZARD;

            float cr = (isSand ? 0.82f : isSnow ? 0.84f : 0.36f) * dayLight;
            float cg = (isSand ? 0.62f : isSnow ? 0.90f : 0.42f) * dayLight;
            float cb = (isSand ? 0.38f : isSnow ? 0.98f : 0.52f) * dayLight;
            float alpha = Math.min(0.44f, str * 0.42f * densityScale) * distFade;

            float bottomY = (float) (Math.max(level.getMinY() + 24, camPos.y - 26.0) - camPos.y);
            float topY = (float) ((isSand ? Math.max(camPos.y + 34.0, 114.0) : 146.0) - camPos.y);
            float skewX = clampSigned(local.windX() * 5.0f, 7.5f);
            float skewZ = clampSigned(local.windZ() * 5.0f, 7.5f);

            for (int layer = 0; layer < 3; layer++) {
                float halfW = (float) Math.min(220.0, cell.radius() * (layer == 0 ? 0.62 : (layer == 1 ? 0.56 : 0.48)));
                double depthOffset = cell.radius() * (layer == 0 ? 0.58 : (layer == 1 ? 0.22 : -0.16));
                double lateralShift = cell.radius() * (layer == 0 ? -0.06 : (layer == 1 ? 0.08 : -0.04));

                float px = (float) (cx - camPos.x + nx * depthOffset + tx * lateralShift);
                float pz = (float) (cz - camPos.z + nz * depthOffset + tz * lateralShift);
                float x1 = px - (float) tx * halfW;
                float z1 = pz - (float) tz * halfW;
                float x2 = px + (float) tx * halfW;
                float z2 = pz + (float) tz * halfW;
                float layerAlpha = alpha * (layer == 0 ? 0.82f : (layer == 1 ? 1.0f : 0.72f));

                drawWorldQuad(pose, vc,
                        x1, bottomY, z1, 0.0f, 1.0f, layerAlpha,
                        x2, bottomY, z2, 1.0f, 1.0f, layerAlpha,
                        x2 - skewX, topY, z2 - skewZ, 1.0f, 0.0f, layerAlpha,
                        x1 - skewX, topY, z1 - skewZ, 0.0f, 0.0f, layerAlpha,
                        cr, cg, cb, doubleSidedPipeline);
            }
        }
    }

    private static void renderDoubleSunshowerRainbow(
            PoseStack.Pose pose, VertexConsumer vc, float drizzleWeight, Vector3f sunDir, boolean doubleSidedPipeline
    ) {
        double dirX = -sunDir.x;
        double dirZ = -sunDir.z;
        double norm = Math.hypot(dirX, dirZ);
        if (norm < 1.0e-3) {
            dirX = 1.0;
            dirZ = 0.0;
        } else {
            dirX /= norm;
            dirZ /= norm;
        }
        double sideX = -dirZ;
        double sideZ = dirX;

        float[][] spectrum = {
                {1.00f, 0.28f, 0.24f},
                {1.00f, 0.60f, 0.18f},
                {0.96f, 0.94f, 0.26f},
                {0.28f, 0.90f, 0.46f},
                {0.26f, 0.58f, 1.00f},
                {0.60f, 0.32f, 0.96f}
        };

        float baseAlpha = Math.min(0.22f, drizzleWeight * 0.38f * Math.min(1.0f, sunDir.y * 2.2f));
        renderRainbowArc(pose, vc, dirX, dirZ, sideX, sideZ, 148.0, 64.0, 1.85, spectrum, baseAlpha, false, doubleSidedPipeline);
        renderRainbowArc(pose, vc, dirX, dirZ, sideX, sideZ, 152.0, 78.0, 1.55, spectrum, baseAlpha * 0.32f, true, doubleSidedPipeline);
    }

    private static void renderRainbowArc(
            PoseStack.Pose pose, VertexConsumer vc,
            double dirX, double dirZ, double sideX, double sideZ,
            double dist, double outerRadius, double bandWidth,
            float[][] spectrum, float alpha, boolean reversed, boolean doubleSidedPipeline
    ) {
        int segments = 24;
        for (int b = 0; b < spectrum.length; b++) {
            float[] col = spectrum[reversed ? (spectrum.length - 1 - b) : b];
            double rOuter = outerRadius - b * bandWidth;
            double rInner = rOuter - bandWidth * 0.98;
            for (int s = 0; s < segments; s++) {
                double a0 = Math.PI * s / segments;
                double a1 = Math.PI * (s + 1) / segments;
                float f0 = (float) Math.sin(a0) * alpha;
                float f1 = (float) Math.sin(a1) * alpha;

                float x0o = (float) (dirX * dist + sideX * Math.cos(a0) * rOuter);
                float y0o = (float) (Math.sin(a0) * rOuter + 4.0);
                float z0o = (float) (dirZ * dist + sideZ * Math.cos(a0) * rOuter);

                float x1o = (float) (dirX * dist + sideX * Math.cos(a1) * rOuter);
                float y1o = (float) (Math.sin(a1) * rOuter + 4.0);
                float z1o = (float) (dirZ * dist + sideZ * Math.cos(a1) * rOuter);

                float x1i = (float) (dirX * dist + sideX * Math.cos(a1) * rInner);
                float y1i = (float) (Math.sin(a1) * rInner + 4.0);
                float z1i = (float) (dirZ * dist + sideZ * Math.cos(a1) * rInner);

                float x0i = (float) (dirX * dist + sideX * Math.cos(a0) * rInner);
                float y0i = (float) (Math.sin(a0) * rInner + 4.0);
                float z0i = (float) (dirZ * dist + sideZ * Math.cos(a0) * rInner);

                drawWorldQuad(pose, vc,
                        x0o, y0o, z0o, 0.0f, 1.0f, f0,
                        x1o, y1o, z1o, 1.0f, 1.0f, f1,
                        x1i, y1i, z1i, 1.0f, 0.0f, f1,
                        x0i, y0i, z0i, 0.0f, 0.0f, f0,
                        col[0], col[1], col[2], doubleSidedPipeline);
            }
        }
    }

    /**
     * Nether: strictly world-locked horizontal volcanic ash canopy & Brimstone vapor layers (never spins or follows player).
     */
    private static void collectNetherVolcanicClouds(
            ClientLevel level, Vec3 camPos, Vector3f camForward,
            double driftX, double driftZ, float partialTick, float densityScale, int quality
    ) {
        float ashW = ClientWeatherState.interpolatedWeatherWeight(WeatherType.ASHFALL, partialTick);
        float pyroW = ClientWeatherState.interpolatedWeatherWeight(WeatherType.PYROCLASTIC_SQUALL, partialTick);
        float soulW = ClientWeatherState.interpolatedWeatherWeight(WeatherType.SOUL_GALE, partialTick);
        float brimW = ClientWeatherState.interpolatedWeatherWeight(WeatherType.BRIMSTONE_HAZE, partialTick);
        float totalW = Math.min(1.0f, ashW + pyroW + soulW + brimW);
        if (totalW < 0.02f) return;

        float sumW = Math.max(0.001f, ashW + pyroW + soulW + brimW);
        float baseR = (0.42f * ashW + 0.66f * pyroW + 0.22f * soulW + 0.64f * brimW) / sumW;
        float baseG = (0.30f * ashW + 0.28f * pyroW + 0.78f * soulW + 0.56f * brimW) / sumW;
        float baseB = (0.28f * ashW + 0.14f * pyroW + 0.86f * soulW + 0.22f * brimW) / sumW;

        int gridR = quality >= 2 ? 2 : 1;
        double step = 34.0;
        double nDriftX = driftX * 0.35;
        double nDriftZ = driftZ * 0.35;
        int baseGx = (int) Math.floor((camPos.x - nDriftX) / step);
        int baseGz = (int) Math.floor((camPos.z - nDriftZ) / step);
        float alpha = Math.min(0.34f, totalW * 0.28f * densityScale);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        for (int gx = baseGx - gridR; gx <= baseGx + gridR; gx++) {
            for (int gz = baseGz - gridR; gz <= baseGz + gridR; gz++) {
                double n = SimplexNoise2D.noise(0x404040L, gx * 0.7, gz * 0.7);
                if (n < -0.20) continue;
                double wx = gx * step + nDriftX + SimplexNoise2D.noise(0x414141L, gx, gz) * 12.0;
                double wz = gz * step + nDriftZ + SimplexNoise2D.noise(0x424242L, gx, gz) * 12.0;
                double worldY = brimW > 0.5f * sumW ? (46.0 + n * 14.0) : (82.0 + n * 16.0);
                cursor.set((int) Math.floor(wx), (int) Math.floor(worldY), (int) Math.floor(wz));
                if (level.getBlockState(cursor).canOcclude()) continue;

                float rx = (float) (wx - camPos.x);
                float ry = (float) (worldY - camPos.y);
                float rz = (float) (wz - camPos.z);
                float radX = 32.0f + (float) (n * 10.0);
                if (rx * camForward.x + ry * camForward.y + rz * camForward.z < -radX * 1.4f) continue;

                float dist = (float) Math.hypot(rx, rz);
                float fade = smoothstep(10.0f, 22.0f, dist) * smoothstep((float) ((gridR + 0.6) * step), (float) ((gridR - 0.2) * step), dist);
                if (fade <= 0.01f) continue;

                boolean emberHighlight = pyroW > 0.2f && ((gx + gz) & 1) == 0;
                float r = emberHighlight ? lerp(baseR, 0.92f, 0.55f) : baseR;
                float g = emberHighlight ? lerp(baseG, 0.36f, 0.55f) : baseG;
                float b = emberHighlight ? lerp(baseB, 0.12f, 0.55f) : baseB;

                long key = (4L << 60) | (((long) (gx & 0xFFFFF)) << 20) | (gz & 0xFFFFFL);
                PUFF_BUFFER.add(allocPuff(rx, ry, rz, radX, radX * 0.90f, (float) (n * 3.14), r, g, b, alpha * fade,
                        2 + ((gx + gz) & 1), ((gx * 5 + gz) & 2) != 0, true, key));
            }
        }
    }

    /**
     * End: continuous overlapping world-space HORIZONTAL cloud strata (100% immune to camera rotation!)
     * for Abyssal Voidlight nebula sea beneath islands and brooding Ender Storm overhead cloud deck.
     */
    private static void collectEndStormAndVoidClouds(
            Vec3 camPos, Vector3f camForward, float partialTick, float time, float densityScale, int quality
    ) {
        float abyssW = ClientWeatherState.interpolatedWeatherWeight(WeatherType.ABYSSAL_UPWELLING, partialTick);
        if (abyssW > 0.02f) {
            int gridR = quality >= 2 ? 4 : 3;
            double step = 36.0;
            int baseGx = (int) Math.floor(camPos.x / step);
            int baseGz = (int) Math.floor(camPos.z / step);
            float alpha = Math.min(0.36f, abyssW * 0.30f * densityScale);

            for (int gx = baseGx - gridR; gx <= baseGx + gridR; gx++) {
                for (int gz = baseGz - gridR; gz <= baseGz + gridR; gz++) {
                    double n = SimplexNoise2D.noise(0xE0E0E0L, gx * 0.55, gz * 0.55);
                    double wx = gx * step + SimplexNoise2D.noise(0xE1E1E1L, gx, gz) * 14.0;
                    double wz = gz * step + SimplexNoise2D.noise(0xE2E2E2L, gx, gz) * 14.0;
                    float rx = (float) (wx - camPos.x);
                    float rz = (float) (wz - camPos.z);
                    float ry = (float) ((-22.0 + n * 10.0 + Math.sin(time * 0.012 + gx * 0.8 + gz * 0.6) * 3.5) - camPos.y);
                    // Wide overlapping world-horizontal nebula puffs (never spin, merge seamlessly!)
                    float rad = 46.0f + (float) ((n * 0.5 + 0.5) * 24.0);
                    if (rx * camForward.x + ry * camForward.y + rz * camForward.z < -rad * 1.4f) continue;

                    float dist = (float) Math.hypot(rx, rz);
                    float fade = smoothstep((float) ((gridR + 0.5) * step), (float) ((gridR - 0.8) * step), dist);
                    if (fade <= 0.01f) continue;

                    float hue = (float) (SimplexNoise2D.noise(0xE5E5E5L, gx * 0.35, gz * 0.35) * 0.5 + 0.5);
                    float cr = lerp(0.12f, 0.52f, hue);
                    float cg = lerp(0.90f, 0.26f, hue);
                    float cb = lerp(0.88f, 1.00f, hue);

                    PUFF_BUFFER.add(allocPuff(rx, ry, rz, rad, rad * 0.92f, (float) (n * 3.14),
                            cr, cg, cb, alpha * fade,
                            (gx + gz) & 1, ((gx * 3 + gz) & 2) != 0, true,
                            (5L << 60) | (((long) (gx & 0xFFFFF)) << 20) | (gz & 0xFFFFFL)));
                }
            }
        }

        float enderW = ClientWeatherState.interpolatedWeatherWeight(WeatherType.ENDER_STORM, partialTick);
        if (enderW > 0.02f) {
            int gridR = quality >= 2 ? 4 : 3;
            double step = 40.0;
            int baseGx = (int) Math.floor(camPos.x / step);
            int baseGz = (int) Math.floor(camPos.z / step);
            float alpha = Math.min(0.48f, enderW * 0.40f * densityScale);

            for (int gx = baseGx - gridR; gx <= baseGx + gridR; gx++) {
                for (int gz = baseGz - gridR; gz <= baseGz + gridR; gz++) {
                    double n = SimplexNoise2D.noise(0xD0D0D0L, gx * 0.55, gz * 0.55);
                    double wx = gx * step + SimplexNoise2D.noise(0xD1D1D1L, gx, gz) * 16.0;
                    double wz = gz * step + SimplexNoise2D.noise(0xD2D2D2L, gx, gz) * 16.0;
                    float rx = (float) (wx - camPos.x);
                    float rz = (float) (wz - camPos.z);
                    float ry = (float) ((112.0 + n * 16.0) - camPos.y);
                    // Wide overlapping world-horizontal storm clouds (zero camera spin, continuous moody canopy!)
                    float rad = 54.0f + (float) ((n * 0.5 + 0.5) * 26.0);
                    if (rx * camForward.x + ry * camForward.y + rz * camForward.z < -rad * 1.4f) continue;

                    float dist = (float) Math.hypot(rx, rz);
                    float fade = smoothstep((float) ((gridR + 0.5) * step), (float) ((gridR - 0.8) * step), dist);
                    if (fade <= 0.01f) continue;

                    float tint = (float) (n * 0.5 + 0.5);
                    float cr = lerp(0.20f, 0.36f, tint);
                    float cg = lerp(0.08f, 0.14f, tint);
                    float cb = lerp(0.38f, 0.62f, tint);

                    PUFF_BUFFER.add(allocPuff(rx, ry, rz, rad, rad * 0.90f, (float) (n * 3.14),
                            cr, cg, cb, alpha * fade,
                            2 + ((gx + gz) & 1), ((gx * 5 + gz) & 2) != 0, true,
                            (6L << 60) | (((long) (gx & 0xFFFFF)) << 20) | (gz & 0xFFFFFL)));
                }
            }
        }
    }

    /**
     * Seamless, continuous 3-layer undulating Cosmic Aurora Borealis curtains arching across the End sky dome.
     * Continuous horizontal UVs on periodic aurora_curtain.png + smooth per-vertex end fading (zero gaps!).
     */
    private static void renderEndAuroraCurtains(
            PoseStack.Pose pose, VertexConsumer vc, Vec3 camPos,
            float auroraWeight, float time, float densityScale, boolean doubleSidedPipeline
    ) {
        int segs = 40;
        float baseAlpha = Math.min(0.62f, auroraWeight * 0.54f * densityScale);

        for (int layer = 0; layer < 3; layer++) {
            float yBase = (float) (Math.max(120.0, camPos.y + 42.0 + layer * 16.0) - camPos.y);
            float zOff = layer == 0 ? 78.0f : (layer == 1 ? -72.0f : 14.0f);
            float spanX = layer == 2 ? 340.0f : 400.0f;
            float layerFade = layer == 0 ? 1.0f : (layer == 1 ? 0.80f : 0.65f);
            float uScroll = time * (layer == 1 ? -0.0016f : 0.0020f) + layer * 0.37f;

            for (int s = 0; s < segs; s++) {
                float f0 = (float) s / segs;
                float f1 = (float) (s + 1) / segs;
                // Smooth per-vertex fade to 0 at both ribbon tips
                float a0 = baseAlpha * layerFade * (float) Math.sin(f0 * Math.PI);
                float a1 = baseAlpha * layerFade * (float) Math.sin(f1 * Math.PI);

                float x0 = (f0 - 0.5f) * spanX;
                float x1 = (f1 - 0.5f) * spanX;
                float z0 = (float) (Math.sin(f0 * 7.0 + time * 0.016 + layer * 2.1) * 46.0
                        + Math.cos(f0 * 3.2 - time * 0.010 + layer) * 18.0) + zOff;
                float z1 = (float) (Math.sin(f1 * 7.0 + time * 0.016 + layer * 2.1) * 46.0
                        + Math.cos(f1 * 3.2 - time * 0.010 + layer) * 18.0) + zOff;

                float h0 = 42.0f + (float) Math.cos(f0 * 9.5 + time * 0.022 + layer) * 12.0f;
                float h1 = 42.0f + (float) Math.cos(f1 * 9.5 + time * 0.022 + layer) * 12.0f;

                float r = layer == 0 ? (0.14f + 0.58f * f0) : (layer == 1 ? (0.64f - 0.44f * f0) : (0.24f + 0.46f * (1.0f - f0)));
                float g = layer == 2 ? (0.86f - 0.24f * f0) : (0.98f - 0.42f * f0);
                float b = 0.82f + 0.18f * (1.0f - f0);

                // Continuous U across segments -> silky unbroken aurora curtains!
                float u0 = f0 * 2.6f + uScroll;
                float u1 = f1 * 2.6f + uScroll;

                drawWorldQuad(pose, vc,
                        x0, yBase, z0, u0, 0.98f, a0,
                        x1, yBase, z1, u1, 0.98f, a1,
                        x1, yBase + h1, z1, u1, 0.02f, a1,
                        x0, yBase + h0, z0, u0, 0.02f, a0,
                        r, g, b, doubleSidedPipeline);
            }
        }
    }

    private static void renderEnderStormArcs(PoseStack.Pose pose, VertexConsumer vc, Vec3 camPos, boolean doubleSidedPipeline) {
        for (ClientWeatherState.EnderArc arc : ClientWeatherState.activeArcs()) {
            float lifeFrac = 1.0f - ((float) arc.ageTicks / (float) arc.maxTicks);
            float flicker = 0.72f + 0.28f * (float) Math.sin(arc.ageTicks * 1.9 + arc.seed);
            float baseAlpha = Math.min(0.96f, lifeFrac * flicker);
            int segments = 18;
            double prevX = arc.x1 - camPos.x;
            double prevY = arc.y1 - camPos.y;
            double prevZ = arc.z1 - camPos.z;
            for (int s = 1; s <= segments; s++) {
                double frac = (double) s / segments;
                float endFade = (float) Math.sin(Math.min(1.0, (s - 0.5) / segments) * Math.PI);
                float alpha = baseAlpha * (0.25f + 0.75f * endFade);
                double env = Math.sin(frac * Math.PI);
                double jitter = s < segments ? (Math.sin(arc.seed * 0.17 + s * 6.3) * 5.8 + Math.cos(arc.seed * 0.43 + s * 11.7) * 2.6) * env : 0.0;
                double jitterY = s < segments ? (Math.cos(arc.seed * 0.31 + s * 5.1) * 3.4 + Math.sin(arc.seed * 0.67 + s * 9.3) * 1.8) * env : 0.0;
                double curX = (arc.x1 + (arc.x2 - arc.x1) * frac) - camPos.x + jitter;
                double curY = (arc.y1 + (arc.y2 - arc.y1) * frac) - camPos.y + jitterY;
                double curZ = (arc.z1 + (arc.z2 - arc.z1) * frac) - camPos.z - jitter * 0.65;

                drawLightningBeam(pose, vc, (float) prevX, (float) prevY, (float) prevZ,
                        (float) curX, (float) curY, (float) curZ, 0.22f, 0.98f, 0.90f, 1.00f, alpha, doubleSidedPipeline);
                drawLightningBeam(pose, vc, (float) prevX, (float) prevY, (float) prevZ,
                        (float) curX, (float) curY, (float) curZ, 0.68f, 0.70f, 0.22f, 1.00f, alpha * 0.45f, doubleSidedPipeline);

                if (s == 5 || s == 11) {
                    double bDir = s == 5 ? 1.0 : -1.0;
                    double midX = curX + bDir * 7.5 + Math.cos(arc.seed + s) * 3.5;
                    double midY = curY - 4.8 + Math.sin(arc.seed + s) * 2.5;
                    double midZ = curZ + bDir * 6.0;
                    double tipX = midX + bDir * 8.5;
                    double tipY = midY - 6.0;
                    double tipZ = midZ + bDir * 5.0;
                    drawLightningBeam(pose, vc, (float) curX, (float) curY, (float) curZ,
                            (float) midX, (float) midY, (float) midZ, 0.14f, 0.94f, 0.76f, 1.00f, alpha * 0.85f, doubleSidedPipeline);
                    drawLightningBeam(pose, vc, (float) curX, (float) curY, (float) curZ,
                            (float) midX, (float) midY, (float) midZ, 0.42f, 0.64f, 0.18f, 1.00f, alpha * 0.34f, doubleSidedPipeline);
                    drawLightningBeam(pose, vc, (float) midX, (float) midY, (float) midZ,
                            (float) tipX, (float) tipY, (float) tipZ, 0.10f, 0.88f, 0.60f, 1.00f, alpha * 0.55f, doubleSidedPipeline);
                }

                prevX = curX;
                prevY = curY;
                prevZ = curZ;
            }
        }
    }

    private static float[] shadeVolumetricPuff(
            float rx, float ry, float rz, float dist,
            float heightNorm, float stormDepth, float sheetLightning,
            Vector3f sunDir, AtmospherePalette pal
    ) {
        float h = clamp01(heightNorm);
        float r = lerp(pal.baseR, pal.topR, h);
        float g = lerp(pal.baseG, pal.topG, h);
        float b = lerp(pal.baseB, pal.topB, h);

        if (stormDepth > 0.001f) {
            float damp = 1.0f - stormDepth * lerp(0.74f, 0.34f, h);
            r *= damp * 0.96f;
            g *= damp * 0.99f;
            b *= damp * 1.06f;
        }

        if (dist > 1.0f && pal.sunVisibility > 0.05f) {
            float invD = 1.0f / dist;
            float cosTheta = (rx * invD) * sunDir.x + (ry * invD) * sunDir.y + (rz * invD) * sunDir.z;
            if (cosTheta > 0.0f) {
                float scatter = (float) Math.pow(cosTheta, 5.0) * 0.36f * pal.sunVisibility * Math.max(0.05f, 1.0f - stormDepth * 0.82f);
                r += pal.rimR * scatter;
                g += pal.rimG * scatter;
                b += pal.rimB * scatter;
            }
        }

        if (sheetLightning > 0.001f) {
            r = lerp(r, 0.88f, sheetLightning);
            g = lerp(g, 0.94f, sheetLightning);
            b = lerp(b, 1.00f, sheetLightning);
        }

        return new float[]{clamp01(r), clamp01(g), clamp01(b)};
    }

    /**
     * Emits all cloud puffs using ZERO camera-rotation dependency:
     * - Horizontal deck puffs render in fixed world XZ (rock-solid when looking straight up/down!).
     * - Volumetric billow puffs use camera-position-only cylindrical-spherical basis (right = normalize(-z, 0, x),
     *   up = cross(toCam, right)), so turning your camera 360° NEVER rotates any cloud!
     */
    private static void emitCloudPuffs(
            PoseStack.Pose pose, VertexConsumer vc, List<CloudPuff> puffs, boolean doubleSidedPipeline
    ) {
        for (CloudPuff p : puffs) {
            float uMin = (p.tile & 1) == 0 ? 0.004f : 0.504f;
            float uMax = uMin + 0.492f;
            float vMin = (p.tile & 2) == 0 ? 0.004f : 0.504f;
            float vMax = vMin + 0.492f;
            float uLeft = p.flipU ? uMax : uMin;
            float uRight = p.flipU ? uMin : uMax;

            float cos = (float) Math.cos(p.rollRad);
            float sin = (float) Math.sin(p.rollRad);

            if (p.horizontal) {
                // Fixed world-space horizontal XZ plane (100% invariant under all camera movement!)
                float rxX = cos * p.radiusX, rxZ = sin * p.radiusX;
                float uzX = -sin * p.radiusY, uzZ = cos * p.radiusY;

                float x0 = p.x - rxX - uzX, z0 = p.z - rxZ - uzZ;
                float x1 = p.x + rxX - uzX, z1 = p.z + rxZ - uzZ;
                float x2 = p.x + rxX + uzX, z2 = p.z + rxZ + uzZ;
                float x3 = p.x - rxX + uzX, z3 = p.z - rxZ + uzZ;

                drawWorldQuad(pose, vc,
                        x0, p.y, z0, uLeft, vMax, p.a,
                        x1, p.y, z1, uRight, vMax, p.a,
                        x2, p.y, z2, uRight, vMin, p.a,
                        x3, p.y, z3, uLeft, vMin, p.a,
                        p.r, p.g, p.b, doubleSidedPipeline);
                continue;
            }

            // Camera-rotation-independent spherical-cylindrical billboard facing camera origin (0,0,0)
            float dist = (float) Math.sqrt(p.distSq);
            if (dist < 0.1f) continue;
            float horizDist = (float) Math.hypot(p.x, p.z);
            float rBaseX, rBaseZ;
            if (horizDist > 0.25f) {
                rBaseX = -p.z / horizDist;
                rBaseZ = p.x / horizDist;
            } else {
                rBaseX = 1.0f;
                rBaseZ = 0.0f;
            }

            // toCam = normalize(-p.x, -p.y, -p.z); up = cross(toCam, right) -> strictly front-facing CCW!
            float tcX = -p.x / dist;
            float tcY = -p.y / dist;
            float tcZ = -p.z / dist;

            float uBaseX = tcY * rBaseZ;
            float uBaseY = tcZ * rBaseX - tcX * rBaseZ;
            float uBaseZ = -tcY * rBaseX;
            float uLen = (float) Math.sqrt(uBaseX * uBaseX + uBaseY * uBaseY + uBaseZ * uBaseZ);
            if (uLen > 1.0e-4f) {
                uBaseX /= uLen;
                uBaseY /= uLen;
                uBaseZ /= uLen;
            } else {
                uBaseX = 0.0f; uBaseY = 1.0f; uBaseZ = 0.0f;
            }

            float rxX = (rBaseX * cos + uBaseX * sin) * p.radiusX;
            float rxY = (uBaseY * sin) * p.radiusX;
            float rxZ = (rBaseZ * cos + uBaseZ * sin) * p.radiusX;

            float uyX = (uBaseX * cos - rBaseX * sin) * p.radiusY;
            float uyY = (uBaseY * cos) * p.radiusY;
            float uyZ = (uBaseZ * cos - rBaseZ * sin) * p.radiusY;

            float x0 = p.x - rxX - uyX, y0 = p.y - rxY - uyY, z0 = p.z - rxZ - uyZ;
            float x1 = p.x + rxX - uyX, y1 = p.y + rxY - uyY, z1 = p.z + rxZ - uyZ;
            float x2 = p.x + rxX + uyX, y2 = p.y + rxY + uyY, z2 = p.z + rxZ + uyZ;
            float x3 = p.x - rxX + uyX, y3 = p.y - rxY + uyY, z3 = p.z - rxZ + uyZ;

            emitVertex(pose, vc, x0, y0, z0, p.r, p.g, p.b, p.a, uLeft, vMax);
            emitVertex(pose, vc, x1, y1, z1, p.r, p.g, p.b, p.a, uRight, vMax);
            emitVertex(pose, vc, x2, y2, z2, p.r, p.g, p.b, p.a, uRight, vMin);
            emitVertex(pose, vc, x3, y3, z3, p.r, p.g, p.b, p.a, uLeft, vMin);
        }
    }

    private static void drawOrientedHorizontalQuad(
            PoseStack.Pose pose, VertexConsumer vc,
            float cx, float cy, float cz,
            float dx, float dz, float sx, float sz,
            float halfLen, float halfWid,
            float r, float g, float b, float a, boolean doubleSidedPipeline
    ) {
        float x0 = cx - dx * halfLen - sx * halfWid, z0 = cz - dz * halfLen - sz * halfWid;
        float x1 = cx + dx * halfLen - sx * halfWid, z1 = cz + dz * halfLen - sz * halfWid;
        float x2 = cx + dx * halfLen + sx * halfWid, z2 = cz + dz * halfLen + sz * halfWid;
        float x3 = cx - dx * halfLen + sx * halfWid, z3 = cz - dz * halfLen + sz * halfWid;
        drawWorldQuad(pose, vc,
                x0, cy, z0, 0.0f, 1.0f, a,
                x1, cy, z1, 1.0f, 1.0f, a,
                x2, cy, z2, 1.0f, 0.0f, a,
                x3, cy, z3, 0.0f, 0.0f, a,
                r, g, b, doubleSidedPipeline);
    }

    private static void drawLightningBeam(
            PoseStack.Pose pose, VertexConsumer vc,
            float x1, float y1, float z1, float x2, float y2, float z2,
            float halfThick, float r, float g, float b, float a, boolean doubleSidedPipeline
    ) {
        drawWorldQuad(pose, vc,
                x1, y1 - halfThick, z1, 0.0f, 1.0f, a,
                x2, y2 - halfThick, z2, 1.0f, 1.0f, a,
                x2, y2 + halfThick, z2, 1.0f, 0.0f, a,
                x1, y1 + halfThick, z1, 0.0f, 0.0f, a,
                r, g, b, doubleSidedPipeline);
        drawWorldQuad(pose, vc,
                x1 - halfThick, y1, z1, 0.0f, 1.0f, a,
                x2 - halfThick, y2, z2, 1.0f, 1.0f, a,
                x2 + halfThick, y2, z2, 1.0f, 0.0f, a,
                x1 + halfThick, y1, z1, 0.0f, 0.0f, a,
                r, g, b, doubleSidedPipeline);
    }

    private static void drawWorldQuad(
            PoseStack.Pose pose, VertexConsumer vc,
            float x0, float y0, float z0, float u0, float v0, float a0,
            float x1, float y1, float z1, float u1, float v1, float a1,
            float x2, float y2, float z2, float u2, float v2, float a2,
            float x3, float y3, float z3, float u3, float v3, float a3,
            float r, float g, float b, boolean doubleSidedPipeline
    ) {
        emitVertex(pose, vc, x0, y0, z0, r, g, b, a0, u0, v0);
        emitVertex(pose, vc, x1, y1, z1, r, g, b, a1, u1, v1);
        emitVertex(pose, vc, x2, y2, z2, r, g, b, a2, u2, v2);
        emitVertex(pose, vc, x3, y3, z3, r, g, b, a3, u3, v3);

        // Only emit reverse winding when pipeline uses backface culling (Vanilla beaconBeam);
        // Iris WEATHER_NO_DEPTH_WRITE has cull=false so 1 face avoids double alpha overdraw!
        if (!doubleSidedPipeline) {
            emitVertex(pose, vc, x3, y3, z3, r, g, b, a3, u3, v3);
            emitVertex(pose, vc, x2, y2, z2, r, g, b, a2, u2, v2);
            emitVertex(pose, vc, x1, y1, z1, r, g, b, a1, u1, v1);
            emitVertex(pose, vc, x0, y0, z0, r, g, b, a0, u0, v0);
        }
    }

    private static void emitVertex(
            PoseStack.Pose pose, VertexConsumer vc,
            float x, float y, float z,
            float r, float g, float b, float a,
            float u, float v
    ) {
        vc.addVertex(pose, x, y, z)
                .setColor(r, g, b, a)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(FULL_BRIGHT)
                .setNormal(pose, 0.0f, 1.0f, 0.0f);
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        if (edge0 == edge1) return 0.0f;
        float t = clamp01((x - edge0) / (edge1 - edge0));
        return t * t * (3.0f - 2.0f * t);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * clamp01(t);
    }

    private static float clamp01(float v) {
        return Math.max(0.0f, Math.min(1.0f, v));
    }

    private static float clampSigned(float v, float maxAbs) {
        return Math.max(-maxAbs, Math.min(maxAbs, v));
    }
}
