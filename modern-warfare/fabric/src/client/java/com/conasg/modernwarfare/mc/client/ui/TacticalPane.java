package com.conasg.modernwarfare.mc.client.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

/**
 * Reusable embeddable UI pane contract for Modern Warfare tactical interfaces (Radio, EUD Tablet,
 * and future modular panes such as Field Cameras or Strike Consoles).
 */
public interface TacticalPane {

    /** Short uppercase label shown on edge switcher tabs and pane headers. */
    String label();

    default void init() {
    }

    /**
     * Renders the pane cleanly inside the given screen rectangle {@code (x, y, w, h)}.
     *
     * @param headerActionLabel optional compact header button (e.g. {@code "<"} or {@code ">"} to
     *                          minimise this pane in dual-pane mode), or {@code null} if standalone
     * @param onHeaderAction    callback invoked when the header minimise button is clicked
     * @param onCloseRequest    callback invoked when the pane's close button is clicked
     */
    void render(GuiGraphicsExtractor g, Font font,
                int x, int y, int w, int h,
                int mouseX, int mouseY, float partialTick,
                boolean focused,
                String headerActionLabel,
                Runnable onHeaderAction,
                Runnable onCloseRequest);

    boolean mouseClicked(MouseButtonEvent event, boolean doubled);

    default boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        return false;
    }

    default boolean mouseReleased(MouseButtonEvent event) {
        return false;
    }

    default boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return false;
    }

    default boolean keyPressed(KeyEvent event) {
        return false;
    }

    default boolean charTyped(CharacterEvent event) {
        return false;
    }

    /** True while a text input field inside this pane owns keyboard focus. */
    default boolean isCapturingTextInput() {
        return false;
    }

    /** Optional tooltip text for the control currently under {@code (mouseX, mouseY)}. */
    @org.jetbrains.annotations.Nullable
    default String hoveredTooltip(int mouseX, int mouseY) {
        return null;
    }

    /** True when the pane has an unread alert to pulse on its off-screen edge tab. */
    default boolean hasUnreadAlert() {
        return false;
    }

    default void clearUnreadAlert() {
    }

    default void dispose() {
    }
}
