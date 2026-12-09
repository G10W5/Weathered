package com.weathered.mixin;

import com.weathered.client.ClientWeatherState;
import com.weathered.client.render.WeatherFogController;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hooks vanilla FogRenderer#setupFog cleanly so weather fog blends smoothly with vanilla and shaders.
 */
@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
    @Inject(
            method = "setupFog(Lnet/minecraft/client/Camera;ILnet/minecraft/client/DeltaTracker;FLnet/minecraft/client/multiplayer/ClientLevel;)Lnet/minecraft/client/renderer/fog/FogData;",
            at = @At("RETURN")
    )
    private void weathered$applyWeatherFog(
            Camera camera,
            int renderDistanceChunks,
            DeltaTracker deltaTracker,
            float darkenWorldAmount,
            ClientLevel level,
            CallbackInfoReturnable<FogData> cir
    ) {
        FogData data = cir.getReturnValue();
        if (data != null) {
            float partialTick = ClientWeatherState.resolveRenderPartialTick(Minecraft.getInstance());
            WeatherFogController.applyToFogData(camera, level, partialTick, data);
        }
    }
}
