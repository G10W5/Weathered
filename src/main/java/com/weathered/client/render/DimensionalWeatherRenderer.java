package com.weathered.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.weathered.client.ClientWeatherState;
import com.weathered.common.config.WeatheredConfig;
import com.weathered.common.weather.WeatherSample;
import com.weathered.common.weather.WeatherType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.function.BiConsumer;

/**
 * True world-space 3D atmospheric weather renderer for Overworld, Nether, and The End.
 *
 * <p>Key visual guarantees:
 * <ul>
 *   <li><b>Full Iris shaderpack &amp; Vanilla support</b>: renders inside {@code addWeatherPass}
 *       (post-deferred {@code gbuffers_weather} stage via {@link WeatherRenderTypes}) on MC 26.1.2 &amp; 26.2,
 *       and via {@link SubmitNodeCollector} (native OIT) on MC 26.3.</li>
 *   <li><b>Smooth weather crossfades</b>: evaluates every weather type's smoothly eased blend weight from
 *       {@link ClientWeatherState#interpolatedWeatherWeight} so biome/front/command transitions never pop.</li>
 *   <li><b>Strict 3D world-space anchoring</b>: all multi-block grids snap via {@link Math#floorDiv} and
 *       vertical UVs lock to absolute world Y so walking, jumping, or flying NEVER teleports weather.</li>
 *   <li><b>Seamless 360° coverage with zero gaps &amp; zero sharp cutoffs</b>: dense overlapping End &amp; Overworld
 *       sheets with 3-band vertex-alpha vertical fades and 3-segment horizontal fades.</li>
 *   <li><b>Strict roof, ceiling &amp; wall occlusion</b> across Overworld, Nether, and The End.</li>
 * </ul>
 */
public final class DimensionalWeatherRenderer {
    private static final Identifier TEX_DRIZZLE = Identifier.fromNamespaceAndPath("weathered", "textures/environment/weather_rain_drizzle.png");
    private static final Identifier TEX_RAIN_HEAVY = Identifier.fromNamespaceAndPath("weathered", "textures/environment/weather_rain_heavy.png");
    private static final Identifier TEX_HAIL = Identifier.fromNamespaceAndPath("weathered", "textures/environment/weather_hail.png");
    private static final Identifier TEX_SNOW = Identifier.fromNamespaceAndPath("weathered", "textures/environment/weather_snow.png");
    private static final Identifier TEX_SAND = Identifier.fromNamespaceAndPath("weathered", "textures/environment/weather_sand.png");
    private static final Identifier TEX_WIND_STREAKS = Identifier.fromNamespaceAndPath("weathered", "textures/environment/weather_wind_streaks.png");
    private static final Identifier TEX_MIST = Identifier.fromNamespaceAndPath("weathered", "textures/environment/weather_mist.png");
    private static final Identifier TEX_ASH = Identifier.fromNamespaceAndPath("weathered", "textures/environment/weather_ash.png");
    private static final Identifier TEX_PYROCLASTIC = Identifier.fromNamespaceAndPath("weathered", "textures/environment/weather_pyroclastic.png");
    private static final Identifier TEX_SOUL_GALE = Identifier.fromNamespaceAndPath("weathered", "textures/environment/weather_soul_gale.png");
    private static final Identifier TEX_VOIDLIGHT_UP = Identifier.fromNamespaceAndPath("weathered", "textures/environment/weather_voidlight_up.png");
    private static final Identifier TEX_UPDRAFT = Identifier.fromNamespaceAndPath("weathered", "textures/environment/weather_updraft.png");
    private static final Identifier TEX_ENDER_STATIC = Identifier.fromNamespaceAndPath("weathered", "textures/environment/weather_ender_static.png");
    private static final Identifier TEX_STARDUST_VEIL = Identifier.fromNamespaceAndPath("weathered", "textures/environment/weather_stardust_veil.png");
    private static final Identifier TEX_RAIN_RIPPLE = Identifier.fromNamespaceAndPath("weathered", "textures/environment/weather_rain_ripple.png");
    private static final Identifier TEX_RAIN_CROWN = Identifier.fromNamespaceAndPath("weathered", "textures/environment/weather_rain_crown.png");

    private static final int FULL_BRIGHT = 0x00F000F0;

    @FunctionalInterface
    private interface DrawSink {
        void draw(RenderType rt, BiConsumer<PoseStack.Pose, VertexConsumer> drawer);
    }

