package com.weathered.client;

import com.weathered.common.config.CloudMode;
import com.weathered.common.config.WeatheredConfig;

import java.lang.reflect.Method;

/**
 * Runtime Iris / shaderpack detection with zero compile-time dependency on Iris.
 */
public final class ShaderCompat {
    private static long lastCheckMs = 0L;
    private static boolean cachedShadersActive = false;

    private static Class<?> irisApiClass;
    private static Method getInstanceMethod;
    private static Method isShaderPackInUseMethod;
    private static boolean lookupAttempted = false;

    private ShaderCompat() {
    }

    public static boolean isShaderPackInUse() {
        long now = System.currentTimeMillis();
        if (now - lastCheckMs < 250L) {
            return cachedShadersActive;
        }
        lastCheckMs = now;
        cachedShadersActive = queryIris();
        return cachedShadersActive;
    }

    private static boolean queryIris() {
        if (!lookupAttempted) {
            lookupAttempted = true;
            try {
                irisApiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                getInstanceMethod = irisApiClass.getMethod("getInstance");
                isShaderPackInUseMethod = irisApiClass.getMethod("isShaderPackInUse");
            } catch (Throwable ignored) {
                irisApiClass = null;
            }
        }
        if (irisApiClass == null || getInstanceMethod == null || isShaderPackInUseMethod == null) {
            return false;
        }
        try {
            Object api = getInstanceMethod.invoke(null);
            Object res = isShaderPackInUseMethod.invoke(api);
            return res instanceof Boolean b && b;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean shouldSuppressVanillaClouds() {
        WeatheredConfig config = WeatheredConfig.get();
        return config.enabled && config.removeVanillaClouds;
    }

    public static boolean shouldRenderHighAltitudeClouds() {
        WeatheredConfig config = WeatheredConfig.get();
        if (!config.enabled || config.cloudDensity <= 0.01f) {
            return false;
        }
        CloudMode mode = config.cloudMode;
        if (mode == CloudMode.OFF || mode == CloudMode.SHADER_HYBRID) {
            return false;
        }
        if (mode == CloudMode.CUSTOM) {
            return true;
        }
        // AUTO yields high-altitude sky clouds to active shaderpack
        return !isShaderPackInUse();
    }

    public static boolean shouldRenderLocalizedStormVisuals() {
        WeatheredConfig config = WeatheredConfig.get();
        return config.enabled && config.cloudMode != CloudMode.OFF && config.cloudDensity > 0.01f;
    }
}
