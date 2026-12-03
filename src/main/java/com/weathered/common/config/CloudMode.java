package com.weathered.common.config;

/**
 * Cloud rendering modes for compatibility with vanilla and shaderpacks (Iris / Optifine-style pipelines).
 */
public enum CloudMode {
    /**
     * Renders full custom cloud deck without shaders; automatically switches to hybrid mode when Iris shaders are active.
     */
    AUTO,
    /**
     * Always renders both high-altitude cloud banks and localized storm clouds.
     */
    CUSTOM,
    /**
     * Yields high-altitude sky clouds to the shaderpack while keeping low-altitude storm banks, rain curtains, and mist active.
     */
    SHADER_HYBRID,
    /**
     * Disables custom world-space cloud meshes while retaining particles, fog, and gameplay.
     */
    OFF;

    public CloudMode next() {
        CloudMode[] values = values();
        return values[(ordinal() + 1) % values.length];
    }
}
