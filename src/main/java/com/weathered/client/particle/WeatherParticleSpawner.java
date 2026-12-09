package com.weathered.client.particle;

import com.weathered.client.ClientWeatherState;
import com.weathered.common.config.WeatheredConfig;
import com.weathered.common.weather.WeatherSample;
import com.weathered.common.weather.WeatherType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.VoxelShape;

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
        float density = Math.min(2.0f, config.particleDensity);

        RandomSource r = level.getRandom();
        double cx = cam.getX();
        double cy = cam.getY();
        double cz = cam.getZ();

        // Smooth blend weights so ground splashes crossfade seamlessly during weather transitions
        float drizzleW = ClientWeatherState.interpolatedWeatherWeight(WeatherType.DRIZZLE, 1.0f);
        float downpourW = ClientWeatherState.interpolatedWeatherWeight(WeatherType.DOWNPOUR, 1.0f);
        float hailW = ClientWeatherState.interpolatedWeatherWeight(WeatherType.HAILSTORM, 1.0f);

        if (drizzleW > 0.05f) {
            spawnGroundSplashes(level, r, cx, cy, cz, Math.max(1, Math.round(6 * drizzleW * density)), ParticleTypes.RAIN);
        }
        if (downpourW > 0.05f) {
            spawnGroundSplashes(level, r, cx, cy, cz, Math.max(2, Math.round(14 * downpourW * density)), ParticleTypes.SPLASH);
            spawnGroundSplashes(level, r, cx, cy, cz, Math.max(1, Math.round(8 * downpourW * density)), ParticleTypes.RAIN);
            spawnCampfireSteam(level, r, cx, cy, cz);
        }
        if (hailW > 0.05f) {
            spawnGroundSplashes(level, r, cx, cy, cz, Math.max(2, Math.round(10 * hailW * density)), ParticleTypes.SPLASH);
        }

        if (sample.type() == WeatherType.GALE) {
            spawnWindLeaves(level, r, cx, cy, cz, Math.max(2, Math.round(5 * density)), sample.windX(), sample.windZ());
        } else if (sample.windSpeed() > 0.60f) {
            spawnWindLeaves(level, r, cx, cy, cz, 2, sample.windX(), sample.windZ());
        }
    }

    /**
     * Spawns subtle impact splashes strictly at the exact exposed ground/roof/water top (never floating midair).
     */
    private static void spawnGroundSplashes(
            ClientLevel level,
            RandomSource r,
            double cx, double cy, double cz,
            int count,
            ParticleOptions particle
    ) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int i = 0; i < count; i++) {
            double px = cx + (r.nextDouble() - 0.5) * 18.0;
            double pz = cz + (r.nextDouble() - 0.5) * 18.0;
            int bx = (int) Math.floor(px);
            int bz = (int) Math.floor(pz);
            int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
            if (surfaceY <= level.getMinY() + 1 || Math.abs(surfaceY - cy) > 14.0) {
                continue;
            }
            cursor.set(bx, surfaceY, bz);
            if (!level.canSeeSky(cursor)) {
                continue;
            }
            cursor.set(bx, surfaceY - 1, bz);
            BlockState below = level.getBlockState(cursor);
            FluidState fluid = below.getFluidState();
            double exactY;
            if (!fluid.isEmpty()) {
                exactY = (surfaceY - 1) + fluid.getHeight(level, cursor) + 0.03;
            } else {
                VoxelShape shape = below.getCollisionShape(level, cursor);
                if (shape.isEmpty()) {
                    cursor.set(bx, surfaceY - 2, bz);
                    BlockState sub = level.getBlockState(cursor);
                    if (!sub.getFluidState().isEmpty()) {
                        exactY = (surfaceY - 2) + sub.getFluidState().getHeight(level, cursor) + 0.03;
                    } else {
                        VoxelShape subShape = sub.getCollisionShape(level, cursor);
                        if (subShape.isEmpty()) continue;
                        exactY = (surfaceY - 2) + subShape.max(Direction.Axis.Y) + 0.03;
                    }
                } else {
                    exactY = (surfaceY - 1) + shape.max(Direction.Axis.Y) + 0.03;
                }
            }
            level.addParticle(particle, px, exactY, pz, 0.0, 0.03, 0.0);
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
