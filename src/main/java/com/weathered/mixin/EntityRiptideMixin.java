package com.weathered.mixin;

import com.weathered.common.config.WeatheredConfig;
import com.weathered.common.gameplay.ShelterDetector;
import com.weathered.common.weather.WeatherAccess;
import com.weathered.common.weather.WeatherSample;
import com.weathered.common.weather.WeatherType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Allows Riptide tridents (and rain moisture checks) to function inside localized Downpours.
 */
@Mixin(Entity.class)
public abstract class EntityRiptideMixin {
    @Shadow
    public abstract Level level();

    @Shadow
    public abstract BlockPos blockPosition();

    @Shadow
    public abstract double getX();

    @Shadow
    public abstract double getY();

    @Shadow
    public abstract double getZ();

    @Inject(method = "isInWaterOrRain", at = @At("RETURN"), cancellable = true)
    private void weathered$allowLocalizedDownpourRain(CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValue() || !WeatheredConfig.get().enabled) {
            return;
        }
        if ((Object) this instanceof Player) {
            Level lvl = this.level();
            WeatherSample sample = WeatherAccess.sample(lvl, this.getX(), this.getY(), this.getZ());
            if ((sample.type() == WeatherType.DOWNPOUR || sample.type() == WeatherType.HAILSTORM)
                    && sample.intensity() >= 0.30f
                    && ShelterDetector.isExposedToSkyWeather(lvl, this.blockPosition())) {
                cir.setReturnValue(true);
            }
        }
    }
}
