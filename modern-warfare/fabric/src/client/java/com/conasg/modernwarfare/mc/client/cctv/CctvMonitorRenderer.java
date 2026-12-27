package com.conasg.modernwarfare.mc.client.cctv;

import com.conasg.modernengineering.mc.client.display.IrisRenderGuard;
import com.conasg.modernwarfare.core.cctv.ScreenGrid;
import com.conasg.modernwarfare.core.cctv.ScreenPlan;
import com.conasg.modernwarfare.mc.cctv.CctvMonitorBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Draws a CCTV screen: a grid of live pictures, with snow wherever a signal is not getting through. */
public final class CctvMonitorRenderer implements BlockEntityRenderer<CctvMonitorBlockEntity, CctvMonitorRenderer.State> {

    static final Component NO_SIGNAL = Component.translatable("cctv.modern_warfare.no_signal");
    private static final Component HINT = Component.translatable("cctv.modern_warfare.hint");

    public static final float BEZEL = 0.04f;
    private static final float GAP = 0.012f;
    /** Just in front of the glass, which is three sixteenths of a block from the wall. */
    private static final float GLASS_Z = -0.3085f;
    private static final float LAYER = 0.002f;
    private static final int BRIGHT = LightCoordsUtil.FULL_BRIGHT;
    /** Shader packs treat a bright screen as a lamp and bleach a full-colour picture, so hand it over darker. */
    private static final int SHADER_PACK_SHADE = 150;
    private static final int TEXT = 0xFFE8EEE8;
    private static final int TEXT_BACK = 0xA0000000;

    record Cell(ScreenGrid.Area area, String name, boolean live, @Nullable Identifier picture) {
    }

    public static final class State extends BlockEntityRenderState {
        boolean visible;
        boolean disrupted;
        boolean blank;
        Direction facing = Direction.NORTH;
        float width;
        float height;
        final List<Cell> cells = new ArrayList<>();
    }

    private final Font font;

