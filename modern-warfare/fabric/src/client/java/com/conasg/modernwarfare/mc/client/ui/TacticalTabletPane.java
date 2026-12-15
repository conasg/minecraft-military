package com.conasg.modernwarfare.mc.client.ui;

import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernengineering.mc.client.display.CrtPixelFont;
import com.conasg.modernwarfare.core.team.TeamRecord;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.client.ClientTeamState;
import com.conasg.modernwarfare.mc.client.map.ClientMapStore;
import com.conasg.modernwarfare.mc.client.map.TacticalTabletScreen;
import com.conasg.modernwarfare.mc.client.ui.tablet.TabletApp;
import com.conasg.modernwarfare.mc.client.ui.tablet.TabletCommsApp;
import com.conasg.modernwarfare.mc.client.ui.tablet.TabletConfigApp;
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

import java.util.List;

import static com.conasg.modernengineering.mc.client.display.CrtCanvas.*;

/**
 * Reusable ruggedized military EUD Tablet pane built on a shared {@link CrtCanvas} with a
 * modular multi-level {@link TabletApp} switcher bar ({@code MAP}, {@code TEAM}, {@code NET},
 * {@code CFG}, and future apps). Embeddable inside {@link TacticalWorkspaceScreen} or standalone.
 */
public final class TacticalTabletPane implements TacticalPane {

    private static final int CANVAS_W = 456;
    private static final int CANVAS_H = 304;
    private static final int BEZEL = 7;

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
    private Runnable latestHeaderAction;
    @Nullable
    private Runnable latestCloseRequest;

