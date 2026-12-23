package com.conasg.modernengineering.mc.client;

import com.conasg.modernengineering.mc.GeneratorBlock;
import com.conasg.modernengineering.mc.GeneratorBlockEntity;
import com.conasg.modernengineering.mc.ModernEngineering;
import com.conasg.modernengineering.mc.client.display.BlockFaceLcdCache;
import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Full-bright CRT telemetry panel on the front face of the Modern Engineering generators,
 * built on the shared {@link BlockFaceLcdCache} and {@link CrtCanvas}.
 */
public final class GeneratorBlockRenderer
        implements BlockEntityRenderer<GeneratorBlockEntity, GeneratorBlockRenderer.GenRenderState> {

    private static final int TEX_W = 96;
    private static final int TEX_H = 80;
    private static final long ACTIVE_REDRAW_MS = 350L;
    private static final float FRONT_Z = 0.5035f;

    private static final BlockFaceLcdCache LCD_CACHE =
            new BlockFaceLcdCache(ModernEngineering.MOD_ID, "gen_lcd", TEX_W, TEX_H, ACTIVE_REDRAW_MS);

    public GeneratorBlockRenderer(BlockEntityRendererProvider.Context context) {
    }

    public static void clearAll() {
        LCD_CACHE.clearAll();
    }

    @Override
    public int getViewDistance() {
        return 48;
    }

    @Override
    public GenRenderState createRenderState() {
        return new GenRenderState();
    }

    @Override
    public void extractRenderState(GeneratorBlockEntity gen, GenRenderState state, float partialTick,
                                   Vec3 cameraPos, @Nullable ModelFeatureRenderer.CrumblingOverlay crumbling) {
        BlockEntityRenderState.extractBase(gen, state, crumbling);
        state.facing = gen.getBlockState().hasProperty(GeneratorBlock.FACING)
                ? gen.getBlockState().getValue(GeneratorBlock.FACING)
                : Direction.NORTH;

        boolean emp = gen.isEmpDisabled();
        boolean enabled = gen.isEnabled();
        boolean burning = enabled && gen.isBurning();
        int rate = gen.generationRate();
        int energyPct = Math.min(100, (int) Math.round((gen.energyStored() * 100.0) / gen.energyCapacity()));
        int burnLeft = gen.burnTicksLeft();
        int burnTotal = Math.max(1, gen.burnTicksTotal());
        int burnPct = burnLeft > 0 ? Math.min(100, (burnLeft * 100) / burnTotal) : 0;
        int drawRate = gen.drawFePerTick();
        int fuelCount = gen.fuelCount();
        int consumers = gen.connectedConsumerCount();
        int burnSec = burnLeft / 20;

        int hash = (emp ? 10007 : 0) + (enabled ? 3 : 0) + (burning ? 1 : 0) + energyPct * 7 + burnSec * 31
                + drawRate * 97 + fuelCount * 211 + consumers * 503;
        boolean animate = emp || burning || drawRate > 0;

        state.textureId = LCD_CACHE.getOrUpdate(gen.getBlockPos(), hash, animate, c -> {
            long now = System.currentTimeMillis();
            boolean pulse = ((now / ACTIVE_REDRAW_MS) & 1L) == 0L;
            renderDisplay(c, rate, emp, enabled, burning, energyPct, burnPct, burnSec, drawRate, fuelCount, pulse, now);
        });
    }

    @Override
    public void submit(GenRenderState state, PoseStack pose,
                       SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.textureId == null) {
            return;
        }
        BlockFaceLcdCache.submitFrontQuad(pose, collector, state.facing, state.textureId,
                -0.34f, -0.26f, 0.34f, 0.30f, FRONT_Z);
    }

    private static void renderDisplay(CrtCanvas c, int rate, boolean emp, boolean enabled, boolean burning, int energyPct, int burnPct,
                                      int burnSec, int drawRate, int fuelCount, boolean pulse, long now) {
        c.clear(0xFF151C18);
        c.drawRect(0, 0, TEX_W, TEX_H, 0xFF33473C);
        c.fillRect(3, 3, TEX_W - 6, TEX_H - 6, CrtCanvas.BG_DARK);

        if (emp) {
            long seed = now / 90L;
            for (int row = 6; row < TEX_H - 6; row += 4) {
                if (((row * 31L + seed) & 7L) == 0L) {
                    c.fillRect(6, row, TEX_W - 12, 1, 0xFF281212);
                }
            }
            if (pulse) {
                c.drawTextCentered("EMP FLT", TEX_W / 2, 34, CrtCanvas.RED);
                c.drawTextCentered("OFFLINE", TEX_W / 2, 46, CrtCanvas.RED_DIM);
            }
            c.applyScanlines();
            c.drawRect(3, 3, TEX_W - 6, TEX_H - 6, CrtCanvas.BORDER_RED);
            return;
        }

        boolean overload = drawRate > rate || (!burning && drawRate > 0 && energyPct < 15);
        boolean noFuel = !burning && fuelCount == 0 && energyPct < 95;

        int accent;
        String header;
        if (!enabled) {
            accent = CrtCanvas.AMBER;
            header = "OFF";
        } else if (overload) {
            accent = CrtCanvas.RED;
            header = "OVLD";
        } else if (burning) {
            accent = CrtCanvas.GREEN;
            header = "RUN";
        } else if (noFuel) {
            accent = CrtCanvas.AMBER;
            header = "NO FUEL";
        } else {
            accent = CrtCanvas.MUTED;
            header = "STBY";
        }

        c.fillRect(4, 4, TEX_W - 8, 13, 0xFF0E1A15);
        c.fillRect(4, 17, TEX_W - 8, 1, CrtCanvas.BORDER_DIM);
        int ledCol = overload ? (pulse ? CrtCanvas.RED : CrtCanvas.RED_DIM) : accent;
        c.fillRect(7, 8, 5, 5, ledCol);
        c.drawText(header, 15, 7, accent);
        c.drawRightText(TEX_W - 6, 7, "GEN", CrtCanvas.MUTED, 1);

        String genStr = "+" + (burning ? rate : 0) + "/T";
        String useStr = "-" + drawRate + "/T";
        c.drawText("OUT", 7, 21, CrtCanvas.MUTED);
        c.drawText(genStr, 28, 21, burning ? CrtCanvas.GREEN : CrtCanvas.MUTED);

        c.drawText("LD", 7, 32, CrtCanvas.MUTED);
        int useCol = drawRate > rate ? CrtCanvas.RED
                : (drawRate > 0 ? CrtCanvas.AMBER : CrtCanvas.MUTED);
        c.drawText(useStr, 28, 32, useCol);

        String pctStr = energyPct + "%";
        c.drawText(pctStr, TEX_W - 6 - pctStr.length() * 6, 26, CrtCanvas.WHITE);

        c.drawText("BUS", 7, 45, CrtCanvas.GREEN);
        c.drawBar(28, 45, 60, 7, energyPct / 100f,
                energyPct < 15 ? CrtCanvas.RED : CrtCanvas.GREEN, 0xFF0E2017, CrtCanvas.BORDER_DIM);

        c.drawText("FUL", 7, 56, CrtCanvas.AMBER);
        c.drawBar(28, 56, 60, 7, burnPct / 100f,
                burning ? CrtCanvas.AMBER : CrtCanvas.AMBER_DIM, 0xFF21140B, CrtCanvas.BORDER_DIM);

        String timer = burning
                ? String.format(Locale.ROOT, "%02d:%02d", burnSec / 60, burnSec % 60)
                : "--:--";
        c.drawText(timer, 7, 67, burning ? CrtCanvas.WHITE : CrtCanvas.MUTED);
        String stock = "F:" + fuelCount;
        c.drawText(stock, TEX_W - 6 - stock.length() * 6, 67,
                fuelCount == 0 ? CrtCanvas.AMBER : CrtCanvas.MUTED);

        c.applyScanlines();
        c.drawRect(3, 3, TEX_W - 6, TEX_H - 6, burning ? CrtCanvas.BORDER_BRIGHT : CrtCanvas.BORDER_DIM);
    }

    public static final class GenRenderState extends BlockEntityRenderState {
        public Direction facing = Direction.NORTH;
        @Nullable
        public Identifier textureId;
    }
}
