package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.launch.SiloHatchBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Draws the swinging lid of a silo hatch. The frame is part of the block model. */
public final class SiloHatchRenderer
        implements BlockEntityRenderer<SiloHatchBlockEntity, SiloHatchRenderer.HatchRenderState> {

    /** Where the hinge runs, as in {@code build_launch_tubes.py}. */
    private static final float HINGE_Y = 0.13f;
    private static final float HINGE_Z = 0.43f;
    private static final float THICKNESS = 0.1875f;
    private static final float OPEN_DEGREES = 100.0f;

    private final RenderType renderType = RenderTypes.entityCutoutCull(ModernWarfare.id("textures/block/silo_hatch.png"));
    private final ObjEntityMesh lid = TurretMeshes.load("silo_hatch_lid");

    public SiloHatchRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public HatchRenderState createRenderState() {
        return new HatchRenderState();
    }

    @Override
    public void extractRenderState(SiloHatchBlockEntity hatch, HatchRenderState state, float partialTick,
                                   Vec3 cameraPos, @Nullable ModelFeatureRenderer.CrumblingOverlay crumbling) {
        BlockEntityRenderState.extractBase(hatch, state, crumbling);
        BlockState block = hatch.getBlockState();
        state.turn = 180.0f - block.getValue(TrapDoorBlock.FACING).toYRot();
        state.lift = block.getValue(TrapDoorBlock.HALF) == Half.TOP ? 1.0f - THICKNESS : 0.0f;
        state.angle = Mth.smoothstep(hatch.swing(partialTick)) * OPEN_DEGREES;
    }

    @Override
    public void submit(HatchRenderState state, PoseStack poseStack,
                       SubmitNodeCollector collector, CameraRenderState camera) {
        poseStack.pushPose();
        poseStack.translate(0.5f, state.lift, 0.5f);
        poseStack.rotate(Axis.YP.rotationDegrees(state.turn));
        poseStack.translate(0.0f, HINGE_Y, HINGE_Z);
        poseStack.rotate(Axis.XP.rotationDegrees(state.angle));
        lid.submit(poseStack, collector, renderType, state.lightCoords);
        poseStack.popPose();
    }

    @Override
    public int getViewDistance() {
        return 192;
    }

    public static final class HatchRenderState extends BlockEntityRenderState {
        private float turn;
        private float lift;
        private float angle;
    }
}
