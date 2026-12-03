package com.weathered.client.particle;

import com.weathered.client.ClientWeatherState;
import com.weathered.common.config.WeatheredConfig;
import com.weathered.common.weather.WeatherSample;
import com.weathered.common.weather.WeatherType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Emits ONLY genuine surface-contact micro-details (ground rain/hail splashes on exposed surfaces,
 * steam rising off exposed lit campfires in rain, and wind-blown leaves detached from real leaf blocks).
 *
 * <p>All actual precipitation, wind sheets, sand waves, ashfall, soul currents, and End cosmic/Voidlight
 * weather are rendered as true world-locked 3D volumetric geometry in {@code DimensionalWeatherRenderer}
 * rather than floating midair particle boxes.
 */
public final class WeatherParticleSpawner {
    private static final ColorParticleOption AUTUMN_LEAF = ColorParticleOption.create(ParticleTypes.TINTED_LEAVES, 0xFFB87834);
    private static final ColorParticleOption GREEN_LEAF = ColorParticleOption.create(ParticleTypes.TINTED_LEAVES, 0xFF4F9A3A);

    private WeatherParticleSpawner() {
    }

    public static void clientTick(Minecraft mc) {
        ClientLevel level = mc.level;
        Entity cam = mc.getCameraEntity();
        WeatheredConfig config = WeatheredConfig.get();
        if (level == null || cam == null || mc.isPaused() || !config.enabled || config.particleDensity <= 0.01f) {
            return;
        }

        WeatherSample sample = ClientWeatherState.currentSample();
        WeatherType type = sample.type();
        float intensity = sample.intensity();
        float density = Math.min(2.0f, config.particleDensity);

        RandomSource r = level.getRandom();
        double cx = cam.getX();
        double cy = cam.getY();
        double cz = cam.getZ();

        switch (type) {
            case DRIZZLE -> spawnGroundSplashes(level, r, cx, cy, cz, Math.max(2, Math.round(6 * intensity * density)), ParticleTypes.RAIN);
            case DOWNPOUR -> {
                spawnGroundSplashes(level, r, cx, cy, cz, Math.max(4, Math.round(16 * intensity * density)), ParticleTypes.SPLASH);
                spawnGroundSplashes(level, r, cx, cy, cz, Math.max(3, Math.round(8 * intensity * density)), ParticleTypes.RAIN);
                spawnCampfireSteam(level, r, cx, cy, cz);
            }
            case HAILSTORM -> spawnGroundSplashes(level, r, cx, cy, cz, Math.max(3, Math.round(10 * intensity * density)), ParticleTypes.SPLASH);
            case GALE -> spawnWindLeaves(level, r, cx, cy, cz, Math.max(2, Math.round(5 * density)), sample.windX(), sample.windZ());
            default -> {
                if (sample.windSpeed() > 0.60f) {
                    spawnWindLeaves(level, r, cx, cy, cz, 2, sample.windX(), sample.windZ());
                }
            }
        }
    }

    /**
     * Spawns subtle impact splashes strictly at the exposed ground/roof/water surface (never floating midair).
     */
    private static void spawnGroundSplashes(
            ClientLevel level,
            RandomSource r,
            double cx, double cy, double cz,
            int count,
            ParticleOptions particle
    ) {
        for (int i = 0; i < count; i++) {
            double px = cx + (r.nextDouble() - 0.5) * 24.0;
            double pz = cz + (r.nextDouble() - 0.5) * 24.0;
            BlockPos surface = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, BlockPos.containing(px, cy, pz));
            if (Math.abs(surface.getY() - cy) > 14.0 || !level.canSeeSky(surface)) {
                continue;
            }
            BlockState below = level.getBlockState(surface.below());
            if (below.isAir()) {
                continue;
            }
            level.addParticle(particle, px, surface.getY() + 0.04, pz, 0.0, 0.03, 0.0);
        }
    }

    private static void spawnWindLeaves(ClientLevel level, RandomSource r, double cx, double cy, double cz, int count, double wx, double wz) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int i = 0; i < count * 2; i++) {
            int bx = (int) Math.floor(cx + (r.nextDouble() - 0.5) * 24.0);
            int by = (int) Math.floor(cy + r.nextDouble() * 12.0);
            int bz = (int) Math.floor(cz + (r.nextDouble() - 0.5) * 24.0);
            cursor.set(bx, by, bz);
            BlockState state = level.getBlockState(cursor);
            if (state.is(BlockTags.LEAVES) && level.getBlockState(cursor.below()).isAir()) {
                ParticleOptions leaf = r.nextBoolean() ? GREEN_LEAF : AUTUMN_LEAF;
                level.addParticle(leaf, bx + 0.5, by - 0.1, bz + 0.5, wx * 0.24, -0.05, wz * 0.24);
            }
        }
    }

    private static void spawnCampfireSteam(ClientLevel level, RandomSource r, double cx, double cy, double cz) {
        if (level.getGameTime() % 5 != 0) {
            return;
        }
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 6; i++) {
            cursor.set((int) cx + r.nextInt(17) - 8, (int) cy + r.nextInt(7) - 3, (int) cz + r.nextInt(17) - 8);
            BlockState state = level.getBlockState(cursor);
            if ((state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE))
                    && state.getValue(CampfireBlock.LIT) && level.canSeeSky(cursor.above())) {
                level.addParticle(ParticleTypes.CLOUD, cursor.getX() + 0.5, cursor.getY() + 0.85, cursor.getZ() + 0.5,
                        (r.nextDouble() - 0.5) * 0.04, 0.06, (r.nextDouble() - 0.5) * 0.04);
            }
        }
    }
}