    public CctvMonitorRenderer(BlockEntityRendererProvider.Context context) {
        font = context.font();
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
    public void extractRenderState(CctvMonitorBlockEntity screen, State state, float partialTick, Vec3 viewer,
                                   @Nullable ModelFeatureRenderer.CrumblingOverlay crumbling) {
        BlockEntityRenderState.extractBase(screen, state, crumbling);
        state.cells.clear();
        state.visible = screen.isMaster() && screen.isPowered() && !IrisRenderGuard.isShadowPass();
        if (!state.visible) {
            return;
        }
        state.facing = screen.getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        state.width = screen.displayWidth();
        state.height = screen.displayHeight();
        state.disrupted = screen.isDisrupted();
        state.blank = screen.plan().isEmpty();
        ScreenGrid grid = screen.grid();
        for (int i = 0; i < screen.plan().size(); i++) {
            ScreenPlan.Camera c = screen.plan().cell(i);
            if (c != null) {
                boolean live = screen.isLive(i) && !state.disrupted;
                state.cells.add(new Cell(grid.cell(i), c.name(), live,
                        live ? CameraFeeds.pictureFrom(BlockPos.of(c.id())) : null));
            }
        }
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector out, CameraRenderState viewer) {
        if (!state.visible) {
            return;
        }
        pose.pushPose();
        toGlass(pose, state.facing, state.height);
        float w = state.width - 2 * BEZEL;
        float h = state.height - 2 * BEZEL;
        Identifier noise = StaticNoise.sheet();

        if (state.disrupted) {
            quad(out, pose, noise, 0, 0, w, h, 0, StaticNoise.patch(-1, w / h), 255);
        } else {
            quad(out, pose, noise, 0, 0, w, h, 0, new StaticNoise.Patch(0, 0, 1, 1), 10);
            if (state.blank) {
                text(out, pose, HINT.getVisualOrderText(), w / 2, h / 2, Math.min(w * 0.8f, h * 3f), 0.07f, true);
            }
            for (int i = 0; i < state.cells.size(); i++) {
                drawCell(out, pose, state.cells.get(i), i, w, h, noise);
            }
        }
        pose.popPose();
    }

    private void drawCell(SubmitNodeCollector out, PoseStack pose, Cell cell, int index, float w, float h,
                          Identifier noise) {
        float x0 = (float) cell.area.x0() * w + GAP;
        float y0 = (float) cell.area.y0() * h + GAP;
        float x1 = (float) cell.area.x1() * w - GAP;
        float y1 = (float) cell.area.y1() * h - GAP;
        float cw = x1 - x0;
        float ch = y1 - y0;
        if (cell.picture != null) {
            ScreenGrid.Area crop = ScreenGrid.crop(cw / ch);
            // The graphics card keeps the picture bottom row first.
            quad(out, pose, cell.picture, x0, y0, x1, y1, 1, new StaticNoise.Patch(
                    (float) crop.x0(), 1f - (float) crop.y0(), (float) crop.x1(), 1f - (float) crop.y1()),
                    pictureShade());
        } else {
            quad(out, pose, noise, x0, y0, x1, y1, 1, StaticNoise.patch(index, cw / ch), cell.live ? 110 : 220);
            if (!cell.live) {
                text(out, pose, NO_SIGNAL.getVisualOrderText(), (x0 + x1) / 2, (y0 + y1) / 2, cw * 0.55f, ch * 0.13f, true);
            }
        }
        float line = Math.clamp(ch * 0.075f, 0.035f, 0.11f);
        text(out, pose, Component.literal(cell.name).getVisualOrderText(), x0 + line * 0.4f, y1 - line * 0.9f,
                cw * 0.8f, line, false);
    }

    /** From here x runs right and y down from the top left of the glass, in blocks. */
    public static void toGlass(PoseStack pose, Direction facing, float height) {
        pose.translate(0.5, 0.5, 0.5);
        pose.rotate(Axis.YP.rotationDegrees(-facing.toYRot()));
        pose.translate(-0.5f + BEZEL, height - 0.5f - BEZEL, GLASS_Z);
        pose.scale(1f, -1f, 1f);
    }

    /** How brightly to draw a live picture. */
    public static int pictureShade() {
        return IrisRenderGuard.isShaderPackInUse() ? SHADER_PACK_SHADE : 255;
    }

    public static void quad(SubmitNodeCollector out, PoseStack pose, Identifier texture, float x0, float y0,
                             float x1, float y1, int layer, StaticNoise.Patch uv, int shade) {
        float z = layer * LAYER;
        out.submitCustomGeometry(pose, RenderTypes.text(texture), (entry, vc) -> {
            vc.addVertex(entry.pose(), x0, y1, z).setColor(shade, shade, shade, 255).setUv(uv.u0(), uv.v1()).setLight(BRIGHT);
            vc.addVertex(entry.pose(), x1, y1, z).setColor(shade, shade, shade, 255).setUv(uv.u1(), uv.v1()).setLight(BRIGHT);
            vc.addVertex(entry.pose(), x1, y0, z).setColor(shade, shade, shade, 255).setUv(uv.u1(), uv.v0()).setLight(BRIGHT);
            vc.addVertex(entry.pose(), x0, y0, z).setColor(shade, shade, shade, 255).setUv(uv.u0(), uv.v0()).setLight(BRIGHT);
        });
    }

    /** Writes a line {@code size} blocks tall, smaller if it would be wider than {@code widest}. */
    private void text(SubmitNodeCollector out, PoseStack pose, FormattedCharSequence line, float x, float y,
                      float widest, float size, boolean centred) {
        int width = font.width(line);
        float scale = Math.min(size / 8f, widest / Math.max(1, width));
        pose.pushPose();
        pose.translate(x, y, 2 * LAYER);
        pose.scale(scale, scale, 1f);
        out.submitText(pose, centred ? -width / 2f : 0f, -4f, line, false, Font.DisplayMode.NORMAL, BRIGHT, TEXT, TEXT_BACK, 0);
        pose.popPose();
    }
}
