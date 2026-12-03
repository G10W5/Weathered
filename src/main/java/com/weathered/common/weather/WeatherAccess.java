package com.weathered.common.weather;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.function.Function;

/**
 * Unified server/client lookup bridge for querying {@link WeatherSample} in any {@link Level}.
 */
public final class WeatherAccess {
    private static volatile ClientSampler clientSampler = null;

    @FunctionalInterface
    public interface ClientSampler {
        WeatherSample sample(Level level, double x, double y, double z, float partialTick);
    }

    private WeatherAccess() {
    }

    public static void setClientSampler(ClientSampler sampler) {
        clientSampler = sampler;
    }

    public static WeatherSample sample(Level level, double x, double y, double z) {
        return sample(level, x, y, z, 1.0f);
    }

    public static WeatherSample sample(Level level, double x, double y, double z, float partialTick) {
        if (level == null) {
            return WeatherSample.CLEAR_DEFAULT;
        }
        if (level instanceof ServerLevel serverLevel) {
            return ServerWeatherManager.sampleAt(serverLevel, x, y, z);
        }
        if (level.isClientSide() && clientSampler != null) {
            return clientSampler.sample(level, x, y, z, partialTick);
        }
        return WeatherSample.CLEAR_DEFAULT;
    }
}
