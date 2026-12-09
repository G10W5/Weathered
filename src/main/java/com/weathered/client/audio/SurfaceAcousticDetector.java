package com.weathered.client.audio;

import com.weathered.common.compat.WeatheredVersionCompat;
import com.weathered.common.config.WeatheredConfig;
import com.weathered.common.weather.WeatherSample;
import com.weathered.common.weather.WeatherType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Plays surface-aware precipitation patter sounds depending on nearby roofs, foliage, glass, stone, or water.
 */
public final class SurfaceAcousticDetector {
    public enum SurfaceMaterial {
        WOOD, GLASS, STONE_METAL, LEAVES, WATER
    }

    private static final SoundEvent SOUND_WOOD_STEP = WeatheredVersionCompat.resolveBlockStepSound("block.wood.step");
    private static final SoundEvent SOUND_GLASS_STEP = WeatheredVersionCompat.resolveBlockStepSound("block.glass.step");
    private static final SoundEvent SOUND_COPPER_STEP = WeatheredVersionCompat.resolveBlockStepSound("block.copper.step");
    private static final SoundEvent SOUND_STONE_STEP = WeatheredVersionCompat.resolveBlockStepSound("block.stone.step");
    private static final SoundEvent SOUND_GRASS_STEP = WeatheredVersionCompat.resolveBlockStepSound("block.grass.step");

    private SurfaceAcousticDetector() {
    }

    public static void clientTick(Minecraft mc, WeatherSample sample) {
        WeatheredConfig config = WeatheredConfig.get();
        ClientLevel level = mc.level;
        Entity cam = mc.getCameraEntity();
        if (level == null || cam == null || !config.enabled || !config.enableSurfaceRainAudio) {
            return;
        }
        WeatherType type = sample.type();
        if (type != WeatherType.DRIZZLE && type != WeatherType.DOWNPOUR && type != WeatherType.HAILSTORM) {
            return;
        }
        if (sample.intensity() < 0.15f) {
            return;
        }

        RandomSource r = level.getRandom();
        int cadence = type == WeatherType.HAILSTORM ? 3 : (type == WeatherType.DOWNPOUR ? 4 : 9);
        if (level.getGameTime() % cadence != 0) {
            return;
        }

        BlockPos origin = cam.blockPosition();
        BlockPos hitPos = origin.offset(r.nextInt(13) - 6, r.nextInt(6) - 1, r.nextInt(13) - 6);
        SurfaceMaterial mat = classifySurface(level, hitPos);
        if (mat == null) {
            return;
        }

        boolean hail = type == WeatherType.HAILSTORM;
        SoundEvent sound = switch (mat) {
            case WOOD -> SOUND_WOOD_STEP;
            case GLASS -> SOUND_GLASS_STEP;
            case STONE_METAL -> hail ? SOUND_COPPER_STEP : SOUND_STONE_STEP;
            case LEAVES -> SOUND_GRASS_STEP;
            case WATER -> SoundEvents.WATER_AMBIENT;
        };

        float baseVol = (hail ? 0.22f : 0.12f) * sample.intensity() * config.ambientVolume * AudioOcclusionHandler.volumeMultiplier();
        float pitch = switch (mat) {
            case GLASS -> hail ? 1.75f : 1.50f;
            case WOOD -> hail ? 1.25f : 1.05f;
            case STONE_METAL -> hail ? 1.55f : 1.35f;
            case LEAVES -> 1.15f;
            case WATER -> 1.30f;
        } + (r.nextFloat() - 0.5f) * 0.2f;

        mc.getSoundManager().play(new SimpleSoundInstance(
                sound, SoundSource.WEATHER, baseVol, pitch, r,
                hitPos.getX() + 0.5, hitPos.getY() + 0.5, hitPos.getZ() + 0.5
        ));
    }

    private static SurfaceMaterial classifySurface(ClientLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) {
            return null;
        }
        if (!level.canSeeSky(pos.above())) {
            return null;
        }
        if (state.is(Blocks.WATER) || !state.getFluidState().isEmpty()) {
            return SurfaceMaterial.WATER;
        }
        if (state.is(BlockTags.LEAVES)) {
            return SurfaceMaterial.LEAVES;
        }
        if (state.is(Blocks.GLASS) || state.is(Blocks.TINTED_GLASS)
                || state.getBlock().getDescriptionId().contains("glass")) {
            return SurfaceMaterial.GLASS;
        }
        if (state.is(BlockTags.PLANKS) || state.is(BlockTags.WOODEN_SLABS) || state.is(BlockTags.WOODEN_STAIRS)
                || state.is(BlockTags.LOGS)) {
            return SurfaceMaterial.WOOD;
        }
        if (state.canOcclude()) {
            return SurfaceMaterial.STONE_METAL;
        }
        return null;
    }
}
