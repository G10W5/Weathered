package com.weathered.mixin;

import com.weathered.common.config.WeatheredConfig;
import com.weathered.common.weather.WeatherAccess;
import com.weathered.common.weather.WeatherSample;
import com.weathered.common.weather.WeatherType;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Extends Ender Pearl throw distance during Abyssal Upwelling in The End.
 */
@Mixin(ThrownEnderpearl.class)
public abstract class ThrownEnderpearlMixin {
    @Unique
    private boolean weathered$boostChecked = false;

    @Inject(method = "tick", at = @At("HEAD"))
    private void weathered$boostInAbyssalUpwelling(CallbackInfo ci) {
        if (weathered$boostChecked) {
            return;
        }
        weathered$boostChecked = true;
        ThrownEnderpearl self = (ThrownEnderpearl) (Object) this;
        WeatheredConfig config = WeatheredConfig.get();
        if (!config.hazardsActive() || !config.enderPearlRangeBoost || self.level().isClientSide()) {
            return;
        }
        WeatherSample sample = WeatherAccess.sample(self.level(), self.getX(), self.getY(), self.getZ());
        if (sample.type() == WeatherType.ABYSSAL_UPWELLING && sample.intensity() > 0.2f) {
            Vec3 v = self.getDeltaMovement();
            double boost = 1.0 + 0.28 * sample.intensity();
            self.setDeltaMovement(v.x * boost, v.y * (1.0 + 0.14 * sample.intensity()), v.z * boost);
        }
    }
}
