package com.weathered.client.audio;

/**
 * Duck-typed bridge exposed on {@link com.mojang.blaze3d.audio.Channel} by {@code ChannelMixin}.
 */
public interface WeatherChannelAccess {
    void weathered$applyOcclusion(boolean weatherAmbient);
}
