package com.conasg.modernwarfare.mc.client.map;

import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernengineering.mc.client.display.CrtPixelFont;
import com.conasg.modernwarfare.core.map.ChunkTile;
import com.conasg.modernwarfare.core.map.TacticalPoi;
import com.conasg.modernwarfare.core.team.TeamRecord;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.client.ClientTeamState;
import com.conasg.modernwarfare.mc.client.TeamScreen;
import com.conasg.modernwarfare.mc.map.MapOverlayPayload;
import com.conasg.modernwarfare.mc.map.PoiActionPayload;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

import static com.conasg.modernengineering.mc.client.display.CrtCanvas.*;

/**
 * Interactive hold-up ruggedized military EUD tablet screen built directly on {@link CrtCanvas}
 * and the shared {@link TacticalMapRenderer}.
 */
public class TacticalTabletScreen extends Screen {

    private static final int CANVAS_W = 440;
    private static final int CANVAS_H = 284;
    private static final int BEZEL = 10;

    private static final String BTN_CLOSE = "tab:close";
    private static final String BTN_ZOOM_IN = "tab:zin";
    private static final String BTN_ZOOM_OUT = "tab:zout";
    private static final String BTN_CTR = "tab:ctr";
    private static final String BTN_GRID = "tab:grid";
    private static final String BTN_RLY = "tab:rly";
    private static final String BTN_TEAM = "tab:team";
    private static final String BTN_DROP_POI = "tab:drop_poi";
    private static final String BTN_POI_PRIO = "tab:poi_prio";
    private static final String BTN_POI_CAT = "tab:poi_cat";
    private static final String BTN_POI_SAVE = "tab:poi_save";
    private static final String BTN_POI_DEL = "tab:poi_del";
    private static final String FIELD_POI_TITLE = "tab:poi_title";

    private DynamicTexture texture;
    private Identifier textureId;
    private CrtCanvas canvas;

    private double centerX;
    private double centerZ;
    private double halfSpan = 160.0;
    private boolean initializedPos;
    private boolean showGrid = true;
    private boolean showRelays = true;
    private boolean dropPoiMode;

    private boolean panning;
    private int dispX, dispY, dispW, dispH;
    private int mapX, mapY, mapW, mapH;
    private double pxPerBlock = 1.0;

    private int hoverX = -1, hoverY = -1;
    @Nullable
    private String hoveredId;

    // Selected / editing NATO POI state
    @Nullable
    private UUID selectedPoiId;
    private boolean editingTitle;
    private String editTitle = "TGT";
    private TacticalPoi.Priority editPriority = TacticalPoi.Priority.HIGH_HOSTILE;
    private TacticalPoi.Category editCategory = TacticalPoi.Category.TARGET;
    private int editX;
    private int editZ;

