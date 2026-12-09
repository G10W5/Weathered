package com.weathered.common.block;

import com.weathered.common.compat.WeatheredVersionCompat;
import com.weathered.common.gameplay.ShelterDetector;
import com.weathered.common.registry.WeatheredBlockEntities;
import com.weathered.common.weather.WeatherAccess;
import com.weathered.common.weather.WeatherSample;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Animates chime sway angle and plays melodic breeze notes or urgent storm clatters.
 */
public class WindChimesBlockEntity extends BlockEntity {
    private static final SoundEvent SOUND_NOTE_IRON_XYLOPHONE = WeatheredVersionCompat.resolveSoundEvent("block.note_block.iron_xylophone");
    private static final SoundEvent SOUND_NOTE_CHIME = WeatheredVersionCompat.resolveSoundEvent("block.note_block.chime");
    private float swayAngle = 0.0f;
    private float prevSwayAngle = 0.0f;
    private int nextChimeCooldown = 40;

    public WindChimesBlockEntity(BlockPos pos, BlockState state) {
        super(WeatheredBlockEntities.WIND_CHIMES.get(), pos, state);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, WindChimesBlockEntity chimes) {
        WeatherSample sample = WeatherAccess.sample(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        float windFactor = Math.min(1.5f, sample.windSpeed());

        if (level.isClientSide()) {
            chimes.prevSwayAngle = chimes.swayAngle;
            float phase = (level.getGameTime() * (0.12f + windFactor * 0.16f)) + (pos.getX() * 0.5f + pos.getZ() * 0.3f);
            float amplitude = 0.06f + windFactor * 0.28f;
            chimes.swayAngle = (float) Math.sin(phase) * amplitude;
            return;
        }

        if (chimes.nextChimeCooldown > 0) {
            chimes.nextChimeCooldown--;
            return;
        }

        boolean exposed = ShelterDetector.inspect(level, pos).skyExposure() > 0.1f || windFactor > 0.55f;
        if (!exposed || windFactor < 0.18f) {
            chimes.nextChimeCooldown = 30;
            return;
        }

        boolean stormUrgent = sample.intensity() > 0.45f || sample.pressureTrendHpaPerMin() <= -0.9f || windFactor > 0.9f;
        WindChimesBlock.MaterialKind kind = state.getBlock() instanceof WindChimesBlock block
                ? block.material()
                : WindChimesBlock.MaterialKind.COPPER;

        SoundEvent sound = switch (kind) {
            case AMETHYST -> SoundEvents.AMETHYST_BLOCK_CHIME;
            case IRON -> SOUND_NOTE_IRON_XYLOPHONE;
            case COPPER -> SOUND_NOTE_CHIME;
        };
        float basePitch = switch (kind) {
            case AMETHYST -> 1.15f;
            case IRON -> 1.35f;
            case COPPER -> 0.95f;
        };
        float pitch = basePitch + (level.getRandom().nextFloat() - 0.5f) * (stormUrgent ? 0.42f : 0.22f);
        float vol = Math.min(0.85f, 0.22f + windFactor * 0.35f);

        level.playSound(null, pos, sound, SoundSource.BLOCKS, vol, pitch);
        chimes.nextChimeCooldown = stormUrgent
                ? 7 + level.getRandom().nextInt(10)
                : 35 + level.getRandom().nextInt(45);
    }

    public float interpolatedSway(float partialTick) {
        return prevSwayAngle + (swayAngle - prevSwayAngle) * partialTick;
    }
}
