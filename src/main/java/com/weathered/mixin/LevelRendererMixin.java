package com.weathered.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.weathered.client.render.DimensionalWeatherRenderer;
import com.weathered.client.render.LocalizedCloudRenderer;
import com.weathered.client.render.WeatherRenderTypes;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Captures the active {@link LevelRenderState} for the post-deferred weather pass on MC 26.1.2 &amp; 26.2
 * (enabling full Iris shaderpack support), and submits directly via {@link SubmitNodeCollector} on MC 26.3
 * where native OIT rendering is active.
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    @Inject(method = "submitEntities", at = @At("TAIL"))
    private void weathered$submitLocalizedWeatherGeometry(
            PoseStack poseStack,
            LevelRenderState renderState,
            SubmitNodeCollector collector,
            CallbackInfo ci
    ) {
        WeatherRenderTypes.setLatestRenderState(renderState);
        if (!WeatheredMixinPlugin.isWeatherPassMixinActive()) {
            LocalizedCloudRenderer.submit(poseStack, renderState, collector);
            DimensionalWeatherRenderer.submit(poseStack, renderState, collector);
        }
    }
}
