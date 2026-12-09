package com.weathered.common.item;

import com.weathered.common.block.BarometerBlock;
import com.weathered.common.compat.WeatheredVersionCompat;
import com.weathered.common.weather.WeatherAccess;
import com.weathered.common.weather.WeatherSample;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

/**
 * Handheld and placeable barometric pressure gauge for forecasting approaching storm fronts.
 */
public class BarometerItem extends BlockItem {
    public BarometerItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!level.isClientSide() && !player.isShiftKeyDown()) {
            WeatherSample sample = WeatherAccess.sample(level, player.getX(), player.getY(), player.getZ());
            BarometerBlock.sendForecast(player, sample);
            level.playSound(null, player.blockPosition(), WeatheredVersionCompat.resolveBlockStepSound("block.copper.step"), SoundSource.PLAYERS, 0.5f, 1.5f);
            return InteractionResult.SUCCESS;
        }
        return super.use(level, player, hand);
    }
}
