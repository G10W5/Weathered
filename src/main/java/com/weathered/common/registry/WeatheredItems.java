package com.weathered.common.registry;

import com.weathered.common.item.BarometerItem;
import com.weathered.common.item.StormGogglesItem;
import com.weathered.common.platform.WeatheredPlatform;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

import java.util.function.Function;
import java.util.function.Supplier;

public final class WeatheredItems {
    public static Supplier<Item> WEATHER_VANE;
    public static Supplier<Item> BAROMETER;
    public static Supplier<Item> COPPER_WIND_CHIMES;
    public static Supplier<Item> AMETHYST_WIND_CHIMES;
    public static Supplier<Item> IRON_WIND_CHIMES;
    public static Supplier<Item> STORM_GOGGLES;

    private WeatheredItems() {
    }

    public static void register(WeatheredPlatform platform) {
        WEATHER_VANE = registerBlockItem(platform, "weather_vane", WeatheredBlocks.WEATHER_VANE);
        BAROMETER = registerItem(platform, "barometer",
                props -> new BarometerItem(WeatheredBlocks.BAROMETER.get(), props.stacksTo(16)));
        COPPER_WIND_CHIMES = registerBlockItem(platform, "copper_wind_chimes", WeatheredBlocks.COPPER_WIND_CHIMES);
        AMETHYST_WIND_CHIMES = registerBlockItem(platform, "amethyst_wind_chimes", WeatheredBlocks.AMETHYST_WIND_CHIMES);
        IRON_WIND_CHIMES = registerBlockItem(platform, "iron_wind_chimes", WeatheredBlocks.IRON_WIND_CHIMES);
        STORM_GOGGLES = registerItem(platform, "storm_goggles", StormGogglesItem::new);
    }

    private static Supplier<Item> registerBlockItem(WeatheredPlatform platform, String name, Supplier<Block> block) {
        return registerItem(platform, name, props -> new BlockItem(block.get(), props));
    }

    private static Supplier<Item> registerItem(
            WeatheredPlatform platform,
            String name,
            Function<Item.Properties, Item> factory
    ) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("weathered", name));
        return platform.register(Registries.ITEM, name, () -> factory.apply(new Item.Properties().setId(key)));
    }
}
