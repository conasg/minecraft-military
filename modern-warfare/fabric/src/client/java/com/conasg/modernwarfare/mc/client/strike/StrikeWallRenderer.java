package com.conasg.modernwarfare.mc.client.strike;

import com.conasg.modernengineering.mc.client.display.IrisRenderGuard;
import com.conasg.modernwarfare.core.cctv.ScreenGrid;
import com.conasg.modernwarfare.mc.client.cctv.CameraFeeds;
import com.conasg.modernwarfare.mc.client.cctv.CctvMonitorRenderer;
import com.conasg.modernwarfare.mc.client.cctv.StaticNoise;
import com.conasg.modernwarfare.mc.strike.StrikeMonitorBlockEntity;
import com.conasg.modernwarfare.mc.strike.StrikePayloads;
import com.conasg.modernwarfare.mc.survey.SurveyPayloads;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Draws a Combat Drone Monitor: the camera's picture if there is one, and {@link StrikeWallPicture} over it. */
public final class StrikeWallRenderer implements BlockEntityRenderer<StrikeMonitorBlockEntity, StrikeWallRenderer.State> {

    private static final StaticNoise.Patch ALL = new StaticNoise.Patch(0, 0, 1, 1);

    public static final class State extends BlockEntityRenderState {
        Direction facing = Direction.NORTH;
        float width;
        float height;
        boolean live;
        @Nullable
        Identifier picture;
        @Nullable
        Identifier drawing;
    }

    public StrikeWallRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public boolean shouldRenderOffScreen() {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 96;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(StrikeMonitorBlockEntity monitor, State state, float partialTick, Vec3 viewer, @Nullable ModelFeatureRenderer.CrumblingOverlay crumbling) {
        BlockEntityRenderState.extractBase(monitor, state, crumbling);
        state.drawing = null;
        state.picture = null;
        if (!monitor.isMaster() || IrisRenderGuard.isShadowPass()) {
            return;
        }
        state.facing = monitor.getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        state.width = monitor.displayWidth();
        state.height = monitor.displayHeight();
        double clock = monitor.getLevel() == null ? 0 : monitor.getLevel().getGameTime() + partialTick;
        state.drawing = StrikeWallPicture.CACHE.getOrRender(monitor, clock, false).textureId;
        StrikePayloads.Shows shows = monitor.heard();
        StrikePayloads.Drone drone = shows == null || shows.view() == StrikePayloads.View.MAP ? null : StrikeWallPicture.shown(shows);
        state.live = drone != null && monitor.isPowered() && !monitor.isDisrupted();
        if (state.live) {
            state.picture = CameraFeeds.pictureFrom(shows.view() == StrikePayloads.View.NOSE ? SurveyPayloads.noseOf(drone.id()) : SurveyPayloads.cameraOf(drone.id()));
        }
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector out, CameraRenderState viewer) {
        if (state.drawing == null) {
            return;
        }
        pose.pushPose();
        CctvMonitorRenderer.toGlass(pose, state.facing, state.height);
        float w = state.width - 2 * CctvMonitorRenderer.BEZEL;
        float h = state.height - 2 * CctvMonitorRenderer.BEZEL;
        if (state.live && state.picture != null) {
            ScreenGrid.Area crop = ScreenGrid.crop(w / h);
            CctvMonitorRenderer.quad(out, pose, state.picture, 0, 0, w, h, 0, new StaticNoise.Patch((float) crop.x0(), 1f - (float) crop.y0(), (float) crop.x1(), 1f - (float) crop.y1()),
                    CctvMonitorRenderer.pictureShade());
        } else if (state.live) {
            CctvMonitorRenderer.quad(out, pose, StaticNoise.sheet(), 0, 0, w, h, 0, StaticNoise.patch(0, w / h), 110);
        }
        CctvMonitorRenderer.quad(out, pose, state.drawing, 0, 0, w, h, 2, ALL, 255);
        pose.popPose();
    }
}
