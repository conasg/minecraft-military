package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.ModernWarfare;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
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

/** Render types of our own: the bomber's CCIP sight, and glass that water shows through. */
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

    /**
     * As the game's own see-through entities, but it leaves no mark in the depth picture. The game draws water after these,
     * so with one there would be no water to see through a window.
     */
    private static final RenderPipeline GLASS_PIPELINE = RenderPipelines.register(
            RenderPipeline.builder(RenderPipelines.ENTITY_SNIPPET)
                    .withLocation(ModernWarfare.id("pipeline/glass"))
                    .withShaderDefine("ALPHA_CUTOUT", 0.1f)
                    .withBindGroupLayout(BindGroupLayouts.SAMPLER1)
                    .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
                    .withDepthStencilState(new DepthStencilState(DepthStencilState.DEFAULT.depthTest(), false))
                    .build());

    private static final Logger LOGGER = LoggerFactory.getLogger("ModernWarfareRenderTypes");
    private static boolean irisRegistered;

    private ModernWarfareRenderTypes() {
    }

    public static RenderType glass(Identifier texture) {
        return RenderType.create("modern_warfare_glass", RenderSetup.builder(GLASS_PIPELINE)
                .setOitPipelines(RenderPipelines.OIT_ENTITY_CULL)
                .withTexture("Sampler0", texture)
                .useLightmap()
                .useOverlay()
                .sortOnUpload()
                .createRenderSetup());
    }

    public static void register() {
        // Static initializers register the pipelines with RenderPipelines.
        registerIrisPipelines();
    }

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
            assignPipeline.invoke(api, BOMB_SIGHT_PIPELINE, basicProgram);
            assignPipeline.invoke(api, GLASS_PIPELINE, Enum.valueOf((Class<Enum>) programClass, "ENTITIES_TRANSLUCENT"));
        } catch (ReflectiveOperationException e) {
            LOGGER.warn("Failed to register Modern Warfare pipelines with Iris API", e);
        }
    }
}
