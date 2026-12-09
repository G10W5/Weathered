package com.weathered.mixin;

import com.weathered.client.ShaderCompat;
import net.minecraft.client.renderer.CloudRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Removes vanilla flat blocky clouds on Minecraft 26.3+ (both standard and OIT passes)
 * so Weathered's volumetric clouds replace them cleanly.
 */
@Mixin(CloudRenderer.class)
public abstract class CloudRenderer263Mixin {
    @Inject(
            method = "render(Lnet/minecraft/client/CloudStatus;Lcom/mojang/renderpearl/api/commands/RenderPass;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void weathered$cancelVanillaClouds263(CallbackInfo ci) {
        if (ShaderCompat.shouldSuppressVanillaClouds()) {
            ci.cancel();
        }
    }

    @Inject(
            method = "renderOit(Lnet/minecraft/client/CloudStatus;Lnet/minecraft/client/renderer/oit/OitStage;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Lnet/minecraft/client/renderer/oit/OitRenderPassProvider$Parameters;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void weathered$cancelVanillaCloudsOit263(CallbackInfo ci) {
        if (ShaderCompat.shouldSuppressVanillaClouds()) {
            ci.cancel();
        }
    }
}
