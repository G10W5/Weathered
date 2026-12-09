package com.weathered.common.registry;

import com.weathered.common.block.BarometerBlock;
import com.weathered.common.block.WeatherVaneBlock;
import com.weathered.common.block.WindChimesBlock;
import com.weathered.common.compat.WeatheredVersionCompat;
import com.weathered.common.platform.WeatheredPlatform;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

import java.util.function.Function;
import java.util.function.Supplier;

public final class WeatheredBlocks {
    public static Supplier<Block> WEATHER_VANE;
    public static Supplier<Block> BAROMETER;
    public static Supplier<Block> COPPER_WIND_CHIMES;
    public static Supplier<Block> AMETHYST_WIND_CHIMES;
    public static Supplier<Block> IRON_WIND_CHIMES;

    private WeatheredBlocks() {
    }

    public static void register(WeatheredPlatform platform) {
        WEATHER_VANE = registerBlock(platform, "weather_vane", WeatherVaneBlock::new,
                WeatheredVersionCompat.withBlockSound(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_ORANGE).strength(2.5f, 4.0f).noOcclusion(), "COPPER"));
        BAROMETER = registerBlock(platform, "barometer", BarometerBlock::new,
                WeatheredVersionCompat.withBlockSound(BlockBehaviour.Properties.of().mapColor(MapColor.GOLD).strength(2.0f, 3.0f).noOcclusion(), "COPPER"));
        COPPER_WIND_CHIMES = registerBlock(platform, "copper_wind_chimes",
                props -> new WindChimesBlock(WindChimesBlock.MaterialKind.COPPER, props),
                WeatheredVersionCompat.withBlockSound(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_ORANGE).strength(1.2f).noOcclusion(), "COPPER"));
        AMETHYST_WIND_CHIMES = registerBlock(platform, "amethyst_wind_chimes",
                props -> new WindChimesBlock(WindChimesBlock.MaterialKind.AMETHYST, props),
                WeatheredVersionCompat.withBlockSound(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE).strength(1.2f).noOcclusion(), "AMETHYST"));
        IRON_WIND_CHIMES = registerBlock(platform, "iron_wind_chimes",
                props -> new WindChimesBlock(WindChimesBlock.MaterialKind.IRON, props),
                WeatheredVersionCompat.withBlockSound(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(1.5f).noOcclusion(), "IRON"));
    }

    private static Supplier<Block> registerBlock(
            WeatheredPlatform platform,
            String name,
            Function<BlockBehaviour.Properties, Block> factory,
            BlockBehaviour.Properties props
    ) {
        ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("weathered", name));
        return platform.register(Registries.BLOCK, name, () -> factory.apply(props.setId(key)));
    }
}
