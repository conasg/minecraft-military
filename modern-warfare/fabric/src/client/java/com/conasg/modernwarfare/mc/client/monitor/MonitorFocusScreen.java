package com.conasg.modernwarfare.mc.client.monitor;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.mc.client.display.AbstractWallDisplayFocusScreen;
import com.conasg.modernengineering.mc.client.display.WallDisplayCache;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.PanelBlockEntity;
import com.conasg.modernwarfare.mc.monitor.MonitorMode;
import com.conasg.modernwarfare.mc.network.MonitorCursorPayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/**
 * Full-screen Focus Mode for Modern Warfare tactical wall monitors (Air Defence, Strike FC,
 * UAV Operations), built on Modern Engineering's shared {@link AbstractWallDisplayFocusScreen}.
 */
public final class MonitorFocusScreen
        extends AbstractWallDisplayFocusScreen<PanelBlockEntity, MonitorViewState> {

    private static final long CURSOR_SYNC_INTERVAL_MS = 100L;

    private long lastCursorSentMs;
    private float lastSentNx = -1f;
    private float lastSentNy = -1f;
    private boolean panningMap;
    private boolean draggingStrikeAim;
    private boolean drawingRoute;
    private double panStartCanvasX;
    private double panStartCanvasY;
    private double panStartCenterX;
    private double panStartCenterZ;

    public MonitorFocusScreen(BlockPos masterPos) {
        super(Component.translatable("screen.modern_warfare.radar"), masterPos, MonitorAppRenderer.CACHE);
    }

    @Override
    @Nullable
    protected PanelBlockEntity resolveMaster() {
        if (minecraft == null || minecraft.level == null) {
            return null;
        }
        BlockEntity be = minecraft.level.getBlockEntity(masterPos);
        return be instanceof PanelBlockEntity p ? p.master() : null;
    }

    @Override
    protected boolean onHoverUpdate(PanelBlockEntity panel,
                                    WallDisplayCache.Surface<MonitorViewState> surface,
                                    int canvasX, int canvasY, boolean inside) {
        surface.state.localFocused = true;
        int prevHoverX = surface.state.hoverX;
        int prevHoverY = surface.state.hoverY;
        String prevHoveredId = surface.state.hoveredId;
        surface.state.hoverX = inside ? canvasX : -1;
        surface.state.hoverY = inside ? canvasY : -1;
        surface.state.hoveredId = inside ? surface.canvas.hitTest(canvasX, canvasY) : null;

        if (inside) {
            syncCursor((float) canvasX / surface.canvas.width(),
                    (float) canvasY / surface.canvas.height(), false);
        }
        boolean idChanged = (prevHoveredId == null)
                ? surface.state.hoveredId != null
                : !prevHoveredId.equals(surface.state.hoveredId);
        return idChanged || surface.state.hoverX != prevHoverX || surface.state.hoverY != prevHoverY;
    }

    @Override
    protected void computeDisplayRect(int canvasW, int canvasH) {
        int maxW = Math.max(160, (int) (width * 0.90) - BEZEL_PAD * 2);
        int maxH = Math.max(140, (int) (height * 0.88) - BEZEL_PAD * 2);
        double scale = Math.min((double) maxW / canvasW, (double) maxH / canvasH);
        dispW = Math.max(120, (int) Math.round(canvasW * scale));
        dispH = Math.max(120, (int) Math.round(canvasH * scale));
        dispX = (width - dispW) / 2;
        dispY = (height - dispH) / 2;
    }

    @Override
    protected boolean isDisplayPowered(PanelBlockEntity master) {
        return master.isScreenPowered() && !master.isEmpDisabled();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int btn = event.button();
        boolean isLeft = btn == InputConstants.MOUSE_BUTTON_LEFT;
        boolean isPanBtn = btn == InputConstants.MOUSE_BUTTON_MIDDLE || btn == InputConstants.MOUSE_BUTTON_RIGHT;
        if (!isLeft && !isPanBtn) {
            return super.mouseClicked(event, doubleClick);
        }
        PanelBlockEntity panel = resolveMaster();
        if (panel == null) {
            return false;
        }
        double gameTime = currentGameTime(0f);
        WallDisplayCache.Surface<MonitorViewState> surface = cache.getOrRender(panel, gameTime, false);
        if (surface.canvas.hitRegionCount() == 0) {
            surface = cache.getOrRender(panel, gameTime, true);
        }
        int cw = surface.canvas.width();
        int ch = surface.canvas.height();
        computeDisplayRect(cw, ch);
        if (isLeft && handleCloseButtonClick(event.x(), event.y())) {
            return true;
        }
        int cx = toCanvasX((int) Math.round(event.x()), cw);
        int cy = toCanvasY((int) Math.round(event.y()), ch);
        if (cx < 0 || cx >= cw || cy < 0 || cy >= ch) {
            if (isLeft) {
                onClose();
            }
            return true;
        }
        if (DimensionInterference.isScrambled(panel.getLevel())) {
            return true;
        }
        if ((panel.mode() == MonitorMode.RADAR || panel.mode() == MonitorMode.STRIKE)
                && surface.state.isInMap(cx, cy)) {
            if (panel.mode() == MonitorMode.STRIKE && StrikeMonitorApp.draws(surface.state, surface.canvas.hitTest(cx, cy))) {
                if (isLeft) {
                    drawingRoute = true;
                    surface.state.route.press(new StrikeChart(panel, surface.state), cx, cy);
                    cache.getOrRender(panel, gameTime, true);
                    return true;
                }
                if (btn == InputConstants.MOUSE_BUTTON_RIGHT && surface.state.route.remove(new StrikeChart(panel, surface.state), cx, cy)) {
                    cache.getOrRender(panel, gameTime, true);
                    return true;
                }
            }
            if (isPanBtn) {
                panningMap = true;
                panStartCanvasX = toCanvasExactX(event.x(), cw);
                panStartCanvasY = toCanvasExactY(event.y(), ch);
                panStartCenterX = surface.state.mapCenterX;
                panStartCenterZ = surface.state.mapCenterZ;
                surface.state.renamingAsset = false;
                return true;
            }
            if (panel.mode() == MonitorMode.RADAR && surface.canvas.hitTest(cx, cy) == null) {
                panningMap = true;
                panStartCanvasX = toCanvasExactX(event.x(), cw);
                panStartCanvasY = toCanvasExactY(event.y(), ch);
                panStartCenterX = surface.state.mapCenterX;
                panStartCenterZ = surface.state.mapCenterZ;
                surface.state.renamingAsset = false;
                return true;
            }
            if (panel.mode() == MonitorMode.STRIKE && surface.canvas.hitTest(cx, cy) == null) {
                draggingStrikeAim = true;
                StrikeMonitorApp.aimAtCanvasPoint(panel, surface.state, cx, cy);
                cache.getOrRender(panel, gameTime, true);
                return true;
            }
        }
        if (!isLeft) {
            return false;
        }
        boolean handled = MonitorAppRenderer.handleClick(panel, surface.state, cx, cy, surface.canvas, this::onClose);
        if (handled) {
            if (minecraft != null && minecraft.player != null) {
                minecraft.player.playSound(ModernWarfareSounds.CONSOLE_CLICK, 0.28f, 1.15f);
            }
            cache.getOrRender(panel, gameTime, true);
        }
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (!panningMap && !draggingStrikeAim && !drawingRoute) {
            return super.mouseDragged(event, dragX, dragY);
        }
        PanelBlockEntity panel = resolveMaster();
        if (panel == null || dispW <= 0 || dispH <= 0
                || (panel.mode() != MonitorMode.RADAR && panel.mode() != MonitorMode.STRIKE)) {
            panningMap = false;
            draggingStrikeAim = false;
            drawingRoute = false;
            return false;
        }
        double gameTime = currentGameTime(0f);
        WallDisplayCache.Surface<MonitorViewState> surface = cache.getOrRender(panel, gameTime, false);
        if (drawingRoute) {
            surface.state.route.drag(new StrikeChart(panel, surface.state), toCanvasX((int) Math.round(event.x()), surface.canvas.width()),
                    toCanvasY((int) Math.round(event.y()), surface.canvas.height()));
            cache.getOrRender(panel, gameTime, true);
            return true;
        }
        if (draggingStrikeAim && panel.mode() == MonitorMode.STRIKE) {
            int cx = toCanvasX((int) Math.round(event.x()), surface.canvas.width());
            int cy = toCanvasY((int) Math.round(event.y()), surface.canvas.height());
            StrikeMonitorApp.aimAtCanvasPoint(panel, surface.state, cx, cy);
            cache.getOrRender(panel, gameTime, true);
            return true;
        }
        double curCanvasX = toCanvasExactX(event.x(), surface.canvas.width());
        double curCanvasY = toCanvasExactY(event.y(), surface.canvas.height());
        surface.state.mapCenterX = panStartCenterX;
        surface.state.mapCenterZ = panStartCenterZ;
        surface.state.panByScreenPixels(curCanvasX - panStartCanvasX, curCanvasY - panStartCanvasY);
        cache.getOrRender(panel, gameTime, true);
        return true;
    }

    private double toCanvasExactX(double mouseX, int cw) {
        return dispW <= 0 ? 0.0 : ((mouseX - dispX) / (double) dispW) * cw;
    }

    private double toCanvasExactY(double mouseY, int ch) {
        return dispH <= 0 ? 0.0 : ((mouseY - dispY) / (double) dispH) * ch;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        boolean movedTarget = false;
        if (drawingRoute) {
            drawingRoute = false;
            PanelBlockEntity panel = resolveMaster();
            if (panel == null) {
                return true;
            }
            MonitorViewState drawn = cache.getOrRender(panel, currentGameTime(0f), false).state;
            if (!drawn.route.release(new StrikeChart(panel, drawn))) {
                return true;
            }
            movedTarget = true;
        }
        if (draggingStrikeAim || movedTarget) {
            draggingStrikeAim = false;
            PanelBlockEntity panel = resolveMaster();
            if (panel != null && panel.mode() == MonitorMode.STRIKE) {
                WallDisplayCache.Surface<MonitorViewState> surface = cache.getOrRender(panel, currentGameTime(0f), false);
                int tx = surface.state.parseX(panel);
                int tz = surface.state.parseZ(panel);
                ClientPlayNetworking.send(com.conasg.modernwarfare.mc.network.MonitorActionPayload
                        .setStrikeTarget(panel.getBlockPos(), tx, Integer.MIN_VALUE, tz));
            }
            return true;
        }
        if (panningMap) {
            panningMap = false;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        PanelBlockEntity panel = resolveMaster();
        if (panel != null && !DimensionInterference.isScrambled(panel.getLevel())
                && (panel.mode() == MonitorMode.RADAR || panel.mode() == MonitorMode.STRIKE) && scrollY != 0.0) {
            double gameTime = currentGameTime(0f);
            WallDisplayCache.Surface<MonitorViewState> surface = cache.getOrRender(panel, gameTime, false);
            int cw = surface.canvas.width();
            int ch = surface.canvas.height();
            computeDisplayRect(cw, ch);
            int cx = toCanvasX((int) Math.round(mouseX), cw);
            int cy = toCanvasY((int) Math.round(mouseY), ch);
            if (surface.state.isInMap(cx, cy)) {
                double anchorX = surface.state.screenToRelX(cx, cy);
                double anchorZ = surface.state.screenToRelZ(cx, cy);
                double factor = scrollY > 0.0 ? 0.80 : 1.25;
                surface.state.zoomMap(factor, anchorX, anchorZ);
                cache.getOrRender(panel, gameTime, true);
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    protected boolean isTextInputActive(WallDisplayCache.Surface<MonitorViewState> surface) {
        return surface.state.renamingAsset || surface.state.focusedCoord >= 0;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        PanelBlockEntity panel = resolveMaster();
        if (panel != null && !DimensionInterference.isScrambled(panel.getLevel())) {
            double gameTime = currentGameTime(0f);
            WallDisplayCache.Surface<MonitorViewState> surface = cache.getOrRender(panel, gameTime, false);
            if (panel.mode() == MonitorMode.STRIKE
                    && StrikeMonitorApp.handleChar(surface.state, (char) event.codepoint())) {
                cache.getOrRender(panel, gameTime, true);
                return true;
            }
            if (panel.mode() == MonitorMode.RADAR
                    && RadarMonitorApp.handleChar(surface.state, (char) event.codepoint())) {
                cache.getOrRender(panel, gameTime, true);
                return true;
            }
        }
        return super.charTyped(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        PanelBlockEntity panel = resolveMaster();
        if (panel != null && !DimensionInterference.isScrambled(panel.getLevel())) {
            double gameTime = currentGameTime(0f);
            WallDisplayCache.Surface<MonitorViewState> surface = cache.getOrRender(panel, gameTime, false);
            if (panel.mode() == MonitorMode.STRIKE
                    && StrikeMonitorApp.handleKey(panel, surface.state, event.key())) {
                cache.getOrRender(panel, gameTime, true);
                return true;
            }
            if (panel.mode() == MonitorMode.RADAR
                    && RadarMonitorApp.handleKey(panel, surface.state, event.key())) {
                cache.getOrRender(panel, gameTime, true);
                return true;
            }
        }
        if (minecraft != null && minecraft.options.keyInventory.matches(event)) {
            onClose();
            return true;
        }
        if (event.key() == InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void removed() {
        super.removed();
        panningMap = false;
        PanelBlockEntity panel = resolveMaster();
        if (panel != null) {
            double gameTime = currentGameTime(0f);
            WallDisplayCache.Surface<MonitorViewState> surface = cache.getOrRender(panel, gameTime, false);
            surface.state.localFocused = false;
            surface.state.hoverX = -1;
            surface.state.hoverY = -1;
            surface.state.hoveredId = null;
            surface.state.focusedCoord = -1;
            surface.state.renamingAsset = false;
        }
        syncCursor(0f, 0f, true);
    }

    private void syncCursor(float nx, float ny, boolean closing) {
        long now = System.currentTimeMillis();
        if (!closing) {
            if (now - lastCursorSentMs < CURSOR_SYNC_INTERVAL_MS) {
                return;
            }
            if (Math.abs(nx - lastSentNx) < 0.005f && Math.abs(ny - lastSentNy) < 0.005f) {
                return;
            }
        }
        lastCursorSentMs = now;
        lastSentNx = nx;
        lastSentNy = ny;
        ClientPlayNetworking.send(new MonitorCursorPayload(masterPos, nx, ny, !closing));
    }
}
