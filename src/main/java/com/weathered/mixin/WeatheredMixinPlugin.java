package com.weathered.mixin;

import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

import java.util.List;
import java.util.Set;

/**
 * Runtime bytecode-inspecting mixin config plugin enabling a single universal JAR to target
 * Minecraft 26.1.2, 26.2, and 26.3 cleanly without version mismatch warnings or crashes.
 */
public final class WeatheredMixinPlugin implements IMixinConfigPlugin {
    private static final String VISIBILITY_261_DESC = "(Lnet/minecraft/world/entity/Entity;)D";
    private static final String VISIBILITY_263_DESC = "(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Entity;)D";
    private static final String CLOUD_LEGACY_DESC = "(ILnet/minecraft/client/CloudStatus;FILnet/minecraft/world/phys/Vec3;JF)V";
    private static final String CLOUD_263_DESC = "(Lnet/minecraft/client/CloudStatus;Lcom/mojang/renderpearl/api/commands/RenderPass;)V";
    private static final String WEATHER_LEGACY_DESC = "(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/client/renderer/state/level/WeatherRenderState;)V";
    private static final String FOG_LEGACY_DESC = "(Lnet/minecraft/client/Camera;ILnet/minecraft/client/DeltaTracker;FLnet/minecraft/client/multiplayer/ClientLevel;)Lnet/minecraft/client/renderer/fog/FogData;";
    private static final String FOG_264_DESC = "(Lnet/minecraft/client/Camera;ILnet/minecraft/client/DeltaTracker;FLnet/minecraft/client/multiplayer/ClientLevel;Z)Lnet/minecraft/client/renderer/fog/FogData;";
    private static final String GUI_LEGACY_DESC = "(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V";
    private static final String HUD_264_DESC = "(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V";

    private static volatile boolean weatherPassMixinActive = false;

    public static boolean isWeatherPassMixinActive() {
        return weatherPassMixinActive;
    }

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.endsWith("LivingEntityVisibility261Mixin")) {
            return hasMethod(targetClassName, "getVisibilityPercent", VISIBILITY_261_DESC);
        }
        if (mixinClassName.endsWith("LivingEntityVisibility263Mixin")) {
            return hasMethod(targetClassName, "getVisibilityPercent", VISIBILITY_263_DESC);
        }
        if (mixinClassName.endsWith("CloudRendererLegacyMixin")) {
            return hasMethod(targetClassName, "render", CLOUD_LEGACY_DESC);
        }
        if (mixinClassName.endsWith("CloudRenderer263Mixin")) {
            return hasMethod(targetClassName, "render", CLOUD_263_DESC);
        }
        if (mixinClassName.endsWith("WeatherEffectRendererLegacyMixin")) {
            boolean matches = hasMethod(targetClassName, "render", WEATHER_LEGACY_DESC);
            if (matches) {
                weatherPassMixinActive = true;
            }
            return matches;
        }
        if (mixinClassName.endsWith("FogRendererMixin")) {
            return hasMethod(targetClassName, "setupFog", FOG_LEGACY_DESC);
        }
        if (mixinClassName.endsWith("FogRenderer264Mixin")) {
            return hasMethod(targetClassName, "setupFog", FOG_264_DESC);
        }
        if (mixinClassName.endsWith("GuiMixin")) {
            return hasMethod(targetClassName, "extractRenderState", GUI_LEGACY_DESC);
        }
        if (mixinClassName.endsWith("Hud264Mixin")) {
            return hasMethod(targetClassName, "extractRenderState", HUD_264_DESC);
        }
        return true;
    }

    private static boolean hasMethod(String className, String methodName, String descriptor) {
        try {
            ClassNode node = MixinService.getService().getBytecodeProvider().getClassNode(className);
            if (node == null || node.methods == null) {
                return false;
            }
            for (MethodNode m : node.methods) {
                if (methodName.equals(m.name) && descriptor.equals(m.desc)) {
                    return true;
                }
            }
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
