package com.weathered.mixin;

import com.mojang.blaze3d.audio.Channel;
import com.weathered.client.audio.AudioOcclusionHandler;
import com.weathered.client.audio.WeatherChannelAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Exposes OpenAL low-pass filtering on {@link Channel} for sheltered weather audio muffling.
 */
@Mixin(Channel.class)
public abstract class ChannelMixin implements WeatherChannelAccess {
    @Shadow
    @Final
    private int source;

    @Override
    public void weathered$applyOcclusion(boolean weatherAmbient) {
        if (weatherAmbient) {
            AudioOcclusionHandler.applyToWeatherChannel(this.source);
        } else {
            AudioOcclusionHandler.clearFilter(this.source);
        }
    }

    @Inject(method = "stop", at = @At("HEAD"))
    private void weathered$clearFilterOnStop(CallbackInfo ci) {
        AudioOcclusionHandler.clearFilter(this.source);
    }
}
