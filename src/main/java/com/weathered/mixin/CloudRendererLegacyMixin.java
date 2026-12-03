package com.weathered.mixin;

import com.weathered.client.ShaderCompat;
import net.minecraft.client.renderer.CloudRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Removes vanilla flat blocky clouds on Minecraft 26.1.2 and 26.2 so Weathered's volumetric clouds replace them.
 */
@Mixin(CloudRenderer.class)
public abstract class CloudRendererLegacyMixin {
    @Inject(
            method = "render(ILnet/minecraft/client/CloudStatus;FILnet/minecraft/world/phys/Vec3;JF)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void weathered$cancelVanillaCloudsLegacy(CallbackInfo ci) {
        if (ShaderCompat.shouldSuppressVanillaClouds()) {
            ci.cancel();
        }
    }
}
