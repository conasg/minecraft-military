package com.conasg.modernwarfare.mc.client.ui;

import com.conasg.modernengineering.mc.client.display.CrtGuiPrimitives;
import com.conasg.modernwarfare.core.ui.WorkspaceLayoutMode;
import com.conasg.modernwarfare.core.ui.WorkspaceLayoutState;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.client.ModernWarfareClient;
import com.conasg.modernwarfare.mc.comms.TacticalRadioItem;
import com.conasg.modernwarfare.mc.map.TacticalTabletItem;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.List;

/**
 * Unified {@code [Tab]} Tactical Workspace hosting the handheld VHF Radio pane (left) and
 * multi-level EUD Tablet pane (right) side-by-side, with 3-state sliding minimise-to-dominate
 * focus ({@code TABLET_ONLY <-> SPLIT <-> RADIO_ONLY}), remembered layout preference, and
 * side-edge restore tabs whenever one pane is minimised.
 */
public final class TacticalWorkspaceScreen extends Screen {

    private enum FocusTarget {
        RADIO,
        TABLET
    }

    @Nullable
    private final WorkspaceLayoutMode forcedSingle;
    private final TacticalRadioPane radioPane = new TacticalRadioPane();
    private final TacticalTabletPane tabletPane;

    private FocusTarget focusedPane = FocusTarget.TABLET;
    private WorkspaceLayoutState.ComputedLayout currentLayout;

    private TacticalWorkspaceScreen(@Nullable WorkspaceLayoutMode forcedSingle, @Nullable String initialTabletApp) {
        super(Component.literal("TACTICAL WORKSPACE"));
        this.forcedSingle = forcedSingle;
        this.tabletPane = new TacticalTabletPane(
                initialTabletApp != null ? initialTabletApp : WorkspaceLayoutPrefs.lastTabletAppId());
        if (forcedSingle == WorkspaceLayoutMode.RADIO_ONLY) {
            this.focusedPane = FocusTarget.RADIO;
        }
    }

    /** Opens the unified dual-pane workspace (or single pane if only one device is carried). */
    public static TacticalWorkspaceScreen openUnified() {
        return new TacticalWorkspaceScreen(null, null);
    }

    /** Opens only the Tablet pane (e.g. RMB held tablet in hotbar or Team shortcut). */
    public static TacticalWorkspaceScreen openTabletOnly(@Nullable String initialAppId) {
        return new TacticalWorkspaceScreen(WorkspaceLayoutMode.TABLET_ONLY, initialAppId);
    }

    /** Opens only the Radio pane (e.g. RMB held radio in hotbar). */
    public static TacticalWorkspaceScreen openRadioOnly() {
        return new TacticalWorkspaceScreen(WorkspaceLayoutMode.RADIO_ONLY, null);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        radioPane.init();
        tabletPane.init();
        recomputeLayout();
        if (currentLayout.effectiveMode() == WorkspaceLayoutMode.RADIO_ONLY) {
            focusedPane = FocusTarget.RADIO;
        } else if (currentLayout.effectiveMode() == WorkspaceLayoutMode.TABLET_ONLY) {
            focusedPane = FocusTarget.TABLET;
        }
    }

    @Override
    public void removed() {
        CrtGuiPrimitives.syncTextInput(this, false);
        super.removed();
        WorkspaceLayoutPrefs.setLastTabletAppId(tabletPane.activeAppId());
        radioPane.dispose();
        tabletPane.dispose();
    }

    private void recomputeLayout() {
        Minecraft mc = Minecraft.getInstance();
        boolean hasRadio = mc.player != null && !TacticalRadioItem.findAccessibleRadio(mc.player).isEmpty();
        boolean hasTablet = mc.player != null && !TacticalTabletItem.findAccessibleTablet(mc.player).isEmpty();
        currentLayout = WorkspaceLayoutPrefs.state().computeLayout(
                width, height, hasRadio, hasTablet, forcedSingle);
    }

    private void stepMinimiseLeft() {
        if (currentLayout == null || !currentLayout.dualCapable()) {
            return;
        }
        WorkspaceLayoutMode next = WorkspaceLayoutPrefs.state().minimiseLeft(true);
        WorkspaceLayoutPrefs.save();
        recomputeLayout();
        if (next == WorkspaceLayoutMode.TABLET_ONLY) {
            focusedPane = FocusTarget.TABLET;
        }
        playShiftSound(0.95f);
    }

    private void stepMinimiseRight() {
        if (currentLayout == null || !currentLayout.dualCapable()) {
            return;
        }
        WorkspaceLayoutMode next = WorkspaceLayoutPrefs.state().minimiseRight(true);
        WorkspaceLayoutPrefs.save();
        recomputeLayout();
        if (next == WorkspaceLayoutMode.RADIO_ONLY) {
            focusedPane = FocusTarget.RADIO;
        }
        playShiftSound(1.15f);
    }

