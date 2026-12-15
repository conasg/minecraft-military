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

    protected static final int BEZEL_PAD = 8;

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

        drawIndustrialBezel(g, dispX, dispY, dispW, dispH);
        g.blit(RenderPipelines.GUI_TEXTURED, surface.textureId,
                dispX, dispY, 0f, 0f, dispW, dispH, cw, ch, cw, ch);

        if (inside) {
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
        int bx = x - BEZEL_PAD;
        int by = y - BEZEL_PAD;
        int bw = w + BEZEL_PAD * 2;
        int bh = h + BEZEL_PAD * 2;
        g.fill(bx, by, bx + bw, by + bh, 0xFF151C18);
        g.fill(bx, by, bx + bw, by + 1, 0xFF3A4D42);
        g.fill(bx, by + bh - 1, bx + bw, by + bh, 0xFF0A0F0C);
        g.fill(bx, by, bx + 1, by + bh, 0xFF3A4D42);
        g.fill(bx + bw - 1, by, bx + bw, by + bh, 0xFF0A0F0C);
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
