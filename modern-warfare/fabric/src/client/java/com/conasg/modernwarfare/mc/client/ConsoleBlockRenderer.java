package com.conasg.modernwarfare.mc.client;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.mc.client.display.BlockFaceLcdCache;
import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernwarfare.mc.ConsoleBlockEntity;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Full-bright phosphor-CRT display on the front face of the Fire-Control Console, built on the
 * shared {@link BlockFaceLcdCache} and {@link CrtCanvas}.
 */
public final class ConsoleBlockRenderer
        implements BlockEntityRenderer<ConsoleBlockEntity, ConsoleBlockRenderer.ConsoleRenderState> {

    private static final int TEX_W = 96;
    private static final int TEX_H = 80;
    private static final long ACTIVE_REDRAW_MS = 400L;
    private static final float FRONT_Z = 0.5035f;

    private static final BlockFaceLcdCache LCD_CACHE =
            new BlockFaceLcdCache(ModernWarfare.MOD_ID, "console_lcd", TEX_W, TEX_H, ACTIVE_REDRAW_MS);

    public ConsoleBlockRenderer(BlockEntityRendererProvider.Context context) {
    }

    public static void clearAll() {
        LCD_CACHE.clearAll();
    }

    @Override
    public int getViewDistance() {
        return 48;
    }

    @Override
    public ConsoleRenderState createRenderState() {
        return new ConsoleRenderState();
    }

    @Override
    public void extractRenderState(ConsoleBlockEntity console, ConsoleRenderState state, float partialTick,
                                   Vec3 cameraPos, @Nullable ModelFeatureRenderer.CrumblingOverlay crumbling) {
        BlockEntityRenderState.extractBase(console, state, crumbling);
        state.facing = console.getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        boolean powered = console.isScreenPowered();
        if (!powered) {
            state.textureId = LCD_CACHE.getOrUpdate(console.getBlockPos(), -99999, false, CrtCanvas::drawPowerBlackout);
            return;
        }
        if (DimensionInterference.isScrambled(console.getLevel())) {
            state.textureId = LCD_CACHE.getOrUpdate(console.getBlockPos(), -88888, true,
                    c -> c.drawScrambledStatic("SCRAMBLED", "NO SIGNAL"));
            return;
        }
        BlockPos target = console.target();
        int inFlight = console.inFlight();
        int ready = console.tubesReady();
        int wired = console.tubesWired();
        String status = console.status();

        int hash = (target != null ? target.hashCode() : 0) * 31
                + inFlight * 17 + ready * 7 + wired * 3 + status.hashCode();
        state.textureId = LCD_CACHE.getOrUpdate(console.getBlockPos(), hash, inFlight > 0, c ->
                renderDisplay(c, target, status, ready, wired, inFlight));
    }

    @Override
    public void submit(ConsoleRenderState state, PoseStack pose,
                       SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.textureId == null) {
            return;
        }
        BlockFaceLcdCache.submitFrontQuad(pose, collector, state.facing, state.textureId,
                -0.36f, -0.26f, 0.36f, 0.30f, FRONT_Z);
    }

    private static void renderDisplay(CrtCanvas c, @Nullable BlockPos target, String status,
                                      int ready, int wired, int inFlight) {
        c.beginFrame(0xFF151C18);
        c.drawRect(0, 0, TEX_W, TEX_H, 0xFF33473C);
        c.fillRect(3, 3, TEX_W - 6, TEX_H - 6, CrtCanvas.BG_DARK);

        int accent;
        String stateTag;
        if (inFlight > 0) {
            accent = CrtCanvas.AMBER;
            stateTag = "ACTIVE";
        } else if (wired == 0) {
            accent = CrtCanvas.RED;
            stateTag = "NO BUS";
        } else if (target != null && ready > 0) {
            accent = CrtCanvas.GREEN;
            stateTag = "READY";
        } else {
            accent = CrtCanvas.MUTED;
            stateTag = "STBY";
        }

        c.fillRect(4, 4, TEX_W - 8, 13, 0xFF0E1A15);
        c.drawHLine(4, 17, TEX_W - 8, CrtCanvas.BORDER_DIM);
        c.fillRect(7, 8, 5, 5, accent);
        c.drawText(15, 7, stateTag, accent, 1);
        c.drawRightText(TEX_W - 6, 7, "FCS", CrtCanvas.MUTED, 1);

        if (target != null) {
            c.drawText(8, 22, "X", CrtCanvas.MUTED, 1);
            c.drawRightText(TEX_W - 8, 22, Integer.toString(target.getX()), CrtCanvas.WHITE, 1);
            c.drawText(8, 33, "Y", CrtCanvas.MUTED, 1);
            c.drawRightText(TEX_W - 8, 33, Integer.toString(target.getY()), CrtCanvas.WHITE, 1);
            c.drawText(8, 44, "Z", CrtCanvas.MUTED, 1);
            c.drawRightText(TEX_W - 8, 44, Integer.toString(target.getZ()), CrtCanvas.WHITE, 1);
        } else {
            c.drawCenteredText(TEX_W / 2, 33, "NO TARGET", CrtCanvas.MUTED, 1);
        }

        c.drawHLine(6, 56, TEX_W - 12, CrtCanvas.BORDER_DIM);
        if (inFlight > 0) {
            c.drawCenteredText(TEX_W / 2, 63, "AIRBORNE " + inFlight, CrtCanvas.AMBER, 1);
        } else {
            String tubes = "TUBES " + ready + "/" + wired;
            int col = wired == 0 ? CrtCanvas.RED : (ready > 0 ? CrtCanvas.GREEN : CrtCanvas.AMBER);
            c.drawCenteredText(TEX_W / 2, 63, tubes, col, 1);
        }

        c.applyScanlines();
        c.drawRect(3, 3, TEX_W - 6, TEX_H - 6,
                inFlight > 0 ? CrtCanvas.AMBER : (ready > 0 ? CrtCanvas.BORDER_BRIGHT : CrtCanvas.BORDER_DIM));
    }

    public static final class ConsoleRenderState extends BlockEntityRenderState {
        public Direction facing = Direction.NORTH;
        @Nullable
        public Identifier textureId;
    }
}
