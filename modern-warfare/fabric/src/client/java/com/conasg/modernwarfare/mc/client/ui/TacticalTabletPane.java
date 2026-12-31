package com.conasg.modernwarfare.mc.client.ui;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.core.ui.TacticalChrome;
import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernengineering.mc.client.display.CrtPixelFont;
import com.conasg.modernwarfare.core.team.TeamRecord;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.client.ClientTeamState;
import com.conasg.modernwarfare.mc.client.emblem.ClientEmblems;
import com.conasg.modernwarfare.mc.client.map.ClientMapStore;
import com.conasg.modernwarfare.mc.client.ui.tablet.TabletApp;
import com.conasg.modernwarfare.mc.client.ui.tablet.TabletCommsApp;
import com.conasg.modernwarfare.mc.client.ui.tablet.TabletConfigApp;
import com.conasg.modernwarfare.mc.client.ui.tablet.TabletFireApp;
import com.conasg.modernwarfare.mc.client.ui.tablet.TabletMapApp;
import com.conasg.modernwarfare.mc.client.ui.tablet.TabletTeamApp;
import com.conasg.modernwarfare.mc.map.MapOverlayPayload;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.List;

import static com.conasg.modernengineering.mc.client.display.CrtCanvas.*;

/**
 * Reusable ruggedized military EUD Tablet pane built on {@link CrtCanvas} + {@link TacticalChrome}:
 * renders the olive-drab chamfered bezel, gunmetal corner bumpers with screws, side rubber grip
 * pads, embedded top-right hardware buttons, classic mobile signal bars / red offline icon, and
 * modular multi-level {@link TabletApp} switcher ({@code MAP}, {@code FIRE}, {@code TEAM}, {@code NET}, {@code CFG}).
 */
public final class TacticalTabletPane implements TacticalPane {

    /** Total canvas size including the rugged olive-drab bezel &amp; corner bumpers (inner screen = 456x304). */
    public static final int CANVAS_W = 485;
    public static final int CANVAS_H = 337;

    private static final String BTN_HEADER_ACTION = "eud:hdr_act";
    private static final String BTN_CLOSE = "eud:close";
    private static final String PREFIX_APP = "eud:app:";

    private final List<TabletApp> apps;
    private TabletApp activeApp;

    private DynamicTexture texture;
    private Identifier textureId;
    private CrtCanvas canvas;

    private int dispX, dispY, dispW, dispH;
    private int hoverX = -1, hoverY = -1;
    @Nullable
    private String hoveredId;
    @Nullable
    private String pressedId;
    @Nullable
    private Runnable latestHeaderAction;
    @Nullable
    private Runnable latestCloseRequest;
    @Nullable
    private ConfirmDialog dialog;
    private boolean dirty = true;
    private int lastStateHash = 0;
    private long lastUploadMs = 0L;

    public TacticalTabletPane(@Nullable String initialAppId) {
        this.apps = List.of(
                new TabletMapApp(),
                new TabletFireApp(),
                new TabletTeamApp(),
                new TabletCommsApp(),
                new TabletConfigApp());
        this.activeApp = apps.getFirst();
        if (initialAppId != null) {
            selectApp(initialAppId);
        }
    }

    @Override
    public String label() {
        return "TABLET";
    }

    public String activeAppId() {
        return activeApp.id();
    }

    public void selectApp(String appId) {
        for (TabletApp app : apps) {
            if (app.id().equalsIgnoreCase(appId)) {
                activeApp = app;
                dialog = null;
                activeApp.onActivate();
                dirty = true;
                return;
            }
        }
    }

    @Override
    public void init() {
        if (texture == null) {
            NativeImage img = new NativeImage(CANVAS_W, CANVAS_H, false);
            texture = new DynamicTexture(() -> "mw_tactical_eud_pane", img);
            textureId = ModernWarfare.id("dynamic/tactical_eud_pane");
            Minecraft.getInstance().getTextureManager().register(textureId, texture);
            canvas = new CrtCanvas(img);
        }
        dirty = true;
        activeApp.onActivate();
    }

    @Override
    public void dispose() {
        dialog = null;
        pressedId = null;
        dirty = true;
        if (texture != null) {
            if (textureId != null) {
                Minecraft.getInstance().getTextureManager().release(textureId);
            }
            texture.close();
            texture = null;
            canvas = null;
        }
    }

    private double toCanvasExactX(double mouseX) {
        return dispW <= 0 ? -1.0 : ((mouseX - dispX) / dispW) * CANVAS_W;
    }