    private DimensionalWeatherRenderer() {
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
        if (!config.enabled || config.particleDensity <= 0.01f || level == null
                || renderState == null || renderState.cameraRenderState == null) {
            return;
        }
        Vec3 camPos = renderState.cameraRenderState.pos;
        if (camPos == null) {
            return;
        }

        boolean doubleSidedPipeline = WeatherRenderTypes.isShaderWeatherPipelineActive();
        float partialTick = ClientWeatherState.resolveRenderPartialTick(mc);
        float time = ClientWeatherState.interpolatedAnimTicks(partialTick);
        WeatherSample sample = ClientWeatherState.sampleAt(level, camPos.x, camPos.y, camPos.z, partialTick);
        float density = Math.min(2.0f, Math.max(0.05f, config.particleDensity));

        float dayLight = 1.0f;
        if (level.dimension() == Level.OVERWORLD) {
            float sunAngle = renderState.skyRenderState != null ? renderState.skyRenderState.sunAngle : 0.4f;
            float sunY = (float) Math.cos(sunAngle);
            float day = smoothstep(-0.18f, 0.24f, sunY);
            dayLight = 0.26f + 0.74f * day;
        }

        final float fDay = dayLight;
        final float windX = sample.windX();
        final float windZ = sample.windZ();
        final double wDirX = ClientWeatherState.smoothedWindDirX();
        final double wDirZ = ClientWeatherState.smoothedWindDirZ();

        for (WeatherType type : WeatherType.values()) {
            if (type == WeatherType.CLEAR) {
                continue;
            }
            float w = ClientWeatherState.interpolatedWeatherWeight(type, partialTick);
            if (w <= 0.005f) {
                continue;
            }
            final float weight = w;
            switch (type) {
                case DRIZZLE -> {
                    sink.draw(WeatherRenderTypes.resolve(TEX_DRIZZLE), (pose, vc) ->
                            renderOverworldPrecipitation(pose, vc, level, camPos, time, weight, density,
                                    12, 0.48f, 0.07f, 0.0f, 0.48f, 0.16f, windX, windZ,
                                    0.76f * fDay, 0.84f * fDay, 0.94f * fDay, 0.40f, doubleSidedPipeline));
                    sink.draw(WeatherRenderTypes.resolve(TEX_RAIN_RIPPLE), (pose, vc) ->
                            renderGroundRainSplashes(pose, vc, level, camPos, time, weight, density,
                                    12, 1, 0.38f, 0.86f * fDay, 0.92f * fDay, 0.98f * fDay, 0.36f,
                                    false, true, doubleSidedPipeline));
                    sink.draw(WeatherRenderTypes.resolve(TEX_RAIN_CROWN), (pose, vc) ->
                            renderGroundRainSplashes(pose, vc, level, camPos, time, weight, density,
                                    12, 1, 0.38f, 0.86f * fDay, 0.92f * fDay, 0.98f * fDay, 0.42f,
                                    false, false, doubleSidedPipeline));
                }
                case DOWNPOUR -> {
                    sink.draw(WeatherRenderTypes.resolve(TEX_RAIN_HEAVY), (pose, vc) ->
                            renderOverworldPrecipitation(pose, vc, level, camPos, time, weight, density,
                                    15, 0.86f, 0.14f, 0.0f, 0.52f, 0.17f, windX, windZ,
                                    0.62f * fDay, 0.72f * fDay, 0.86f * fDay, 0.56f, doubleSidedPipeline));
                    sink.draw(WeatherRenderTypes.resolve(TEX_RAIN_RIPPLE), (pose, vc) ->
                            renderGroundRainSplashes(pose, vc, level, camPos, time, weight, density,
                                    15, 2, 0.82f, 0.82f * fDay, 0.90f * fDay, 0.98f * fDay, 0.60f,
                                    false, true, doubleSidedPipeline));
                    sink.draw(WeatherRenderTypes.resolve(TEX_RAIN_CROWN), (pose, vc) ->
                            renderGroundRainSplashes(pose, vc, level, camPos, time, weight, density,
                                    15, 2, 0.82f, 0.82f * fDay, 0.90f * fDay, 0.98f * fDay, 0.66f,
                                    false, false, doubleSidedPipeline));
                }
                case HAILSTORM -> {
                    sink.draw(WeatherRenderTypes.resolve(TEX_HAIL), (pose, vc) ->
                            renderOverworldPrecipitation(pose, vc, level, camPos, time, weight, density,
                                    14, 1.05f, 0.16f, 0.0f, 0.50f, 0.20f, windX, windZ,
                                    0.86f * fDay, 0.93f * fDay, 1.00f * fDay, 0.78f, doubleSidedPipeline));
                    sink.draw(WeatherRenderTypes.resolve(TEX_RAIN_RIPPLE), (pose, vc) ->
                            renderGroundRainSplashes(pose, vc, level, camPos, time, weight, density,
                                    14, 1, 0.62f, 0.92f * fDay, 0.96f * fDay, 1.00f * fDay, 0.72f,
                                    true, true, doubleSidedPipeline));
                    sink.draw(WeatherRenderTypes.resolve(TEX_RAIN_CROWN), (pose, vc) ->
                            renderGroundRainSplashes(pose, vc, level, camPos, time, weight, density,
                                    14, 1, 0.62f, 0.92f * fDay, 0.96f * fDay, 1.00f * fDay, 0.80f,
                                    true, false, doubleSidedPipeline));
                }
                case BLIZZARD -> {
                    sink.draw(WeatherRenderTypes.resolve(TEX_SNOW), (pose, vc) ->
                            renderOverworldPrecipitation(pose, vc, level, camPos, time, weight, density,
                                    16, 0.20f, 0.20f, 0.018f, 0.64f, 0.19f, windX, windZ,
                                    0.92f * fDay, 0.96f * fDay, 1.00f * fDay, 0.78f, doubleSidedPipeline));
                    sink.draw(WeatherRenderTypes.resolve(TEX_WIND_STREAKS), (pose, vc) ->
                            renderTerrainFlowRibbons(pose, vc, level, camPos, time, weight, density,
                                    24, 6, 6.0f, 4.2f, 0.24f, wDirX, wDirZ, 2,
                                    0.90f * fDay, 0.95f * fDay, 1.00f * fDay, 0.34f, doubleSidedPipeline));
                }
                case SANDSTORM -> sink.draw(WeatherRenderTypes.resolve(TEX_SAND), (pose, vc) ->
                        renderTerrainFlowRibbons(pose, vc, level, camPos, time, weight, density,
                                26, 4, 6.8f, 5.2f, 0.22f, wDirX, wDirZ, 2,
                                0.94f * fDay, 0.74f * fDay, 0.44f * fDay, 0.62f, doubleSidedPipeline));
                case GALE -> sink.draw(WeatherRenderTypes.resolve(TEX_WIND_STREAKS), (pose, vc) ->
                        renderTerrainFlowRibbons(pose, vc, level, camPos, time, weight, density,
                                28, 5, 7.0f, 4.0f, 0.30f, wDirX, wDirZ, 2,
                                0.92f * fDay, 0.96f * fDay, 1.00f * fDay, 0.40f, doubleSidedPipeline));
                case DENSE_FOG -> sink.draw(WeatherRenderTypes.resolve(TEX_MIST), (pose, vc) ->
                        render3DFlowRibbons(pose, vc, level, camPos, time, weight, density,
                                26, 5, 5, 7.6f, 5.6f, 0.022f, wDirX, wDirZ,
                                0.88f * fDay, 0.92f * fDay, 0.95f * fDay, 0.54f, doubleSidedPipeline));
                case ASHFALL -> sink.draw(WeatherRenderTypes.resolve(TEX_ASH), (pose, vc) ->
                        renderNetherAshColumns(pose, vc, level, camPos, time, weight, density, windX, windZ, doubleSidedPipeline));
                case PYROCLASTIC_SQUALL -> sink.draw(WeatherRenderTypes.resolve(TEX_PYROCLASTIC), (pose, vc) ->
                        render3DFlowRibbons(pose, vc, level, camPos, time, weight, density,
                                24, 4, 5, 6.6f, 5.0f, 0.28f, wDirX, wDirZ,
                                1.00f, 0.92f, 0.84f, 0.58f, doubleSidedPipeline));
                case SOUL_GALE -> sink.draw(WeatherRenderTypes.resolve(TEX_SOUL_GALE), (pose, vc) ->
                        render3DFlowRibbons(pose, vc, level, camPos, time, weight, density,
                                26, 4, 5, 6.8f, 4.8f, 0.22f, wDirX, wDirZ,
                                0.74f, 0.98f, 1.00f, 0.64f, doubleSidedPipeline));
                case BRIMSTONE_HAZE -> sink.draw(WeatherRenderTypes.resolve(TEX_MIST), (pose, vc) ->
                        render3DFlowRibbons(pose, vc, level, camPos, time, weight, density,
                                26, 5, 5, 7.4f, 5.4f, 0.026f, wDirX, wDirZ,
                                0.90f, 0.82f, 0.24f, 0.56f, doubleSidedPipeline));
                case ABYSSAL_UPWELLING -> sink.draw(WeatherRenderTypes.resolve(TEX_VOIDLIGHT_UP), (pose, vc) ->
                        renderEndVoidlightUpwelling(pose, vc, level, camPos, time, weight, density, doubleSidedPipeline));
                case VOID_UPDRAFT -> sink.draw(WeatherRenderTypes.resolve(TEX_UPDRAFT), (pose, vc) ->
                        renderEndUpdraftColumns(pose, vc, level, camPos, time, weight, density, doubleSidedPipeline));
                case ENDER_STORM -> sink.draw(WeatherRenderTypes.resolve(TEX_ENDER_STATIC), (pose, vc) ->
                        renderEndStaticStormSheets(pose, vc, level, camPos, time, weight, density, windX, windZ, doubleSidedPipeline));
                case COSMIC_AURORA -> sink.draw(WeatherRenderTypes.resolve(TEX_STARDUST_VEIL), (pose, vc) ->
                        renderEndStardustColumns(pose, vc, level, camPos, time, weight, density, doubleSidedPipeline));
                default -> {
                }
            }
        }

        if (level.dimension() == Level.OVERWORLD) {
            float windSpeed = ClientWeatherState.interpolatedWindSpeed(partialTick);
            float galeWeight = ClientWeatherState.interpolatedWeatherWeight(WeatherType.GALE, partialTick);
            if (windSpeed > 0.68f && galeWeight < 0.20f) {
                float gust = Math.min(0.55f, (windSpeed - 0.68f) * 1.1f) * (1.0f - galeWeight * 3.0f);
                if (gust > 0.01f) {
                    sink.draw(WeatherRenderTypes.resolve(TEX_WIND_STREAKS), (pose, vc) ->
                            renderTerrainFlowRibbons(pose, vc, level, camPos, time, gust, density,
                                    26, 7, 6.4f, 3.6f, 0.24f, wDirX, wDirZ, 1,
                                    0.92f * fDay, 0.96f * fDay, 1.00f * fDay, 0.24f, doubleSidedPipeline));
                }
            }
        }
    }

