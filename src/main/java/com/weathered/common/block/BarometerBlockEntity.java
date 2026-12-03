package com.weathered.common.block;

import com.weathered.common.registry.WeatheredBlockEntities;
import com.weathered.common.weather.WeatherAccess;
import com.weathered.common.weather.WeatherSample;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Emits a comparator signal proportional to local barometric pressure drop for early storm automation.
 */
public class BarometerBlockEntity extends BlockEntity {
    private int signal = 0;

    public BarometerBlockEntity(BlockPos pos, BlockState state) {
        super(WeatheredBlockEntities.BAROMETER.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, BarometerBlockEntity baro) {
        if (level.getGameTime() % 15 != 0) {
            return;
        }
        WeatherSample sample = WeatherAccess.sample(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        // 1018 hPa -> 0, 990 hPa or falling rapidly -> up to 15
        float drop = Math.max(0.0f, 1015.0f - sample.pressureHpa()) + Math.max(0.0f, -sample.pressureTrendHpaPerMin() * 4.5f);
        int nextSignal = Math.max(0, Math.min(15, Math.round((drop / 24.0f) * 15.0f)));
        if (nextSignal != baro.signal) {
            baro.signal = nextSignal;
            level.updateNeighbourForOutputSignal(pos, state.getBlock());
        }
    }

    public int comparatorSignal() {
        return signal;
    }
}