    private double toCanvasExactY(double mouseY) {
        return dispH <= 0 ? -1.0 : ((mouseY - dispY) / dispH) * CANVAS_H;
    }

    private int toCanvasX(double mouseX) {
        return dispW <= 0 ? -1 : (int) Math.floor(toCanvasExactX(mouseX));
    }

    private int toCanvasY(double mouseY) {
        return dispH <= 0 ? -1 : (int) Math.floor(toCanvasExactY(mouseY));
    }

    private TabletApp.Context buildContext(float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        String teamId = ClientTeamState.teamId();
        TeamRecord team = ClientTeamState.team();
        String dimId = mc.level != null ? mc.level.dimension().identifier().toString() : "minecraft:overworld";
        long gameTick = mc.level != null ? mc.level.getGameTime() : 0L;
        MapOverlayPayload ov = ClientMapStore.overlay(teamId, dimId);
        return new TabletApp.Context(
                teamId, team, dimId, gameTick, gameTick + partialTick, ov,
                hoverX, hoverY, hoveredId,
                this::playClick,
                this::selectApp,
                question -> dialog = question);
    }

    @Override
    public void render(GuiGraphicsExtractor g, Font font,
                       int x, int y, int w, int h,
                       int mouseX, int mouseY, float partialTick,
                       boolean focused,
                       String headerActionLabel,
                       Runnable onHeaderAction,
                       Runnable onCloseRequest) {
        if (canvas == null || texture == null) {
            init();
        }
        this.latestHeaderAction = onHeaderAction;
        this.latestCloseRequest = onCloseRequest;

        double scale = Math.min((double) w / CANVAS_W, (double) h / CANVAS_H);
        dispW = Math.max(140, (int) Math.round(CANVAS_W * scale));
        dispH = Math.max(100, (int) Math.round(CANVAS_H * scale));
        dispX = x + (w - dispW) / 2;
        dispY = y + (h - dispH) / 2;

        int cx = toCanvasX(mouseX);
        int cy = toCanvasY(mouseY);
        hoverX = (cx >= 0 && cx < CANVAS_W) ? cx : -1;
        hoverY = (cy >= 0 && cy < CANVAS_H) ? cy : -1;
        hoveredId = (hoverX >= 0 && hoverY >= 0) ? canvas.hitTest(hoverX, hoverY) : null;

        long now = System.currentTimeMillis();
        boolean blink = ((now / 420L) & 1L) == 0L;
        Minecraft mcState = Minecraft.getInstance();
        boolean dimScrambled = mcState.level != null && DimensionInterference.isScrambled(mcState.level);
        boolean mapActive = "map".equals(activeApp.id()) || "fire".equals(activeApp.id());
        int stateHash = java.util.Objects.hash(
                activeApp.id(),
                hoveredId,
                pressedId,
                dialog,
                focused,
                headerActionLabel,
                onHeaderAction != null,
                onCloseRequest != null,
                ClientMapStore.revision(),
                TabletFireApp.revision(),
                ClientEmblems.revision(),
                ClientTeamState.team(),
                ClientTeamState.invites().size(),
                ClientTeamState.candidates(),
                ClientTeamState.statusMessage(),
                RadioChannelBridge.activeChannelLabel(),
                dimScrambled,
                mapActive ? hoverX : 0,
                mapActive ? hoverY : 0,
                activeApp.isCapturingTextInput() && blink);
        boolean animDue = (dimScrambled || mapActive) && (now - lastUploadMs >= 66L);
        if (dirty || stateHash != lastStateHash || animDue) {
            dirty = false;
            lastStateHash = stateHash;
            lastUploadMs = now;
            renderCanvas(partialTick, focused, headerActionLabel, onHeaderAction != null, onCloseRequest != null);
            canvas.flushToImage();
            texture.upload();
        }

        g.blit(RenderPipelines.GUI_TEXTURED, textureId,
                dispX, dispY, 0f, 0f, dispW, dispH, CANVAS_W, CANVAS_H, CANVAS_W, CANVAS_H);
    }

