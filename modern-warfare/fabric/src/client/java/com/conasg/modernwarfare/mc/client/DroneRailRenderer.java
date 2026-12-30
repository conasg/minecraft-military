package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.DroneRailBlock;
import com.conasg.modernwarfare.mc.DroneRailBlockEntity;
import com.conasg.modernwarfare.mc.OwaDroneEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Draws the drone waiting on its rail, just as {@link OwaDroneRenderer} will draw it a moment after launch.
 * For the tick in which the server has both, they coincide.
 */
public final class DroneRailRenderer
        implements BlockEntityRenderer<DroneRailBlockEntity, DroneRailRenderer.RailRenderState> {

    private static final float PITCH = 45.0f;
    private static final double EYE_HEIGHT = 0.5;

    private final OwaDroneModel model = OwaDroneModel.load(Minecraft.getInstance().getResourceManager());

    public DroneRailRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public RailRenderState createRenderState() {
        return new RailRenderState();
    }

    @Override
    public void extractRenderState(DroneRailBlockEntity rail, RailRenderState state, float partialTick,
                                   Vec3 cameraPos, @Nullable ModelFeatureRenderer.CrumblingOverlay crumbling) {
        BlockEntityRenderState.extractBase(rail, state, crumbling);
        state.mounted = rail.getBlockState().getValue(DroneRailBlock.LOADED);
        state.yaw = rail.getBlockState().getValue(DroneRailBlock.FACING).toYRot();
        Vec3 mount = rail.mount();
        state.offset = mount.subtract(Vec3.atLowerCornerOf(rail.getBlockPos()));
        if (rail.getLevel() != null) {
            state.lightCoords = LightCoordsUtil.getLightCoords(rail.getLevel(), BlockPos.containing(mount.add(0.0, EYE_HEIGHT, 0.0)));
        }
    }

    @Override
    public void submit(RailRenderState state, PoseStack poseStack,
                       SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.mounted) {
            return;
        }
        poseStack.pushPose();
        poseStack.translate(state.offset.x, state.offset.y, state.offset.z);
        // The way the missile's yaw is measured differs from the game's: see applyVelocityOrientation.
        model.submit(poseStack, collector, -state.yaw, PITCH, OwaDroneEntity.PARKED_PROP, true, state.lightCoords);
        poseStack.popPose();
    }

    /** The drone reaches well outside the block. */
    @Override
    public boolean shouldRenderOffScreen() {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 192;
    }

    public static final class RailRenderState extends BlockEntityRenderState {
        private boolean mounted;
        private float yaw;
        private Vec3 offset = Vec3.ZERO;
    }
}
