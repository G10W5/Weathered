package com.weathered.common.block;

import com.weathered.common.compat.CompatBridge;
import com.weathered.common.compat.WeatheredVersionCompat;
import com.weathered.common.registry.WeatheredBlockEntities;
import com.weathered.common.weather.WeatherAccess;
import com.weathered.common.weather.WeatherSample;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Brass/copper barometer block that forecasts approaching weather fronts and outputs pressure-drop redstone signals.
 */
public class BarometerBlock extends Block implements EntityBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape SHAPE = Block.box(3.0, 0.0, 3.0, 13.0, 12.0, 13.0);

    public BarometerBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (!level.isClientSide()) {
            WeatherSample sample = WeatherAccess.sample(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            sendForecast(player, sample);
            level.playSound(null, pos, WeatheredVersionCompat.resolveBlockStepSound("block.copper.step"), SoundSource.BLOCKS, 0.5f, 1.5f);
        }
        return InteractionResult.SUCCESS;
    }

    public static void sendForecast(Player player, WeatherSample sample) {
        String forecast;
        if (sample.pressureTrendHpaPerMin() <= -1.0f && sample.nearestCellType() != null) {
            forecast = "Storm front (" + sample.nearestCellType().displayName() + ") approaching!";
        } else if (sample.intensity() > 0.25f) {
            forecast = "Active: " + sample.type().displayName();
        } else if (sample.pressureTrendHpaPerMin() >= 0.4f) {
            forecast = "Clearing skies expected.";
        } else {
            forecast = "Conditions relatively calm.";
        }
        player.sendOverlayMessage(Component.literal(String.format(
                Locale.ROOT,
                "%.1f hPa (%s) | Wind %.1f %s | %s",
                sample.pressureHpa(), sample.pressureTrendLabel(), sample.windSpeed(), sample.compassDirection(), forecast
        )).withStyle(sample.pressureTrendHpaPerMin() <= -0.8f ? ChatFormatting.GOLD : ChatFormatting.AQUA));
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof BarometerBlockEntity baro) {
            return baro.comparatorSignal();
        }
        return 0;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BarometerBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : CompatBridge.createTickerHelper(type, WeatheredBlockEntities.BAROMETER.get(), BarometerBlockEntity::serverTick);
    }
}
