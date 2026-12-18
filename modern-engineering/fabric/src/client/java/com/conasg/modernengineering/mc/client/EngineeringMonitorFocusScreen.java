package com.conasg.modernengineering.mc.client;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.mc.EngineeringMonitorBlockEntity;
import com.conasg.modernengineering.mc.MonitorKind;
import com.conasg.modernengineering.mc.client.display.AbstractWallDisplayFocusScreen;
import com.conasg.modernengineering.mc.client.display.WallDisplayCache;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * Pure immersive military-CRT Focus Mode for Modern Engineering multi-block wall monitors
 * (Data Network &amp; Power Grid), built on the shared {@link AbstractWallDisplayFocusScreen}.
 */
public final class EngineeringMonitorFocusScreen
        extends AbstractWallDisplayFocusScreen<EngineeringMonitorBlockEntity, EngineeringMonitorApps.ViewState> {

    public EngineeringMonitorFocusScreen(BlockPos masterPos) {
        super(Component.translatable("screen.modern_engineering.monitor"), masterPos, EngineeringMonitorApps.CACHE);
    }

    @Override
    @Nullable
    protected EngineeringMonitorBlockEntity resolveMaster() {
        if (minecraft == null || minecraft.level == null) {
            return null;
        }
        if (minecraft.level.getBlockEntity(masterPos) instanceof EngineeringMonitorBlockEntity be) {
            return be.master();
        }
        return null;
    }

    @Override
    protected boolean onHoverUpdate(EngineeringMonitorBlockEntity master,
                                    WallDisplayCache.Surface<EngineeringMonitorApps.ViewState> surface,
                                    int canvasX, int canvasY, boolean inside) {
        surface.state.localFocused = true;
        String prevHov = surface.state.hoveredId;
        surface.state.hoveredId = inside ? surface.canvas.hitTest(canvasX, canvasY) : null;
        return (prevHov == null && surface.state.hoveredId != null)
                || (prevHov != null && !prevHov.equals(surface.state.hoveredId))
                || surface.state.settingsOpen;
    }

    @Override
    protected boolean isDisplayPowered(EngineeringMonitorBlockEntity master) {
        return master.isPowered() && !master.isEmpDisabled();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return super.mouseClicked(event, doubleClick);
        }
        EngineeringMonitorBlockEntity master = resolveMaster();
        if (master == null) {
            return false;
        }
        WallDisplayCache.Surface<EngineeringMonitorApps.ViewState> surface = cache.getOrRender(master, 0.0, false);
        if (surface.canvas.hitRegionCount() == 0) {
            surface = cache.getOrRender(master, 0.0, true);
        }
        int cw = surface.canvas.width();
        int ch = surface.canvas.height();
        computeDisplayRect(cw, ch);
        if (handleCloseButtonClick(event.x(), event.y())) {
            return true;
        }
        int cx = toCanvasX((int) Math.round(event.x()), cw);
        int cy = toCanvasY((int) Math.round(event.y()), ch);
        if (cx < 0 || cx >= cw || cy < 0 || cy >= ch) {
            onClose();
            return true;
        }
        if (EngineeringMonitorApps.handleClick(master, surface.state, cx, cy, surface.canvas)) {
            cache.getOrRender(master, 0.0, true);
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        EngineeringMonitorBlockEntity master = resolveMaster();
        if (master != null && !DimensionInterference.isScrambled(master.getLevel())
                && master.kind() == MonitorKind.DATA && scrollY != 0.0) {
            WallDisplayCache.Surface<EngineeringMonitorApps.ViewState> surface = cache.getOrRender(master, 0.0, false);
            if (!surface.state.settingsOpen) {
                int delta = scrollY > 0.0 ? -1 : 1;
                surface.state.scrollOffset = Math.max(0, surface.state.scrollOffset + delta);
                cache.getOrRender(master, 0.0, true);
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    protected boolean isTextInputActive(WallDisplayCache.Surface<EngineeringMonitorApps.ViewState> surface) {
        return surface.state.settingsOpen;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        EngineeringMonitorBlockEntity master = resolveMaster();
        if (master != null && !DimensionInterference.isScrambled(master.getLevel())) {
            WallDisplayCache.Surface<EngineeringMonitorApps.ViewState> surface = cache.getOrRender(master, 0.0, false);
            if (EngineeringMonitorApps.handleChar(surface.state, (char) event.codepoint())) {
                cache.getOrRender(master, 0.0, true);
                return true;
            }
        }
        return super.charTyped(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        EngineeringMonitorBlockEntity master = resolveMaster();
        if (master != null && !DimensionInterference.isScrambled(master.getLevel())) {
            WallDisplayCache.Surface<EngineeringMonitorApps.ViewState> surface = cache.getOrRender(master, 0.0, false);
            if (EngineeringMonitorApps.handleKey(master, surface.state, event.key())) {
                cache.getOrRender(master, 0.0, true);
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
        EngineeringMonitorBlockEntity master = resolveMaster();
        if (master != null) {
            WallDisplayCache.Surface<EngineeringMonitorApps.ViewState> s = cache.getOrRender(master, 0.0, false);
            s.state.localFocused = false;
            s.state.hoveredId = null;
            s.state.settingsOpen = false;
            s.state.activeField = 0;
        }
    }
}
