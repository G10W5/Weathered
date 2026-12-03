package com.weathered.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.weathered.common.block.WindChimesBlock;
import com.weathered.common.block.WindChimesBlockEntity;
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
 * Renders gently swaying hanging tubes beneath Wind Chimes blocks.
 */
public class WindChimesRenderer implements BlockEntityRenderer<WindChimesBlockEntity, WindChimesRenderer.State> {
    private static final Identifier WHITE_TEX = Identifier.fromNamespaceAndPath("weathered", "textures/misc/white.png");

    public static class State extends BlockEntityRenderState {
        public float swayRad;
        public WindChimesBlock.MaterialKind material = WindChimesBlock.MaterialKind.COPPER;
    }

    public WindChimesRenderer(BlockEntityRendererProvider.Context ctx) {
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(
            WindChimesBlockEntity chimes,
            State state,
            float partialTick,
            Vec3 cameraPos,
            @Nullable ModelFeatureRenderer.CrumblingOverlay crumblingOverlay
    ) {
        BlockEntityRenderState.extractBase(chimes, state, crumblingOverlay);
        state.swayRad = chimes.interpolatedSway(partialTick);
        if (chimes.getBlockState().getBlock() instanceof WindChimesBlock block) {
            state.material = block.material();
        }
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState cameraState) {
        poseStack.pushPose();
        poseStack.translate(0.5, 0.80, 0.5);
        poseStack.mulPose(new org.joml.Matrix4f().rotation(Axis.ZP.rotation(state.swayRad)));
        poseStack.mulPose(new org.joml.Matrix4f().rotation(Axis.XP.rotation(state.swayRad * 0.45f)));

        float r, g, b;
        switch (state.material) {
            case AMETHYST -> { r = 0.72f; g = 0.44f; b = 0.94f; }
            case IRON -> { r = 0.78f; g = 0.82f; b = 0.86f; }
            default -> { r = 0.84f; g = 0.48f; b = 0.30f; }
        }

        int light = state.lightCoords;
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(WHITE_TEX), (pose, vc) -> {
            float[][] offsets = {
                    {-0.11f, -0.52f, -0.06f},
                    {0.11f, -0.44f, -0.06f},
                    {-0.06f, -0.48f, 0.11f},
                    {0.08f, -0.56f, 0.09f}
            };
            for (float[] o : offsets) {
                drawTube(pose, vc, o[0], o[1], o[2], 0.028f, r, g, b, light);
            }
        });
        poseStack.popPose();
    }

    private static void drawTube(
            PoseStack.Pose pose, VertexConsumer vc,
            float cx, float yBottom, float cz, float halfW,
            float r, float g, float b, int light
    ) {
        float x0 = cx - halfW, x1 = cx + halfW;
        float z0 = cz - halfW, z1 = cz + halfW;
        float y0 = yBottom, y1 = 0.0f;
        quad(pose, vc, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0, 0, 1, r, g, b, 1.0f, light);
        quad(pose, vc, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, 0, 0, -1, r * 0.9f, g * 0.9f, b * 0.9f, 1.0f, light);
        quad(pose, vc, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1, 0, 0, r * 0.85f, g * 0.85f, b * 0.85f, 1.0f, light);
        quad(pose, vc, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, 1, 0, 0, r * 0.85f, g * 0.85f, b * 0.85f, 1.0f, light);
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