    private void renderCanvas(float partialTick, boolean focused,
                              @Nullable String headerActionLabel,
                              boolean showHeaderAction, boolean showClose) {
        CrtCanvas c = canvas;
        c.beginFrame(0x00000000);

        // 1. Ruggedized olive-drab tablet housing + corner bumpers + embedded bezel hardware buttons
        TacticalChrome.Rect scr = TacticalChrome.drawTabletChassis(
                c, 0, 0, CANVAS_W - 1, CANVAS_H - 1,
                focused,
                showHeaderAction ? BTN_HEADER_ACTION : null,
                headerActionLabel,
                "+".equals(headerActionLabel) ? "Restore Radio Pane" : "Minimise EUD Tablet Pane",
                showClose ? BTN_CLOSE : null,
                "Close Tactical Workspace",
                hoveredId, pressedId);

        int sx = scr.x();
        int sy = scr.y();
        int sw = scr.w();
        int sh = scr.h();

        c.fillRect(sx, sy, sw, sh, BG_DARK);
        c.drawRect(sx, sy, sw, sh, BORDER_DIM);

        Minecraft mcCheck = Minecraft.getInstance();
        boolean dimScrambled = mcCheck.level != null && DimensionInterference.isScrambled(mcCheck.level);
        boolean appScrambled = dimScrambled && isRfDependentApp(activeApp.id());

        TabletApp.Context ctx = buildContext(partialTick);

        // 2. Clean Phosphor Status Strip inside screen (callsign left, channel + mobile signal bars right)
        c.fillRect(sx + 1, sy + 1, sw - 2, 15, BG_HEADER);
        c.drawHLine(sx + 1, sy + 16, sw - 2, BORDER_DIM);

        TeamRecord team = ctx.team();
        String callsign;
        if (team == null) {
            Minecraft mc = Minecraft.getInstance();
            callsign = mc.player != null ? mc.player.getName().getString() : "EUD";
        } else if (team.solo()) {
            callsign = team.name();
        } else {
            callsign = "[" + team.callsign() + "] " + team.name();
        }
        c.drawText(sx + 6, sy + 5, CrtPixelFont.truncate(callsign, 190, 1),
                team != null ? team.color().argb() : CYAN, 1);

        MapOverlayPayload ov = ctx.overlay();
        int sig = dimScrambled ? 0 : (ov != null ? ov.selfSignalPercent() : 0);
        boolean jam = dimScrambled || (ov != null && ov.selfJamDominated());

        // Classic 5-bar mobile signal icon (or red offline icon) off to the far right
        int sigRightX = sx + sw - 6;
        TacticalChrome.drawSignalIcon(c, sigRightX, sy + 13, 10, 5, sig, jam);
        int sigW = TacticalChrome.signalIconWidth(5);
        String sigTip = dimScrambled
                ? "Signal Scrambled (" + DimensionInterference.detailWarning(mcCheck.level) + ")"
                : (jam ? "RF Link Jammed" : sig >= 8 ? ("RF Link Active (" + sig + "%)") : "RF Link Offline (Local Cache)");
        c.registerHit("eud:sig_icon", sigRightX - sigW - 1, sy + 2, sigW + 2, 12, sigTip);

        String chLabel = RadioChannelBridge.activeChannelLabel();
        c.drawRightText(sigRightX - sigW - 10, sy + 5, chLabel, dimScrambled ? RED : CYAN, 1);

        // 3. Modular Multi-Level App Navigation Bar (always accessible so TEAM & CFG stay usable)
        c.fillRect(sx + 1, sy + 17, sw - 2, 16, 0xFF0A1612);
        c.drawHLine(sx + 1, sy + 33, sw - 2, BORDER_DIM);
        int tabX = sx + 5;
        for (TabletApp app : apps) {
            String tabId = PREFIX_APP + app.id();
            boolean selected = app == activeApp;
            c.button(tabId, tabX, sy + 19, 48, 12, app.label(),
                    app.accentColor(), selected, tabId.equals(hoveredId), 1,
                    app.tabTooltip());
            tabX += 52;
        }

        // 4. Active App Viewport + scanlines restricted cleanly to the recessed screen glass
        if (appScrambled) {
            c.drawScrambledStatic(sx + 1, sy + 34, sw - 2, sh - 35,
                    DimensionInterference.SHORT_TAG,
                    DimensionInterference.detailWarning(mcCheck.level),
                    System.currentTimeMillis());
        } else {
            activeApp.render(c, sx + 1, sy + 34, sw - 2, sh - 35, ctx);
        }
        ConfirmDialog question = dialog;
        if (question != null) {
            question.draw(c, sx + 1, sy + 1, sw - 2, sh - 2, hoveredId);
        }
        c.applyScanlines(sx, sy, sw, sh);
    }

    private static boolean isRfDependentApp(String appId) {
        return !"team".equals(appId) && !"cfg".equals(appId);
    }

