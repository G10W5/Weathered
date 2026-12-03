package com.weathered.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.weathered.client.render.DimensionalWeatherRenderer;
import com.weathered.client.render.LocalizedCloudRenderer;
import com.weathered.client.render.WeatherRenderTypes;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Renders Weathered clouds and 3D dimensional weather inside vanilla's {@code addWeatherPass}
 * (strictly inside Iris's post-deferred {@code RAIN_SNOW} / {@code gbuffers_weather} stage on MC 26.1.2 &amp; 26.2).
 * Conditionally enabled by {@link WeatheredMixinPlugin} only when {@code WeatherEffectRenderer.render(Vec3, WeatherRenderState)} exists.
 */
@Mixin(WeatherEffectRenderer.class)
public abstract class WeatherEffectRendererLegacyMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void weathered$renderInWeatherPass(Vec3 camPos, WeatherRenderState weatherState, CallbackInfo ci) {
        LevelRenderState renderState = WeatherRenderTypes.latestRenderState();
        if (renderState == null) {
            return;
        }
        PoseStack poseStack = new PoseStack();
        LocalizedCloudRenderer.renderImmediate(poseStack, renderState);
        DimensionalWeatherRenderer.renderImmediate(poseStack, renderState);
    }
}
