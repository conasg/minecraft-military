package com.conasg.modernwarfare.mc.client.ui.tablet;

import com.conasg.modernwarfare.mc.client.ui.ConfirmDialog;
import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernwarfare.core.team.TeamRecord;
import com.conasg.modernwarfare.mc.map.MapOverlayPayload;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/**
 * Modular application contract for multi-level apps hosted inside {@code TacticalTabletPane}.
 * Future systems (Field Cameras, UAV Ops, Strike Link, Intel Logs) simply implement this
 * interface and plug into the EUD app bar without touching workspace or bezel plumbing.
 */
public interface TabletApp {

    record Context(
            String teamId,
            @Nullable TeamRecord team,
            String dimId,
            long gameTick,
            double animTime,
            @Nullable MapOverlayPayload overlay,
            int hoverX,
            int hoverY,
            @Nullable String hoveredId,
            Runnable playClick,
            Consumer<String> switchApp,
            // Asks the player before something that is hard to take back
            Consumer<ConfirmDialog> ask
    ) {
        public boolean isHovered(String hitId) {
            return hitId != null && hitId.equals(hoveredId);
        }
    }

    String id();

    String label();

    int accentColor();

    @Nullable
    default String tabTooltip() {
        return null;
    }

    default void onActivate() {
    }

    void render(CrtCanvas c, int x, int y, int w, int h, Context ctx);

    /** Called when a registered hit region inside this app is left-clicked. */
    boolean handleHit(String hitId, double exactCanvasX, double exactCanvasY, Context ctx);

    /** Called on clicks within the app body that did not match a registered button hit. */
    default boolean onBodyClick(double exactCanvasX, double exactCanvasY, int button, Context ctx) {
        return false;
    }

    default boolean onMouseDragged(double exactCanvasX, double exactCanvasY,
                                   double dCanvasX, double dCanvasY, Context ctx) {
        return false;
    }

    default boolean onMouseReleased(Context ctx) {
        return false;
    }

    default boolean onMouseScrolled(double exactCanvasX, double exactCanvasY, double scrollY, Context ctx) {
        return false;
    }

    /** Files were dropped onto the game's window. {@code changed} has the page drawn again, for whatever comes later. */
    default void onFilesDropped(List<Path> files, Runnable changed) {
    }

    default boolean keyPressed(KeyEvent event, Context ctx) {
        return false;
    }

    default boolean charTyped(CharacterEvent event, Context ctx) {
        return false;
    }

    default boolean isCapturingTextInput() {
        return false;
    }
}
