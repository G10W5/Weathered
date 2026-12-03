package com.weathered.common.registry;

import com.weathered.common.block.BarometerBlockEntity;
import com.weathered.common.block.WeatherVaneBlockEntity;
import com.weathered.common.block.WindChimesBlockEntity;
import com.weathered.common.platform.WeatheredPlatform;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;

import java.util.function.Supplier;

public final class WeatheredBlockEntities {
    public static Supplier<BlockEntityType<WeatherVaneBlockEntity>> WEATHER_VANE;
    public static Supplier<BlockEntityType<BarometerBlockEntity>> BAROMETER;
    public static Supplier<BlockEntityType<WindChimesBlockEntity>> WIND_CHIMES;

    private WeatheredBlockEntities() {
    }

    public static void register(WeatheredPlatform platform) {
        WEATHER_VANE = platform.register(Registries.BLOCK_ENTITY_TYPE, "weather_vane",
                () -> platform.createBlockEntityType(WeatherVaneBlockEntity::new, WeatheredBlocks.WEATHER_VANE.get()));
        BAROMETER = platform.register(Registries.BLOCK_ENTITY_TYPE, "barometer",
                () -> platform.createBlockEntityType(BarometerBlockEntity::new, WeatheredBlocks.BAROMETER.get()));
        WIND_CHIMES = platform.register(Registries.BLOCK_ENTITY_TYPE, "wind_chimes",
                () -> platform.createBlockEntityType(
                        WindChimesBlockEntity::new,
                        WeatheredBlocks.COPPER_WIND_CHIMES.get(),
                        WeatheredBlocks.AMETHYST_WIND_CHIMES.get(),
                        WeatheredBlocks.IRON_WIND_CHIMES.get()
                ));
    }
}