    private static void renderOverworldPrecipitation(
            PoseStack.Pose pose, VertexConsumer vc, ClientLevel level, Vec3 camPos,
            float time, float intensity, float density,
            int radius, float fallSpeed, float windSlantFactor, float swirlSpeed,
            float halfWidth, float vTilePerBlock,
            float windX, float windZ,
            float r, float g, float b, float maxAlpha, boolean doubleSidedPipeline
    ) {
        int camBx = (int) Math.floor(camPos.x);
        int camBy = (int) Math.floor(camPos.y);
        int camBz = (int) Math.floor(camPos.z);
        int rSq = radius * radius;
        float smoothInt = smoothstep(0.0f, 1.0f, intensity);
        float coverage = Math.min(1.0f, (0.28f + smoothInt * 0.72f) * Math.min(1.30f, density));
        float baseAlpha = maxAlpha * smoothstep(0.0f, 0.35f, intensity) * (0.45f + 0.55f * smoothInt) * Math.min(1.20f, density);
        if (baseAlpha <= 0.006f) return;

        float slantX = clampSigned(windX * windSlantFactor, 0.14f);
        float slantZ = clampSigned(windZ * windSlantFactor, 0.14f);
        int upwindStepX = slantX > 0.02f ? -1 : (slantX < -0.02f ? 1 : 0);
        int upwindStepZ = slantZ > 0.02f ? -1 : (slantZ < -0.02f ? 1 : 0);
        float scrollV = time * fallSpeed * vTilePerBlock;

        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                int d2 = dx * dx + dz * dz;
                if (d2 == 0 || d2 > rSq) continue;

                int bx = camBx + dx;
                int bz = camBz + dz;

                float hSel = hash01(bx, bz, 0x1A2B3C4DL);
                if (hSel > coverage) continue;
                float colPresence = smoothstep(coverage, Math.max(0.0f, coverage - 0.16f), hSel);

                int roofY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
                int worldYBot = Math.max(roofY, camBy - 12);
                int worldYTop = Math.min(camBy + 22, level.getMaxY() + 6);
                if (worldYTop <= worldYBot + 1) continue;

                float jx = (hash01(bx, bz, 0x55AA1122L) - 0.5f) * 0.42f;
                float jz = (hash01(bx, bz, 0x99CC3344L) - 0.5f) * 0.42f;
                float wx = (float) (bx + 0.5 + jx - camPos.x);
                float wz = (float) (bz + 0.5 + jz - camPos.z);
                float dist = (float) Math.hypot(wx, wz);
                if (dist < 0.80f) continue;

                float nearFade = smoothstep(0.80f, 2.6f, dist);
                float farFade = smoothstep((float) radius, radius * 0.55f, dist);
                float colAlpha = baseAlpha * colPresence * nearFade * farFade * (0.70f + 0.30f * hash01(bx, bz, 0x77EE9911L));
                if (colAlpha <= 0.008f) continue;

                float tx = -wz / dist;
                float tz = wx / dist;
                float yBot = (float) (worldYBot - camPos.y);
                float yTop = (float) (worldYTop - camPos.y);
                float spanY = yTop - yBot;

                float topShiftX = 0.0f;
                float topShiftZ = 0.0f;
                if (upwindStepX != 0 || upwindStepZ != 0) {
                    int nRoof1 = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx + upwindStepX, bz + upwindStepZ);
                    int nRoof2 = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx + upwindStepX * 2, bz + upwindStepZ * 2);
                    if (nRoof1 <= roofY + 1 && nRoof2 <= roofY + 2) {
                        topShiftX = clampSigned(-slantX * spanY, 1.5f);
                        topShiftZ = clampSigned(-slantZ * spanY, 1.5f);
                    }
                }

                float vPhase = hash01(bx, bz, 0xCAFEBABEL) * 7.0f;
                float uPhase = hash01(bx, bz, 0xDEADBEEFL);
                float uSwirl = swirlSpeed > 0.0f
                        ? (time * swirlSpeed * (0.7f + 0.6f * uPhase) + (float) Math.sin(time * 0.045 + bx * 0.4 + bz * 0.3) * 0.12f)
                        : 0.0f;
                float u0 = uPhase + uSwirl;
                float u1 = u0 + 1.0f;

                float vTop = vPhase - worldYTop * vTilePerBlock - scrollV;
                float vBot = vPhase - worldYBot * vTilePerBlock - scrollV;

                boolean fadeBottom = (worldYBot > roofY);
                emitFadedVerticalColumn(pose, vc,
                        wx - tx * halfWidth, wz - tz * halfWidth,
                        wx + tx * halfWidth, wz + tz * halfWidth,
                        yBot, yTop, topShiftX, topShiftZ,
                        u0, u1, vBot, vTop,
                        r, g, b, colAlpha,
                        fadeBottom, true, doubleSidedPipeline);
            }
        }
    }

    /**
     * World-locked 3D ground impact ripples and animated splash crowns on sky-exposed terrain, roofs, and water.
     */
    private static void renderGroundRainSplashes(
            PoseStack.Pose pose, VertexConsumer vc, ClientLevel level, Vec3 camPos,
            float time, float intensity, float density,
            int radius, int slots, float coverageScale,
            float r, float g, float b, float maxAlpha,
            boolean isHail, boolean ripplePass, boolean doubleSidedPipeline
    ) {
        int camBx = (int) Math.floor(camPos.x);
        int camBz = (int) Math.floor(camPos.z);
        int rSq = radius * radius;
        int minY = level.getMinY();

        float smoothInt = smoothstep(0.0f, 1.0f, intensity);
        float coverage = Math.min(0.95f, coverageScale * (0.30f + 0.70f * smoothInt) * Math.min(1.30f, density));
        float baseAlpha = maxAlpha * smoothstep(0.0f, 0.30f, intensity) * (0.45f + 0.55f * smoothInt) * Math.min(1.20f, density);
        if (baseAlpha <= 0.006f) return;

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                int d2 = dx * dx + dz * dz;
                if (d2 > rSq) continue;

                int bx = camBx + dx;
                int bz = camBz + dz;
                int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
                if (surfaceY <= minY + 1) continue;

                cursor.set(bx, surfaceY - 1, bz);
                BlockState belowState = level.getBlockState(cursor);
                FluidState fluid = belowState.getFluidState();
                boolean isWater = !fluid.isEmpty();
                double exactY;
                if (isWater) {
                    exactY = (surfaceY - 1) + fluid.getHeight(level, cursor) + 0.025;
                } else {
                    VoxelShape shape = belowState.getCollisionShape(level, cursor);
                    if (shape.isEmpty()) {
                        cursor.set(bx, surfaceY - 2, bz);
                        BlockState subState = level.getBlockState(cursor);
                        if (!subState.getFluidState().isEmpty()) {
                            isWater = true;
                            exactY = (surfaceY - 2) + subState.getFluidState().getHeight(level, cursor) + 0.025;
                        } else {
                            VoxelShape subShape = subState.getCollisionShape(level, cursor);
                            if (subShape.isEmpty()) continue;
                            exactY = (surfaceY - 2) + subShape.max(Direction.Axis.Y) + 0.022;
                        }
                    } else {
                        exactY = (surfaceY - 1) + shape.max(Direction.Axis.Y) + 0.022;
                    }
                }

                if (Math.abs(exactY - camPos.y) > 14.0) continue;
                float dist = (float) Math.hypot(bx + 0.5 - camPos.x, bz + 0.5 - camPos.z);
                float distFade = smoothstep((float) radius, radius * 0.45f, dist);
                if (distFade <= 0.008f) continue;

                float ry = (float) (exactY - camPos.y);

                for (int slot = 0; slot < slots; slot++) {
                    long slotSalt = (slot + 1L) * 0x517CC1B727220A95L ^ (isHail ? 0x993311L : 0L);
                    float period = (isHail ? 7.5f : 10.5f) + hash01(bx, bz, 0x3A11L ^ slotSalt) * (isHail ? 4.0f : 5.5f);
                    float phase = hash01(bx, bz, 0x7B22L ^ slotSalt) * period;
                    double tShifted = time + phase;
                    int cycleIdx = (int) Math.floor(tShifted / period);
                    float p = (float) ((tShifted - cycleIdx * period) / period);

                    long cycSalt = slotSalt ^ (cycleIdx * 0x9E3779B97F4A7C15L);
                    if (hash01(bx, bz, 0x1F2E3DL ^ cycSalt) > coverage) continue;

                    double subX = 0.12 + 0.76 * hash01(bx, bz, 0x4A5B6CL ^ cycSalt);
                    double subZ = 0.12 + 0.76 * hash01(bx, bz, 0x7D8E9FL ^ cycSalt);
                    float cx = (float) (bx + subX - camPos.x);
                    float cz = (float) (bz + subZ - camPos.z);
                    float sizeHash = hash01(bx, bz, 0xA1B2C3L ^ cycSalt);

                    if (ripplePass) {
                        float maxRad = isWater ? 0.44f : (isHail ? 0.24f : 0.30f);
                        float rad = lerp(0.07f, maxRad, (float) Math.sqrt(p)) * (0.85f + 0.30f * sizeHash);
                        float alpha = (float) Math.sin(p * Math.PI) * (1.0f - p * 0.40f)
                                * baseAlpha * distFade * (isWater ? 1.20f : 0.76f);
                        alpha = Math.min(0.95f, alpha);
                        if (alpha <= 0.008f) continue;

                        emitQuadAlpha(pose, vc,
                                cx - rad, ry, cz - rad, 0.0f, 0.0f, alpha,
                                cx - rad, ry, cz + rad, 0.0f, 1.0f, alpha,
                                cx + rad, ry, cz + rad, 1.0f, 1.0f, alpha,
                                cx + rad, ry, cz - rad, 1.0f, 0.0f, alpha,
                                r, g, b, doubleSidedPipeline);
                    } else {
                        if (p >= 0.72f) continue;
                        float cp = p / 0.72f;
                        int frame = Math.min(3, (int) (cp * 4.0f));
                        float u0 = frame * 0.25f + 0.004f;
                        float u1 = (frame + 1) * 0.25f - 0.004f;

                        float hw = (isHail ? 0.16f : 0.19f) * (0.85f + 0.30f * sizeHash) * (isWater ? 1.18f : 1.0f);
                        float h = (isHail ? 0.28f : 0.26f) * (0.85f + 0.30f * sizeHash) * (0.75f + 0.35f * cp);
                        float alpha = Math.min(0.95f, (float) Math.sin(cp * Math.PI) * baseAlpha * distFade);
                        if (alpha <= 0.008f) continue;

                        double rot = hash01(bx, bz, 0xD4E5F6L ^ cycSalt) * Math.PI;
                        float cCos = (float) Math.cos(rot);
                        float cSin = (float) Math.sin(rot);
                        float y0 = ry - 0.01f;
                        float y1 = ry + h;

                        float x0 = cx - cCos * hw, z0 = cz - cSin * hw;
                        float x1 = cx + cCos * hw, z1 = cz + cSin * hw;
                        emitQuadAlpha(pose, vc,
                                x0, y0, z0, u0, 0.98f, alpha,
                                x1, y0, z1, u1, 0.98f, alpha,
                                x1, y1, z1, u1, 0.02f, alpha,
                                x0, y1, z0, u0, 0.02f, alpha,
                                r, g, b, doubleSidedPipeline);

                        float p0x = cx + cSin * hw, p0z = cz - cCos * hw;
                        float p1x = cx - cSin * hw, p1z = cz + cCos * hw;
                        emitQuadAlpha(pose, vc,
                                p0x, y0, p0z, u0, 0.98f, alpha,
                                p1x, y0, p1z, u1, 0.98f, alpha,
                                p1x, y1, p1z, u1, 0.02f, alpha,
                                p0x, y1, p0z, u0, 0.02f, alpha,
                                r, g, b, doubleSidedPipeline);
                    }
                }
            }
        }
    }

    /**
     * Multi-tier terrain-hugging horizontal flow ribbons (Dense Fog, Sandstorm, Gale, Blizzard gusts).
     * Strictly anchored to world (gx, tier, gz) with 3-point roof &amp; wall occlusion and zero teleporting.
     */
    private static void renderTerrainFlowRibbons(
            PoseStack.Pose pose, VertexConsumer vc, ClientLevel level, Vec3 camPos,
            float time, float intensity, float density,
            int maxDist, int gridStep, float halfLen, float height, float flowSpeed,
            double windDirX, double windDirZ, int tiers,
            float r, float g, float b, float maxAlpha, boolean doubleSidedPipeline
    ) {
        int baseGx = Math.floorDiv((int) Math.floor(camPos.x), gridStep) * gridStep;
        int baseGz = Math.floorDiv((int) Math.floor(camPos.z), gridStep) * gridStep;
        int span = ((maxDist / gridStep) + 1) * gridStep;

        float smoothInt = smoothstep(0.0f, 1.0f, intensity);
        float coverage = Math.min(1.0f, (0.45f + smoothInt * 0.52f) * Math.min(1.25f, density));
        float baseAlpha = maxAlpha * smoothstep(0.0f, 0.35f, intensity) * (0.45f + 0.55f * smoothInt) * Math.min(1.20f, density);
        if (baseAlpha <= 0.006f) return;

        int minWorldY = level.getMinY();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        for (int gx = baseGx - span; gx <= baseGx + span; gx += gridStep) {
            for (int gz = baseGz - span; gz <= baseGz + span; gz += gridStep) {
                for (int tier = 0; tier < tiers; tier++) {
                    long tierSalt = tier * 0x517CC1B727220A95L;
                    float hSel = hash01(gx, gz, 0x2468ACE0L ^ tierSalt);
                    if (hSel > coverage) continue;
                    float colPresence = smoothstep(coverage, Math.max(0.0f, coverage - 0.18f), hSel);

                    double jitterX = (hash01(gx, gz, 0x13579BDFL ^ tierSalt) - 0.5) * gridStep * 0.72;
                    double jitterZ = (hash01(gx, gz, 0xFEDCBA98L ^ tierSalt) - 0.5) * gridStep * 0.72;
                    double wx = gx + jitterX;
                    double wz = gz + jitterZ;

                    double rx = wx - camPos.x;
                    double rz = wz - camPos.z;
                    float dist = (float) Math.hypot(rx, rz);
                    if (dist < 2.2f || dist > maxDist) continue;

                    double yawRange = flowSpeed < 0.05f ? 2.2 : 0.62;
                    double yawJitter = (hash01(gx, gz, 0x336699L ^ tierSalt) - 0.5) * yawRange;
                    double cosJ = Math.cos(yawJitter);
                    double sinJ = Math.sin(yawJitter);
                    float dirX = (float) (windDirX * cosJ - windDirZ * sinJ);
                    float dirZ = (float) (windDirX * sinJ + windDirZ * cosJ);

                    double end0X = wx - dirX * halfLen, end0Z = wz - dirZ * halfLen;
                    double end1X = wx + dirX * halfLen, end1Z = wz + dirZ * halfLen;

                    int bx = (int) Math.floor(wx), bz = (int) Math.floor(wz);
                    int e0x = (int) Math.floor(end0X), e0z = (int) Math.floor(end0Z);
                    int e1x = (int) Math.floor(end1X), e1z = (int) Math.floor(end1Z);

                    int gC = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
                    int g0 = level.getHeight(Heightmap.Types.MOTION_BLOCKING, e0x, e0z);
                    int g1 = level.getHeight(Heightmap.Types.MOTION_BLOCKING, e1x, e1z);
                    int maxGround = Math.max(gC, Math.max(g0, g1));
                    if (maxGround <= minWorldY + 1 || maxGround > camPos.y + 14.0) continue;

                    double tierOff = tier * (height * 0.68) + hash01(gx, gz, 0x717171L ^ tierSalt) * 1.4;
                    double baseWorldY = maxGround + 0.15 + tierOff;
                    float vertDist = (float) Math.abs((baseWorldY + height * 0.5) - camPos.y);
                    if (vertDist > 16.0f) continue;

                    int midY = (int) Math.floor(baseWorldY + height * 0.5);
                    if (isOccluded(level, cursor, bx, midY, bz)
                            || isOccluded(level, cursor, e0x, midY, e0z)
                            || isOccluded(level, cursor, e1x, midY, e1z)) {
                        continue;
                    }

                    float facing = Math.abs((float) (rx * (-dirZ) + rz * dirX)) / Math.max(0.001f, dist);
                    float edgeFade = smoothstep(0.14f, 0.44f, facing);
                    if (edgeFade <= 0.01f) continue;

                    float nearFade = smoothstep(2.2f, 5.6f, dist);
                    float farFade = smoothstep((float) maxDist, maxDist * 0.50f, dist);
                    float vertFade = smoothstep(16.0f, 8.0f, vertDist);
                    float tierAlpha = tier == 0 ? 1.0f : 0.78f;
                    float alpha = baseAlpha * tierAlpha * colPresence * nearFade * farFade * vertFade * edgeFade
                            * (0.72f + 0.28f * hash01(gx, gz, 0x998877L ^ tierSalt));
                    if (alpha <= 0.008f) continue;

                    float cx = (float) rx, cz = (float) rz;
                    float yBot = (float) (baseWorldY - camPos.y);
                    float yTop = yBot + height;

                    float x0 = cx - dirX * halfLen, z0 = cz - dirZ * halfLen;
                    float x1 = cx + dirX * halfLen, z1 = cz + dirZ * halfLen;

                    float uPhase = hash01(gx, gz, 0x102030L ^ tierSalt) * 4.0f;
                    float scrollU = time * flowSpeed * (0.85f + 0.30f * hash01(gx, gz, 0x405060L ^ tierSalt));
                    float u0 = uPhase - scrollU;
                    float u1 = u0 + 1.40f;

                    emitFadedHorizontalRibbon(pose, vc, x0, z0, x1, z1, yBot, yTop,
                            u0, u1, r, g, b, alpha, doubleSidedPipeline);
                }
            }
        }
    }

    /**
     * True 3D world-locked lattice of horizontal flow ribbons (Brimstone Haze, Pyroclastic Squall, Soul Gale).
     * Iterates EVERY fixed world (gx, wy, gz) lattice cell with smooth 3D distance fading so moving, jumping,
     * climbing, or flying NEVER shifts or teleports any ribbon!
     */
    private static void render3DFlowRibbons(
            PoseStack.Pose pose, VertexConsumer vc, ClientLevel level, Vec3 camPos,
            float time, float intensity, float density,
            int maxDist, int gridStep, int yStep, float halfLen, float height, float flowSpeed,
            double windDirX, double windDirZ,
            float r, float g, float b, float maxAlpha, boolean doubleSidedPipeline
    ) {
        int baseGx = Math.floorDiv((int) Math.floor(camPos.x), gridStep) * gridStep;
        int baseGy = Math.floorDiv((int) Math.floor(camPos.y), yStep) * yStep;
        int baseGz = Math.floorDiv((int) Math.floor(camPos.z), gridStep) * gridStep;
        int span = ((maxDist / gridStep) + 1) * gridStep;

        float smoothInt = smoothstep(0.0f, 1.0f, intensity);
        float coverage = Math.min(1.0f, (0.42f + smoothInt * 0.48f) * Math.min(1.25f, density));
        float baseAlpha = maxAlpha * smoothstep(0.0f, 0.35f, intensity) * (0.45f + 0.55f * smoothInt) * Math.min(1.20f, density);
        if (baseAlpha <= 0.006f) return;

        int minWorldY = level.getMinY();
        int maxWorldY = level.getMaxY();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        for (int gx = baseGx - span; gx <= baseGx + span; gx += gridStep) {
            for (int gz = baseGz - span; gz <= baseGz + span; gz += gridStep) {
                for (int wy = baseGy - yStep * 2; wy <= baseGy + yStep * 2; wy += yStep) {
                    if (wy < minWorldY + 1 || wy > maxWorldY - 2) continue;

                    // Hash strictly from absolute 3D world coordinates (gx, wy, gz) -> ZERO teleporting on movement!
                    long ySalt = wy * 0x9E3779B97F4A7C15L;
                    float hSel = hash01(gx, gz, 0x2468ACE0L ^ ySalt);
                    if (hSel > coverage) continue;
                    float colPresence = smoothstep(coverage, Math.max(0.0f, coverage - 0.18f), hSel);

                    double wx = gx + (hash01(gx, gz, 0x13579BDFL ^ ySalt) - 0.5) * gridStep * 0.72;
                    double wz = gz + (hash01(gx, gz, 0xFEDCBA98L ^ ySalt) - 0.5) * gridStep * 0.72;
                    double worldY = wy + (hash01(gx, gz, 0x424242L ^ ySalt) - 0.5) * yStep * 0.55;

                    double rx = wx - camPos.x;
                    double ryMid = (worldY + height * 0.5) - camPos.y;
                    double rz = wz - camPos.z;
                    float horizDist = (float) Math.hypot(rx, rz);
                    float vertDist = (float) Math.abs(ryMid);
                    if (horizDist > maxDist || vertDist > 13.5f) continue;

                    float dist3D = (float) Math.sqrt(rx * rx + ryMid * ryMid + rz * rz);
                    if (dist3D < 2.2f || dist3D > maxDist) continue;

                    double yawRange = flowSpeed < 0.05f ? Math.PI : 0.72;
                    double yawJitter = (hash01(gx, gz, 0x336699L ^ ySalt) - 0.5) * yawRange;
                    double cosJ = Math.cos(yawJitter);
                    double sinJ = Math.sin(yawJitter);
                    float dirX = (float) (windDirX * cosJ - windDirZ * sinJ);
                    float dirZ = (float) (windDirX * sinJ + windDirZ * cosJ);

                    double end0X = wx - dirX * halfLen, end0Z = wz - dirZ * halfLen;
                    double end1X = wx + dirX * halfLen, end1Z = wz + dirZ * halfLen;

                    int bx = (int) Math.floor(wx), bz = (int) Math.floor(wz);
                    int e0x = (int) Math.floor(end0X), e0z = (int) Math.floor(end0Z);
                    int e1x = (int) Math.floor(end1X), e1z = (int) Math.floor(end1Z);
                    int midY = (int) Math.floor(worldY + height * 0.5);

                    // Strict 3-point block & roof occlusion (never enters houses, caves, or solid rock!)
                    if (isOccluded(level, cursor, bx, midY, bz)
                            || isOccluded(level, cursor, e0x, midY, e0z)
                            || isOccluded(level, cursor, e1x, midY, e1z)) {
                        continue;
                    }
                    if (level.dimension() != Level.NETHER) {
                        int roofC = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
                        int roof0 = level.getHeight(Heightmap.Types.MOTION_BLOCKING, e0x, e0z);
                        int roof1 = level.getHeight(Heightmap.Types.MOTION_BLOCKING, e1x, e1z);
                        if ((roofC > minWorldY + 1 && midY < roofC)
                                || (roof0 > minWorldY + 1 && midY < roof0)
                                || (roof1 > minWorldY + 1 && midY < roof1)) {
                            continue;
                        }
                    } else if (!hasOpenCavernHeadroom(level, cursor, bx, (int) Math.floor(worldY), bz, 6)) {
                        continue;
                    }

                    float facing = Math.abs((float) (rx * (-dirZ) + rz * dirX)) / Math.max(0.001f, horizDist);
                    float edgeFade = smoothstep(0.14f, 0.44f, facing);
                    if (edgeFade <= 0.01f) continue;

                    float nearFade = flowSpeed >= 0.15f
                            ? smoothstep(3.2f, 6.8f, dist3D)
                            : smoothstep(2.2f, 5.4f, dist3D);
                    float farFade = smoothstep((float) maxDist, maxDist * 0.48f, dist3D);
                    float vertFade = smoothstep(13.5f, 6.0f, vertDist);
                    float alpha = baseAlpha * colPresence * nearFade * farFade * vertFade * edgeFade
                            * (0.72f + 0.28f * hash01(gx, gz, 0x998877L ^ ySalt));
                    if (alpha <= 0.008f) continue;

                    float cx = (float) rx, cz = (float) rz;
                    float yBot = (float) (worldY - camPos.y);
                    float yTop = yBot + height;

                    float x0 = cx - dirX * halfLen, z0 = cz - dirZ * halfLen;
                    float x1 = cx + dirX * halfLen, z1 = cz + dirZ * halfLen;

                    float uPhase = hash01(gx, gz, 0x102030L ^ ySalt) * 4.0f;
                    float scrollU = time * flowSpeed * (0.85f + 0.30f * hash01(gx, gz, 0x405060L ^ ySalt));
                    float u0 = uPhase - scrollU;
                    float u1 = u0 + 1.40f;

                    emitFadedHorizontalRibbon(pose, vc, x0, z0, x1, z1, yBot, yTop,
                            u0, u1, r, g, b, alpha, doubleSidedPipeline);
                }
            }
        }
    }

    private static void renderNetherAshColumns(
            PoseStack.Pose pose, VertexConsumer vc, ClientLevel level, Vec3 camPos,
            float time, float intensity, float density, float windX, float windZ, boolean doubleSidedPipeline
    ) {
        int step = 2;
        int radius = 16;
        int rSq = radius * radius;
        int baseBx = Math.floorDiv((int) Math.floor(camPos.x), step) * step;
        int baseBz = Math.floorDiv((int) Math.floor(camPos.z), step) * step;
        int camBy = (int) Math.floor(camPos.y);

        float smoothInt = smoothstep(0.0f, 1.0f, intensity);
        float coverage = Math.min(1.0f, (0.45f + smoothInt * 0.55f) * Math.min(1.25f, density));
        float baseAlpha = 0.68f * smoothstep(0.0f, 0.35f, intensity) * (0.45f + 0.55f * smoothInt) * Math.min(1.20f, density);
        if (baseAlpha <= 0.006f) return;

        float vTile = 0.16f;
        float scrollV = time * 0.065f * vTile;
        float slantX = clampSigned(windX * 0.08f, 0.10f);
        float slantZ = clampSigned(windZ * 0.08f, 0.10f);

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int minWorldY = level.getMinY();
        int maxWorldY = level.getMaxY();

        for (int dx = -radius; dx <= radius; dx += step) {
            for (int dz = -radius; dz <= radius; dz += step) {
                int d2 = dx * dx + dz * dz;
                if (d2 == 0 || d2 > rSq) continue;

                int bx = baseBx + dx;
                int bz = baseBz + dz;

                float hSel = hash01(bx, bz, 0xA5A5A5L);
                if (hSel > coverage) continue;
                float colPresence = smoothstep(coverage, Math.max(0.0f, coverage - 0.18f), hSel);

                if (isOccluded(level, cursor, bx, camBy, bz) && isOccluded(level, cursor, bx, camBy + 1, bz)) {
                    continue;
                }

                int scanTopLimit = Math.min(maxWorldY, camBy + 18);
                int worldYTop = scanTopLimit;
                boolean hitCeiling = false;
                for (int y = camBy + 1; y <= scanTopLimit; y++) {
                    if (isOccluded(level, cursor, bx, y, bz)) {
                        worldYTop = y;
                        hitCeiling = true;
                        break;
                    }
                }

                int scanBotLimit = Math.max(minWorldY, camBy - 12);
                int worldYBot = scanBotLimit;
                boolean hitFloor = false;
                for (int y = camBy; y >= scanBotLimit; y--) {
                    if (isOccluded(level, cursor, bx, y, bz)) {
                        worldYBot = y + 1;
                        hitFloor = true;
                        break;
                    }
                }

                int headroom = worldYTop - worldYBot;
                if (headroom <= 2 || (hitCeiling && headroom <= 7)) continue;

                float wx = (float) (bx + 0.5 + (hash01(bx, bz, 0x1111L) - 0.5) * 0.95 - camPos.x);
                float wz = (float) (bz + 0.5 + (hash01(bx, bz, 0x2222L) - 0.5) * 0.95 - camPos.z);
                float dist = (float) Math.hypot(wx, wz);
                if (dist < 1.3f) continue;

                float fade = smoothstep(1.3f, 3.6f, dist) * smoothstep((float) radius, radius * 0.52f, dist);
                float alpha = baseAlpha * colPresence * fade;
                if (alpha <= 0.008f) continue;

                float tx = -wz / dist;
                float tz = wx / dist;
                float halfW = 1.15f;
                float yBot = (float) (worldYBot - camPos.y);
                float yTop = (float) (worldYTop - camPos.y);
                float spanY = yTop - yBot;

                float topShiftX = hitCeiling ? 0.0f : clampSigned(-slantX * spanY, 1.2f);
                float topShiftZ = hitCeiling ? 0.0f : clampSigned(-slantZ * spanY, 1.2f);

                float vPhase = hash01(bx, bz, 0x3333L) * 6.0f;
                float uSwirl = hash01(bx, bz, 0x4444L) + (float) Math.sin(time * 0.022 + bx * 0.3 + bz * 0.25) * 0.14f;
                float vTop = vPhase - worldYTop * vTile - scrollV;
                float vBot = vPhase - worldYBot * vTile - scrollV;

                emitFadedVerticalColumn(pose, vc,
                        wx - tx * halfW, wz - tz * halfW,
                        wx + tx * halfW, wz + tz * halfW,
                        yBot, yTop, topShiftX, topShiftZ,
                        uSwirl, uSwirl + 1.0f, vBot, vTop,
                        0.96f, 0.88f, 0.82f, alpha,
                        !hitFloor, true, doubleSidedPipeline);
            }
        }
    }

    /**
     * The End — Abyssal Upwelling (Voidlight Mist):
     * Continuous, wide, smoothly overlapping teal/ultraviolet light curtains surging straight out of open Void abyss columns.
     */
    private static void renderEndVoidlightUpwelling(
            PoseStack.Pose pose, VertexConsumer vc, ClientLevel level, Vec3 camPos,
            float time, float intensity, float density, boolean doubleSidedPipeline
    ) {
        int step = 6;
        int maxDist = 54;
        int baseGx = Math.floorDiv((int) Math.floor(camPos.x), step) * step;
        int baseGz = Math.floorDiv((int) Math.floor(camPos.z), step) * step;
        int span = ((maxDist / step) + 1) * step;

        float smoothInt = smoothstep(0.0f, 1.0f, intensity);
        float baseAlpha = 0.34f * smoothstep(0.0f, 0.35f, intensity) * (0.45f + 0.55f * smoothInt) * Math.min(1.20f, density);
        if (baseAlpha <= 0.006f) return;

        int minY = level.getMinY();
        float vTile = 0.030f;
        float scrollUp = time * 0.010f;

        for (int gx = baseGx - span; gx <= baseGx + span; gx += step) {
            for (int gz = baseGz - span; gz <= baseGz + span; gz += step) {
                double wx = gx + (hash01(gx, gz, 0xE111L) - 0.5) * 3.8;
                double wz = gz + (hash01(gx, gz, 0xE222L) - 0.5) * 3.8;
                double rx = wx - camPos.x;
                double rz = wz - camPos.z;
                float dist = (float) Math.hypot(rx, rz);
                if (dist < 5.0f || dist > maxDist) continue;

                int bx = (int) Math.floor(wx);
                int bz = (int) Math.floor(wz);
                int roofY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
                if (roofY > minY + 1) continue;

                float nearFade = smoothstep(5.0f, 13.0f, dist);
                float farFade = smoothstep((float) maxDist, maxDist * 0.52f, dist);
                float alpha = baseAlpha * nearFade * farFade * (0.72f + 0.28f * hash01(gx, gz, 0xE333L));
                if (alpha <= 0.008f) continue;

                float tx = (float) (-rz / dist);
                float tz = (float) (rx / dist);
                // Wide overlapping curtains eliminate gaps across the Void abyss!
                float halfW = 4.4f + hash01(gx, gz, 0xE444L) * 2.2f;

                int worldYBot = -42;
                int worldYTop = Math.max(86, (int) Math.floor(camPos.y) + 34);
                float yBot = (float) (worldYBot - camPos.y);
                float yTop = (float) (worldYTop - camPos.y);

                float sway = (float) Math.sin(time * 0.014 + gx * 0.4 + gz * 0.3) * 2.0f;
                float uPhase = hash01(gx, gz, 0xE555L);
                float vPhase = hash01(gx, gz, 0xE666L) * 4.0f;
                float vTop = vPhase - worldYTop * vTile + scrollUp;
                float vBot = vPhase - worldYBot * vTile + scrollUp;

                float hue = hash01(gx, gz, 0xE777L);
                float cr = lerp(0.45f, 0.88f, hue);
                float cg = lerp(0.98f, 0.56f, hue);
                float cb = 1.00f;

                float cx = (float) rx, cz = (float) rz;
                emitFadedVerticalColumn(pose, vc,
                        cx - tx * halfW, cz - tz * halfW,
                        cx + tx * halfW, cz + tz * halfW,
                        yBot, yTop, sway, sway * 0.6f,
                        uPhase, uPhase + 0.90f, vBot, vTop,
                        cr, cg, cb, alpha,
                        true, true, doubleSidedPipeline);
            }
        }
    }

    /**
     * The End — Void Updrafts: continuous seamless 360° ascending amethyst slipstreams (zero sky gaps, strict roof occlusion).
     */
    private static void renderEndUpdraftColumns(
            PoseStack.Pose pose, VertexConsumer vc, ClientLevel level, Vec3 camPos,
            float time, float intensity, float density, boolean doubleSidedPipeline
    ) {
        int step = 2;
        int radius = 20;
        int rSq = radius * radius;
        int baseBx = Math.floorDiv((int) Math.floor(camPos.x), step) * step;
        int baseBz = Math.floorDiv((int) Math.floor(camPos.z), step) * step;
        int camBy = (int) Math.floor(camPos.y);
        int minY = level.getMinY();

        float smoothInt = smoothstep(0.0f, 1.0f, intensity);
        float coverage = Math.min(1.0f, (0.45f + smoothInt * 0.50f) * Math.min(1.25f, density));
        float baseAlpha = 0.32f * smoothstep(0.0f, 0.35f, intensity) * (0.45f + 0.55f * smoothInt) * Math.min(1.20f, density);
        if (baseAlpha <= 0.006f) return;

        float vTile = 0.18f;
        float scrollUp = time * 0.24f * vTile;

        for (int dx = -radius; dx <= radius; dx += step) {
            for (int dz = -radius; dz <= radius; dz += step) {
                int d2 = dx * dx + dz * dz;
                if (d2 == 0 || d2 > rSq) continue;

                int bx = baseBx + dx;
                int bz = baseBz + dz;

                float hSel = hash01(bx, bz, 0x515151L);
                if (hSel > coverage) continue;
                float colPresence = smoothstep(coverage, Math.max(0.0f, coverage - 0.18f), hSel);

                int roofY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
                if (roofY > camBy + 1) continue;
                boolean overVoid = roofY <= minY + 1;

                float wx = (float) (bx + 0.5 + (hash01(bx, bz, 0x626262L) - 0.5) * 1.2 - camPos.x);
                float wz = (float) (bz + 0.5 + (hash01(bx, bz, 0x737373L) - 0.5) * 1.2 - camPos.z);
                float dist = (float) Math.hypot(wx, wz);
                if (dist < 2.6f) continue;

                float fade = smoothstep(2.6f, 5.8f, dist) * smoothstep((float) radius, radius * 0.50f, dist);
                float alpha = baseAlpha * colPresence * fade * (overVoid ? 1.0f : 0.72f);
                if (alpha <= 0.008f) continue;

                int worldYBot = overVoid ? Math.max(-36, camBy - 18) : Math.max(roofY, camBy - 10);
                int worldYTop = camBy + 22;
                if (worldYTop <= worldYBot + 4) continue;

                float tx = -wz / dist;
                float tz = wx / dist;
                float halfW = 1.40f;
                float yBot = (float) (worldYBot - camPos.y);
                float yTop = (float) (worldYTop - camPos.y);

                float uPhase = hash01(bx, bz, 0x959595L);
                float vPhase = hash01(bx, bz, 0xA6A6A6L) * 6.0f;
                float vTop = vPhase - worldYTop * vTile + scrollUp;
                float vBot = vPhase - worldYBot * vTile + scrollUp;

                emitFadedVerticalColumn(pose, vc,
                        wx - tx * halfW, wz - tz * halfW,
                        wx + tx * halfW, wz + tz * halfW,
                        yBot, yTop, 0.0f, 0.0f,
                        uPhase, uPhase + 1.0f, vBot, vTop,
                        0.76f, 0.46f, 1.00f, alpha,
                        true, true, doubleSidedPipeline);
            }
        }
    }

    /**
     * The End — Cosmic Aurora: continuous seamless 360° ascending stardust mist (zero vertical gaps, strict roof occlusion).
     */
    private static void renderEndStardustColumns(
            PoseStack.Pose pose, VertexConsumer vc, ClientLevel level, Vec3 camPos,
            float time, float intensity, float density, boolean doubleSidedPipeline
    ) {
        int step = 2;
        int radius = 22;
        int rSq = radius * radius;
        int baseBx = Math.floorDiv((int) Math.floor(camPos.x), step) * step;
        int baseBz = Math.floorDiv((int) Math.floor(camPos.z), step) * step;
        int camBy = (int) Math.floor(camPos.y);
        int minY = level.getMinY();

        float smoothInt = smoothstep(0.0f, 1.0f, intensity);
        float coverage = Math.min(1.0f, (0.50f + smoothInt * 0.46f) * Math.min(1.25f, density));
        float baseAlpha = 0.28f * smoothstep(0.0f, 0.35f, intensity) * (0.45f + 0.55f * smoothInt) * Math.min(1.20f, density);
        if (baseAlpha <= 0.006f) return;

        float vTile = 0.16f;
        float scrollUp = time * 0.040f * vTile;

        for (int dx = -radius; dx <= radius; dx += step) {
            for (int dz = -radius; dz <= radius; dz += step) {
                int d2 = dx * dx + dz * dz;
                if (d2 == 0 || d2 > rSq) continue;

                int bx = baseBx + dx;
                int bz = baseBz + dz;

                float hSel = hash01(bx, bz, 0x515152L);
                if (hSel > coverage) continue;
                float colPresence = smoothstep(coverage, Math.max(0.0f, coverage - 0.18f), hSel);

                int roofY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
                boolean overVoid = roofY <= minY + 1;
                int worldYBot = overVoid ? Math.max(-30, camBy - 16) : Math.max(roofY, camBy - 10);
                int worldYTop = camBy + 24;
                if (worldYTop <= worldYBot + 4) continue;

                float wx = (float) (bx + 0.5 + (hash01(bx, bz, 0x626263L) - 0.5) * 1.2 - camPos.x);
                float wz = (float) (bz + 0.5 + (hash01(bx, bz, 0x737374L) - 0.5) * 1.2 - camPos.z);
                float dist = (float) Math.hypot(wx, wz);
                if (dist < 3.0f) continue;

                float fade = smoothstep(3.0f, 6.8f, dist) * smoothstep((float) radius, radius * 0.50f, dist);
                float alpha = baseAlpha * colPresence * fade;
                if (alpha <= 0.008f) continue;

                float tx = -wz / dist;
                float tz = wx / dist;
                float halfW = 1.50f;
                float yBot = (float) (worldYBot - camPos.y);
                float yTop = (float) (worldYTop - camPos.y);

                float uPhase = hash01(bx, bz, 0x959596L);
                float vPhase = hash01(bx, bz, 0xA6A6A7L) * 6.0f;
                float vTop = vPhase - worldYTop * vTile + scrollUp;
                float vBot = vPhase - worldYBot * vTile + scrollUp;

                emitFadedVerticalColumn(pose, vc,
                        wx - tx * halfW, wz - tz * halfW,
                        wx + tx * halfW, wz + tz * halfW,
                        yBot, yTop, 0.0f, 0.0f,
                        uPhase, uPhase + 1.0f, vBot, vTop,
                        0.76f, 0.96f, 1.00f, alpha,
                        true, true, doubleSidedPipeline);
            }
        }
    }

    /**
     * The End — Ender Storm: continuous seamless 360° crackling static storm (zero empty sky gaps, strict roof occlusion).
     */
    private static void renderEndStaticStormSheets(
            PoseStack.Pose pose, VertexConsumer vc, ClientLevel level, Vec3 camPos,
            float time, float intensity, float density, float windX, float windZ, boolean doubleSidedPipeline
    ) {
        int step = 2;
        int radius = 18;
        int rSq = radius * radius;
        int baseBx = Math.floorDiv((int) Math.floor(camPos.x), step) * step;
        int baseBz = Math.floorDiv((int) Math.floor(camPos.z), step) * step;
        int camBy = (int) Math.floor(camPos.y);
        int minY = level.getMinY();

        float smoothInt = smoothstep(0.0f, 1.0f, intensity);
        float coverage = Math.min(1.0f, (0.48f + smoothInt * 0.46f) * Math.min(1.25f, density));
        float baseAlpha = 0.28f * smoothstep(0.0f, 0.35f, intensity) * (0.45f + 0.55f * smoothInt) * Math.min(1.20f, density);
        if (baseAlpha <= 0.006f) return;

        float vTile = 0.22f;
        float scrollV = time * 0.52f * vTile;
        float slantX = clampSigned(windX * 0.12f, 0.14f);
        float slantZ = clampSigned(windZ * 0.12f, 0.14f);

        for (int dx = -radius; dx <= radius; dx += step) {
            for (int dz = -radius; dz <= radius; dz += step) {
                int d2 = dx * dx + dz * dz;
                if (d2 == 0 || d2 > rSq) continue;

                int bx = baseBx + dx;
                int bz = baseBz + dz;

                float hSel = hash01(bx, bz, 0xB7B7B7L);
                if (hSel > coverage) continue;
                float colPresence = smoothstep(coverage, Math.max(0.0f, coverage - 0.18f), hSel);

                int roofY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
                boolean overVoid = roofY <= minY + 1;
                int worldYBot = overVoid ? Math.max(-34, camBy - 16) : Math.max(roofY, camBy - 10);
                int worldYTop = camBy + 22;
                if (worldYTop <= worldYBot + 4) continue;

                float wx = (float) (bx + 0.5 + (hash01(bx, bz, 0xC8C8C8L) - 0.5) * 1.2 - camPos.x);
                float wz = (float) (bz + 0.5 + (hash01(bx, bz, 0xD9D9D9L) - 0.5) * 1.2 - camPos.z);
                float dist = (float) Math.hypot(wx, wz);
                if (dist < 2.6f) continue;

                float pulse = 0.68f + 0.32f * (float) Math.sin(time * 0.42 + bx * 1.7 + bz * 2.3);
                float fade = smoothstep(2.6f, 5.8f, dist) * smoothstep((float) radius, radius * 0.50f, dist);
                float alpha = baseAlpha * colPresence * fade * pulse;
                if (alpha <= 0.008f) continue;

                float tx = -wz / dist;
                float tz = wx / dist;
                float halfW = 1.38f;
                float yBot = (float) (worldYBot - camPos.y);
                float yTop = (float) (worldYTop - camPos.y);
                float spanY = yTop - yBot;

                float topShiftX = clampSigned(-slantX * spanY, 1.4f);
                float topShiftZ = clampSigned(-slantZ * spanY, 1.4f);

                float uPhase = hash01(bx, bz, 0xEAEAEAL);
                float vPhase = hash01(bx, bz, 0xFBFBFBL) * 6.0f;
                float vTop = vPhase - worldYTop * vTile - scrollV;
                float vBot = vPhase - worldYBot * vTile - scrollV;

                emitFadedVerticalColumn(pose, vc,
                        wx - tx * halfW, wz - tz * halfW,
                        wx + tx * halfW, wz + tz * halfW,
                        yBot, yTop, topShiftX, topShiftZ,
                        uPhase, uPhase + 1.0f, vBot, vTop,
                        0.90f, 0.72f, 1.00f, alpha,
                        overVoid || worldYBot > roofY, true, doubleSidedPipeline);
            }
        }
    }

    private static void emitFadedVerticalColumn(
            PoseStack.Pose pose, VertexConsumer vc,
            float bx0, float bz0, float bx1, float bz1,
            float yBot, float yTop, float shiftX, float shiftZ,
            float u0, float u1, float vBot, float vTop,
            float r, float g, float b, float alpha,
            boolean fadeBottom, boolean fadeTop, boolean doubleSidedPipeline
    ) {
        float span = yTop - yBot;
        if (span <= 0.1f) return;

        float fBot = fadeBottom ? Math.min(0.32f, 4.5f / span) : 0.0f;
        float fTop = fadeTop ? Math.min(0.32f, 4.5f / span) : 0.0f;

        if (fBot <= 0.001f && fTop <= 0.001f) {
            emitQuadAlpha(pose, vc,
                    bx0, yBot, bz0, u0, vBot, alpha,
                    bx1, yBot, bz1, u1, vBot, alpha,
                    bx1 + shiftX, yTop, bz1 + shiftZ, u1, vTop, alpha,
                    bx0 + shiftX, yTop, bz0 + shiftZ, u0, vTop, alpha,
                    r, g, b, doubleSidedPipeline);
            return;
        }

        float t1 = fBot;
        float t2 = 1.0f - fTop;

        if (fBot > 0.001f) {
            emitVerticalStrip(pose, vc, bx0, bz0, bx1, bz1, yBot, yTop, shiftX, shiftZ, u0, u1, vBot, vTop,
                    0.0f, t1, 0.0f, alpha, r, g, b, doubleSidedPipeline);
        }
        if (t2 > t1 + 0.001f) {
            emitVerticalStrip(pose, vc, bx0, bz0, bx1, bz1, yBot, yTop, shiftX, shiftZ, u0, u1, vBot, vTop,
                    t1, t2, alpha, alpha, r, g, b, doubleSidedPipeline);
        }
        if (fTop > 0.001f) {
            emitVerticalStrip(pose, vc, bx0, bz0, bx1, bz1, yBot, yTop, shiftX, shiftZ, u0, u1, vBot, vTop,
                    t2, 1.0f, alpha, 0.0f, r, g, b, doubleSidedPipeline);
        }
    }

    private static void emitVerticalStrip(
            PoseStack.Pose pose, VertexConsumer vc,
            float bx0, float bz0, float bx1, float bz1,
            float yBot, float yTop, float shiftX, float shiftZ,
            float u0, float u1, float vBot, float vTop,
            float tA, float tB, float aA, float aB,
            float r, float g, float b, boolean doubleSidedPipeline
    ) {
        float yA = yBot + (yTop - yBot) * tA;
        float yB = yBot + (yTop - yBot) * tB;
        float sxA = shiftX * tA, szA = shiftZ * tA;
        float sxB = shiftX * tB, szB = shiftZ * tB;
        float vA = vBot + (vTop - vBot) * tA;
        float vB = vBot + (vTop - vBot) * tB;

        emitQuadAlpha(pose, vc,
                bx0 + sxA, yA, bz0 + szA, u0, vA, aA,
                bx1 + sxA, yA, bz1 + szA, u1, vA, aA,
                bx1 + sxB, yB, bz1 + szB, u1, vB, aB,
                bx0 + sxB, yB, bz0 + szB, u0, vB, aB,
                r, g, b, doubleSidedPipeline);
    }

    private static void emitFadedHorizontalRibbon(
            PoseStack.Pose pose, VertexConsumer vc,
            float x0, float z0, float x1, float z1,
            float yBot, float yTop,
            float u0, float u1,
            float r, float g, float b, float alpha, boolean doubleSidedPipeline
    ) {
        float t1 = 0.24f;
        float t2 = 0.76f;
        emitHorizontalSeg(pose, vc, x0, z0, x1, z1, yBot, yTop, u0, u1, 0.0f, t1, 0.0f, alpha, r, g, b, doubleSidedPipeline);
        emitHorizontalSeg(pose, vc, x0, z0, x1, z1, yBot, yTop, u0, u1, t1, t2, alpha, alpha, r, g, b, doubleSidedPipeline);
        emitHorizontalSeg(pose, vc, x0, z0, x1, z1, yBot, yTop, u0, u1, t2, 1.0f, alpha, 0.0f, r, g, b, doubleSidedPipeline);
    }

    private static void emitHorizontalSeg(
            PoseStack.Pose pose, VertexConsumer vc,
            float x0, float z0, float x1, float z1,
            float yBot, float yTop,
            float u0, float u1,
            float tA, float tB, float aA, float aB,
            float r, float g, float b, boolean doubleSidedPipeline
    ) {
        float ax = x0 + (x1 - x0) * tA, az = z0 + (z1 - z0) * tA;
        float bx = x0 + (x1 - x0) * tB, bz = z0 + (z1 - z0) * tB;
        float ua = u0 + (u1 - u0) * tA, ub = u0 + (u1 - u0) * tB;

        emitQuadAlpha(pose, vc,
                ax, yBot, az, ua, 0.98f, aA,
                bx, yBot, bz, ub, 0.98f, aB,
                bx, yTop, bz, ub, 0.02f, aB,
                ax, yTop, az, ua, 0.02f, aA,
                r, g, b, doubleSidedPipeline);
    }

    private static void emitQuadAlpha(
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

    private static boolean isOccluded(ClientLevel level, BlockPos.MutableBlockPos cursor, int x, int y, int z) {
        cursor.set(x, y, z);
        return level.getBlockState(cursor).canOcclude();
    }

    private static boolean hasOpenCavernHeadroom(ClientLevel level, BlockPos.MutableBlockPos cursor, int x, int baseY, int z, int requiredOpenBlocks) {
        for (int dy = 1; dy <= requiredOpenBlocks; dy++) {
            cursor.set(x, baseY + dy, z);
            if (level.getBlockState(cursor).canOcclude()) {
                return false;
            }
        }
        return true;
    }

    private static float hash01(int x, int z, long salt) {
        long h = salt ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xBF58476D1CE4E5B9L);
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        h = h ^ (h >>> 31);
        return ((h >>> 11) & 0x1FFFFFL) / (float) 0x1FFFFFL;
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        if (edge0 == edge1) return 0.0f;
        float t = Math.max(0.0f, Math.min(1.0f, (x - edge0) / (edge1 - edge0)));
        return t * t * (3.0f - 2.0f * t);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * Math.max(0.0f, Math.min(1.0f, t));
    }

    private static float clampSigned(float v, float maxAbs) {
        return Math.max(-maxAbs, Math.min(maxAbs, v));
    }
}
