package com.weathered.client;

import net.minecraft.client.Camera;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.material.FogType;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Client-side cross-version compatibility bridge spanning Minecraft 26.1.2 through 26.4.
 */
public final class ClientVersionCompat {
    private static volatile Method cameraFogTypeMethod;
    private static volatile boolean cameraFogMethodResolved = false;

    private ClientVersionCompat() {
    }

    public static FogType getCameraFogType(Camera camera) {
        if (camera == null) {
            return FogType.NONE;
        }
        if (!cameraFogMethodResolved) {
            Method resolved = null;
            try {
                resolved = Camera.class.getMethod("getFogType");
            } catch (NoSuchMethodException ignored) {
                try {
                    resolved = Camera.class.getMethod("getFluidInCamera");
                } catch (NoSuchMethodException ignored2) {
                }
            }
            cameraFogTypeMethod = resolved;
            cameraFogMethodResolved = true;
        }
        Method m = cameraFogTypeMethod;
        if (m != null) {
            try {
                Object res = m.invoke(camera);
                if (res instanceof FogType ft) {
                    return ft;
                }
            } catch (Throwable ignored) {
            }
        }
        return FogType.NONE;
    }

    public static <T extends BlockEntity, S extends BlockEntityRenderState> void registerBlockEntityRenderer(
            BlockEntityType<T> type,
            BlockEntityRendererProvider<T, S> provider
    ) {
        try {
            Method legacyReg = BlockEntityRenderers.class.getMethod(
                    "register",
                    BlockEntityType.class,
                    BlockEntityRendererProvider.class
            );
            legacyReg.invoke(null, type, provider);
            return;
        } catch (Throwable ignored) {
        }

        try {
            Class<?> clientRegistriesCls = Class.forName("net.minecraft.client.core.registries.BuiltInClientRegistries");
            Field f = clientRegistriesCls.getField("BLOCK_ENTITY_RENDERER");
            Object clientRegistry = f.get(null);
            Identifier id = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type);
            if (clientRegistry != null && id != null) {
                Method regMethod = Registry.class.getMethod("register", Registry.class, Identifier.class, Object.class);
                regMethod.invoke(null, clientRegistry, id, provider);
            }
        } catch (Throwable e) {
            throw new IllegalStateException("Failed to register BlockEntityRenderer for " + type, e);
        }
    }

    public static void renderEnderStormStaticOverlay(GuiGraphicsExtractor graphics) {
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
