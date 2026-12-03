package com.weathered.common.weather;

import java.util.List;

/**
 * Computes smoothly interpolated global and storm-local wind vectors from layered time-offset noise
 * combined with active weather cell drift and inflow/gusts.
 */
public final class WindField {
    private WindField() {
    }

    public record WindVector(float wx, float wz, float speed, float angleRad) {
    }

    public static WindVector sample(long seed, double x, double z, long gameTime, List<WeatherCell> cells) {
        double timeSec = gameTime * 0.05;
        // Regional prevailing wind angle slowly drifts over time and space
        double angleNoise = SimplexNoise2D.fbm(seed ^ 0x4A1B2C3DL, x * 0.00055 + timeSec * 0.0025, z * 0.00055 - timeSec * 0.0018, 3);
        double speedNoise = SimplexNoise2D.fbm(seed ^ 0x7F6E5D4CL, x * 0.0009 - timeSec * 0.003, z * 0.0009 + timeSec * 0.0022, 3);

        double baseAngle = angleNoise * Math.PI * 1.4;
        double baseSpeed = 0.18 + (speedNoise * 0.5 + 0.5) * 0.42; // ~0.18..0.60 baseline breeze

        // High-frequency gust modulation
        double gustNoise = SimplexNoise2D.noise(seed ^ 0x13579BDF02468ACEL, x * 0.006 + timeSec * 0.08, z * 0.006 + timeSec * 0.06);
        double gustMult = 1.0 + Math.max(0.0, gustNoise) * 0.35;

        double wx = Math.cos(baseAngle) * baseSpeed * gustMult;
        double wz = Math.sin(baseAngle) * baseSpeed * gustMult;

        if (cells != null && !cells.isEmpty()) {
            for (WeatherCell cell : cells) {
                float local = cell.sampleAt(x, z);
                if (local <= 0.001f) {
                    continue;
                }
                double moveLen = Math.hypot(cell.vx(), cell.vz());
                double dirX = moveLen > 1.0e-5 ? cell.vx() / moveLen : Math.cos(baseAngle);
                double dirZ = moveLen > 1.0e-5 ? cell.vz() / moveLen : Math.sin(baseAngle);

                float windScale = cell.kind() == FrontKind.WIND_GALE ? 1.55f : 0.95f;
                if (cell.explicitOverride() != null) {
                    windScale = Math.max(0.35f, cell.explicitOverride().windBoost() + 0.4f);
                }

                // Slight cyclonic cross-inflow near storm edges
                double dx = cell.x() - x;
                double dz = cell.z() - z;
                double dist = Math.hypot(dx, dz);
                double inflowX = dist > 1.0 ? (-dz / dist) * 0.25 + (dx / dist) * 0.15 : 0.0;
                double inflowZ = dist > 1.0 ? (dx / dist) * 0.25 + (dz / dist) * 0.15 : 0.0;

                double boost = local * windScale;
                wx += (dirX + inflowX) * boost;
                wz += (dirZ + inflowZ) * boost;
            }
        }

        float fx = (float) wx;
        float fz = (float) wz;
        float speed = (float) Math.hypot(fx, fz);
        float angle = (float) Math.atan2(fz, fx);
        return new WindVector(fx, fz, speed, angle);
    }
}
