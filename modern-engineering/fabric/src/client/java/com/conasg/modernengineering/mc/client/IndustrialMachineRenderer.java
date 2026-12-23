package com.conasg.modernengineering.mc.client;

import com.conasg.modernengineering.mc.ModernEngineering;
import com.conasg.modernengineering.mc.client.display.BlockFaceLcdCache;
import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernengineering.mc.industrial.AbstractProcessorBlockEntity;
import com.conasg.modernengineering.mc.industrial.IndustrialMachineBlock;
import com.conasg.modernengineering.mc.industrial.IndustrialMachineMenu.MachineKind;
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
 * Shared full-bright dynamic CRT LCD telemetry display for all Modern Engineering industrial
 * machines (Crusher, Mixer, Induction Smelter) and downstream machines (e.g. Modern Warfare's
 * Gas Centrifuge), including EMP malfunction blackout rendering.
 */
public final class IndustrialMachineRenderer
        implements BlockEntityRenderer<AbstractProcessorBlockEntity, IndustrialMachineRenderer.MachineRenderState> {

    private static final int TEX_W = 96;
    private static final int TEX_H = 80;
    private static final long ACTIVE_REDRAW_MS = 250L;
    private static final float FRONT_Z = 0.5035f;

    private static final BlockFaceLcdCache LCD_CACHE =
            new BlockFaceLcdCache(ModernEngineering.MOD_ID, "machine_lcd", TEX_W, TEX_H, ACTIVE_REDRAW_MS);

    public IndustrialMachineRenderer(BlockEntityRendererProvider.Context context) {
    }

    public static void clearAll() {
        LCD_CACHE.clearAll();
    }

    @Override
    public int getViewDistance() {
        return 48;
    }

    @Override
    public MachineRenderState createRenderState() {
        return new MachineRenderState();
    }

    @Override
    public void extractRenderState(AbstractProcessorBlockEntity machine, MachineRenderState state, float partialTick,
                                   Vec3 cameraPos, @Nullable ModelFeatureRenderer.CrumblingOverlay crumbling) {
        BlockEntityRenderState.extractBase(machine, state, crumbling);
        state.facing = machine.getBlockState().hasProperty(IndustrialMachineBlock.FACING)
                ? machine.getBlockState().getValue(IndustrialMachineBlock.FACING)
                : Direction.NORTH;
        state.kind = machine.machineKind();

        boolean emp = machine.isEmpDisabled();
        int pct = machine.progressPercent();
        int remSec = machine.remainingSeconds();
        boolean active = machine.isActive();
        boolean starved = machine.isPowerStarved();
        boolean hasOut = machine.hasWaitingOutput();
        int waterPct = machine.maxFluidMb() > 0
                ? Math.min(100, (machine.fluidMb() * 100) / machine.maxFluidMb()) : 0;

        int stateHash = (emp ? 10007 : 0) + pct * 31 + remSec * 7 + (active ? 1 : 0) + (starved ? 2 : 0)
                + (hasOut ? 4 : 0) + waterPct * 131 + state.kind.ordinal() * 997;

        state.textureId = LCD_CACHE.getOrUpdate(machine.getBlockPos(), stateHash, emp || active || starved, c -> {
            long now = System.currentTimeMillis();
            int animFrame = (int) ((now / ACTIVE_REDRAW_MS) & 3L);
            renderDisplay(c, state.kind, emp, pct, remSec, active, starved, hasOut, waterPct, animFrame, now);
        });
    }

    @Override
    public void submit(MachineRenderState state, PoseStack pose,
                       SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.textureId == null) {
            return;
        }
        float y1 = state.kind == MachineKind.CENTRIFUGE ? -0.26f : -0.22f;
        float y2 = state.kind == MachineKind.CENTRIFUGE ? 0.30f : 0.28f;
        BlockFaceLcdCache.submitFrontQuad(pose, collector, state.facing, state.textureId,
                -0.34f, y1, 0.34f, y2, FRONT_Z);
    }

    private static void renderDisplay(CrtCanvas c, MachineKind kind, boolean emp, int pct, int remSec,
                                      boolean active, boolean starved, boolean hasOut,
                                      int waterPct, int animFrame, long now) {
        c.beginFrame(0xFF151C18);
        c.drawRect(0, 0, TEX_W, TEX_H, 0xFF33473C);
        c.fillRect(3, 3, TEX_W - 6, TEX_H - 6, CrtCanvas.BG_DARK);

        boolean blinkOn = (animFrame & 1) == 0;
        if (emp) {
            long seed = now / 90L;
            for (int row = 6; row < TEX_H - 6; row += 4) {
                if (((row * 31L + seed) & 7L) == 0L) {
                    c.fillRect(6, row, TEX_W - 12, 1, 0xFF281212);
                }
            }
            if (blinkOn) {
                c.drawTextCentered("EMP FLT", TEX_W / 2, 34, CrtCanvas.RED);
                c.drawTextCentered("OFFLINE", TEX_W / 2, 46, CrtCanvas.RED_DIM);
            }
            c.applyScanlines();
            c.drawRect(3, 3, TEX_W - 6, TEX_H - 6, CrtCanvas.BORDER_RED);
            return;
        }

        int accent;
        String statusText;
        if (starved) {
            accent = CrtCanvas.RED;
            statusText = "NO PWR";
        } else if (active) {
            accent = switch (kind) {
                case MIXER -> CrtCanvas.CYAN;
                case SMELTER, REFINERY -> CrtCanvas.AMBER;
                default -> CrtCanvas.GREEN;
            };
            statusText = "RUN";
        } else if (hasOut) {
            accent = CrtCanvas.CYAN;
            statusText = "READY";
        } else {
            accent = CrtCanvas.MUTED;
            statusText = "STBY";
        }

        String unitTag = switch (kind) {
            case CRUSHER -> "CRUSH";
            case MIXER -> "MIX";
            case SMELTER -> "SMELT";
            case REFINERY -> "REFIN";
            case CENTRIFUGE -> "CENTR";
        };

        c.fillRect(4, 4, TEX_W - 8, 13, 0xFF0E1A15);
        c.drawHLine(4, 17, TEX_W - 8, CrtCanvas.BORDER_DIM);

        int ledCol = starved ? (blinkOn ? CrtCanvas.RED : CrtCanvas.RED_DIM)
                : (active ? accent : (hasOut ? CrtCanvas.CYAN : 0xFF283A32));
        c.fillRect(7, 8, 5, 5, ledCol);
        c.drawText(15, 7, statusText, accent, 1);
        c.drawRightText(TEX_W - 6, 7, unitTag, CrtCanvas.MUTED, 1);

        int displayPct = (!active && hasOut && pct == 0 && kind != MachineKind.REFINERY) ? 100 : pct;
        String pctStr = displayPct + "%";
        int pctCol = starved ? CrtCanvas.RED
                : (active ? CrtCanvas.WHITE : (hasOut ? CrtCanvas.CYAN : 0xFF6E8A7C));
        c.drawCenteredText(TEX_W / 2, 23, pctStr, pctCol, 2);

        int barX = 8;
        int barY = 44;
        int segments = 10;
        int segW = 6;
        int segGap = 2;
        int filledSegs = (displayPct * segments + 50) / 100;
        for (int i = 0; i < segments; i++) {
            int sx = barX + i * (segW + segGap);
            int segCol = i < filledSegs
                    ? (starved ? CrtCanvas.RED : accent)
                    : 0xFF13241C;
            c.fillRect(sx, barY, segW, 9, segCol);
        }
        c.drawRect(barX - 2, barY - 2, segments * (segW + segGap) + 2, 13, CrtCanvas.BORDER_DIM);

        if (kind == MachineKind.CENTRIFUGE) {
            if (starved) {
                c.drawCenteredText(TEX_W / 2, 62, "NO PWR", CrtCanvas.RED, 1);
            } else if (active) {
                String timer = String.format(Locale.ROOT, "%02d:%02d", remSec / 60, remSec % 60);
                c.drawText(8, 62, timer, CrtCanvas.WHITE, 1);
                c.drawRightText(TEX_W - 8, 62, "RAD", CrtCanvas.AMBER, 1);
            } else if (hasOut) {
                c.drawCenteredText(TEX_W / 2, 62, "OUT READY", CrtCanvas.CYAN, 1);
            } else {
                c.drawCenteredText(TEX_W / 2, 62, "UF6 x4", CrtCanvas.MUTED, 1);
            }
        } else if (kind == MachineKind.MIXER) {
            c.drawText(8, 62, "H2O", CrtCanvas.CYAN, 1);
            c.drawBar(30, 62, 56, 7, waterPct / 100f,
                    CrtCanvas.CYAN, 0xFF0E232B, CrtCanvas.BORDER_DIM);
        } else if (kind == MachineKind.REFINERY) {
            c.drawText(8, 62, "DSL", CrtCanvas.AMBER, 1);
            c.drawBar(30, 62, 56, 7, waterPct / 100f, CrtCanvas.AMBER, 0xFF21140B, CrtCanvas.BORDER_DIM);
        } else if (kind == MachineKind.SMELTER) {
            String footer = starved ? "NO PWR" : (active ? "1450 C" : (hasOut ? "OUT READY" : "22 C"));
            int fCol = starved ? CrtCanvas.RED : (active ? CrtCanvas.AMBER : (hasOut ? CrtCanvas.CYAN : CrtCanvas.MUTED));
            c.drawCenteredText(TEX_W / 2, 62, footer, fCol, 1);
        } else {
            String footer = starved ? "NO PWR" : (hasOut ? "OUT READY" : (active ? "ACTIVE" : "STBY"));
            int fCol = starved ? CrtCanvas.RED : (hasOut ? CrtCanvas.CYAN : (active ? CrtCanvas.GREEN : CrtCanvas.MUTED));
            c.drawCenteredText(TEX_W / 2, 62, footer, fCol, 1);
        }

        c.applyScanlines();
        c.drawRect(3, 3, TEX_W - 6, TEX_H - 6, active ? CrtCanvas.BORDER_BRIGHT : CrtCanvas.BORDER_DIM);
    }

    public static final class MachineRenderState extends BlockEntityRenderState {
        public Direction facing = Direction.NORTH;
        public MachineKind kind = MachineKind.CENTRIFUGE;
        @Nullable
        public Identifier textureId;
    }
}
