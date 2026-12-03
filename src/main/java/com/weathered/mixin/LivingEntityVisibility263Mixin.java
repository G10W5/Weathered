package com.weathered.mixin;

import com.weathered.common.gameplay.LivingEntityVisibilityHelper;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Dense fog stealth mixin for Minecraft 26.3+ (selected at runtime by {@link WeatheredMixinPlugin}).
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityVisibility263Mixin {
    @Inject(method = "getVisibilityPercent(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Entity;)D", at = @At("RETURN"), cancellable = true)
    private void weathered$reduceVisibilityInFog263(CallbackInfoReturnable<Double> cir) {
        double adjusted = LivingEntityVisibilityHelper.adjustVisibility((LivingEntity) (Object) this, cir.getReturnValue());
        if (adjusted != cir.getReturnValue()) {
            cir.setReturnValue(adjusted);
        }
    }
}
