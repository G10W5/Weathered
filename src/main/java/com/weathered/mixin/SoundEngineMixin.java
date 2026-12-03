package com.weathered.mixin;

import com.weathered.client.audio.WeatherAmbientSound;
import com.weathered.client.audio.WeatherChannelAccess;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/**
 * Updates OpenAL shelter occlusion filters on active {@link WeatherAmbientSound} channels each tick.
 */
@Mixin(SoundEngine.class)
public abstract class SoundEngineMixin {
    @Shadow
    @Final
    private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;

    @Inject(method = "tick", at = @At("TAIL"))
    private void weathered$updateWeatherAudioOcclusion(boolean isPaused, CallbackInfo ci) {
        if (isPaused || this.instanceToChannel.isEmpty()) {
            return;
        }
        for (Map.Entry<SoundInstance, ChannelAccess.ChannelHandle> entry : this.instanceToChannel.entrySet()) {
            if (entry.getKey() instanceof WeatherAmbientSound) {
                ChannelAccess.ChannelHandle handle = entry.getValue();
                if (handle != null) {
                    handle.execute(channel -> {
                        if (channel instanceof WeatherChannelAccess access) {
                            access.weathered$applyOcclusion(true);
                        }
                    });
                }
            }
        }
    }
}
