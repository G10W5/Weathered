package com.weathered.common.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.weathered.common.weather.WeatherType;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Persistent JSON configuration for Weathered.
 */
public final class WeatheredConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static volatile WeatheredConfig instance = new WeatheredConfig();

    // Master & Dimensions
    public boolean enabled = true;
    public boolean overrideVanillaGlobalWeather = true;
    public boolean enableOverworldWeather = true;
    public boolean enableNetherWeather = true;
    public boolean enableEndWeather = true;

    // Gameplay & Hazards
    public boolean pureVisualsMode = false;
    public boolean blizzardFreezing = true;
    public boolean hailDamage = true;
    public boolean hailSlushLayers = true;
    public boolean sandstormWindPush = true;
    public boolean sandstormVisibilityPenalty = true;
    public boolean pyroclasticIgnition = true;
    public boolean soulGalePush = true;
    public boolean elytraWindPhysics = true;
    public boolean boatWindPhysics = true;
    public boolean arrowWindDeflection = true;
    public boolean fogMobStealth = true;
    public boolean abyssalThermalLift = true;
    public boolean enderPearlRangeBoost = true;
    public boolean voidGravityShear = true;

    // Visuals & Audio
    public CloudMode cloudMode = CloudMode.AUTO;
    public boolean removeVanillaClouds = true;
    public int volumetricCloudQuality = 2; // 0=LOW, 1=MEDIUM, 2=HIGH
    public boolean enableCloudLightningFlashes = true;
    public float particleDensity = 1.0f;
    public float cloudDensity = 1.0f;
    public float fogIntensity = 1.0f;
    public float ambientVolume = 1.0f;
    public boolean enableAudioOcclusion = true;
    public boolean enableSurfaceRainAudio = true;

    // Simulation pacing
    public float frontFrequency = 1.0f;
    public int maxCellsPerDimension = 6;

    // Per-weather toggles
    public Map<String, Boolean> enabledWeatherTypes = createDefaultWeatherMap();

    public WeatheredConfig() {
    }

    private static Map<String, Boolean> createDefaultWeatherMap() {
        Map<String, Boolean> map = new LinkedHashMap<>();
        for (WeatherType type : WeatherType.values()) {
            if (type != WeatherType.CLEAR) {
                map.put(type.id(), Boolean.TRUE);
            }
        }
        return map;
    }

    public static WeatheredConfig get() {
        return instance;
    }

    public static void setForTests(WeatheredConfig config) {
        instance = config;
    }

    public static void load(Path configDir) {
        Path file = configDir.resolve("weathered.json");
        if (Files.exists(file)) {
            try (Reader reader = Files.newBufferedReader(file)) {
                WeatheredConfig loaded = GSON.fromJson(reader, WeatheredConfig.class);
                if (loaded != null) {
                    loaded.sanitize();
                    instance = loaded;
                    save(configDir);
                    return;
                }
            } catch (Exception ignored) {
                // Fall back to fresh defaults if corrupted
            }
        }
        instance = new WeatheredConfig();
        instance.sanitize();
        save(configDir);
    }

    public static void save(Path configDir) {
        try {
            Files.createDirectories(configDir);
            Path file = configDir.resolve("weathered.json");
            try (Writer writer = Files.newBufferedWriter(file)) {
                GSON.toJson(instance, writer);
            }
        } catch (IOException ignored) {
        }
    }

    public void resetDefaults() {
        WeatheredConfig fresh = new WeatheredConfig();
        this.enabled = fresh.enabled;
        this.overrideVanillaGlobalWeather = fresh.overrideVanillaGlobalWeather;
        this.enableOverworldWeather = fresh.enableOverworldWeather;
        this.enableNetherWeather = fresh.enableNetherWeather;
        this.enableEndWeather = fresh.enableEndWeather;
        this.pureVisualsMode = fresh.pureVisualsMode;
        this.blizzardFreezing = fresh.blizzardFreezing;
        this.hailDamage = fresh.hailDamage;
        this.hailSlushLayers = fresh.hailSlushLayers;
        this.sandstormWindPush = fresh.sandstormWindPush;
        this.sandstormVisibilityPenalty = fresh.sandstormVisibilityPenalty;
        this.pyroclasticIgnition = fresh.pyroclasticIgnition;
        this.soulGalePush = fresh.soulGalePush;
        this.elytraWindPhysics = fresh.elytraWindPhysics;
        this.boatWindPhysics = fresh.boatWindPhysics;
        this.arrowWindDeflection = fresh.arrowWindDeflection;
        this.fogMobStealth = fresh.fogMobStealth;
        this.abyssalThermalLift = fresh.abyssalThermalLift;
        this.enderPearlRangeBoost = fresh.enderPearlRangeBoost;
        this.voidGravityShear = fresh.voidGravityShear;
        this.cloudMode = fresh.cloudMode;
        this.removeVanillaClouds = fresh.removeVanillaClouds;
        this.volumetricCloudQuality = fresh.volumetricCloudQuality;
        this.enableCloudLightningFlashes = fresh.enableCloudLightningFlashes;
        this.particleDensity = fresh.particleDensity;
        this.cloudDensity = fresh.cloudDensity;
        this.fogIntensity = fresh.fogIntensity;
        this.ambientVolume = fresh.ambientVolume;
        this.enableAudioOcclusion = fresh.enableAudioOcclusion;
        this.enableSurfaceRainAudio = fresh.enableSurfaceRainAudio;
        this.frontFrequency = fresh.frontFrequency;
        this.maxCellsPerDimension = fresh.maxCellsPerDimension;
        this.enabledWeatherTypes = createDefaultWeatherMap();
    }

    public void sanitize() {
        if (cloudMode == null) {
            cloudMode = CloudMode.AUTO;
        }
        volumetricCloudQuality = Math.max(0, Math.min(2, volumetricCloudQuality));
        particleDensity = clamp(particleDensity, 0.0f, 2.0f);
        cloudDensity = clamp(cloudDensity, 0.0f, 2.0f);
        fogIntensity = clamp(fogIntensity, 0.0f, 1.5f);
        ambientVolume = clamp(ambientVolume, 0.0f, 1.5f);
        frontFrequency = clamp(frontFrequency, 0.25f, 2.0f);
        maxCellsPerDimension = Math.max(1, Math.min(24, maxCellsPerDimension));
        if (enabledWeatherTypes == null) {
            enabledWeatherTypes = createDefaultWeatherMap();
        } else {
            for (WeatherType type : WeatherType.values()) {
                if (type != WeatherType.CLEAR) {
                    enabledWeatherTypes.putIfAbsent(type.id(), Boolean.TRUE);
                }
            }
        }
    }

    public boolean isWeatherEnabled(WeatherType type) {
        if (!enabled) {
            return type == WeatherType.CLEAR;
        }
        if (type == WeatherType.CLEAR) {
            return true;
        }
        return enabledWeatherTypes.getOrDefault(type.id(), Boolean.TRUE);
    }

    public void setWeatherEnabled(WeatherType type, boolean value) {
        if (type != WeatherType.CLEAR) {
            enabledWeatherTypes.put(type.id(), value);
        }
    }

    public boolean hazardsActive() {
        return enabled && !pureVisualsMode;
    }

    private static float clamp(float value, float min, float max) {
        if (Float.isNaN(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }
}
