package com.weathered;

import com.weathered.common.config.CloudMode;
import com.weathered.common.config.WeatheredConfig;
import com.weathered.common.weather.FrontKind;
import com.weathered.common.weather.SimplexNoise2D;
import com.weathered.common.weather.WeatherCell;
import com.weathered.common.weather.WeatherEngine;
import com.weathered.common.weather.WeatherSample;
import com.weathered.common.weather.WeatherType;
import com.weathered.common.weather.WindField;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WeatherSimulationTest {

    @Test
    void simplexNoiseIsDeterministicAndBounded() {
        double a = SimplexNoise2D.fbm(42L, 12.34, -56.78, 3);
        double b = SimplexNoise2D.fbm(42L, 12.34, -56.78, 3);
        assertEquals(a, b, 1.0e-12);
        assertTrue(a >= -1.0 && a <= 1.0);
    }

    @Test
    void weatherCellLifecycleAndRadialFalloff() {
        WeatherCell cell = new WeatherCell(
                1, 0.0, 0.0, 1.0, 0.5, 200.0,
                0.9f, 0.8f, -0.2f, 15.0f,
                500, 2000, FrontKind.SEVERE_FRONT, WeatherType.DOWNPOUR
        );
        float center = cell.sampleAt(0.0, 0.0);
        float mid = cell.sampleAt(120.0, 0.0);
        float edge = cell.sampleAt(220.0, 0.0);

        assertTrue(center > mid);
        assertTrue(mid > edge);
        assertEquals(0.0f, edge, 1.0e-5f);

        cell.tick();
        assertEquals(1.0, cell.x(), 1.0e-6);
        assertEquals(0.5, cell.z(), 1.0e-6);
        assertEquals(501, cell.ageTicks());
    }

    @Test
    void windFieldAmplifiesInsideStormCell() {
        WeatherCell gale = new WeatherCell(
                2, 100.0, 100.0, 0.8, 0.0, 180.0,
                0.95f, 0.2f, 0.0f, 12.0f,
                600, 2000, FrontKind.WIND_GALE, WeatherType.GALE
        );
        WindField.WindVector calm = WindField.sample(1234L, 100.0, 100.0, 1000L, List.of());
        WindField.WindVector stormy = WindField.sample(1234L, 100.0, 100.0, 1000L, List.of(gale));
        assertTrue(stormy.speed() > calm.speed());
    }

    @Test
    void barometerDetectsFallingPressureAheadOfApproachingFront() {
        WeatheredConfig.setForTests(new WeatheredConfig());
        // Cell 300 blocks upwind moving at +0.5/tick -> arrives in ~600 ticks!
        WeatherCell approaching = new WeatherCell(
                3, -300.0, 0.0, 0.5, 0.0, 160.0,
                1.0f, 0.9f, -0.2f, 22.0f,
                600, 4000, FrontKind.SEVERE_FRONT, WeatherType.DOWNPOUR
        );
        WeatherSample sample = WeatherEngine.sampleOffline(999L, 0.0, 64.0, 0.0, 1000L, List.of(approaching));
        assertTrue(sample.pressureTrendHpaPerMin() < -0.5f,
                "Expected falling barometric trend as severe front approaches, got: " + sample.pressureTrendHpaPerMin());
    }

    @Test
    void configRoundTripPersistence(@TempDir Path tempDir) {
        WeatheredConfig cfg = new WeatheredConfig();
        cfg.pureVisualsMode = true;
        cfg.cloudMode = CloudMode.SHADER_HYBRID;
        cfg.removeVanillaClouds = true;
        cfg.volumetricCloudQuality = 1;
        cfg.enableCloudLightningFlashes = false;
        cfg.cloudDensity = 1.45f;
        cfg.setWeatherEnabled(WeatherType.HAILSTORM, false);
        WeatheredConfig.setForTests(cfg);
        WeatheredConfig.save(tempDir);

        WeatheredConfig.setForTests(new WeatheredConfig());
        WeatheredConfig.load(tempDir);
        WeatheredConfig reloaded = WeatheredConfig.get();

        assertTrue(reloaded.pureVisualsMode);
        assertEquals(CloudMode.SHADER_HYBRID, reloaded.cloudMode);
        assertTrue(reloaded.removeVanillaClouds);
        assertEquals(1, reloaded.volumetricCloudQuality);
        assertFalse(reloaded.enableCloudLightningFlashes);
        assertEquals(1.45f, reloaded.cloudDensity, 1.0e-4f);
        assertFalse(reloaded.isWeatherEnabled(WeatherType.HAILSTORM));
        assertTrue(reloaded.isWeatherEnabled(WeatherType.ABYSSAL_UPWELLING));
    }
}
