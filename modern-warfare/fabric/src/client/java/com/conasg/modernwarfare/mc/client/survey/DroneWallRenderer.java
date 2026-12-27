package com.conasg.modernwarfare.mc.client.survey;

import com.conasg.modernengineering.mc.client.display.IrisRenderGuard;
import com.conasg.modernwarfare.core.cctv.ScreenGrid;
import com.conasg.modernwarfare.mc.client.cctv.CameraFeeds;
import com.conasg.modernwarfare.mc.client.cctv.CctvMonitorRenderer;
import com.conasg.modernwarfare.mc.client.cctv.StaticNoise;
import com.conasg.modernwarfare.mc.survey.DroneTerminalBlockEntity;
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

/** Draws a Recon Drone Monitor: the camera's picture if there is one, and {@link DroneWallPicture} over it. */
public final class DroneWallRenderer implements BlockEntityRenderer<DroneTerminalBlockEntity, DroneWallRenderer.State> {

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

    public DroneWallRenderer(BlockEntityRendererProvider.Context context) {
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
    public void extractRenderState(DroneTerminalBlockEntity terminal, State state, float partialTick, Vec3 viewer, @Nullable ModelFeatureRenderer.CrumblingOverlay crumbling) {
        BlockEntityRenderState.extractBase(terminal, state, crumbling);
        state.drawing = null;
        state.picture = null;
        if (!terminal.isMaster() || IrisRenderGuard.isShadowPass()) {
            return;
        }
        state.facing = terminal.getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        state.width = terminal.displayWidth();
        state.height = terminal.displayHeight();
        double clock = terminal.getLevel() == null ? 0 : terminal.getLevel().getGameTime() + partialTick;
        state.drawing = DroneWallPicture.CACHE.getOrRender(terminal, clock, false).textureId;
        SurveyPayloads.Shows shows = terminal.heard();
        state.live = shows != null && shows.picture() && terminal.isPowered() && !terminal.isDisrupted();
        SurveyPayloads.Pad pad = state.live ? DroneWallPicture.pad(shows) : null;
        if (pad != null) {
            pad.drone().ifPresent(drone -> state.picture = CameraFeeds.pictureFrom(drone.camera()));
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
