package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.vehicle.FallingTreeEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;

/** Draws a tree going over: its own blocks, turned about the edge of the trunk's foot. */
final class FallingTreeRenderer extends EntityRenderer<FallingTreeEntity, FallingTreeRenderer.State> {

    FallingTreeRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(FallingTreeEntity tree, State state, float partialTick) {
        super.extractRenderState(tree, state, partialTick);
        state.yaw = tree.getYRot();
        state.angle = (float) tree.angle(partialTick);
        state.pieces = tree.pieces();
        state.blocks.clear();
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        // All lit as the air above its foot: the light where each block was is the light of the hole it left
        BlockPos foot = tree.blockPosition().above();
        for (FallingTreeEntity.Piece piece : state.pieces) {
            MovingBlockRenderState block = new MovingBlockRenderState();
            block.randomSeedPos = foot.offset(piece.from());
            block.blockPos = foot;
            block.blockState = piece.state();
            block.biome = level.getBiome(foot);
            block.cardinalLighting = level.cardinalLighting();
            block.lightEngine = level.getLightEngine();
            state.blocks.add(block);
        }
    }

    @Override
    protected boolean affectedByCulling(FallingTreeEntity tree) {
        return false; // it reaches a long way from its foot
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        poseStack.pushPose();
        poseStack.rotate(Axis.YP.rotationDegrees(-state.yaw));
        poseStack.translate(0, 0, 0.5);
        poseStack.rotate(Axis.XP.rotation(state.angle));
        poseStack.translate(0, 0, -0.5);
        poseStack.rotate(Axis.YP.rotationDegrees(state.yaw));
        for (int i = 0; i < state.blocks.size(); i++) {
            BlockPos from = state.pieces.get(i).from();
            poseStack.pushPose();
            poseStack.translate(from.getX() - 0.5, from.getY(), from.getZ() - 0.5);
            collector.submitMovingBlock(poseStack, state.blocks.get(i), state.outlineColor);
            poseStack.popPose();
        }
        poseStack.popPose();
        super.submit(state, poseStack, collector, camera);
    }

    static final class State extends EntityRenderState {
        private float yaw;
        private float angle;
        private List<FallingTreeEntity.Piece> pieces = List.of();
        private final List<MovingBlockRenderState> blocks = new ArrayList<>();
    }
}
