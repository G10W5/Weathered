package com.weathered.common.platform;

import java.util.Objects;

/**
 * Holds the active loader {@link WeatheredPlatform} instance.
 */
public final class Services {
    private static WeatheredPlatform platform;

    private Services() {
    }

    public static void init(WeatheredPlatform impl) {
        platform = Objects.requireNonNull(impl, "platform");
    }

    public static WeatheredPlatform platform() {
        if (platform == null) {
            throw new IllegalStateException("WeatheredPlatform not initialized yet");
        }
        return platform;
    }

    public static boolean isInitialized() {
        return platform != null;
    }
}
