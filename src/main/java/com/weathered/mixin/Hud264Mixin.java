package com.weathered.mixin;

import com.weathered.client.ClientVersionCompat;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws a subtle violet edge-of-screen static flash when an Ender Storm arc discharges nearby (MC 26.4+ Hud).
 */
@Mixin(targets = "net.minecraft.client.gui.Hud")
public abstract class Hud264Mixin {
    @Inject(
            method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V",
            at = @At("TAIL")
    )
    private void weathered$renderEnderStormStatic264(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        ClientVersionCompat.renderEnderStormStaticOverlay(graphics);
    }
}
