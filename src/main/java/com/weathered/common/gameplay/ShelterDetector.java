package com.weathered.common.gameplay;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Evaluates sky exposure and enclosed shelter volume around a position for audio muffling and weather protection.
 */
public final class ShelterDetector {
    private static final int[][] SKY_OFFSETS = {
            {0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1},
            {2, 2}, {-2, 2}, {2, -2}, {-2, -2}
    };

    private ShelterDetector() {
    }

    public record ShelterInfo(float skyExposure, float enclosure, boolean underOverhang) {
    }

    public static ShelterInfo inspect(Level level, BlockPos pos) {
        if (level == null || pos == null) {
            return new ShelterInfo(1.0f, 0.0f, false);
        }

        // 1. Sky exposure across 3x3 / 5x5 sampling footprint
        int exposedCount = 0;
        for (int[] off : SKY_OFFSETS) {
            BlockPos check = pos.offset(off[0], 1, off[1]);
            if (level.canSeeSky(check)) {
                exposedCount++;
            }
        }
        float skyExposure = (float) exposedCount / (float) SKY_OFFSETS.length;

        // 2. Local overhead roof check (works in Nether & caves too, up to 8 blocks above)
        boolean overheadRoof = hasSolidOverhead(level, pos, 8);

        // 3. Horizontal wall enclosure check (4 cardinal + 4 diagonal up to 5 blocks)
        int blockedRays = 0;
        int totalRays = 8;
        for (int i = 0; i < totalRays; i++) {
            double ang = (Math.PI * 2.0 * i) / totalRays;
            int dx = (int) Math.round(Math.cos(ang));
            int dz = (int) Math.round(Math.sin(ang));
            for (int dist = 1; dist <= 5; dist++) {
                BlockPos samplePos = pos.offset(dx * dist, 1, dz * dist);
                BlockState state = level.getBlockState(samplePos);
                if (!state.isAir() && state.canOcclude()) {
                    blockedRays++;
                    break;
                }
            }
        }

        float wallFactor = (float) blockedRays / (float) totalRays;
        float roofFactor = overheadRoof ? 1.0f : (1.0f - skyExposure);
        float enclosure = clamp01(roofFactor * 0.65f + wallFactor * 0.35f);

        return new ShelterInfo(skyExposure, enclosure, overheadRoof);
    }

    public static boolean hasSolidOverhead(Level level, BlockPos pos, int maxHeight) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dy = 1; dy <= maxHeight; dy++) {
            cursor.set(pos.getX(), pos.getY() + dy, pos.getZ());
            BlockState state = level.getBlockState(cursor);
            if (!state.isAir() && state.isFaceSturdy(level, cursor, Direction.DOWN)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isExposedToSkyWeather(Level level, BlockPos pos) {
        if (level.dimension() == Level.NETHER) {
            return !hasSolidOverhead(level, pos, 8);
        }
        return level.canSeeSky(pos.above()) || level.canSeeSky(pos);
    }

    private static float clamp01(float v) {
        return Math.max(0.0f, Math.min(1.0f, v));
    }
}
