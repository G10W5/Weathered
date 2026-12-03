package com.weathered.common.weather;

import com.weathered.common.config.WeatheredConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import org.jetbrains.annotations.Nullable;

/**
 * Translates a physical {@link WeatherCell} and local biome/dimension context into a concrete {@link WeatherType}.
 */
public final class BiomeWeatherTranslator {
    private BiomeWeatherTranslator() {
    }

    public static WeatherType translate(
            @Nullable Level level,
            @Nullable BlockPos pos,
            @Nullable WeatherCell dominantCell,
            float localIntensity,
            float windSpeed
    ) {
        WeatheredConfig config = WeatheredConfig.get();
        if (!config.enabled || dominantCell == null || localIntensity < 0.04f) {
            return WeatherType.CLEAR;
        }

        if (dominantCell.explicitOverride() != null && dominantCell.explicitOverride() != WeatherType.CLEAR) {
            WeatherType ov = dominantCell.explicitOverride();
            return config.isWeatherEnabled(ov) ? ov : WeatherType.CLEAR;
        }

        if (level == null) {
            return pickEnabled(WeatherType.DOWNPOUR, config);
        }

        ResourceKey<Level> dim = level.dimension();
        if (dim == Level.NETHER) {
            if (!config.enableNetherWeather) {
                return WeatherType.CLEAR;
            }
            return translateNether(level, pos, dominantCell, localIntensity, config);
        }
        if (dim == Level.END) {
            if (!config.enableEndWeather) {
                return WeatherType.CLEAR;
            }
            return translateEnd(dominantCell, localIntensity, config);
        }

        if (!config.enableOverworldWeather) {
            return WeatherType.CLEAR;
        }
        return translateOverworld(level, pos, dominantCell, localIntensity, windSpeed, config);
    }

    private static WeatherType translateOverworld(
            Level level,
            @Nullable BlockPos pos,
            WeatherCell cell,
            float intensity,
            float windSpeed,
            WeatheredConfig config
    ) {
        if (cell.kind() == FrontKind.WIND_GALE || (windSpeed > 1.25f && cell.moisture() < 0.35f)) {
            return pickEnabled(WeatherType.GALE, config);
        }

        Holder<Biome> biomeHolder = pos != null ? level.getBiome(pos) : null;
        String biomePath = biomePath(biomeHolder);
        Biome biome = biomeHolder != null ? biomeHolder.value() : null;
        float baseTemp = biome != null ? biome.getBaseTemperature() : 0.7f;
        float effectiveTemp = baseTemp + cell.temperatureOffset();
        boolean hasPrecip = biome == null || biome.hasPrecipitation();
        boolean isSnowyBiome = effectiveTemp < 0.16f || (pos != null && biome != null && biome.coldEnoughToSnow(pos, level.getSeaLevel()));
        boolean isArid = !hasPrecip || effectiveTemp >= 1.5f
                || biomePath.contains("desert") || biomePath.contains("badlands") || biomePath.contains("mesa");
        boolean isMistyBiome = biomePath.contains("swamp") || biomePath.contains("mangrove")
                || biomePath.contains("pale_garden") || biomePath.contains("ocean")
                || (biomeHolder != null && (biomeHolder.is(BiomeTags.IS_FOREST) || biomeHolder.is(BiomeTags.IS_OCEAN)));

        if (cell.kind() == FrontKind.MIST_BANK || (isMistyBiome && cell.moisture() > 0.45f && intensity < 0.52f && !isArid)) {
            if (isArid) {
                return pickEnabled(WeatherType.SANDSTORM, config);
            }
            return pickEnabled(WeatherType.DENSE_FOG, config);
        }

        if (isArid) {
            if (cell.kind() == FrontKind.SEVERE_FRONT || intensity >= 0.42f || cell.moisture() < 0.45f) {
                return pickEnabled(WeatherType.SANDSTORM, config);
            }
            return pickEnabled(WeatherType.GALE, config);
        }

        if (isSnowyBiome) {
            if (cell.kind() == FrontKind.SEVERE_FRONT || intensity >= 0.48f) {
                return pickEnabled(WeatherType.BLIZZARD, config);
            }
            return pickEnabled(WeatherType.DRIZZLE, config);
        }

        // Temperate / Lush Overworld
        if (cell.kind() == FrontKind.SEVERE_FRONT) {
            if (intensity >= 0.65f && effectiveTemp < 0.85f && cell.temperatureOffset() < -0.10f) {
                return pickEnabled(WeatherType.HAILSTORM, config);
            }
            return pickEnabled(WeatherType.DOWNPOUR, config);
        }

        if (intensity >= 0.50f || cell.moisture() >= 0.62f) {
            return pickEnabled(WeatherType.DOWNPOUR, config);
        }
        return pickEnabled(WeatherType.DRIZZLE, config);
    }

    private static WeatherType translateNether(
            Level level,
            @Nullable BlockPos pos,
            WeatherCell cell,
            float intensity,
            WeatheredConfig config
    ) {
        String biomePath = pos != null ? biomePath(level.getBiome(pos)) : "";
        if (biomePath.contains("soul_sand_valley") || (cell.kind() == FrontKind.WIND_GALE && !biomePath.contains("crimson") && !biomePath.contains("warped"))) {
            return pickEnabled(WeatherType.SOUL_GALE, config);
        }
        if (biomePath.contains("crimson_forest") || biomePath.contains("warped_forest")) {
            if (cell.kind() == FrontKind.SEVERE_FRONT && intensity > 0.68f) {
                return pickEnabled(WeatherType.PYROCLASTIC_SQUALL, config);
            }
            return pickEnabled(WeatherType.BRIMSTONE_HAZE, config);
        }
        if (cell.kind() == FrontKind.SEVERE_FRONT || intensity >= 0.64f) {
            return pickEnabled(WeatherType.PYROCLASTIC_SQUALL, config);
        }
        if (cell.kind() == FrontKind.MIST_BANK) {
            return pickEnabled(WeatherType.BRIMSTONE_HAZE, config);
        }
        return pickEnabled(WeatherType.ASHFALL, config);
    }

    private static WeatherType translateEnd(WeatherCell cell, float intensity, WeatheredConfig config) {
        if (cell.kind() == FrontKind.SEVERE_FRONT) {
            return pickEnabled(WeatherType.ENDER_STORM, config);
        }
        if (cell.kind() == FrontKind.WIND_GALE) {
            return pickEnabled(WeatherType.VOID_UPDRAFT, config);
        }
        if (cell.kind() == FrontKind.DIMENSIONAL_SPECIAL) {
            return intensity >= 0.50f
                    ? pickEnabled(WeatherType.ABYSSAL_UPWELLING, config)
                    : pickEnabled(WeatherType.COSMIC_AURORA, config);
        }
        if (cell.kind() == FrontKind.MIST_BANK) {
            return pickEnabled(WeatherType.ABYSSAL_UPWELLING, config);
        }
        return pickEnabled(WeatherType.COSMIC_AURORA, config);
    }

    private static String biomePath(@Nullable Holder<Biome> holder) {
        if (holder == null) {
            return "";
        }
        return holder.unwrapKey().map(ResourceKey::identifier).map(Identifier::getPath).orElse("");
    }

    private static WeatherType pickEnabled(WeatherType preferred, WeatheredConfig config) {
        return config.isWeatherEnabled(preferred) ? preferred : WeatherType.CLEAR;
    }
}
