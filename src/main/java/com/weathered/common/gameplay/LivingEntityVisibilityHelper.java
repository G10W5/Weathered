package com.weathered.common.gameplay;

import com.weathered.common.config.WeatheredConfig;
import com.weathered.common.weather.WeatherAccess;
import com.weathered.common.weather.WeatherSample;
import com.weathered.common.weather.WeatherType;
import net.minecraft.world.entity.LivingEntity;

/**
 * Shared stealth visibility reduction logic invoked by version-selected LivingEntity mixins.
 */
public final class LivingEntityVisibilityHelper {
    private LivingEntityVisibilityHelper() {
    }

    public static double adjustVisibility(LivingEntity target, double baseVisibility) {
        WeatheredConfig config = WeatheredConfig.get();
        if (!config.hazardsActive() || !config.fogMobStealth) {
            return baseVisibility;
        }
        WeatherSample sample = WeatherAccess.sample(target.level(), target.getX(), target.getY(), target.getZ());
        if (sample.type() == WeatherType.DENSE_FOG || sample.type() == WeatherType.BLIZZARD
                || sample.type() == WeatherType.SANDSTORM || sample.type() == WeatherType.BRIMSTONE_HAZE) {
            double reduction = 1.0 - Math.min(0.60, sample.intensity() * 0.55);
            return baseVisibility * reduction;
        }
        return baseVisibility;
    }
}
