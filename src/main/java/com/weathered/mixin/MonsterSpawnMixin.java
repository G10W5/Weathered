package com.weathered.mixin;

import com.weathered.common.config.WeatheredConfig;
import com.weathered.common.weather.ServerWeatherManager;
import com.weathered.common.weather.WeatherSample;
import com.weathered.common.weather.WeatherType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.ServerLevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Suppresses daytime hostile mob spawning in gentle Drizzle / Sunshower fronts.
 */
@Mixin(Monster.class)
public abstract class MonsterSpawnMixin {
    @Inject(method = "checkMonsterSpawnRules", at = @At("RETURN"), cancellable = true)
    private static void weathered$suppressDaytimeDrizzleSpawns(
            EntityType<? extends Mob> type,
            ServerLevelAccessor levelAccessor,
            EntitySpawnReason spawnReason,
            BlockPos pos,
            RandomSource random,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (!cir.getReturnValue() || !WeatheredConfig.get().hazardsActive()) {
            return;
        }
        if (levelAccessor instanceof ServerLevel serverLevel && serverLevel.isBrightOutside() && serverLevel.canSeeSky(pos)) {
            WeatherSample sample = ServerWeatherManager.sampleAt(serverLevel, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
            if (sample.type() == WeatherType.DRIZZLE && sample.intensity() > 0.08f) {
                cir.setReturnValue(false);
            }
        }
    }
}
