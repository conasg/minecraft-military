package com.conasg.modernwarfare.mc.client.thermal;

import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.fabricmc.loader.api.FabricLoader;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Zero-dependency soft bridge to Iris Shaders so {@link ThermalPostEffect} can access Iris's
 * pre-hand scene depth target ({@code depthtex2} / {@code noHand}). Comparing {@code depthtex0}
 * against {@code depthtex2} inside Iris's compressed hand depth band ({@code m22=0.125, m32=0.4375})
 * isolates the player's first-person arms and held items with 100% pixel accuracy (including
 * shader-driven hand sway) while never misclassifying close grass blades or block hover outlines.
 */
final class ThermalIrisBridge {

    @Nullable
    private static final Method IS_PACK_IN_USE;
    @Nullable
    private static final Method GET_PIPELINE_MANAGER;
    @Nullable
    private static final Method GET_PIPELINE_NULLABLE;
    @Nullable
    private static final Class<?> IRIS_PIPELINE_CLASS;
    @Nullable
    private static final Field RENDER_TARGETS_FIELD;
    @Nullable
    private static final Method GET_DEPTH_TEXTURE_VIEW;

    static {
        Method isPack = null;
        Method getPm = null;
        Method getPipe = null;
        Class<?> irisPipeCls = null;
        Field rtField = null;
        Method getDepthView = null;

        if (FabricLoader.getInstance().isModLoaded("iris")) {
            try {
                Class<?> irisCls = Class.forName("net.irisshaders.iris.Iris");
                isPack = irisCls.getMethod("isPackInUseQuick");
                getPm = irisCls.getMethod("getPipelineManager");

                Class<?> pmCls = Class.forName("net.irisshaders.iris.pipeline.PipelineManager");
                getPipe = pmCls.getMethod("getPipelineNullable");

                irisPipeCls = Class.forName("net.irisshaders.iris.pipeline.IrisRenderingPipeline");
                rtField = irisPipeCls.getDeclaredField("renderTargets");
                rtField.setAccessible(true);

                Class<?> rtCls = Class.forName("net.irisshaders.iris.targets.RenderTargets");
                getDepthView = rtCls.getMethod("getDepthTextureView", int.class);
            } catch (Throwable ignored) {
                // Keep whatever subset resolved cleanly (e.g. IS_PACK_IN_USE even if internals changed)
                irisPipeCls = null;
                rtField = null;
                getDepthView = null;
            }
        }
        IS_PACK_IN_USE = isPack;
        GET_PIPELINE_MANAGER = getPm;
        GET_PIPELINE_NULLABLE = getPipe;
        IRIS_PIPELINE_CLASS = irisPipeCls;
        RENDER_TARGETS_FIELD = rtField;
        GET_DEPTH_TEXTURE_VIEW = getDepthView;
    }

    private ThermalIrisBridge() {
    }

    static boolean isShaderPackInUse() {
        if (IS_PACK_IN_USE == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(IS_PACK_IN_USE.invoke(null));
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Returns Iris's pre-hand depth texture view ({@code depthtex2}) if an Iris shaderpack is
     * currently active and the target is valid and matches {@code (expectedWidth, expectedHeight)},
     * or {@code null} otherwise.
     */
    @Nullable
    static GpuTextureView getNoHandDepthView(int expectedWidth, int expectedHeight) {
        if (!isShaderPackInUse()
                || GET_PIPELINE_MANAGER == null
                || GET_PIPELINE_NULLABLE == null
                || IRIS_PIPELINE_CLASS == null
                || RENDER_TARGETS_FIELD == null
                || GET_DEPTH_TEXTURE_VIEW == null) {
            return null;
        }
        try {
            Object pm = GET_PIPELINE_MANAGER.invoke(null);
            if (pm == null) {
                return null;
            }
            Object pipeline = GET_PIPELINE_NULLABLE.invoke(pm);
            if (pipeline == null || !IRIS_PIPELINE_CLASS.isInstance(pipeline)) {
                return null;
            }
            Object renderTargets = RENDER_TARGETS_FIELD.get(pipeline);
            if (renderTargets == null) {
                return null;
            }
            Object viewObj = GET_DEPTH_TEXTURE_VIEW.invoke(renderTargets, 2);
            if (!(viewObj instanceof GpuTextureView view) || view.isClosed()) {
                return null;
            }
            GpuTexture tex = view.texture();
            if (tex.isClosed()
                    || (tex.usage() & GpuTexture.USAGE_TEXTURE_BINDING) == 0
                    || view.getWidth(0) != expectedWidth
                    || view.getHeight(0) != expectedHeight) {
                return null;
            }
            return view;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
