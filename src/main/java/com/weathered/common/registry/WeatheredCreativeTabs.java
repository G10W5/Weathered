package com.weathered.common.registry;

import com.weathered.common.platform.WeatheredPlatform;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;

import java.util.function.Supplier;

public final class WeatheredCreativeTabs {
    public static Supplier<CreativeModeTab> WEATHERED_TAB;

    private WeatheredCreativeTabs() {
    }

    public static void register(WeatheredPlatform platform) {
        WEATHERED_TAB = platform.register(Registries.CREATIVE_MODE_TAB, "weathered_tab", () ->
                platform.createCreativeTab(
                        Component.translatable("itemGroup.weathered"),
                        () -> new ItemStack(WeatheredItems.WEATHER_VANE.get()),
                        output -> {
                            output.accept(new ItemStack(WeatheredItems.WEATHER_VANE.get()));
                            output.accept(new ItemStack(WeatheredItems.BAROMETER.get()));
                            output.accept(new ItemStack(WeatheredItems.COPPER_WIND_CHIMES.get()));
                            output.accept(new ItemStack(WeatheredItems.AMETHYST_WIND_CHIMES.get()));
                            output.accept(new ItemStack(WeatheredItems.IRON_WIND_CHIMES.get()));
                            output.accept(new ItemStack(WeatheredItems.STORM_GOGGLES.get()));
                        }
                )
        );
    }
}
