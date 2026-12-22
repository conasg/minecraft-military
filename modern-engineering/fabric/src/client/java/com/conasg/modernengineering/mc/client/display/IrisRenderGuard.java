package com.conasg.modernengineering.mc.client.display;

import net.fabricmc.loader.api.FabricLoader;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * Zero-overhead soft bridge to Iris Shaders' {@code IrisApi.isRenderingShadowPass()}.
 * Allows glowing emissive CRT displays, HUD quads, and world-space VFX to skip directional
 * shadow-map passes when Iris is installed, with zero hard dependency on Iris.
 */
public final class IrisRenderGuard {

    private static final Object IRIS_API;
    private static final MethodHandle IS_SHADOW_PASS;
    private static final MethodHandle IS_SHADER_PACK_IN_USE;

    static {
        Object api = null;
        MethodHandle handle = null;
        MethodHandle packHandle = null;
        if (FabricLoader.getInstance().isModLoaded("iris")) {
            try {
                Class<?> apiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                api = apiClass.getMethod("getInstance").invoke(null);
                handle = MethodHandles.publicLookup().findVirtual(
                        apiClass, "isRenderingShadowPass", MethodType.methodType(boolean.class));
                packHandle = MethodHandles.publicLookup().findVirtual(
                        apiClass, "isShaderPackInUse", MethodType.methodType(boolean.class));
            } catch (Throwable ignored) {
                api = null;
                handle = null;
                packHandle = null;
            }
        }
        IRIS_API = api;
        IS_SHADOW_PASS = handle;
        IS_SHADER_PACK_IN_USE = packHandle;
    }

    private IrisRenderGuard() {}

    /** Returns {@code true} only when Iris is loaded and currently rendering its shadow-map pass. */
    public static boolean isShadowPass() {
        if (IS_SHADOW_PASS == null) {
            return false;
        }
        try {
            return (boolean) IS_SHADOW_PASS.invoke(IRIS_API);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Returns {@code true} when Iris is loaded and a shader pack is switched on. */
    public static boolean isShaderPackInUse() {
        if (IS_SHADER_PACK_IN_USE == null) {
            return false;
        }
        try {
            return (boolean) IS_SHADER_PACK_IN_USE.invoke(IRIS_API);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
