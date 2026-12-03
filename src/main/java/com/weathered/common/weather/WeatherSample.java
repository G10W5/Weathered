package com.weathered.common.weather;

import org.jetbrains.annotations.Nullable;

/**
 * Immutable weather state sampled at a specific world coordinate and game tick.
 */
public record WeatherSample(
        WeatherType type,
        float intensity,
        float windX,
        float windZ,
        float windSpeed,
        float windAngleRad,
        float pressureHpa,
        float pressureTrendHpaPerMin,
        float cloudCover,
        float fogDensity,
        float moisture,
        double nearestCellDistance,
        double nearestCellX,
        double nearestCellZ,
        @Nullable WeatherType nearestCellType
) {
    public static final WeatherSample CLEAR_DEFAULT = new WeatherSample(
            WeatherType.CLEAR, 0.0f, 0.2f, 0.0f, 0.2f, 0.0f,
            1013.25f, 0.0f, 0.18f, 0.0f, 0.35f,
            Double.POSITIVE_INFINITY, 0.0, 0.0, null
    );

    public String compassDirection() {
        double deg = Math.toDegrees(windAngleRad);
        if (deg < 0) {
            deg += 360.0;
        }
        // Standard Minecraft yaw-aligned direction: +X is East, +Z is South
        String[] dirs = {"E", "SE", "S", "SW", "W", "NW", "N", "NE"};
        int idx = (int) Math.round(deg / 45.0) % 8;
        return dirs[idx];
    }

    public String pressureTrendLabel() {
        if (pressureTrendHpaPerMin <= -1.2f) {
            return "Falling Rapidly";
        }
        if (pressureTrendHpaPerMin <= -0.3f) {
            return "Falling";
        }
        if (pressureTrendHpaPerMin >= 1.0f) {
            return "Rising Rapidly";
        }
        if (pressureTrendHpaPerMin >= 0.3f) {
            return "Rising";
        }
        return "Steady";
    }
}
