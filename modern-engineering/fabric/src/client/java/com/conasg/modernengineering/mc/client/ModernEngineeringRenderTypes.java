package com.conasg.modernengineering.mc.client;

import com.conasg.modernengineering.mc.ModernEngineering;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;

/** Custom RenderPearl pipelines and RenderTypes for lit 3D cable tubes and x-ray circuit tracing. */
public final class ModernEngineeringRenderTypes {

    private static final Identifier LEASH_SHADER = Identifier.withDefaultNamespace("core/rendertype_leash");

    public static final RenderPipeline CABLE_PIPELINE = RenderPipelines.register(
            RenderPipeline.builder()
                    .withLocation(ModernEngineering.id("pipeline/cable"))
                    .withVertexShader(LEASH_SHADER)
                    .withFragmentShader(LEASH_SHADER)
                    .withBindGroupLayout(BindGroupLayouts.GLOBALS)
                    .withBindGroupLayout(BindGroupLayouts.PROJECTION)
                    .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
                    .withBindGroupLayout(BindGroupLayouts.FOG)
                    .withBindGroupLayout(BindGroupLayouts.SAMPLER2)
                    .withCull(false)
                    .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR_LIGHTMAP)
                    .withPrimitiveTopology(PrimitiveTopology.QUADS)
                    .withColorTargetState(ColorTargetState.DEFAULT)
                    .withDepthStencilState(DepthStencilState.DEFAULT)
                    .build());

    public static final RenderPipeline CABLE_XRAY_PIPELINE = RenderPipelines.register(
            RenderPipeline.builder()
                    .withLocation(ModernEngineering.id("pipeline/cable_xray"))
                    .withVertexShader(LEASH_SHADER)
                    .withFragmentShader(LEASH_SHADER)
                    .withBindGroupLayout(BindGroupLayouts.GLOBALS)
                    .withBindGroupLayout(BindGroupLayouts.PROJECTION)
                    .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
                    .withBindGroupLayout(BindGroupLayouts.FOG)
                    .withBindGroupLayout(BindGroupLayouts.SAMPLER2)
                    .withCull(false)
                    .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR_LIGHTMAP)
                    .withPrimitiveTopology(PrimitiveTopology.QUADS)
                    .withColorTargetState(ColorTargetState.DEFAULT)
                    .withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, false))
                    .build());

    public static final RenderType CABLE = RenderType.create("modern_engineering_cable",
            RenderSetup.builder(CABLE_PIPELINE)
                    .useLightmap()
                    .createRenderSetup());

    public static final RenderType CABLE_XRAY = RenderType.create("modern_engineering_cable_xray",
            RenderSetup.builder(CABLE_XRAY_PIPELINE)
                    .useLightmap()
                    .createRenderSetup());

    private static final Logger LOGGER = LoggerFactory.getLogger("ModernEngineeringRenderTypes");
    private static boolean irisRegistered;

    private ModernEngineeringRenderTypes() {
    }

    public static void register() {
        // Static initializers register the pipelines with RenderPipelines.
        registerIrisPipelines();
    }

    /**
     * Soft optional Iris Shaders integration (no hard compile/runtime dependency):
     * maps our POSITION_COLOR_LIGHTMAP leash-shader pipelines to IrisProgram.BASIC
     * (resolves to ShaderKey.LEASH) and shadows to IrisShadowProgram.SHADOW
     * (resolves to ShaderKey.SHADOW_LEASH) so Iris shaderpacks render cables instead of skipping them.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void registerIrisPipelines() {
        if (irisRegistered || !FabricLoader.getInstance().isModLoaded("iris")) {
            return;
        }
        irisRegistered = true;
        try {
            Class<?> apiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Object api = apiClass.getMethod("getInstance").invoke(null);
            Class<?> programClass = Class.forName("net.irisshaders.iris.api.v0.IrisProgram");
            Object basicProgram = Enum.valueOf((Class<Enum>) programClass, "BASIC");
            Method assignPipeline = apiClass.getMethod("assignPipeline", RenderPipeline.class, programClass);
            assignPipeline.invoke(api, CABLE_PIPELINE, basicProgram);
            assignPipeline.invoke(api, CABLE_XRAY_PIPELINE, basicProgram);

            try {
                Class<?> shadowProgramClass = Class.forName("net.irisshaders.iris.api.v0.IrisShadowProgram");
                Object shadowProgram = Enum.valueOf((Class<Enum>) shadowProgramClass, "SHADOW");
                Method assignShadow = apiClass.getMethod("assignPipelineShadow", RenderPipeline.class, shadowProgramClass);
                assignShadow.invoke(api, CABLE_PIPELINE, shadowProgram);
            } catch (ReflectiveOperationException ignored) {
                // Older Iris API revisions without assignPipelineShadow still render cables in main pass.
            }
        } catch (ReflectiveOperationException e) {
            LOGGER.warn("Failed to register Modern Engineering cable pipelines with Iris API", e);
        }
    }
}
