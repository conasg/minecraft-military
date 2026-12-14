package com.conasg.modernengineering.mc.client;

import com.conasg.modernengineering.mc.ModernEngineering;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;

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

    private ModernEngineeringRenderTypes() {
    }

    public static void register() {
        // Static initializers register the pipelines with RenderPipelines.
    }
}
