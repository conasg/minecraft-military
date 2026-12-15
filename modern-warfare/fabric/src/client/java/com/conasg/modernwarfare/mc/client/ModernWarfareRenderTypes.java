package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.ModernWarfare;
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

    private static final Logger LOGGER = LoggerFactory.getLogger("ModernWarfareRenderTypes");
    private static boolean irisRegistered;

    private ModernWarfareRenderTypes() {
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
        } catch (ReflectiveOperationException e) {
            LOGGER.warn("Failed to register Modern Warfare pipelines with Iris API", e);
        }
    }
}
