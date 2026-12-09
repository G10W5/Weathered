package com.weathered.mixin;

import com.weathered.client.ClientVersionCompat;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws a subtle violet edge-of-screen static flash when an Ender Storm arc discharges nearby (MC 26.1.2-26.3).
 */
@Mixin(Gui.class)
public abstract class GuiMixin {
    @Inject(
            method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V",
            at = @At("TAIL")
    )
    private void weathered$renderEnderStormStatic(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        ClientVersionCompat.renderEnderStormStaticOverlay(graphics);
    }
}
