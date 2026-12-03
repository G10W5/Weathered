package com.weathered.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.weathered.client.ShaderCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * Cross-version (MC 26.1.2–26.3) RenderType selector &amp; immediate weather-pass drawer with full Iris shaderpack support.
 *
 * <ul>
 *   <li><b>Vanilla (no shaderpack)</b>: uses {@link RenderTypes#beaconBeam(Identifier, boolean)} ({@code translucent = true})
 *       for smooth 0→1 alpha feathering, zero {@code ALPHA_CUTOUT} discard, {@code depthWrite = false}, {@code depthTest = true},
 *       and hardware backface culling ({@code cull = true}).</li>
 *   <li><b>Iris shaderpack active</b>: uses a cached {@link RenderType} backed by
 *       {@code RenderPipelines.WEATHER_NO_DEPTH_WRITE}, which Iris maps directly to {@code gbuffers_weather}
 *       ({@code ShaderKey.WEATHER}) inside the post-deferred {@code RAIN_SNOW} pass so Complementary, BSL,
 *       Photon, Bliss, Sildurs, SEUS, and other deferred shaderpacks composite all weather cleanly over sky &amp; terrain.</li>
 *   <li><b>Immediate draw bridge</b>: transparently uses {@code Minecraft.renderBuffers().bufferSource()} on MC 26.1.2
 *       and {@code BufferBuilder + PreparedRenderType.drawFromBuffer} on MC 26.2 without any compile-time version coupling.</li>
 * </ul>
 */
public final class WeatherRenderTypes {
    private static final Map<Identifier, RenderType> SHADER_WEATHER_MAIN = new ConcurrentHashMap<>();
    private static final Map<Identifier, RenderType> SHADER_WEATHER_FABULOUS = new ConcurrentHashMap<>();

    @Nullable
    private static LevelRenderState latestRenderState;

    // Shader-pipeline RenderType creation reflection cache
    private static volatile boolean pipelineInit = false;
    private static boolean weatherPipelineAvailable = false;
    private static Object weatherNoDepthWritePipeline;
    private static Method renderSetupBuilderMethod;
    private static Method withTextureMethod;
    private static Method useLightmapMethod;
    private static Method sortOnUploadMethod;
    private static Method setOutputTargetMethod;
    private static Method createRenderSetupMethod;
    private static Method renderTypeCreateMethod;
    private static Object weatherOutputTarget;
    private static Method getWeatherTargetMethod;

    // Immediate drawing bridge cache (Mode 1 = MC 26.1.2 MultiBufferSource, Mode 2 = MC 26.2 PreparedRenderType)
    private static volatile int immediateMode = -1; // -1=uninit, 0=unsupported, 1=26.1.2 BufferSource, 2=26.2 PreparedRenderType
    // 26.1.2 handles
    private static Method mcRenderBuffersMethod;
    private static Method rbBufferSourceMethod;
    private static Method bsGetBufferMethod;
    private static Method bsEndBatchMethod;
    // 26.2 handles
    private static Object reusableByteBufferBuilder;
    private static Method bbbClearMethod;
    private static Constructor<?> bufferBuilderCtor;
    private static Method bbBuildMethod;
    private static Method rtFormatMethod;
    private static Method rtTopologyMethod;
    private static Method rtPrepareMethod;
    private static Method vfUploadImmediateVertexBufferMethod;
    private static Method meshVertexBufferMethod;
    private static Method meshDrawStateMethod;
    private static Method meshCloseMethod;
    private static Method drawStateIndexCountMethod;
    private static Method rsGetSequentialBufferMethod;
    private static Method seqGetBufferMethod;
    private static Method seqTypeMethod;
    private static Method prtDrawFromBufferMethod;

    private WeatherRenderTypes() {
    }

    public static void setLatestRenderState(@Nullable LevelRenderState state) {
        latestRenderState = state;
    }

    @Nullable
    public static LevelRenderState latestRenderState() {
        return latestRenderState;
    }

    /**
     * Returns true when using the Iris-compatible {@code WEATHER_NO_DEPTH_WRITE} pipeline (which has {@code cull = false}).
     * Callers should emit only 1 face per quad when true to avoid double alpha overdraw.
     */
    public static boolean isShaderWeatherPipelineActive() {
        if (!ShaderCompat.isShaderPackInUse()) {
            return false;
        }
        ensurePipelineInit();
        return weatherPipelineAvailable;
    }

    public static RenderType resolve(Identifier texture) {
        if (isShaderWeatherPipelineActive()) {
            boolean useWeatherTarget = isFabulousWeatherTargetPresent();
            Map<Identifier, RenderType> cache = useWeatherTarget ? SHADER_WEATHER_FABULOUS : SHADER_WEATHER_MAIN;
            RenderType rt = cache.computeIfAbsent(texture, tex -> createShaderWeatherRenderType(tex, useWeatherTarget));
            if (rt != null) {
                return rt;
            }
        }
        return RenderTypes.beaconBeam(texture, true);
    }

    /**
     * Immediately builds and draws geometry for {@code rt} inside {@code addWeatherPass} across MC 26.1.2 and 26.2.
     */
    public static void drawImmediate(RenderType rt, PoseStack.Pose pose, BiConsumer<PoseStack.Pose, VertexConsumer> drawer) {
        ensureImmediateInit();
        if (immediateMode == 1) {
            drawImmediate261(rt, pose, drawer);
        } else if (immediateMode == 2) {
            drawImmediate262(rt, pose, drawer);
        }
    }

    private static void drawImmediate261(RenderType rt, PoseStack.Pose pose, BiConsumer<PoseStack.Pose, VertexConsumer> drawer) {
        try {
            Object renderBuffers = mcRenderBuffersMethod.invoke(Minecraft.getInstance());
            Object bufferSource = rbBufferSourceMethod.invoke(renderBuffers);
            VertexConsumer vc = (VertexConsumer) bsGetBufferMethod.invoke(bufferSource, rt);
            drawer.accept(pose, vc);
            bsEndBatchMethod.invoke(bufferSource, rt);
        } catch (Throwable ignored) {
        }
    }

    private static void drawImmediate262(RenderType rt, PoseStack.Pose pose, BiConsumer<PoseStack.Pose, VertexConsumer> drawer) {
        Object mesh = null;
        try {
            Object topology = rtTopologyMethod.invoke(rt);
            Object format = rtFormatMethod.invoke(rt);
            VertexConsumer bb = (VertexConsumer) bufferBuilderCtor.newInstance(reusableByteBufferBuilder, topology, format);
            drawer.accept(pose, bb);
            mesh = bbBuildMethod.invoke(bb);
            if (mesh != null) {
                Object drawState = meshDrawStateMethod.invoke(mesh);
                int indexCount = (int) drawStateIndexCountMethod.invoke(drawState);
                if (indexCount > 0) {
                    ByteBuffer vBufData = (ByteBuffer) meshVertexBufferMethod.invoke(mesh);
                    Object gpuVtxBuf = vfUploadImmediateVertexBufferMethod.invoke(format, vBufData);
                    Object seqBuf = rsGetSequentialBufferMethod.invoke(null, topology);
                    Object gpuIdxBuf = seqGetBufferMethod.invoke(seqBuf, indexCount);
                    Object idxType = seqTypeMethod.invoke(seqBuf);
                    Object prepared = rtPrepareMethod.invoke(rt);
                    prtDrawFromBufferMethod.invoke(prepared, gpuVtxBuf, gpuIdxBuf, idxType, 0, 0, indexCount);
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (mesh != null) {
                try {
                    meshCloseMethod.invoke(mesh);
                } catch (Throwable ignored) {
                }
            }
            if (reusableByteBufferBuilder != null && bbbClearMethod != null) {
                try {
                    bbbClearMethod.invoke(reusableByteBufferBuilder);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static boolean isFabulousWeatherTargetPresent() {
        if (getWeatherTargetMethod == null) {
            return false;
        }
        try {
            Minecraft mc = Minecraft.getInstance();
            return mc.levelRenderer != null && getWeatherTargetMethod.invoke(mc.levelRenderer) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static RenderType createShaderWeatherRenderType(Identifier texture, boolean useWeatherTarget) {
        try {
            Object builder = renderSetupBuilderMethod.invoke(null, weatherNoDepthWritePipeline);
            builder = withTextureMethod.invoke(builder, "Sampler0", texture);
            builder = useLightmapMethod.invoke(builder);
            builder = sortOnUploadMethod.invoke(builder);
            if (useWeatherTarget && setOutputTargetMethod != null && weatherOutputTarget != null) {
                builder = setOutputTargetMethod.invoke(builder, weatherOutputTarget);
            }
            Object setup = createRenderSetupMethod.invoke(builder);
            String name = useWeatherTarget ? "weathered_shader_weather_fabulous" : "weathered_shader_weather";
            return (RenderType) renderTypeCreateMethod.invoke(null, name, setup);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void ensurePipelineInit() {
        if (pipelineInit) {
            return;
        }
        synchronized (WeatherRenderTypes.class) {
            if (pipelineInit) {
                return;
            }
            try {
                Class<?> pipelinesClass = Class.forName("net.minecraft.client.renderer.RenderPipelines");
                Field f = pipelinesClass.getField("WEATHER_NO_DEPTH_WRITE");
                weatherNoDepthWritePipeline = f.get(null);
                Class<?> pipelineType = f.getType();

                Class<?> setupClass = Class.forName("net.minecraft.client.renderer.rendertype.RenderSetup");
                Class<?> builderClass = Class.forName("net.minecraft.client.renderer.rendertype.RenderSetup$RenderSetupBuilder");

                renderSetupBuilderMethod = setupClass.getMethod("builder", pipelineType);
                withTextureMethod = builderClass.getMethod("withTexture", String.class, Identifier.class);
                useLightmapMethod = builderClass.getMethod("useLightmap");
                sortOnUploadMethod = builderClass.getMethod("sortOnUpload");
                createRenderSetupMethod = builderClass.getMethod("createRenderSetup");
                renderTypeCreateMethod = RenderType.class.getMethod("create", String.class, setupClass);

                try {
                    Class<?> outputTargetClass = Class.forName("net.minecraft.client.renderer.rendertype.OutputTarget");
                    weatherOutputTarget = outputTargetClass.getField("WEATHER_TARGET").get(null);
                    setOutputTargetMethod = builderClass.getMethod("setOutputTarget", outputTargetClass);
                    getWeatherTargetMethod = Class.forName("net.minecraft.client.renderer.LevelRenderer")
                            .getMethod("getWeatherTarget");
                } catch (Throwable ignored) {
                    weatherOutputTarget = null;
                    setOutputTargetMethod = null;
                    getWeatherTargetMethod = null;
                }

                weatherPipelineAvailable = (weatherNoDepthWritePipeline != null);
            } catch (Throwable ignored) {
                weatherPipelineAvailable = false;
            } finally {
                pipelineInit = true;
            }
        }
    }

    private static void ensureImmediateInit() {
        if (immediateMode >= 0) {
            return;
        }
        synchronized (WeatherRenderTypes.class) {
            if (immediateMode >= 0) {
                return;
            }
            // Try MC 26.1.2 path: Minecraft.renderBuffers().bufferSource()
            try {
                mcRenderBuffersMethod = Minecraft.class.getMethod("renderBuffers");
                Class<?> rbClass = mcRenderBuffersMethod.getReturnType();
                rbBufferSourceMethod = rbClass.getMethod("bufferSource");
                Class<?> bsClass = rbBufferSourceMethod.getReturnType();
                bsGetBufferMethod = bsClass.getMethod("getBuffer", RenderType.class);
                bsEndBatchMethod = bsClass.getMethod("endBatch", RenderType.class);
                immediateMode = 1;
                return;
            } catch (Throwable ignored) {
            }

            // Try MC 26.2 path: BufferBuilder + PreparedRenderType.drawFromBuffer
            try {
                rtPrepareMethod = RenderType.class.getMethod("prepare");
                rtFormatMethod = RenderType.class.getMethod("format");
                rtTopologyMethod = RenderType.class.getMethod("primitiveTopology");
                Class<?> prtClass = rtPrepareMethod.getReturnType();
                Class<?> vfClass = rtFormatMethod.getReturnType();
                Class<?> topoClass = rtTopologyMethod.getReturnType();

                Class<?> bbbClass = Class.forName("com.mojang.blaze3d.vertex.ByteBufferBuilder");
                reusableByteBufferBuilder = bbbClass.getConstructor(int.class).newInstance(262144);
                bbbClearMethod = bbbClass.getMethod("clear");

                Class<?> bbClass = Class.forName("com.mojang.blaze3d.vertex.BufferBuilder");
                bufferBuilderCtor = bbClass.getConstructor(bbbClass, topoClass, vfClass);
                bbBuildMethod = bbClass.getMethod("build");

                Class<?> meshClass = bbBuildMethod.getReturnType();
                meshVertexBufferMethod = meshClass.getMethod("vertexBuffer");
                meshDrawStateMethod = meshClass.getMethod("drawState");
                meshCloseMethod = meshClass.getMethod("close");
                drawStateIndexCountMethod = meshDrawStateMethod.getReturnType().getMethod("indexCount");

                vfUploadImmediateVertexBufferMethod = vfClass.getMethod("uploadImmediateVertexBuffer", ByteBuffer.class);

                Class<?> rsClass = Class.forName("com.mojang.blaze3d.systems.RenderSystem");
                rsGetSequentialBufferMethod = rsClass.getMethod("getSequentialBuffer", topoClass);
                Class<?> seqClass = rsGetSequentialBufferMethod.getReturnType();
                seqGetBufferMethod = seqClass.getMethod("getBuffer", int.class);
                seqTypeMethod = seqClass.getMethod("type");

                Class<?> gpuBufClass = seqGetBufferMethod.getReturnType();
                Class<?> idxTypeClass = seqTypeMethod.getReturnType();
                prtDrawFromBufferMethod = prtClass.getMethod("drawFromBuffer",
                        gpuBufClass, gpuBufClass, idxTypeClass, int.class, int.class, int.class);

                immediateMode = 2;
                return;
            } catch (Throwable ignored) {
            }

            immediateMode = 0;
        }
    }
}
