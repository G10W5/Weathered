package com.weathered.common.weather;

import com.weathered.common.config.WeatheredConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Deterministic localized weather evaluator shared identically across server and client.
 */
public final class WeatherEngine {
    private static final int FORECAST_LOOKAHEAD_TICKS = 600; // 30 seconds ahead

    private WeatherEngine() {
    }

    public static WeatherSample sampleOffline(
            long windSeed,
            double x,
            double y,
            double z,
            long gameTime,
            List<WeatherCell> cells
    ) {
        return sampleInternal(null, windSeed, x, y, z, gameTime, cells, 0.0f, false);
    }

    public static WeatherSample sample(
            @Nullable Level level,
            long windSeed,
            double x,
            double y,
            double z,
            long gameTime,
            List<WeatherCell> cells
    ) {
        return sampleInternal(level, windSeed, x, y, z, gameTime, cells, 0.0f, false);
    }

    public static WeatherSample sampleInterpolated(
            @Nullable Level level,
            long windSeed,
            double x,
            double y,
            double z,
            long gameTime,
            List<WeatherCell> cells,
            float partialTick
    ) {
        return sampleInternal(level, windSeed, x, y, z, gameTime, cells, partialTick, true);
    }

    private static WeatherSample sampleInternal(
            @Nullable Level level,
            long windSeed,
            double x,
            double y,
            double z,
            long gameTime,
            List<WeatherCell> cells,
            float partialTick,
            boolean interpolate
    ) {
        WeatheredConfig config = WeatheredConfig.get();
        WindField.WindVector wind = WindField.sample(windSeed, x, z, gameTime, cells);

        if (!config.enabled) {
            return new WeatherSample(
                    WeatherType.CLEAR, 0.0f, wind.wx(), wind.wz(), wind.speed(), wind.angleRad(),
                    1013.25f, 0.0f, 0.15f, 0.0f, 0.35f,
                    Double.POSITIVE_INFINITY, 0.0, 0.0, null
            );
        }

        WeatherCell dominant = null;
        float dominantIntensity = 0.0f;
        float combinedIntensity = 0.0f;
        float pressureDropNow = 0.0f;
        float pressureDropFuture = 0.0f;
        double nearestDist = Double.POSITIVE_INFINITY;
        WeatherCell nearestCell = null;

        if (cells != null) {
            for (WeatherCell cell : cells) {
                double cx = interpolate ? cell.interpolatedX(partialTick) : cell.x();
                double cz = interpolate ? cell.interpolatedZ(partialTick) : cell.z();
                double dist = Math.hypot(x - cx, z - cz);
                if (dist < nearestDist) {
                    nearestDist = dist;
                    nearestCell = cell;
                }

                float contrib = interpolate ? cell.sampleInterpolated(x, z, partialTick) : cell.sampleAt(x, z);
                if (contrib > 0.0f) {
                    combinedIntensity = Math.min(1.0f, combinedIntensity + contrib * 0.85f);
                    pressureDropNow += contrib * cell.pressureDrop();
                    if (contrib > dominantIntensity) {
                        dominantIntensity = contrib;
                        dominant = cell;
                    }
                }

                // Forecast lookahead along cell motion for barometric pressure trend
                double fx = cx + cell.vx() * FORECAST_LOOKAHEAD_TICKS;
                double fz = cz + cell.vz() * FORECAST_LOOKAHEAD_TICKS;
                double fDist = Math.hypot(x - fx, z - fz);
                if (fDist < cell.radius()) {
                    float fRadial = 1.0f - smoothstep(0.20f, 1.0f, (float) (fDist / cell.radius()));
                    pressureDropFuture += cell.currentStrength() * fRadial * cell.pressureDrop();
                }
            }
        }

        // Background ambient barometric oscillation (hPa)
        double bgNow = SimplexNoise2D.noise(windSeed ^ 0x99887766L, x * 0.0003 + gameTime * 0.00008, z * 0.0003) * 4.5;
        double bgFuture = SimplexNoise2D.noise(windSeed ^ 0x99887766L, x * 0.0003 + (gameTime + FORECAST_LOOKAHEAD_TICKS) * 0.00008, z * 0.0003) * 4.5;

        float pressureNow = (float) (1013.25 + bgNow - pressureDropNow);
        float pressureFuture = (float) (1013.25 + bgFuture - pressureDropFuture);
        // Convert 600 ticks (0.5 min) delta to hPa/min
        float pressureTrendPerMin = (pressureFuture - pressureNow) * 2.0f;

        BlockPos pos = BlockPos.containing(x, y, z);
        WeatherType type = BiomeWeatherTranslator.translate(level, pos, dominant, dominantIntensity, wind.speed());
        float effectiveIntensity = type == WeatherType.CLEAR ? 0.0f : Math.max(dominantIntensity, combinedIntensity * 0.9f);
        float effectiveWindSpeed = wind.speed() + effectiveIntensity * type.windBoost();
        float windMult = wind.speed() > 1.0e-4f ? effectiveWindSpeed / wind.speed() : 1.0f;

        float ambientCloud = (float) Math.max(0.0, Math.min(0.45,
                SimplexNoise2D.fbm(windSeed ^ 0x55AA1122L, x * 0.0007 + gameTime * 0.00012, z * 0.0007, 2) * 0.35 + 0.22));
        float cloudCover = Math.min(1.0f, ambientCloud + effectiveIntensity * 0.78f);
        float fogDensity = effectiveIntensity * type.fogDensity();
        float moisture = dominant != null ? Math.min(1.0f, 0.35f + dominant.moisture() * effectiveIntensity * 0.65f) : 0.35f;

        WeatherType nearestType = nearestCell != null
                ? BiomeWeatherTranslator.translate(level, BlockPos.containing(nearestCell.x(), y, nearestCell.z()), nearestCell, nearestCell.currentStrength(), wind.speed())
                : null;

        return new WeatherSample(
                type,
                effectiveIntensity,
                wind.wx() * windMult,
                wind.wz() * windMult,
                effectiveWindSpeed,
                wind.angleRad(),
                pressureNow,
                pressureTrendPerMin,
                cloudCover,
                fogDensity,
                moisture,
                nearestDist,
                nearestCell != null ? nearestCell.x() : 0.0,
                nearestCell != null ? nearestCell.z() : 0.0,
                nearestType
        );
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = Math.max(0.0f, Math.min(1.0f, (x - edge0) / (edge1 - edge0)));
        return t * t * (3.0f - 2.0f * t);
    }
}