    public TacticalTabletPane(@Nullable String initialAppId) {
        this.apps = List.of(
                new TabletMapApp(),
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
                activeApp.onActivate();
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
        activeApp.onActivate();
    }

    @Override
    public void dispose() {
        if (texture != null) {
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
                this::selectApp);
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

        int innerW = Math.max(180, w - BEZEL * 2);
        int innerH = Math.max(130, h - BEZEL * 2);
        double scale = Math.min((double) innerW / CANVAS_W, (double) innerH / CANVAS_H);
        dispW = Math.max(160, (int) Math.round(CANVAS_W * scale));
        dispH = Math.max(120, (int) Math.round(CANVAS_H * scale));
        dispX = x + (w - dispW) / 2;
        dispY = y + (h - dispH) / 2;

        int cx = toCanvasX(mouseX);
        int cy = toCanvasY(mouseY);
        hoverX = (cx >= 0 && cx < CANVAS_W) ? cx : -1;
        hoverY = (cy >= 0 && cy < CANVAS_H) ? cy : -1;
        hoveredId = (hoverX >= 0 && hoverY >= 0) ? canvas.hitTest(hoverX, hoverY) : null;

        renderCanvas(partialTick, headerActionLabel, onHeaderAction != null, onCloseRequest != null);
        canvas.flushToImage();
        texture.upload();

        // Ruggedized military EUD tablet housing
        int bx = dispX - BEZEL;
        int by = dispY - BEZEL;
        int bw = dispW + BEZEL * 2;
        int bh = dispH + BEZEL * 2;
        g.fill(bx, by, bx + bw, by + bh, 0xFF1A221E);
        g.fill(bx - 1, by - 1, bx + 12, by + 12, 0xFF0E1411);
        g.fill(bx + bw - 11, by - 1, bx + bw + 1, by + 12, 0xFF0E1411);
        g.fill(bx - 1, by + bh - 11, bx + 12, by + bh + 1, 0xFF0E1411);
        g.fill(bx + bw - 11, by + bh - 11, bx + bw + 1, by + bh + 1, 0xFF0E1411);
        int rimTop = focused ? 0xFF4C6C5A : 0xFF3E5246;
        g.fill(bx, by, bx + bw, by + 1, rimTop);
        g.fill(bx, by + bh - 1, bx + bw, by + bh, 0xFF0A0F0C);
        g.fill(bx, by, bx + 1, by + bh, rimTop);
        g.fill(bx + bw - 1, by, bx + bw, by + bh, 0xFF0A0F0C);

        g.blit(RenderPipelines.GUI_TEXTURED, textureId,
                dispX, dispY, 0f, 0f, dispW, dispH, CANVAS_W, CANVAS_H, CANVAS_W, CANVAS_H);
    }

    private void renderCanvas(float partialTick, @Nullable String headerActionLabel,
                              boolean showHeaderAction, boolean showClose) {
        CrtCanvas c = canvas;
        c.beginFrame(BG_DARK);
        c.drawRect(0, 0, CANVAS_W, CANVAS_H, BORDER_DIM);

        TabletApp.Context ctx = buildContext(partialTick);

        // 1. Top EUD Hardware Status Strip (no [PLAYER] prefix on solo players!)
        c.fillRect(1, 1, CANVAS_W - 2, 15, BG_HEADER);
        c.drawHLine(1, 16, CANVAS_W - 2, BORDER_DIM);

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
        c.drawText(6, 5, CrtPixelFont.truncate(callsign, 150, 1),
                team != null ? team.color().argb() : CYAN, 1);

        MapOverlayPayload ov = ctx.overlay();
        int sig = ov != null ? ov.selfSignalPercent() : 0;
        boolean jam = ov != null && ov.selfJamDominated();
        int buf = ov != null ? ov.selfBufferedTiles() : 0;
        String sigLabel = jam ? ("JAMMED " + sig + "%")
                : sig >= 8 ? ("SIG " + sig + "%")
                : "OFFLINE";
        int sigCol = jam ? RED : sig >= 45 ? GREEN : sig >= 8 ? AMBER : RED;
        c.drawText(164, 5, sigLabel, sigCol, 1);
        if (buf > 0) {
            c.drawText(246, 5, "BUF:" + buf, AMBER, 1);
        }

        String chLabel = TacticalTabletScreen.RadioChannelBridge.activeChannelLabel();
        c.drawText(298, 5, chLabel, CYAN, 1);

        int rx = CANVAS_W - 4;
        if (showClose) {
            rx -= 20;
            c.button(BTN_CLOSE, rx, 2, 20, 12, "X", RED, false, BTN_CLOSE.equals(hoveredId), 1,
                    "Close Tactical Workspace");
            rx -= 3;
        }
        if (showHeaderAction && headerActionLabel != null) {
            rx -= 26;
            c.button(BTN_HEADER_ACTION, rx, 2, 26, 12, headerActionLabel,
                    CYAN, false, BTN_HEADER_ACTION.equals(hoveredId), 1,
                    "Shift Layout Right\nRestore Radio / Hide Tablet");
        }

        // 2. Multi-Level Modular App Navigation Bar (clean, no redundant "EUD OS //" text)
        c.fillRect(1, 17, CANVAS_W - 2, 16, 0xFF09130E);
        c.drawHLine(1, 33, CANVAS_W - 2, BORDER_DIM);
        int tabX = 5;
        for (TabletApp app : apps) {
            String tabId = PREFIX_APP + app.id();
            boolean selected = app == activeApp;
            c.button(tabId, tabX, 19, 48, 12, app.label(),
                    app.accentColor(), selected, tabId.equals(hoveredId), 1,
                    app.tabTooltip());
            tabX += 52;
        }

        // 3. Active App Viewport
        activeApp.render(c, 1, 34, CANVAS_W - 2, CANVAS_H - 35, ctx);
        c.applyScanlines();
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

        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && hit != null) {
            if (BTN_CLOSE.equals(hit) && latestCloseRequest != null) {
                playClick();
                latestCloseRequest.run();
                return true;
            }
            if (BTN_HEADER_ACTION.equals(hit) && latestHeaderAction != null) {
                playClick();
                latestHeaderAction.run();
                return true;
            }
            if (hit.startsWith(PREFIX_APP)) {
                String id = hit.substring(PREFIX_APP.length());
                selectApp(id);
                playClick();
                return true;
            }
            if (activeApp.handleHit(hit, ecx, ecy, ctx)) {
                playClick();
                return true;
            }
        }
        return activeApp.onBodyClick(ecx, ecy, event.button(), ctx) || true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (canvas == null || dispW <= 0 || dispH <= 0) {
            return false;
        }
        double ecx = toCanvasExactX(event.x());
        double ecy = toCanvasExactY(event.y());
        double dCanvasX = dragX * CANVAS_W / dispW;
        double dCanvasY = dragY * CANVAS_H / dispH;
        return activeApp.onMouseDragged(ecx, ecy, dCanvasX, dCanvasY, buildContext(0f));
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        return canvas != null && activeApp.onMouseReleased(buildContext(0f));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (canvas == null) {
            return false;
        }
        double ecx = toCanvasExactX(mouseX);
        double ecy = toCanvasExactY(mouseY);
        if (ecx < 0 || ecx >= CANVAS_W || ecy < 0 || ecy >= CANVAS_H) {
            return false;
        }
        return activeApp.onMouseScrolled(ecx, ecy, scrollY, buildContext(0f));
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        return canvas != null && activeApp.keyPressed(event, buildContext(0f));
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        return canvas != null && activeApp.charTyped(event, buildContext(0f));
    }

    @Override
    public boolean isCapturingTextInput() {
        return activeApp.isCapturingTextInput();
    }

    private void playClick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.playSound(ModernWarfareSounds.CONSOLE_CLICK, 0.28f, 1.15f);
        }
    }
}
