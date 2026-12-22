package com.conasg.modernwarfare.mc.client.cctv;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.state.level.LevelRenderState;

/** Lets mods add to a camera feed exactly as they add to the main view. */
record FeedRenderContext(Minecraft mc, SubmitNodeCollector submitNodeCollector, PoseStack poseStack)
        implements LevelRenderContext {

    @Override
    public GameRenderer gameRenderer() {
        return mc.gameRenderer;
    }

    @Override
    public LevelRenderer levelRenderer() {
        return mc.levelRenderer;
    }

    @Override
    public LevelRenderState levelState() {
        return mc.gameRenderer.gameRenderState().levelRenderState;
    }

    @Override
    public ChunkSectionsToRender sectionsToRender() {
        throw new UnsupportedOperationException("A camera feed draws its own land");
    }
}
