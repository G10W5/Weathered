package com.weathered.client;

import com.weathered.common.config.WeatheredConfig;
import com.weathered.common.gameplay.ShelterDetector;
import com.weathered.common.network.EnderStormArcPayload;
import com.weathered.common.network.WeatherSyncPayload;
import com.weathered.common.weather.WeatherCell;
import com.weathered.common.weather.WeatherEngine;
import com.weathered.common.weather.WeatherSample;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side synchronized weather state, smoothed shelter enclosure, and End storm lightning arcs.
 */
public final class ClientWeatherState {
    public static final class EnderArc {
        public final double x1, y1, z1, x2, y2, z2;
        public final float intensity;
        public final long seed;
        public int ageTicks = 0;
        public final int maxTicks = 14;

        public EnderArc(double x1, double y1, double z1, double x2, double y2, double z2, float intensity, long seed) {
            this.x1 = x1; this.y1 = y1; this.z1 = z1;
            this.x2 = x2; this.y2 = y2; this.z2 = z2;
            this.intensity = intensity;
            this.seed = seed;
        }
    }

    private static final Map<Identifier, List<WeatherCell>> CELLS_BY_DIM = new ConcurrentHashMap<>();
    private static final Map<Identifier, Long> WIND_SEEDS = new ConcurrentHashMap<>();
    private static final List<EnderArc> ACTIVE_ARCS = new ArrayList<>();

    private static WeatherSample currentSample = WeatherSample.CLEAR_DEFAULT;
    private static ShelterDetector.ShelterInfo currentShelter = new ShelterDetector.ShelterInfo(1.0f, 0.0f, false);
    private static float smoothedEnclosure = 0.0f;
    private static float staticOverlayAlpha = 0.0f;

    // Smoothly integrated cloud drift, animation clock, and per-weather-type crossfade weights (strictly pause-frozen)
    private static double cloudDriftX = 0.0;
    private static double cloudDriftZ = 0.0;
    private static double prevCloudDriftX = 0.0;
    private static double prevCloudDriftZ = 0.0;
    private static double animTicks = 0.0;
    private static double prevAnimTicks = 0.0;
    private static double smoothedWindDirX = 0.85;
    private static double smoothedWindDirZ = 0.52;
    private static float lastUnpausedPartialTick = 0.0f;
    private static final float[] WEATHER_BLEND = new float[com.weathered.common.weather.WeatherType.values().length];
    private static final float[] PREV_WEATHER_BLEND = new float[com.weathered.common.weather.WeatherType.values().length];
    private static float smoothedWindSpeed = 0.20f;
    private static float prevSmoothedWindSpeed = 0.20f;
    private static Identifier lastDimensionId = null;

    private ClientWeatherState() {
    }

    public static void init() {
        com.weathered.common.weather.WeatherAccess.setClientSampler(ClientWeatherState::sampleAt);
    }

    public static void handleSync(WeatherSyncPayload payload) {
        List<WeatherCell> incoming = new ArrayList<>(payload.cells().size());
        for (WeatherCell cell : payload.cells()) {
            // Preserve smooth velocity interpolation across sync ticks so clouds never stutter
            cell.setPrevPosition(cell.x() - cell.vx(), cell.z() - cell.vz());
            incoming.add(cell);
        }
        CELLS_BY_DIM.put(payload.dimensionId(), incoming);
        WIND_SEEDS.put(payload.dimensionId(), payload.windSeed());
    }