    public TacticalTabletScreen() {
        super(Component.literal("TACTICAL EUD TABLET"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        if (texture == null) {
            NativeImage img = new NativeImage(CANVAS_W, CANVAS_H, false);
            texture = new DynamicTexture(() -> "mw_tactical_tablet", img);
            textureId = ModernWarfare.id("dynamic/tactical_tablet");
            Minecraft.getInstance().getTextureManager().register(textureId, texture);
            canvas = new CrtCanvas(img);
        }
        if (!initializedPos && minecraft != null && minecraft.player != null) {
            centerX = minecraft.player.getX();
            centerZ = minecraft.player.getZ();
            initializedPos = true;
        }
    }

    @Override
    public void removed() {
        super.removed();
        if (texture != null) {
            texture.close();
            texture = null;
            canvas = null;
        }
    }

    private void computeLayout() {
        int maxW = Math.max(220, (int) (width * 0.84) - BEZEL * 2);
        int maxH = Math.max(160, (int) (height * 0.84) - BEZEL * 2);
        double scale = Math.min((double) maxW / CANVAS_W, (double) maxH / CANVAS_H);
        dispW = Math.max(200, (int) Math.round(CANVAS_W * scale));
        dispH = Math.max(140, (int) Math.round(CANVAS_H * scale));
        dispX = (width - dispW) / 2;
        dispY = (height - dispH) / 2;
    }

    private int toCanvasX(double mouseX) {
        return dispW <= 0 ? -1 : (int) Math.floor(((mouseX - dispX) / dispW) * CANVAS_W);
    }

    private int toCanvasY(double mouseY) {
        return dispH <= 0 ? -1 : (int) Math.floor(((mouseY - dispY) / dispH) * CANVAS_H);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        com.conasg.modernengineering.mc.client.display.CrtGuiPrimitives.syncTextInput(this, editingTitle);
        if (canvas == null || texture == null) {
            return;
        }
        // Subtle vignette only so the live world remains visible around the held tablet bezel
        g.fill(0, 0, width, height, 0x44030705);
        computeLayout();

        int cx = toCanvasX(mouseX);
        int cy = toCanvasY(mouseY);
        hoverX = (cx >= 0 && cx < CANVAS_W) ? cx : -1;
        hoverY = (cy >= 0 && cy < CANVAS_H) ? cy : -1;
        hoveredId = (hoverX >= 0 && hoverY >= 0) ? canvas.hitTest(hoverX, hoverY) : null;

        renderTabletCanvas(partialTick);
        canvas.flushToImage();
        texture.upload();

        // Ruggedized military EUD tablet outer housing
        int bx = dispX - BEZEL;
        int by = dispY - BEZEL;
        int bw = dispW + BEZEL * 2;
        int bh = dispH + BEZEL * 2;
        g.fill(bx, by, bx + bw, by + bh, 0xFF1A221E);
        // Corner bumper pads
        g.fill(bx - 2, by - 2, bx + 16, by + 16, 0xFF0E1411);
        g.fill(bx + bw - 14, by - 2, bx + bw + 2, by + 16, 0xFF0E1411);
        g.fill(bx - 2, by + bh - 14, bx + 16, by + bh + 2, 0xFF0E1411);
        g.fill(bx + bw - 14, by + bh - 14, bx + bw + 2, by + bh + 2, 0xFF0E1411);
        // Outer metallic bevel
        g.fill(bx, by, bx + bw, by + 1, 0xFF3E5246);
        g.fill(bx, by + bh - 1, bx + bw, by + bh, 0xFF0A0F0C);
        g.fill(bx, by, bx + 1, by + bh, 0xFF3E5246);
        g.fill(bx + bw - 1, by, bx + bw, by + bh, 0xFF0A0F0C);

        g.blit(RenderPipelines.GUI_TEXTURED, textureId,
                dispX, dispY, 0f, 0f, dispW, dispH, CANVAS_W, CANVAS_H, CANVAS_W, CANVAS_H);
    }

    private void renderTabletCanvas(float partialTick) {
        CrtCanvas c = canvas;
        c.beginFrame(BG_DARK);
        c.drawRect(0, 0, CANVAS_W, CANVAS_H, BORDER_DIM);

        String teamId = ClientTeamState.teamId();
        TeamRecord team = ClientTeamState.team();
        String dimId = currentDimId();
        long gameTick = currentGameTick();
        double animTime = gameTick + partialTick;
        MapOverlayPayload ov = ClientMapStore.overlay(teamId, dimId);

        // 1. Top EUD Status Bar
        c.fillRect(1, 1, CANVAS_W - 2, 16, BG_HEADER);
        c.drawHLine(1, 17, CANVAS_W - 2, BORDER_DIM);
        String callsign = (team != null && !team.solo())
                ? ("[" + team.callsign() + "] " + team.name())
                : (team != null ? team.name() : "EUD");
        c.drawText(6, 5, CrtPixelFont.truncate(callsign, 150, 1),
                team != null ? team.color().argb() : CYAN, 1);

        int sig = ov != null ? ov.selfSignalPercent() : 0;
        boolean jam = ov != null && ov.selfJamDominated();
        int buf = ov != null ? ov.selfBufferedTiles() : 0;
        String sigLabel = jam ? ("JAMMED " + sig + "%")
                : sig >= 8 ? ("SIG " + sig + "%")
                : "OFFLINE CACHED";
        int sigCol = jam ? RED : sig >= 45 ? GREEN : sig >= 8 ? AMBER : RED;
        c.drawText(164, 5, sigLabel, sigCol, 1);

        if (buf > 0) {
            c.drawText(262, 5, "BUF:" + buf, AMBER, 1);
        }

        // Active radio channel readout (populated cleanly by Phase 5 RadioClientState)
        String chLabel = RadioChannelBridge.activeChannelLabel();
        c.drawText(312, 5, chLabel, CYAN, 1);

        c.button(BTN_TEAM, CANVAS_W - 76, 3, 36, 12, "TEAM", CYAN, false, isHov(BTN_TEAM), 1);
        c.button(BTN_CLOSE, CANVAS_W - 36, 3, 32, 12, "EXIT", RED, false, isHov(BTN_CLOSE), 1);

        // 2. Main Map + Right NATO POI Drawer
        int sideW = 128;
        mapX = 4;
        mapY = 20;
        mapW = CANVAS_W - sideW - 10;
        mapH = CANVAS_H - 36;
        pxPerBlock = (Math.min(mapW, mapH) * 0.5) / Math.max(8.0, halfSpan);

        c.fillRect(mapX, mapY, mapW, mapH, 0xFF040A07);
        c.setClip(mapX + 1, mapY + 1, mapW - 2, mapH - 2);

        var view = new TacticalMapRenderer.ViewParams(
                mapX, mapY, mapW, mapH,
                centerX, centerZ,
                pxPerBlock, 0,
                teamId, dimId, gameTick,
                showGrid, showRelays, true, true,
                selectedPoiId, true);
        TacticalMapRenderer.renderBaseAndOverlays(c, view, animTime);

        // Local player self marker (always visible on your own tablet even when dark!)
        if (minecraft != null && minecraft.player != null) {
            int sx = (int) Math.round(view.worldToScreenX(minecraft.player.getX(), minecraft.player.getZ()));
            int sy = (int) Math.round(view.worldToScreenY(minecraft.player.getX(), minecraft.player.getZ()));
            c.drawCircle(sx, sy, 4, GREEN);
            double rad = Math.toRadians(minecraft.player.getYRot());
            c.drawLine(sx, sy,
                    sx + (int) Math.round(-Math.sin(rad) * 7.0),
                    sy + (int) Math.round(Math.cos(rad) * 7.0), GREEN);
        }

        // Top-right map toolbar
        int bx = mapX + mapW - 16;
        int by = mapY + 3;
        c.button(BTN_ZOOM_IN, bx, by, 13, 12, "+", GREEN, false, isHov(BTN_ZOOM_IN), 1);
        bx -= 15;
        c.button(BTN_ZOOM_OUT, bx, by, 13, 12, "-", GREEN, false, isHov(BTN_ZOOM_OUT), 1);
        bx -= 24;
        c.button(BTN_CTR, bx, by, 22, 12, "CTR", CYAN, false, isHov(BTN_CTR), 1);
        bx -= 26;
        c.button(BTN_GRID, bx, by, 24, 12, "GRD", GREEN, showGrid, isHov(BTN_GRID), 1);
        bx -= 26;
        c.button(BTN_RLY, bx, by, 24, 12, "RLY", CYAN, showRelays, isHov(BTN_RLY), 1);

        if (dropPoiMode) {
            c.fillRect(mapX + 4, mapY + 4, 120, 11, 0xCC1A2810);
            c.drawText(mapX + 6, mapY + 6, "CLICK MAP TO DROP POI", AMBER, 1);
        }

        c.clearClip();
        c.drawRect(mapX, mapY, mapW, mapH, BORDER_DIM);

        // 3. Right NATO POI Intel / Editor Sidebar
        int sx = mapX + mapW + 4;
        int sy = mapY;
        int sh = mapH;
        c.fillRect(sx, sy, sideW, sh, BG_PANEL);
        c.drawRect(sx, sy, sideW, sh, BORDER_DIM);

        int px = sx + 5;
        int pw = sideW - 10;
        int py = sy + 5;

        c.drawText(px, py, "NATO POI INTEL", GREEN, 1);
        py += 11;

        c.button(BTN_DROP_POI, px, py, pw, 14,
                dropPoiMode ? "CANCEL DROP" : "+ DROP NEW POI",
                dropPoiMode ? AMBER : CYAN, dropPoiMode, isHov(BTN_DROP_POI), 1);
        py += 18;

        if (selectedPoiId != null) {
            TacticalPoi existing = findPoi(teamId, dimId, selectedPoiId);
            boolean blink = ((int) (animTime / 8.0) & 1) == 0;
            c.drawText(px, py, "TITLE", editingTitle ? AMBER : GREEN_MID, 1);
            py += 8;
            c.fillRect(px, py, pw, 14, editingTitle ? 0xFF13241A : BG_DARK);
            c.drawRect(px, py, pw, 14, editingTitle ? AMBER : BORDER_DIM);
            c.drawText(px + 3, py + 3,
                    CrtPixelFont.truncate(editTitle + (editingTitle && blink ? "_" : ""), pw - 6, 1), WHITE, 1);
            c.registerHit(FIELD_POI_TITLE, px, py, pw, 14);
            py += 18;

            c.drawText(px, py, "GRID " + editX + ", " + editZ, WHITE, 1);
            py += 10;

            if (existing != null) {
                long ageM = Math.max(0L, Math.max(gameTick, ClientMapStore.latestServerTick())
                        - existing.createdAtTick()) / ChunkTile.TICKS_PER_MINUTE;
                c.drawText(px, py,
                        CrtPixelFont.truncate("BY " + existing.ownerName() + " · "
                                + ChunkTile.formatMinutesCompact(ageM), pw, 1), MUTED, 1);
                py += 10;
            }

            c.button(BTN_POI_PRIO, px, py, pw, 13,
                    editPriority.label(), editPriority.argb(), true, isHov(BTN_POI_PRIO), 1);
            py += 16;

            c.button(BTN_POI_CAT, px, py, pw, 13,
                    "TYPE: " + editCategory.shortCode(), CYAN, false, isHov(BTN_POI_CAT), 1);
            py += 17;

            int hw = (pw - 4) / 2;
            c.button(BTN_POI_SAVE, px, py, hw, 14, "SAVE", GREEN, true, isHov(BTN_POI_SAVE), 1);
            c.button(BTN_POI_DEL, px + hw + 4, py, pw - hw - 4, 14, "DELETE", RED, false, isHov(BTN_POI_DEL), 1);
            py += 19;
        } else {
            c.drawText(px, py, "CLICK A POI ICON", MUTED, 1);
            py += 9;
            c.drawText(px, py, "TO INSPECT/EDIT", MUTED, 1);
            py += 14;
        }

        // Compact legend at bottom of sidebar
        int ly = sy + sh - 56;
        c.drawHLine(px, ly, pw, BORDER_DIM);
        ly += 4;
        c.drawText(px, ly, "LEGEND", GREEN_MID, 1);
        ly += 9;
        c.drawText(px, ly, "RED ◇ HOSTILE", RED, 1);
        ly += 9;
        c.drawText(px, ly, "AMB [] SUSPECT", AMBER, 1);
        ly += 9;
        c.drawText(px, ly, "CYN ▭ FRIENDLY", CYAN, 1);
        ly += 9;
        c.drawText(px, ly, "GRN □ INFO", GREEN, 1);

        // 4. Bottom Cursor Telemetry Strip
        c.fillRect(1, CANVAS_H - 13, CANVAS_W - 2, 12, BG_HEADER);
        c.drawHLine(1, CANVAS_H - 14, CANVAS_W - 2, BORDER_DIM);
        if (hoverX >= mapX && hoverX < mapX + mapW && hoverY >= mapY && hoverY < mapY + mapH) {
            int wx = (int) Math.round(view.screenToWorldX(hoverX, hoverY));
            int wz = (int) Math.round(view.screenToWorldZ(hoverX, hoverY));
            int chX = Math.floorDiv(wx, 16);
            int chZ = Math.floorDiv(wz, 16);
            var tile = ClientMapStore.tile(teamId, dimId, chX, chZ);
            String surveyInfo;
            if (tile != null) {
                long mins = Math.max(0L, Math.max(gameTick, ClientMapStore.latestServerTick()) - tile.surveyedAtTick())
                        / ChunkTile.TICKS_PER_MINUTE;
                surveyInfo = (tile.localUnsynced() ? "LOCAL UNSYNCED · " : "SURVEYED ")
                        + ChunkTile.formatMinutesCompact(mins) + " AGO";
            } else {
                surveyInfo = "UNSURVEYED (FOG OF WAR)";
            }
            c.drawText(6, CANVAS_H - 10,
                    "X:" + wx + " Z:" + wz + "  CHK[" + chX + "," + chZ + "]  " + surveyInfo,
                    tile != null ? (tile.localUnsynced() ? AMBER : GREEN_MID) : MUTED, 1);
        } else {
            c.drawText(6, CANVAS_H - 10, "DRAG: PAN   SCROLL: ZOOM   CLICK POI: INSPECT", MUTED, 1);
        }

        c.applyScanlines();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (canvas == null) {
            return false;
        }
        int cx = toCanvasX(event.x());
        int cy = toCanvasY(event.y());
        if (cx < 0 || cx >= CANVAS_W || cy < 0 || cy >= CANVAS_H) {
            if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
                onClose();
            }
            return true;
        }
        String hit = canvas.hitTest(cx, cy);
        editingTitle = false;

        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && hit != null) {
            if (handleButton(hit)) {
                playClick();
                return true;
            }
        }

        boolean inMap = cx >= mapX && cx < mapX + mapW && cy >= mapY && cy < mapY + mapH;
        if (inMap) {
            if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && dropPoiMode) {
                double wx = centerX + (cx - (mapX + mapW * 0.5)) / Math.max(1e-6, pxPerBlock);
                double wz = centerZ + (cy - (mapY + mapH * 0.5)) / Math.max(1e-6, pxPerBlock);
                selectedPoiId = UUID.randomUUID();
                editX = (int) Math.round(wx);
                editZ = (int) Math.round(wz);
                editTitle = "TGT-" + Math.abs((editX * 31 + editZ) % 90 + 10);
                editPriority = TacticalPoi.Priority.HIGH_HOSTILE;
                editCategory = TacticalPoi.Category.TARGET;
                dropPoiMode = false;
                editingTitle = true;
                sendUpsertSelected();
                playClick();
                return true;
            }
            if (event.button() == InputConstants.MOUSE_BUTTON_LEFT
                    || event.button() == InputConstants.MOUSE_BUTTON_MIDDLE
                    || event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
                panning = true;
                return true;
            }
        }
        return true;
    }

    private boolean handleButton(String hit) {
        if (BTN_CLOSE.equals(hit)) {
            onClose();
            return true;
        }
        if (BTN_TEAM.equals(hit)) {
            Minecraft.getInstance().gui.setScreen(new TeamScreen());
            return true;
        }
        if (BTN_ZOOM_IN.equals(hit)) {
            halfSpan = Math.max(24.0, halfSpan * 0.65);
            return true;
        }
        if (BTN_ZOOM_OUT.equals(hit)) {
            halfSpan = Math.min(3200.0, halfSpan * 1.54);
            return true;
        }
        if (BTN_CTR.equals(hit) && minecraft != null && minecraft.player != null) {
            centerX = minecraft.player.getX();
            centerZ = minecraft.player.getZ();
            halfSpan = 160.0;
            return true;
        }
        if (BTN_GRID.equals(hit)) {
            showGrid = !showGrid;
            return true;
        }
        if (BTN_RLY.equals(hit)) {
            showRelays = !showRelays;
            return true;
        }
        if (BTN_DROP_POI.equals(hit)) {
            dropPoiMode = !dropPoiMode;
            return true;
        }
        if (FIELD_POI_TITLE.equals(hit)) {
            editingTitle = true;
            return true;
        }
        if (BTN_POI_PRIO.equals(hit)) {
            editPriority = editPriority.next();
            return true;
        }
        if (BTN_POI_CAT.equals(hit)) {
            editCategory = editCategory.next();
            return true;
        }
        if (BTN_POI_SAVE.equals(hit) && selectedPoiId != null) {
            sendUpsertSelected();
            return true;
        }
        if (BTN_POI_DEL.equals(hit) && selectedPoiId != null) {
            ClientPlayNetworking.send(new PoiActionPayload(
                    PoiActionPayload.ACTION_DELETE, ClientTeamState.teamId(), selectedPoiId,
                    "", 0, 0, "", "", ""));
            selectedPoiId = null;
            return true;
        }
        if (hit.startsWith(TacticalMapRenderer.POI_HIT_PREFIX)) {
            try {
                UUID id = UUID.fromString(hit.substring(TacticalMapRenderer.POI_HIT_PREFIX.length()));
                TacticalPoi poi = findPoi(ClientTeamState.teamId(), currentDimId(), id);
                if (poi != null) {
                    selectedPoiId = poi.id();
                    editTitle = poi.title();
                    editPriority = poi.priority();
                    editCategory = poi.category();
                    editX = poi.x();
                    editZ = poi.z();
                    dropPoiMode = false;
                    return true;
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
        return false;
    }

    private void sendUpsertSelected() {
        if (selectedPoiId == null) {
            return;
        }
        ClientPlayNetworking.send(new PoiActionPayload(
                PoiActionPayload.ACTION_UPSERT,
                ClientTeamState.teamId(),
                selectedPoiId,
                editTitle,
                editX, editZ,
                editPriority.id(),
                editCategory.id(),
                ""));
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (!panning || dispW <= 0 || dispH <= 0) {
            return super.mouseDragged(event, dragX, dragY);
        }
        double dCanvasX = dragX * CANVAS_W / dispW;
        double dCanvasY = dragY * CANVAS_H / dispH;
        centerX -= dCanvasX / Math.max(1e-6, pxPerBlock);
        centerZ -= dCanvasY / Math.max(1e-6, pxPerBlock);
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        panning = false;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0.0) {
            double factor = scrollY > 0 ? 0.78 : 1.28;
            halfSpan = Math.max(24.0, Math.min(3200.0, halfSpan * factor));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (!editingTitle) {
            return super.charTyped(event);
        }
        char ch = (char) event.codepoint();
        if (ch >= 32 && ch != 127 && editTitle.length() < TacticalPoi.MAX_TITLE_LEN) {
            editTitle += ch;
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == InputConstants.KEY_ESCAPE) {
            if (editingTitle) {
                editingTitle = false;
                return true;
            }
            onClose();
            return true;
        }
        if (editingTitle) {
            if (key == InputConstants.KEY_BACKSPACE && !editTitle.isEmpty()) {
                editTitle = editTitle.substring(0, editTitle.length() - 1);
                return true;
            }
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                sendUpsertSelected();
                editingTitle = false;
                return true;
            }
            return true;
        }
        if (minecraft != null && minecraft.options.keyInventory.matches(event)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    private boolean isHov(String id) {
        return id.equals(hoveredId);
    }

    private void playClick() {
        if (minecraft != null && minecraft.player != null) {
            minecraft.player.playSound(ModernWarfareSounds.CONSOLE_CLICK, 0.28f, 1.15f);
        }
    }

    @Nullable
    private static TacticalPoi findPoi(String teamId, String dimId, UUID id) {
        for (TacticalPoi p : ClientMapStore.pois(teamId, dimId)) {
            if (p.id().equals(id)) {
                return p;
            }
        }
        return null;
    }

    private static String currentDimId() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null ? mc.level.dimension().identifier().toString() : "minecraft:overworld";
    }

    private static long currentGameTick() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null ? mc.level.getGameTime() : 0L;
    }

    /** Lightweight hook populated by Phase 5 multi-channel radio client state. */
    public static final class RadioChannelBridge {
        private static volatile java.util.function.Supplier<String> labelSupplier = () -> "CH 01";

        private RadioChannelBridge() {
        }

        public static void setLabelSupplier(java.util.function.Supplier<String> supplier) {
            labelSupplier = supplier != null ? supplier : () -> "CH 01";
        }

        public static String activeChannelLabel() {
            return labelSupplier.get();
        }
    }
}