    private boolean isActiveAppScrambled() {
        Minecraft mcCheck = Minecraft.getInstance();
        return mcCheck.level != null
                && DimensionInterference.isScrambled(mcCheck.level)
                && isRfDependentApp(activeApp.id());
    }

    @Override
    @Nullable
    public String hoveredTooltip(int mouseX, int mouseY) {
        if (canvas == null) {
            return null;
        }
        int cx = toCanvasX(mouseX);
        int cy = toCanvasY(mouseY);
        if (cx < 0 || cx >= CANVAS_W || cy < 0 || cy >= CANVAS_H) {
            return null;
        }
        return canvas.tooltipAt(cx, cy);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (canvas == null) {
            return false;
        }
        double ecx = toCanvasExactX(event.x());
        double ecy = toCanvasExactY(event.y());
        int cx = (int) Math.floor(ecx);
        int cy = (int) Math.floor(ecy);
        if (cx < 0 || cx >= CANVAS_W || cy < 0 || cy >= CANVAS_H) {
            return false;
        }
        TabletApp.Context ctx = buildContext(0f);
        String hit = canvas.hitTest(cx, cy);
        pressedId = hit;
        dirty = true;

        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && hit != null) {
            Runnable closeAction = latestCloseRequest;
            if (BTN_CLOSE.equals(hit) && closeAction != null) {
                playClick();
                closeAction.run();
                return true;
            }
            Runnable headerAction = latestHeaderAction;
            if (BTN_HEADER_ACTION.equals(hit) && headerAction != null) {
                playClick();
                headerAction.run();
                return true;
            }
            ConfirmDialog question = dialog;
            if (question != null) {
                if (question.click(hit)) {
                    dialog = null;
                    playClick();
                }
                return true;
            }
            if (hit.startsWith(PREFIX_APP)) {
                String id = hit.substring(PREFIX_APP.length());
                selectApp(id);
                playClick();
                return true;
            }
            if (isActiveAppScrambled()) {
                return true;
            }
            if (activeApp.handleHit(hit, ecx, ecy, ctx)) {
                playClick();
                return true;
            }
        }
        if (isActiveAppScrambled() || dialog != null) {
            return true;
        }
        activeApp.onBodyClick(ecx, ecy, event.button(), ctx);
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (canvas == null || dispW <= 0 || dispH <= 0 || isActiveAppScrambled() || dialog != null) {
            return false;
        }
        double ecx = toCanvasExactX(event.x());
        double ecy = toCanvasExactY(event.y());
        double dCanvasX = dragX * CANVAS_W / dispW;
        double dCanvasY = dragY * CANVAS_H / dispH;
        boolean handled = activeApp.onMouseDragged(ecx, ecy, dCanvasX, dCanvasY, buildContext(0f));
        if (handled) {
            dirty = true;
        }
        return handled;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        pressedId = null;
        dirty = true;
        return canvas != null && activeApp.onMouseReleased(buildContext(0f));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (canvas == null || isActiveAppScrambled() || dialog != null) {
            return false;
        }
        double ecx = toCanvasExactX(mouseX);
        double ecy = toCanvasExactY(mouseY);
        if (ecx < 0 || ecx >= CANVAS_W || ecy < 0 || ecy >= CANVAS_H) {
            return false;
        }
        boolean handled = activeApp.onMouseScrolled(ecx, ecy, scrollY, buildContext(0f));
        if (handled) {
            dirty = true;
        }
        return handled;
    }

    public void filesDropped(List<Path> files) {
        if (!isActiveAppScrambled() && dialog == null) {
            activeApp.onFilesDropped(files, () -> dirty = true);
            dirty = true;
        }
    }

    /** Closes the question that is open, without doing what it asks about. */
    public boolean cancelDialog() {
        boolean open = dialog != null;
        dialog = null;
        dirty |= open;
        return open;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (isActiveAppScrambled() || dialog != null) {
            return false;
        }
        boolean handled = canvas != null && activeApp.keyPressed(event, buildContext(0f));
        if (handled) {
            dirty = true;
        }
        return handled;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (isActiveAppScrambled() || dialog != null) {
            return false;
        }
        boolean handled = canvas != null && activeApp.charTyped(event, buildContext(0f));
        if (handled) {
            dirty = true;
        }
        return handled;
    }

    @Override
    public boolean isCapturingTextInput() {
        if (isActiveAppScrambled() || dialog != null) {
            return false;
        }
        return activeApp.isCapturingTextInput();
    }

    private void playClick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.playSound(ModernWarfareSounds.CONSOLE_CLICK, 0.28f, 1.15f);
        }
    }
}
