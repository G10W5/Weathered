package com.weathered.client.render;

import com.weathered.client.ClientVersionCompat;
import com.weathered.client.ClientWeatherState;
import com.weathered.common.config.WeatheredConfig;
import com.weathered.common.gameplay.StormGogglesHelper;
import com.weathered.common.weather.WeatherSample;
import com.weathered.common.weather.WeatherType;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;

/**
 * Smoothly modulates vanilla {@link FogData} for localized weather fronts and high-altitude
 * volumetric cloud immersion without breaking Iris / modern shaderpacks.
 */
public final class WeatherFogController {
    private static float smoothedBlend = 0.0f;
    private static float smoothedCloudMist = 0.0f;
    private static float smoothedR = 0.5f;
    private static float smoothedG = 0.55f;
    private static float smoothedB = 0.62f;

    private WeatherFogController() {
    }

    public static void applyToFogData(Camera camera, ClientLevel level, float partialTick, FogData fogData) {
        WeatheredConfig config = WeatheredConfig.get();
        if (!config.enabled || config.fogIntensity <= 0.01f || level == null || fogData == null) {
            smoothedBlend = Math.max(0.0f, smoothedBlend - 0.04f);
            smoothedCloudMist = Math.max(0.0f, smoothedCloudMist - 0.05f);
            return;
        }
        // Never override underwater/lava/powder-snow fog
        if (ClientVersionCompat.getCameraFogType(camera) != FogType.NONE) {
            return;
        }

        double camY = camera.position().y;
        WeatherSample sample = ClientWeatherState.sampleAt(
                level,
                camera.position().x,
                camY,
                camera.position().z,
                partialTick
        );

        // Blend fog targets smoothly across active crossfading weather types so biome/front transitions never pop
        float totalWeight = 0.0f;
        float weightedFogDensity = 0.0f;
        float weightedR = 0.0f;
        float weightedG = 0.0f;
        float weightedB = 0.0f;
        float weightedEndTarget = 0.0f;
        WeatherType dominantType = sample.type();
        float maxW = 0.0f;
        for (WeatherType wt : WeatherType.values()) {
            if (wt == WeatherType.CLEAR) continue;
            float w = ClientWeatherState.interpolatedWeatherWeight(wt, partialTick);
            if (w <= 0.004f) continue;
            float fd = w * wt.fogDensity();
            weightedFogDensity += fd;
            weightedR += wt.fogR() * fd;
            weightedG += wt.fogG() * fd;
            weightedB += wt.fogB() * fd;
            float endDist = switch (wt) {
                case BLIZZARD -> 18.0f;
                case DENSE_FOG -> 20.0f;
                case SANDSTORM -> 22.0f;
                case BRIMSTONE_HAZE -> 24.0f;
                case PYROCLASTIC_SQUALL -> 30.0f;
                case DOWNPOUR, HAILSTORM, ENDER_STORM -> 42.0f;
                case SOUL_GALE, ASHFALL -> 44.0f;
                case ABYSSAL_UPWELLING -> 54.0f;
                default -> 88.0f;
            };
            weightedEndTarget += endDist * fd;
            totalWeight += fd;
            if (w > maxW) {
                maxW = w;
                dominantType = wt;
            }
        }

        WeatherType type = dominantType;
        float targetStrength = Math.min(1.0f, weightedFogDensity) * config.fogIntensity;

        // Storm Goggles or helmet reduces Sandstorm/Blizzard visibility penalty
        if ((type == WeatherType.SANDSTORM || type == WeatherType.BLIZZARD)
                && Minecraft.getInstance().getCameraEntity() instanceof LivingEntity living) {
            if (StormGogglesHelper.isWearingStormGoggles(living)) {
                targetStrength *= 0.35f;
            } else if (StormGogglesHelper.hasHelmetProtection(living)) {
                targetStrength *= 0.62f;
            }
        }

        // Shelter eases close-range weather fog when indoors
        float enclosure = ClientWeatherState.smoothedEnclosure();
        targetStrength *= (1.0f - enclosure * 0.25f);
        targetStrength = Math.max(0.0f, Math.min(1.0f, targetStrength));

        // High-altitude cloud-deck immersion mist when flying inside the Overworld cumulus/storm layer
        float targetCloudMist = 0.0f;
        if (level.dimension() == Level.OVERWORLD && camY >= 170.0 && camY <= 226.0 && config.cloudDensity > 0.05f) {
            float altitudeBand = 1.0f - (float) (Math.abs(camY - 196.0) / 30.0);
            targetCloudMist = Math.max(0.0f, altitudeBand) * sample.cloudCover() * 0.55f * config.fogIntensity;
        }

        boolean paused = Minecraft.getInstance().isPaused();
        if (!paused) {
            smoothedBlend += (targetStrength - smoothedBlend) * 0.06f;
            smoothedCloudMist += (targetCloudMist - smoothedCloudMist) * 0.08f;
        }

        if (smoothedBlend <= 0.004f && smoothedCloudMist <= 0.004f) {
            return;
        }

        // Modulate Overworld storm fog brightness by sky daylight
        float dayLight = 1.0f;
        if (level.dimension() == Level.OVERWORLD) {
            float skyDarken = Math.max(0.15f, Math.min(1.0f, 1.0f - (level.getSkyDarken() / 11.0f)));
            dayLight = 0.24f + 0.76f * skyDarken;
        }

        if (smoothedBlend > 0.004f) {
            float tr = (totalWeight > 0.001f ? (weightedR / totalWeight) : type.fogR()) * dayLight;
            float tg = (totalWeight > 0.001f ? (weightedG / totalWeight) : type.fogG()) * dayLight;
            float tb = (totalWeight > 0.001f ? (weightedB / totalWeight) : type.fogB()) * dayLight;
            if (!paused) {
                smoothedR += (tr - smoothedR) * 0.08f;
                smoothedG += (tg - smoothedG) * 0.08f;
                smoothedB += (tb - smoothedB) * 0.08f;
            }

            if (fogData.color != null) {
                float colorMix = Math.min(0.92f, smoothedBlend * 0.96f);
                // Ensure FogColor.a is non-zero in dimensions like The End so fog actually renders!
                float targetAlpha = Math.max(fogData.color.w, Math.min(1.0f, smoothedBlend * 1.25f));
                fogData.color.set(
                        lerp(fogData.color.x, smoothedR, colorMix),
                        lerp(fogData.color.y, smoothedG, colorMix),
                        lerp(fogData.color.z, smoothedB, colorMix),
                        targetAlpha
                );
            }

            // Clamp clear-air baseline (vanilla environmentalEnd is 1024+ in clear sky / End!) so dense fog truly thickens
            float baseEnd = Math.min(fogData.environmentalEnd, Math.max(fogData.renderDistanceEnd, 140.0f));
            float targetEndDist = totalWeight > 0.001f ? (weightedEndTarget / totalWeight) : 64.0f;
            float fogCurve = (float) Math.pow(Math.min(1.0f, smoothedBlend * 1.15f), 0.52);
            float desiredEnd = lerp(baseEnd, targetEndDist, fogCurve);
            float desiredStart = Math.max(0.5f, desiredEnd * 0.12f);

            fogData.environmentalStart = Math.min(fogData.environmentalStart, desiredStart);
            fogData.environmentalEnd = Math.min(fogData.environmentalEnd, desiredEnd);
            fogData.renderDistanceStart = Math.min(fogData.renderDistanceStart, desiredStart);
            fogData.renderDistanceEnd = Math.min(fogData.renderDistanceEnd, desiredEnd * 1.15f);
            fogData.skyEnd = Math.min(fogData.skyEnd, Math.max(desiredEnd * 1.35f, 36.0f));
            fogData.cloudEnd = Math.min(fogData.cloudEnd, Math.max(desiredEnd * 2.2f, 96.0f));
        }

        // Apply airy cloud-interior haze when gliding inside clouds
        if (smoothedCloudMist > 0.004f) {
            float cloudEnd = lerp(fogData.environmentalEnd, 42.0f, smoothedCloudMist);
            fogData.environmentalStart = Math.min(fogData.environmentalStart, 4.0f);
            fogData.environmentalEnd = Math.min(fogData.environmentalEnd, cloudEnd);
            if (fogData.color != null) {
                float cLum = 0.86f * dayLight;
                fogData.color.set(
                        lerp(fogData.color.x, cLum, smoothedCloudMist * 0.55f),
                        lerp(fogData.color.y, cLum * 1.02f, smoothedCloudMist * 0.55f),
                        lerp(fogData.color.z, Math.min(1.0f, cLum * 1.06f), smoothedCloudMist * 0.55f),
                        fogData.color.w
                );
            }
        }
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * Math.max(0.0f, Math.min(1.0f, t));
    }
}