    private void playShiftSound(float pitch) {
        if (minecraft != null && minecraft.player != null) {
            minecraft.player.playSound(ModernWarfareSounds.CONSOLE_CLICK, 0.25f, pitch);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        recomputeLayout();
        CrtGuiPrimitives.syncTextInput(this,
                radioPane.isCapturingTextInput() || tabletPane.isCapturingTextInput());
        g.fill(0, 0, width, height, 0x4C030705);

        boolean dual = currentLayout.dualCapable();

        // 1. Render Radio Pane (left in SPLIT, centered in RADIO_ONLY)
        var rRect = currentLayout.radioPane();
        if (!rRect.isEmpty()) {
            String radioMinLabel = dual
                    ? (currentLayout.effectiveMode() == WorkspaceLayoutMode.RADIO_ONLY ? "+" : "-")
                    : null;
            radioPane.render(g, font,
                    rRect.x(), rRect.y(), rRect.w(), rRect.h(),
                    mouseX, mouseY, partialTick,
                    focusedPane == FocusTarget.RADIO,
                    radioMinLabel,
                    dual ? this::stepMinimiseLeft : null,
                    this::onClose);
        }

        // 2. Render Tablet Pane (right in SPLIT, maximised in TABLET_ONLY)
        var tRect = currentLayout.tabletPane();
        if (!tRect.isEmpty()) {
            String tabletMinLabel = dual
                    ? (currentLayout.effectiveMode() == WorkspaceLayoutMode.TABLET_ONLY ? "+" : "-")
                    : null;
            tabletPane.render(g, font,
                    tRect.x(), tRect.y(), tRect.w(), tRect.h(),
                    mouseX, mouseY, partialTick,
                    focusedPane == FocusTarget.TABLET,
                    tabletMinLabel,
                    dual ? this::stepMinimiseRight : null,
                    this::onClose);
        }

        // 3. Render Left Edge Switcher Tab (when Radio is hidden in TABLET_ONLY)
        var leftTab = currentLayout.leftEdgeTab();
        if (!leftTab.isEmpty()) {
            drawEdgeTab(g, leftTab, true, "RADIO", radioPane.hasUnreadAlert(), mouseX, mouseY);
        }

        // 4. Render Right Edge Switcher Tab (when Tablet is hidden in RADIO_ONLY)
        var rightTab = currentLayout.rightEdgeTab();
        if (!rightTab.isEmpty()) {
            drawEdgeTab(g, rightTab, false, "EUD", false, mouseX, mouseY);
        }

        // 5. Unified top-layer tooltip rendering (never clipped by pane frames)
        String tip = null;
        if (!leftTab.isEmpty() && leftTab.contains(mouseX, mouseY)) {
            tip = "Restore Radio Pane (Split View)";
        } else if (!rightTab.isEmpty() && rightTab.contains(mouseX, mouseY)) {
            tip = "Restore EUD Tablet Pane (Split View)";
        } else {
            if (!rRect.isEmpty()) {
                tip = radioPane.hoveredTooltip(mouseX, mouseY);
            }
            if (tip == null && !tRect.isEmpty()) {
                tip = tabletPane.hoveredTooltip(mouseX, mouseY);
            }
        }
        if (tip != null && !tip.isBlank()) {
            CrtGuiPrimitives.drawTooltip(g, font, mouseX, mouseY, width, height, tip);
        }
    }

    private void drawEdgeTab(GuiGraphicsExtractor g, WorkspaceLayoutState.Rect rect,
                             boolean leftSide, String label, boolean alert, int mouseX, int mouseY) {
        boolean hov = rect.contains(mouseX, mouseY);
        int x = rect.x(), y = rect.y(), w = rect.w(), h = rect.h();
        // Rugged olive-drab bevelled hardware pull-tab matching the radio/tablet bezels
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF121614);
        g.fill(x, y, x + w, y + h, hov ? 0xFF5F6C51 : 0xFF4B5640);
        g.fill(x, y, x + w, y + 1, 0xFF7B8868);
        g.fill(x, y + h - 1, x + w, y + h, 0xFF282E22);
        if (leftSide) {
            g.fill(x + w - 1, y, x + w, y + h, 0xFF282E22);
        } else {
            g.fill(x, y, x + 1, y + h, 0xFF7B8868);
        }
        // Dark recessed inset label well
        g.fill(x + 2, y + 2, x + w - 2, y + h - 2, hov ? 0xFF152922 : 0xFF0C1713);
        CrtGuiPrimitives.drawBorder(g, x + 2, y + 2, w - 4, h - 4,
                hov ? CrtGuiPrimitives.WHITE : alert ? CrtGuiPrimitives.CYAN : 0xFF22503D);

        // Arrow indicator at top
        String arrow = leftSide ? ">" : "<";
        int aw = font.width(arrow);
        g.text(font, arrow, x + (w - aw) / 2, y + 5,
                hov ? CrtGuiPrimitives.WHITE : CrtGuiPrimitives.CYAN, false);

        // Vertical stacked label characters
        int sy = y + 18;
        for (int i = 0; i < label.length(); i++) {
            String ch = label.substring(i, i + 1);
            int cw = font.width(ch);
            g.text(font, ch, x + (w - cw) / 2, sy + i * 9,
                    hov ? CrtGuiPrimitives.WHITE : CrtGuiPrimitives.GREEN, false);
        }

        // Pulsing cyan alert dot if an unread radio SMS arrived while Radio is hidden
        if (alert) {
            boolean pulse = ((System.currentTimeMillis() / 360L) & 1L) == 0L;
            if (pulse) {
                g.fill(x + w / 2 - 2, y + h - 9,
                        x + w / 2 + 2, y + h - 5, CrtGuiPrimitives.CYAN);
            }
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (currentLayout == null) {
            recomputeLayout();
        }
        double mx = event.x();
        double my = event.y();

        // Check side edge switcher tabs first
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            if (currentLayout.leftEdgeTab().contains(mx, my)) {
                stepMinimiseRight(); // TABLET_ONLY -> SPLIT (brings Radio back in on left)
                focusedPane = FocusTarget.RADIO;
                return true;
            }
            if (currentLayout.rightEdgeTab().contains(mx, my)) {
                stepMinimiseLeft(); // RADIO_ONLY -> SPLIT (brings Tablet back in on right)
                focusedPane = FocusTarget.TABLET;
                return true;
            }
        }

        // Radio pane (include left PTT paddle overhang)
        var rRect = currentLayout.radioPane();
        if (!rRect.isEmpty() && mx >= rRect.x() - 8 && mx < rRect.x() + rRect.w() + 4
                && my >= rRect.y() - 2 && my < rRect.y() + rRect.h() + 2) {
            focusedPane = FocusTarget.RADIO;
            return radioPane.mouseClicked(event, doubled);
        }

        // Tablet pane
        var tRect = currentLayout.tabletPane();
        if (!tRect.isEmpty() && tRect.contains(mx, my)) {
            focusedPane = FocusTarget.TABLET;
            return tabletPane.mouseClicked(event, doubled);
        }

        // Left-clicking outside all active panes closes cleanly
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            onClose();
            return true;
        }
        return super.mouseClicked(event, doubled);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (focusedPane == FocusTarget.TABLET && tabletPane.mouseDragged(event, dragX, dragY)) {
            return true;
        }
        if (focusedPane == FocusTarget.RADIO && radioPane.mouseDragged(event, dragX, dragY)) {
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        boolean handled = radioPane.mouseReleased(event);
        handled |= tabletPane.mouseReleased(event);
        return handled || super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (currentLayout == null) {
            recomputeLayout();
        }
        if (currentLayout.radioPane().contains(mouseX, mouseY)
                && radioPane.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) {
            return true;
        }
        if (currentLayout.tabletPane().contains(mouseX, mouseY)
                && tabletPane.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void onFilesDrop(List<Path> files) {
        if (currentLayout != null && currentLayout.effectiveMode().showsTablet()) {
            tabletPane.filesDropped(files);
        }
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (focusedPane == FocusTarget.RADIO && currentLayout.effectiveMode().showsRadio()) {
            if (radioPane.charTyped(event)) {
                return true;
            }
        }
        if (focusedPane == FocusTarget.TABLET && currentLayout.effectiveMode().showsTablet()) {
            if (tabletPane.charTyped(event)) {
                return true;
            }
        }
        // Fallback: if focused pane isn't typing, allow radio 1-8 hotkeys when visible
        if (currentLayout != null && currentLayout.effectiveMode().showsRadio()
                && !tabletPane.isCapturingTextInput()
                && radioPane.charTyped(event)) {
            return true;
        }
        return super.charTyped(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_ESCAPE && tabletPane.cancelDialog()) {
            return true;
        }
        // Give active text-capturing pane first shot at Escape / Backspace / Enter / letters
        if (focusedPane == FocusTarget.RADIO && radioPane.isCapturingTextInput()) {
            if (radioPane.keyPressed(event)) {
                return true;
            }
        }
        if (focusedPane == FocusTarget.TABLET && tabletPane.isCapturingTextInput()) {
            if (tabletPane.keyPressed(event)) {
                return true;
            }
        }

        if (event.key() == InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (minecraft != null && (minecraft.options.keyInventory.matches(event)
                || ModernWarfareClient.TACTICAL_WORKSPACE_KEY.matches(event))) {
            onClose();
            return true;
        }

        if (focusedPane == FocusTarget.RADIO && radioPane.keyPressed(event)) {
            return true;
        }
        if (focusedPane == FocusTarget.TABLET && tabletPane.keyPressed(event)) {
            return true;
        }
        return super.keyPressed(event);
    }
}
