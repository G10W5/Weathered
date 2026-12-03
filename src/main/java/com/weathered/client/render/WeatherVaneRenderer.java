package com.weathered.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.weathered.common.block.WeatherVaneBlockEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Renders the rotating directional wind arrow atop the Weather Vane block.
 */
public class WeatherVaneRenderer implements BlockEntityRenderer<WeatherVaneBlockEntity, WeatherVaneRenderer.State> {
    private static final Identifier WHITE_TEX = Identifier.fromNamespaceAndPath("weathered", "textures/misc/white.png");

    public static class State extends BlockEntityRenderState {
        public float angleRad;
    }

    public WeatherVaneRenderer(BlockEntityRendererProvider.Context ctx) {
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(
            WeatherVaneBlockEntity vane,
            State state,
            float partialTick,
            Vec3 cameraPos,
            @Nullable ModelFeatureRenderer.CrumblingOverlay crumblingOverlay
    ) {
        BlockEntityRenderState.extractBase(vane, state, crumblingOverlay);
        state.angleRad = vane.interpolatedAngleRad(partialTick);
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState cameraState) {
        poseStack.pushPose();
        poseStack.translate(0.5, 0.88, 0.5);
        poseStack.mulPose(new org.joml.Matrix4f().rotation(Axis.YP.rotation(-state.angleRad)));

        int light = state.lightCoords;
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(WHITE_TEX), (pose, vc) -> {
            // Copper/gold arrow crossbar pointing +X (wind vector direction)
            drawBox(pose, vc, -0.34f, -0.025f, -0.025f, 0.36f, 0.025f, 0.025f, 0.85f, 0.55f, 0.24f, 1.0f, light);
            // Arrowhead tip at +X
            drawBox(pose, vc, 0.28f, -0.06f, -0.06f, 0.42f, 0.06f, 0.06f, 0.96f, 0.76f, 0.30f, 1.0f, light);
            // Tail fin at -X
            drawBox(pose, vc, -0.42f, -0.09f, -0.015f, -0.24f, 0.11f, 0.015f, 0.72f, 0.40f, 0.20f, 1.0f, light);
        });
        poseStack.popPose();
    }

    private static void drawBox(
            PoseStack.Pose pose, VertexConsumer vc,
            float x0, float y0, float z0, float x1, float y1, float z1,
            float r, float g, float b, float a, int light
    ) {
        quad(pose, vc, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0, 1, 0, r, g, b, a, light);
        quad(pose, vc, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, 0, -1, 0, r * 0.75f, g * 0.75f, b * 0.75f, a, light);
        quad(pose, vc, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0, 0, 1, r * 0.9f, g * 0.9f, b * 0.9f, a, light);
        quad(pose, vc, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, 0, 0, -1, r * 0.9f, g * 0.9f, b * 0.9f, a, light);
        quad(pose, vc, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1, 0, 0, r * 0.85f, g * 0.85f, b * 0.85f, a, light);
        quad(pose, vc, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, 1, 0, 0, r * 0.85f, g * 0.85f, b * 0.85f, a, light);
    }

    private static void quad(
            PoseStack.Pose pose, VertexConsumer vc,
            float x0, float y0, float z0, float x1, float y1, float z1,
            float x2, float y2, float z2, float x3, float y3, float z3,
            float nx, float ny, float nz, float r, float g, float b, float a, int light
    ) {
        vc.addVertex(pose, x0, y0, z0).setColor(r, g, b, a).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x1, y1, z1).setColor(r, g, b, a).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x2, y2, z2).setColor(r, g, b, a).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x3, y3, z3).setColor(r, g, b, a).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }
}
