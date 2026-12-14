package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.ModernWarfare;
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

/** Custom RenderPearl pipeline and render type for the bomber CCIP sight. */
public final class ModernWarfareRenderTypes {

    private static final Identifier LEASH_SHADER = Identifier.withDefaultNamespace("core/rendertype_leash");

    public static final RenderPipeline BOMB_SIGHT_PIPELINE = RenderPipelines.register(
            RenderPipeline.builder()
                    .withLocation(ModernWarfare.id("pipeline/bomb_sight"))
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

    public static final RenderType BOMB_SIGHT = RenderType.create("modern_warfare_bomb_sight",
            RenderSetup.builder(BOMB_SIGHT_PIPELINE)
                    .useLightmap()
                    .createRenderSetup());

    private ModernWarfareRenderTypes() {
    }

    public static void register() {
        // Static initializers register the pipelines with RenderPipelines.
    }
}
