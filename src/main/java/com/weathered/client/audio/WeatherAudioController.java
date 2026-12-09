package com.weathered.client.audio;

import com.weathered.client.ClientWeatherState;
import com.weathered.common.compat.WeatheredVersionCompat;
import com.weathered.common.config.WeatheredConfig;
import com.weathered.common.weather.WeatherSample;
import com.weathered.common.weather.WeatherType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;

/**
 * Manages smooth looping wind, precipitation, and dimensional ambient audio layers.
 */
public final class WeatherAudioController {
    private static final SoundEvent SOUND_SOUL_VALLEY_LOOP = WeatheredVersionCompat.resolveSoundEvent("ambient.soul_sand_valley.loop");
    private static WeatherAmbientSound rainLayer;
    private static WeatherAmbientSound windLayer;
    private static WeatherAmbientSound voidDroneLayer;

    private WeatherAudioController() {
    }

    public static void clientTick(Minecraft mc) {
        if (mc.level == null || mc.getCameraEntity() == null || mc.isPaused() || !WeatheredConfig.get().enabled) {
            stopAll();
            return;
        }

        WeatherSample sample = ClientWeatherState.currentSample();
        SoundManager sm = mc.getSoundManager();
        WeatherType type = sample.type();
        float intensity = sample.intensity();

        // 1. Precipitation layer
        float targetRainVol = switch (type) {
            case DRIZZLE -> 0.25f * intensity;
            case DOWNPOUR -> 0.72f * intensity;
            case HAILSTORM -> 0.65f * intensity;
            default -> 0.0f;
        };
        float rainPitch = type == WeatherType.HAILSTORM ? 1.32f : (type == WeatherType.DRIZZLE ? 1.12f : 0.96f);
        rainLayer = updateLayer(sm, rainLayer, SoundEvents.WEATHER_RAIN_ABOVE, targetRainVol, rainPitch);

        // 2. Wind / storm roar layer
        float targetWindVol = 0.0f;
        float windPitch = 0.78f + Math.min(0.45f, sample.windSpeed() * 0.25f);
        if (sample.windSpeed() > 0.45f || type == WeatherType.BLIZZARD || type == WeatherType.SANDSTORM
                || type == WeatherType.GALE || type == WeatherType.SOUL_GALE || type == WeatherType.PYROCLASTIC_SQUALL) {
            targetWindVol = Math.min(0.68f, (sample.windSpeed() - 0.25f) * 0.42f + intensity * 0.25f);
        }
        windLayer = updateLayer(sm, windLayer, SoundEvents.ELYTRA_FLYING, Math.max(0.0f, targetWindVol), windPitch);

        // 3. End Voidlight Mist / Ender Storm deep ambient drone (intensifies when looking down into the Void)
        float targetVoidVol = 0.0f;
        float voidPitch = 0.65f;
        if (type == WeatherType.ABYSSAL_UPWELLING || type == WeatherType.ENDER_STORM) {
            Entity cam = mc.getCameraEntity();
            float lookDownFactor = Math.max(0.25f, Math.min(1.0f, (cam.getXRot() + 15.0f) / 75.0f));
            targetVoidVol = intensity * (type == WeatherType.ENDER_STORM ? 0.50f : 0.36f * lookDownFactor);
            voidPitch = type == WeatherType.ENDER_STORM ? 0.58f : 0.72f;
        }
        voidDroneLayer = updateLayer(sm, voidDroneLayer, SOUND_SOUL_VALLEY_LOOP, targetVoidVol, voidPitch);

        // 4. Surface-aware rain & hail patter
        SurfaceAcousticDetector.clientTick(mc, sample);
    }

    private static WeatherAmbientSound updateLayer(
            SoundManager sm,
            WeatherAmbientSound current,
            SoundEvent event,
            float targetVolume,
            float pitch
    ) {
        if (targetVolume > 0.01f) {
            if (current == null || current.isStopped() || !sm.isActive(current)) {
                current = new WeatherAmbientSound(event, pitch);
                current.setTarget(targetVolume, pitch);
                sm.play(current);
            } else {
                current.setTarget(targetVolume, pitch);
            }
        } else if (current != null) {
            current.fadeOutAndStop();
            if (current.isStopped()) {
                current = null;
            }
        }
        return current;
    }

    public static void stopAll() {
        if (rainLayer != null) {
            rainLayer.fadeOutAndStop();
            rainLayer = null;
        }
        if (windLayer != null) {
            windLayer.fadeOutAndStop();
            windLayer = null;
        }
        if (voidDroneLayer != null) {
            voidDroneLayer.fadeOutAndStop();
            voidDroneLayer = null;
        }
    }
}
