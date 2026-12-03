package com.weathered.common;

import com.weathered.common.config.WeatheredConfig;
import com.weathered.common.platform.Services;
import com.weathered.common.platform.WeatheredPlatform;
import com.weathered.common.registry.WeatheredBlockEntities;
import com.weathered.common.registry.WeatheredBlocks;
import com.weathered.common.registry.WeatheredCreativeTabs;
import com.weathered.common.registry.WeatheredItems;

/**
 * Shared initialization entry point for Weathered across Fabric and NeoForge.
 */
public final class WeatheredMod {
    public static final String MOD_ID = "weathered";
    public static final String MOD_NAME = "Weathered";

    private WeatheredMod() {
    }

    public static void init(WeatheredPlatform platform) {
        Services.init(platform);
        WeatheredConfig.load(platform.getConfigDir());
        WeatheredBlocks.register(platform);
        WeatheredItems.register(platform);
        WeatheredBlockEntities.register(platform);
        WeatheredCreativeTabs.register(platform);
        platform.log("Initialized Weathered (" + platform.loaderName() + ")");
    }
}
