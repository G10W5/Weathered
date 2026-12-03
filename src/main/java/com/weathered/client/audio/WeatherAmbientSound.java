package com.weathered.client.audio;

import com.weathered.common.config.WeatheredConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;

/**
 * Smoothly crossfaded looping ambient weather sound that responds to shelter occlusion and listener position.
 */
public final class WeatherAmbientSound extends AbstractTickableSoundInstance {
    private float targetVolume = 0.0f;
    private float targetPitch = 1.0f;
    private boolean stopping = false;

    public WeatherAmbientSound(SoundEvent event, float initialPitch) {
        super(event, SoundSource.WEATHER, RandomSource.create());
        this.looping = true;
        this.delay = 0;
        this.volume = 0.01f;
        this.pitch = initialPitch;
        this.targetPitch = initialPitch;
        this.relative = true;
        this.attenuation = Attenuation.NONE;
    }

    public void setTarget(float volume, float pitch) {
        this.targetVolume = Math.max(0.0f, Math.min(1.5f, volume));
        this.targetPitch = Math.max(0.45f, Math.min(1.8f, pitch));
        if (this.targetVolume > 0.005f) {
            this.stopping = false;
        }
    }

    public void fadeOutAndStop() {
        this.targetVolume = 0.0f;
        this.stopping = true;
    }

    @Override
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        Entity cam = mc.getCameraEntity();
        if (mc.level == null || cam == null || !WeatheredConfig.get().enabled) {
            this.stop();
            return;
        }
        float occludedVol = this.targetVolume * AudioOcclusionHandler.volumeMultiplier() * WeatheredConfig.get().ambientVolume;
        float occludedPitch = this.targetPitch * AudioOcclusionHandler.pitchMultiplier();

        this.volume += (occludedVol - this.volume) * 0.12f;
        this.pitch += (occludedPitch - this.pitch) * 0.10f;

        if (this.stopping && this.volume < 0.008f) {
            this.stop();
        }
    }
}
