package com.weathered.common.block;

import com.weathered.common.registry.WeatheredBlockEntities;
import com.weathered.common.weather.WeatherAccess;
import com.weathered.common.weather.WeatherSample;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Tracks local wind angle smoothly for rendering and exposes storm severity to comparators.
 */
public class WeatherVaneBlockEntity extends BlockEntity {
    private float currentAngleRad = 0.0f;
    private float prevAngleRad = 0.0f;
    private int signal = 0;

    public WeatherVaneBlockEntity(BlockPos pos, BlockState state) {
        super(WeatheredBlockEntities.WEATHER_VANE.get(), pos, state);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, WeatherVaneBlockEntity vane) {
        WeatherSample sample = WeatherAccess.sample(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        if (level.isClientSide()) {
            vane.prevAngleRad = vane.currentAngleRad;
            float flutter = (float) Math.sin(level.getGameTime() * 0.22 + pos.getX() * 0.7) * Math.min(0.25f, sample.windSpeed() * 0.12f);
            float target = sample.windAngleRad() + flutter;
            float diff = wrapAngle(target - vane.currentAngleRad);
            vane.currentAngleRad += diff * 0.18f;
        } else if (level.getGameTime() % 10 == 0) {
            float severity = Math.max(sample.intensity() * sample.type().severity(), Math.min(0.6f, sample.windSpeed() * 0.35f));
            int nextSignal = Math.max(0, Math.min(15, Math.round(severity * 15.0f)));
            if (nextSignal != vane.signal) {
                vane.signal = nextSignal;
                level.updateNeighbourForOutputSignal(pos, state.getBlock());
            }
        }
    }

    public float interpolatedAngleRad(float partialTick) {
        return prevAngleRad + wrapAngle(currentAngleRad - prevAngleRad) * partialTick;
    }

    public int comparatorSignal() {
        return signal;
    }

    private static float wrapAngle(float a) {
        while (a > Math.PI) a -= (float) (Math.PI * 2.0);
        while (a < -Math.PI) a += (float) (Math.PI * 2.0);
        return a;
    }
}