    public static void handleEnderArc(EnderStormArcPayload payload) {
        ACTIVE_ARCS.add(new EnderArc(
                payload.x1(), payload.y1(), payload.z1(),
                payload.x2(), payload.y2(), payload.z2(),
                payload.intensity(), payload.seed()
        ));
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            double mx = (payload.x1() + payload.x2()) * 0.5;
            double my = (payload.y1() + payload.y2()) * 0.5;
            double mz = (payload.z1() + payload.z2()) * 0.5;
            double dist = Math.sqrt(mc.player.distanceToSqr(mx, my, mz));
            if (dist < 95.0) {
                staticOverlayAlpha = Math.min(0.45f, staticOverlayAlpha + (float) (1.0 - dist / 95.0) * 0.35f);
            }
        }
    }

    public static void clientTick(Minecraft mc) {
        ClientLevel level = mc.level;
        Entity cam = mc.getCameraEntity();
        if (level == null || cam == null) {
            currentSample = WeatherSample.CLEAR_DEFAULT;
            ACTIVE_ARCS.clear();
            staticOverlayAlpha = 0.0f;
            cloudDriftX = 0.0;
            cloudDriftZ = 0.0;
            prevCloudDriftX = 0.0;
            prevCloudDriftZ = 0.0;
            animTicks = 0.0;
            prevAnimTicks = 0.0;
            lastUnpausedPartialTick = 0.0f;
            lastDimensionId = null;
            java.util.Arrays.fill(WEATHER_BLEND, 0.0f);
            java.util.Arrays.fill(PREV_WEATHER_BLEND, 0.0f);
            smoothedWindSpeed = 0.20f;
            prevSmoothedWindSpeed = 0.20f;
            return;
        }
        if (mc.isPaused()) {
            return;
        }

        Identifier dimId = level.dimension().identifier();
        if (!dimId.equals(lastDimensionId)) {
            lastDimensionId = dimId;
            ACTIVE_ARCS.clear();
            staticOverlayAlpha = 0.0f;
            java.util.Arrays.fill(WEATHER_BLEND, 0.0f);
            java.util.Arrays.fill(PREV_WEATHER_BLEND, 0.0f);
        }
        List<WeatherCell> cells = CELLS_BY_DIM.get(dimId);
        if (cells != null) {
            Iterator<WeatherCell> it = cells.iterator();
            while (it.hasNext()) {
                WeatherCell cell = it.next();
                cell.tick();
                if (cell.isExpired()) {
                    it.remove();
                }
            }
        }

        long seed = WIND_SEEDS.getOrDefault(dimId, 0x57454154484552L);
        currentSample = WeatherEngine.sample(level, seed, cam.getX(), cam.getY(), cam.getZ(), level.getGameTime(), cells);

        // Smooth crossfade weights per weather type (~1.5-2.5s silky transition across biomes/fronts/commands)
        com.weathered.common.weather.WeatherType[] allTypes = com.weathered.common.weather.WeatherType.values();
        com.weathered.common.weather.WeatherType activeType = currentSample.type();
        float activeTarget = activeType == com.weathered.common.weather.WeatherType.CLEAR ? 0.0f : currentSample.intensity();
        for (int i = 0; i < allTypes.length; i++) {
            PREV_WEATHER_BLEND[i] = WEATHER_BLEND[i];
            float target = (allTypes[i] == activeType) ? activeTarget : 0.0f;
            float diff = target - WEATHER_BLEND[i];
            // Combine exponential ease with gentle minimum rate so tails settle cleanly to 0
            float step = diff * 0.055f;
            if (Math.abs(step) < 0.004f && Math.abs(diff) > 0.0001f) {
                step = Math.copySign(Math.min(Math.abs(diff), 0.004f), diff);
            }
            float next = WEATHER_BLEND[i] + step;
            WEATHER_BLEND[i] = next < 0.001f ? 0.0f : Math.min(1.0f, next);
        }
        prevSmoothedWindSpeed = smoothedWindSpeed;
        smoothedWindSpeed += (currentSample.windSpeed() - smoothedWindSpeed) * 0.05f;

        // Smoothly integrate cloud drift & upper-altitude wind heading (prevents wind-angle jitter/teleporting)
        prevCloudDriftX = cloudDriftX;
        prevCloudDriftZ = cloudDriftZ;
        prevAnimTicks = animTicks;
        double windMag = Math.hypot(currentSample.windX(), currentSample.windZ());
        if (windMag > 0.02) {
            double targetDirX = currentSample.windX() / windMag;
            double targetDirZ = currentSample.windZ() / windMag;
            smoothedWindDirX += (targetDirX - smoothedWindDirX) * 0.015;
            smoothedWindDirZ += (targetDirZ - smoothedWindDirZ) * 0.015;
            double norm = Math.hypot(smoothedWindDirX, smoothedWindDirZ);
            if (norm > 1.0e-4) {
                smoothedWindDirX /= norm;
                smoothedWindDirZ /= norm;
            }
        }
        double driftSpeed = 0.055 + Math.min(0.14, windMag * 0.065);
        cloudDriftX += smoothedWindDirX * driftSpeed;
        cloudDriftZ += smoothedWindDirZ * driftSpeed;
        animTicks += 1.0;

        if (level.getGameTime() % 4 == 0) {
            currentShelter = ShelterDetector.inspect(level, BlockPos.containing(cam.getX(), cam.getY() + 1.0, cam.getZ()));
        }
        float targetEnc = WeatheredConfig.get().enableAudioOcclusion ? currentShelter.enclosure() : 0.0f;
        smoothedEnclosure += (targetEnc - smoothedEnclosure) * 0.14f;

        Iterator<EnderArc> arcIt = ACTIVE_ARCS.iterator();
        while (arcIt.hasNext()) {
            EnderArc arc = arcIt.next();
            arc.ageTicks++;
            if (arc.ageTicks >= arc.maxTicks) {
                arcIt.remove();
            }
        }
        staticOverlayAlpha = Math.max(0.0f, staticOverlayAlpha - 0.025f);
    }

    public static float resolveRenderPartialTick(Minecraft mc) {
        if (mc.isPaused()) {
            return lastUnpausedPartialTick;
        }
        float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        lastUnpausedPartialTick = pt;
        return pt;
    }

    public static double interpolatedCloudDriftX(float partialTick) {
        return prevCloudDriftX + (cloudDriftX - prevCloudDriftX) * partialTick;
    }

    public static double interpolatedCloudDriftZ(float partialTick) {
        return prevCloudDriftZ + (cloudDriftZ - prevCloudDriftZ) * partialTick;
    }

    public static float interpolatedAnimTicks(float partialTick) {
        return (float) (prevAnimTicks + (animTicks - prevAnimTicks) * partialTick);
    }

    public static double smoothedWindDirX() {
        return smoothedWindDirX;
    }

    public static double smoothedWindDirZ() {
        return smoothedWindDirZ;
    }

    public static float interpolatedWeatherWeight(com.weathered.common.weather.WeatherType type, float partialTick) {
        int idx = type.ordinal();
        return PREV_WEATHER_BLEND[idx] + (WEATHER_BLEND[idx] - PREV_WEATHER_BLEND[idx]) * partialTick;
    }

    public static float interpolatedWindSpeed(float partialTick) {
        return prevSmoothedWindSpeed + (smoothedWindSpeed - prevSmoothedWindSpeed) * partialTick;
    }

    public static WeatherSample sampleAt(Level level, double x, double y, double z, float partialTick) {
        if (level == null) {
            return WeatherSample.CLEAR_DEFAULT;
        }
        Identifier dimId = level.dimension().identifier();
        List<WeatherCell> cells = CELLS_BY_DIM.get(dimId);
        long seed = WIND_SEEDS.getOrDefault(dimId, 0x57454154484552L);
        return WeatherEngine.sampleInterpolated(level, seed, x, y, z, level.getGameTime(), cells, partialTick);
    }

    public static List<WeatherCell> cellsFor(Level level) {
        if (level == null) {
            return List.of();
        }
        List<WeatherCell> list = CELLS_BY_DIM.get(level.dimension().identifier());
        return list != null ? list : List.of();
    }

    public static WeatherSample currentSample() {
        return currentSample;
    }

    public static ShelterDetector.ShelterInfo currentShelter() {
        return currentShelter;
    }

    public static float smoothedEnclosure() {
        return smoothedEnclosure;
    }

    public static List<EnderArc> activeArcs() {
        return ACTIVE_ARCS;
    }

    public static float staticOverlayAlpha() {
        return staticOverlayAlpha;
    }
}
