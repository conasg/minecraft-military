package com.conasg.modernengineering.mc.client.display;

import com.conasg.modernengineering.api.display.WallDisplayTile;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/**
 * Shared Focus Mode base screen for all multi-block wall displays across Modern Engineering and
 * Modern Warfare. Handles centered aspect-preserving bezel layout, coordinate mapping between GUI
 * pixels and virtual {@link CrtCanvas} pixels, and live texture blitting.
 */
public abstract class AbstractWallDisplayFocusScreen<T extends BlockEntity & WallDisplayTile, S> extends Screen {

    protected static final int BEZEL_PAD = 12;
    private static final int CLOSE_BTN_W = 14;
    private static final int CLOSE_BTN_H = 10;

    protected final BlockPos masterPos;
    protected final WallDisplayCache<T, S> cache;
    protected int dispX;
    protected int dispY;
    protected int dispW;
    protected int dispH;

    protected AbstractWallDisplayFocusScreen(Component title, BlockPos masterPos, WallDisplayCache<T, S> cache) {
        super(title);
        this.masterPos = masterPos.immutable();
        this.cache = cache;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Nullable
    protected abstract T resolveMaster();

    /**
     * Called each render frame with mapped virtual canvas coordinates so subclasses can update
     * hover state or stream multiplayer operator cursors. Return {@code true} to force an
     * immediate CRT redraw this frame.
     */
    protected abstract boolean onHoverUpdate(T master, WallDisplayCache.Surface<S> surface,
                                             int canvasX, int canvasY, boolean inside);

    protected double currentGameTime(float partialTick) {
        return (minecraft != null && minecraft.level != null)
                ? minecraft.level.getGameTime() + partialTick : 0.0;
    }

    protected boolean isTextInputActive(WallDisplayCache.Surface<S> surface) {
        return false;
    }

    /** Whether the chassis power LED should glow green (override for unpowered/EMP state). */
    protected boolean isDisplayPowered(T master) {
        return true;
    }

    protected int closeBtnX() {
        return dispX + dispW + BEZEL_PAD - CLOSE_BTN_W - 2;
    }

    protected int closeBtnY() {
        return dispY - (BEZEL_PAD + 2) + 2;
    }

    protected boolean isCloseButtonHit(double mouseX, double mouseY) {
        int bx = closeBtnX();
        int by = closeBtnY();
        return mouseX >= bx && mouseX < bx + CLOSE_BTN_W && mouseY >= by && mouseY < by + CLOSE_BTN_H;
    }

    protected boolean handleCloseButtonClick(double mouseX, double mouseY) {
        if (isCloseButtonHit(mouseX, mouseY)) {
            onClose();
            return true;
        }
        return false;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0xAA040806);

        T master = resolveMaster();
        if (master == null) {
            CrtGuiPrimitives.syncTextInput(this, false);
            onClose();
            return;
        }

        double gameTime = currentGameTime(partialTick);
        WallDisplayCache.Surface<S> surface = cache.getOrRender(master, gameTime, false);
        CrtGuiPrimitives.syncTextInput(this, isTextInputActive(surface));
        int cw = surface.canvas.width();
        int ch = surface.canvas.height();
        computeDisplayRect(cw, ch);

        int cx = toCanvasX(mouseX, cw);
        int cy = toCanvasY(mouseY, ch);
        boolean inside = cx >= 0 && cx < cw && cy >= 0 && cy < ch;
        if (onHoverUpdate(master, surface, cx, cy, inside)) {
            surface = cache.getOrRender(master, gameTime, true);
        }

        drawIndustrialBezel(g, dispX, dispY, dispW, dispH, isDisplayPowered(master));
        g.blit(RenderPipelines.GUI_TEXTURED, surface.textureId,
                dispX, dispY, 0f, 0f, dispW, dispH, cw, ch, cw, ch);

        boolean closeHovered = isCloseButtonHit(mouseX, mouseY);
        int bx = closeBtnX();
        int by = closeBtnY();
        g.fill(bx, by, bx + CLOSE_BTN_W, by + CLOSE_BTN_H, closeHovered ? 0xFF6B1E1E : 0xFF1F2623);
        CrtGuiPrimitives.drawBorder(g, bx, by, CLOSE_BTN_W, CLOSE_BTN_H, closeHovered ? 0xFFFF7060 : 0xFF42524B);
        g.centeredText(font, Component.literal("X"), bx + CLOSE_BTN_W / 2, by + 1, closeHovered ? 0xFFFFFFFF : 0xFF9EB4A8);

        if (closeHovered) {
            CrtGuiPrimitives.drawTooltip(g, font, mouseX, mouseY, width, height, "Close [Esc]");
        } else if (inside) {
            String tip = surface.canvas.tooltipAt(cx, cy);
            if (tip != null && !tip.isBlank()) {
                CrtGuiPrimitives.drawTooltip(g, font, mouseX, mouseY, width, height, tip);
            }
        }
    }

    @Override
    public void removed() {
        CrtGuiPrimitives.syncTextInput(this, false);
        super.removed();
    }

    protected static void drawIndustrialBezel(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        drawIndustrialBezel(g, x, y, w, h, true);
    }

    protected static void drawIndustrialBezel(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean poweredOn) {
        TacticalChromeCache.blitMonitorBezel(g, x, y, w, h, BEZEL_PAD, BEZEL_PAD + 2, BEZEL_PAD, poweredOn);
    }

    protected void computeDisplayRect(int cw, int ch) {
        int maxW = Math.max(120, width - 36);
        int maxH = Math.max(120, height - 36);
        double scale = Math.min((double) maxW / cw, (double) maxH / ch);
        this.dispW = Math.max(100, (int) Math.round(cw * scale));
        this.dispH = Math.max(100, (int) Math.round(ch * scale));
        this.dispX = (width - dispW) / 2;
        this.dispY = (height - dispH) / 2;
    }

    protected int toCanvasX(int mouseX, int cw) {
        if (dispW <= 0) return -1;
        return (int) Math.floor(((mouseX - dispX) / (double) dispW) * cw);
    }

    protected int toCanvasY(int mouseY, int ch) {
        if (dispH <= 0) return -1;
        return (int) Math.floor(((mouseY - dispY) / (double) dispH) * ch);
    }
}
