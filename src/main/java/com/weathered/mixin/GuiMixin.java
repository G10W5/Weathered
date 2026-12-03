package com.weathered.mixin;

import com.weathered.client.ClientWeatherState;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws a subtle violet edge-of-screen static flash when an Ender Storm arc discharges nearby.
 */
@Mixin(Gui.class)
public abstract class GuiMixin {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void weathered$renderEnderStormStatic(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        float alpha = ClientWeatherState.staticOverlayAlpha();
        if (alpha <= 0.01f) {
            return;
        }
        int a = Math.min(120, Math.round(alpha * 255.0f));
        int color = (a << 24) | 0x9C42FF;
        int w = graphics.guiWidth();
        int h = graphics.guiHeight();
        int border = 10;
        graphics.fill(0, 0, w, border, color);
        graphics.fill(0, h - border, w, h, color);
        graphics.fill(0, border, border, h - border, color);
        graphics.fill(w - border, border, w, h - border, color);
    }
}
