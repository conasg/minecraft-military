package com.conasg.modernwarfare.mc.client.ui.tablet;

import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernengineering.mc.client.display.CrtPixelFont;
import com.conasg.modernwarfare.core.map.ChunkTile;
import com.conasg.modernwarfare.core.map.TacticalPoi;
import com.conasg.modernwarfare.mc.client.map.ClientMapStore;
import com.conasg.modernwarfare.mc.client.map.LinkText;
import com.conasg.modernwarfare.mc.client.map.TacticalMapRenderer;
import com.conasg.modernwarfare.mc.map.PoiActionPayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

import static com.conasg.modernengineering.mc.client.display.CrtCanvas.*;

/**
 * Primary EUD Tactical Map app: live desaturated surface recon terrain, chunk grid &amp; survey age,
 * relay coverage rings, friendly transponder tracking, cursor-anchored panning &amp; zoom-to-cursor,
 * right-click map context menu, drag-and-drop POI repositioning, and collapsible POI Intel drawer.
 */
public final class TabletMapApp implements TabletApp {

    private static final String BTN_ZOOM_IN = "map:zin";
    private static final String BTN_ZOOM_OUT = "map:zout";
    private static final String BTN_CTR = "map:ctr";
    private static final String BTN_GRID = "map:grid";
    private static final String BTN_RLY = "map:rly";
    private static final String BTN_DRAWER = "map:drawer";
    private static final String BTN_DROP_POI = "map:drop_poi";
    private static final String BTN_POI_PRIO = "map:poi_prio";
    private static final String BTN_POI_CAT = "map:poi_cat";
    private static final String BTN_POI_SAVE = "map:poi_save";
    private static final String BTN_POI_DEL = "map:poi_del";
    private static final String FIELD_POI_TITLE = "map:poi_title";
    private static final String CTX_DROP_POI = "map:ctx:drop_poi";

    private double centerX;
    private double centerZ;
    private double halfSpan = 160.0;
    private boolean initializedPos;
    private boolean showGrid = true;
    private boolean showRelays = true;
    private boolean showPoiDrawer = true;
    private boolean dropPoiMode;

    // Cursor-anchored smooth panning state
    private boolean panning;
    private boolean panMoved;
    private double panStartCanvasX;
    private double panStartCanvasY;
    private double panStartCenterX;
    private double panStartCenterZ;

    // Drag-and-drop POI repositioning state
    @Nullable
    private UUID draggingPoiId;
    private double poiDragStartCanvasX;
    private double poiDragStartCanvasY;
    private boolean poiDragMoved;
    private int dragPreviewX;
    private int dragPreviewZ;

    // Right-click map context menu state
    private boolean ctxMenuOpen;
    private int ctxMenuX;
    private int ctxMenuY;
    private int ctxWorldX;
    private int ctxWorldZ;

    private int mapX, mapY, mapW, mapH;
    private double pxPerBlock = 1.0;

    @Nullable
    private UUID selectedPoiId;
    private boolean editingTitle;
    private String editTitle = "TGT";
    private TacticalPoi.Priority editPriority = TacticalPoi.Priority.HIGH_HOSTILE;
    private TacticalPoi.Category editCategory = TacticalPoi.Category.TARGET;
    private int editX;
    private int editZ;

    @Override
    public String id() {
        return "map";
    }

    @Override
    public String label() {
        return "MAP";
    }

    @Override
    public int accentColor() {
        return GREEN;
    }

    @Override
    public String tabTooltip() {
        return "Tactical Surface Recon Map\nPan, zoom, inspect & drag POIs";
    }

    @Override
    public void onActivate() {
        Minecraft mc = Minecraft.getInstance();
        if (!initializedPos && mc.player != null) {
            centerX = mc.player.getX();
            centerZ = mc.player.getZ();
            initializedPos = true;
        }
    }

    @Override
    public void render(CrtCanvas c, int x, int y, int w, int h, Context ctx) {
        onActivate();

        int sideW = showPoiDrawer ? 124 : 0;
        mapX = x + 3;
        mapY = y + 3;
        mapW = w - (showPoiDrawer ? sideW + 10 : 6);
        mapH = h - 6;
        pxPerBlock = (Math.min(mapW, mapH) * 0.5) / Math.max(8.0, halfSpan);

        c.fillRect(mapX, mapY, mapW, mapH, 0xFF040A07);
        c.setClip(mapX + 1, mapY + 1, mapW - 2, mapH - 2);

        var view = new TacticalMapRenderer.ViewParams(
                mapX, mapY, mapW, mapH,
                centerX, centerZ,
                pxPerBlock, 0,
                ctx.teamId(), ctx.dimId(), ctx.gameTick(),
                showGrid, showRelays, true, true,
                selectedPoiId, true);
        TacticalMapRenderer.renderBaseAndOverlays(c, view, ctx.animTime());

        // Live drag-and-drop POI repositioning preview + dashed guide from original location
        if (draggingPoiId != null && poiDragMoved) {
            TacticalPoi orig = findPoi(ctx.teamId(), ctx.dimId(), draggingPoiId);
            if (orig != null) {
                int ox = (int) Math.round(view.worldToScreenX(orig.x(), orig.z()));
                int oy = (int) Math.round(view.worldToScreenY(orig.x(), orig.z()));
                int nx = (int) Math.round(view.worldToScreenX(dragPreviewX, dragPreviewZ));
                int ny = (int) Math.round(view.worldToScreenY(dragPreviewX, dragPreviewZ));
                c.drawDashedLine(ox, oy, nx, ny, 3, AMBER);
                TacticalMapRenderer.drawNatoPoiSymbol(c, nx, ny, editPriority, editCategory, true);
            }
        }

        // Local player self marker (always visible on your own tablet)
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            int sx = (int) Math.round(view.worldToScreenX(mc.player.getX(), mc.player.getZ()));
            int sy = (int) Math.round(view.worldToScreenY(mc.player.getX(), mc.player.getZ()));
            c.drawCircle(sx, sy, 4, GREEN);
            double rad = Math.toRadians(mc.player.getYRot());
            c.drawLine(sx, sy,
                    sx + (int) Math.round(-Math.sin(rad) * 7.0),
                    sy + (int) Math.round(Math.cos(rad) * 7.0), GREEN);
        }

        // Top-right map toolbar with rich tooltips
        int bx = mapX + mapW - 16;
        int by = mapY + 3;
        c.button(BTN_ZOOM_IN, bx, by, 13, 12, "+", GREEN, false, ctx.isHovered(BTN_ZOOM_IN), 1,
                "Zoom In (Mouse Wheel Up)");
        bx -= 15;
        c.button(BTN_ZOOM_OUT, bx, by, 13, 12, "-", GREEN, false, ctx.isHovered(BTN_ZOOM_OUT), 1,
                "Zoom Out (Mouse Wheel Down)");
        bx -= 24;
        c.button(BTN_CTR, bx, by, 22, 12, "CTR", CYAN, false, ctx.isHovered(BTN_CTR), 1,
                "Center Map on Player");
        bx -= 26;
        c.button(BTN_GRID, bx, by, 24, 12, "GRD", GREEN, showGrid, ctx.isHovered(BTN_GRID), 1,
                showGrid ? "Hide Chunk Grid & Survey Ages" : "Show Chunk Grid & Survey Ages");
        bx -= 26;
        c.button(BTN_RLY, bx, by, 24, 12, "RLY", CYAN, showRelays, ctx.isHovered(BTN_RLY), 1,
                showRelays ? "Hide Relay Coverage Rings" : "Show Relay Coverage Rings");
        bx -= 26;
        c.button(BTN_DRAWER, bx, by, 24, 12, "POI", AMBER, showPoiDrawer, ctx.isHovered(BTN_DRAWER), 1,
                showPoiDrawer ? "Collapse POI Intel Drawer" : "Expand POI Intel Drawer");

        if (dropPoiMode) {
            c.fillRect(mapX + 4, mapY + 4, 124, 11, 0xCC1A2810);
            c.drawText(mapX + 6, mapY + 6, "CLICK MAP TO DROP POI", AMBER, 1);
        }

        // What is missing for a link: without one, the team sees neither where this player is nor what they survey
        if (LinkText.isMissing(ctx.overlay())) {
            String missing = LinkText.of(ctx.overlay());
            int wide = CrtPixelFont.measure(missing, 1) + 8;
            int left = mapX + (mapW - wide) / 2;
            c.fillRect(left, mapY + 18, wide, 11, 0xCC2A1408);
            c.drawText(left + 4, mapY + 20, missing, AMBER, 1);
        }

        // Compact floating coordinate & survey-age badge ONLY while hovering inside the map
        if (!ctxMenuOpen && ctx.hoverX() >= mapX && ctx.hoverX() < mapX + mapW
                && ctx.hoverY() >= mapY && ctx.hoverY() < mapY + mapH) {
            int wx = (int) Math.round(view.screenToWorldX(ctx.hoverX(), ctx.hoverY()));
            int wz = (int) Math.round(view.screenToWorldZ(ctx.hoverX(), ctx.hoverY()));
            int chX = Math.floorDiv(wx, 16);
            int chZ = Math.floorDiv(wz, 16);
            var tile = ClientMapStore.tile(ctx.teamId(), ctx.dimId(), chX, chZ);
            String info;
            int col;
            if (tile != null) {
                long mins = Math.max(0L, Math.max(ctx.gameTick(), ClientMapStore.latestServerTick()) - tile.surveyedAtTick())
                        / ChunkTile.TICKS_PER_MINUTE;
                info = wx + ", " + wz + " · " + (tile.localUnsynced() ? "LOCAL " : "")
                        + ChunkTile.formatMinutesCompact(mins) + " AGO";
                col = tile.localUnsynced() ? AMBER : GREEN_MID;
            } else {
                info = wx + ", " + wz + " · UNSURVEYED";
                col = MUTED;
            }
            int badgeW = CrtPixelFont.measure(info, 1) + 8;
            int byBadge = mapY + mapH - 13;
            c.fillRect(mapX + 3, byBadge, Math.min(mapW - 6, badgeW), 10, 0xCC060D09);
            c.drawText(mapX + 6, byBadge + 2, CrtPixelFont.truncate(info, mapW - 12, 1), col, 1);
        }

        // Right-click map context menu (rendered last inside map so it receives top hit priority)
        if (ctxMenuOpen) {
            renderContextMenu(c, ctx);
        }

        c.clearClip();
        c.drawRect(mapX, mapY, mapW, mapH, BORDER_DIM);

        // Collapsible POI Intel Sidebar
        if (showPoiDrawer) {
            renderPoiDrawer(c, mapX + mapW + 4, mapY, sideW, mapH, ctx);
        }
    }

    private void renderContextMenu(CrtCanvas c, Context ctx) {
        int menuW = 94;
        int menuH = 26;
        int mx = Math.max(mapX + 2, Math.min(mapX + mapW - menuW - 2, ctxMenuX));
        int my = Math.max(mapY + 2, Math.min(mapY + mapH - menuH - 2, ctxMenuY));
        c.fillRect(mx, my, menuW, menuH, 0xF208120D);
        c.drawRect(mx, my, menuW, menuH, BORDER_BRIGHT);
        c.drawText(mx + 4, my + 3, "GRID " + ctxWorldX + ", " + ctxWorldZ, MUTED, 1);
        c.button(CTX_DROP_POI, mx + 3, my + 12, menuW - 6, 11, "+ DROP POI HERE",
                CYAN, false, ctx.isHovered(CTX_DROP_POI), 1,
                "Create a new team POI at (" + ctxWorldX + ", " + ctxWorldZ + ")");
    }

    private void renderPoiDrawer(CrtCanvas c, int sx, int sy, int sw, int sh, Context ctx) {
        c.fillRect(sx, sy, sw, sh, BG_PANEL);
        c.drawRect(sx, sy, sw, sh, BORDER_DIM);

        int px = sx + 5;
        int pw = sw - 10;
        int py = sy + 5;

        c.drawText(px, py, "POI INTEL", GREEN, 1);
        py += 11;

        c.button(BTN_DROP_POI, px, py, pw, 14,
                dropPoiMode ? "CANCEL DROP" : "+ DROP NEW POI",
                dropPoiMode ? AMBER : CYAN, dropPoiMode, ctx.isHovered(BTN_DROP_POI), 1,
                dropPoiMode ? "Cancel POI placement" : "Click map to place a new POI\n(or right-click anywhere on map)");
        py += 18;

        if (selectedPoiId != null) {
            TacticalPoi existing = findPoi(ctx.teamId(), ctx.dimId(), selectedPoiId);
            boolean blink = ((int) (ctx.animTime() / 8.0) & 1) == 0;
            c.drawText(px, py, "TITLE", editingTitle ? AMBER : GREEN_MID, 1);
            py += 8;
            c.fillRect(px, py, pw, 14, editingTitle ? 0xFF13241A : BG_DARK);
            c.drawRect(px, py, pw, 14, editingTitle ? AMBER : BORDER_DIM);
            c.drawText(px + 3, py + 3,
                    CrtPixelFont.truncate(editTitle + (editingTitle && blink ? "_" : ""), pw - 6, 1), WHITE, 1);
            c.registerHit(FIELD_POI_TITLE, px, py, pw, 14, "Click to rename this POI");
            py += 18;

            int shownX = (draggingPoiId != null && poiDragMoved) ? dragPreviewX : editX;
            int shownZ = (draggingPoiId != null && poiDragMoved) ? dragPreviewZ : editZ;
            c.drawText(px, py, "GRID " + shownX + ", " + shownZ, WHITE, 1);
            py += 10;

            if (existing != null) {
                long ageM = Math.max(0L, Math.max(ctx.gameTick(), ClientMapStore.latestServerTick())
                        - existing.createdAtTick()) / ChunkTile.TICKS_PER_MINUTE;
                c.drawText(px, py,
                        CrtPixelFont.truncate("BY " + existing.ownerName() + " · "
                                + ChunkTile.formatMinutesCompact(ageM), pw, 1), MUTED, 1);
                py += 10;
            }

            c.button(BTN_POI_PRIO, px, py, pw, 13,
                    editPriority.label(), editPriority.argb(), true, ctx.isHovered(BTN_POI_PRIO), 1,
                    "Cycle Priority / Affiliation Color");
            py += 16;

            c.button(BTN_POI_CAT, px, py, pw, 13,
                    "TYPE: " + editCategory.shortCode(), CYAN, false, ctx.isHovered(BTN_POI_CAT), 1,
                    "Cycle NATO Symbol Category");
            py += 17;

            int hw = (pw - 4) / 2;
            c.button(BTN_POI_SAVE, px, py, hw, 14, "SAVE", GREEN, true, ctx.isHovered(BTN_POI_SAVE), 1,
                    "Save POI changes to team map");
            c.button(BTN_POI_DEL, px + hw + 4, py, pw - hw - 4, 14, "DEL", RED, false, ctx.isHovered(BTN_POI_DEL), 1,
                    "Delete this POI from team map");
        }

        int ly = sy + sh - 54;
        c.drawHLine(px, ly, pw, BORDER_DIM);
        ly += 4;
        c.drawText(px, ly, "LEGEND", GREEN_MID, 1);
        ly += 9;
        c.drawText(px, ly, "RED  HOSTILE", RED, 1);
        ly += 9;
        c.drawText(px, ly, "AMB  SUSPECT", AMBER, 1);
        ly += 9;
        c.drawText(px, ly, "CYN  FRIENDLY", CYAN, 1);
        ly += 9;
        c.drawText(px, ly, "GRN  INFO", GREEN, 1);
    }

    @Override
    public boolean handleHit(String hitId, double exactCanvasX, double exactCanvasY, Context ctx) {
        editingTitle = false;
        if (CTX_DROP_POI.equals(hitId)) {
            ctxMenuOpen = false;
            createPoiAt(ctxWorldX, ctxWorldZ, ctx.teamId());
            return true;
        }
        ctxMenuOpen = false;
        if (BTN_ZOOM_IN.equals(hitId)) {
            halfSpan = Math.max(24.0, halfSpan * 0.65);
            return true;
        }
        if (BTN_ZOOM_OUT.equals(hitId)) {
            halfSpan = Math.min(3200.0, halfSpan * 1.54);
            return true;
        }
        if (BTN_CTR.equals(hitId)) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                centerX = mc.player.getX();
                centerZ = mc.player.getZ();
                halfSpan = 160.0;
            }
            return true;
        }
        if (BTN_GRID.equals(hitId)) {
            showGrid = !showGrid;
            return true;
        }
        if (BTN_RLY.equals(hitId)) {
            showRelays = !showRelays;
            return true;
        }
        if (BTN_DRAWER.equals(hitId)) {
            showPoiDrawer = !showPoiDrawer;
            return true;
        }
        if (BTN_DROP_POI.equals(hitId)) {
            dropPoiMode = !dropPoiMode;
            showPoiDrawer = true;
            return true;
        }
        if (FIELD_POI_TITLE.equals(hitId)) {
            editingTitle = true;
            return true;
        }
        if (BTN_POI_PRIO.equals(hitId)) {
            editPriority = editPriority.next();
            return true;
        }
        if (BTN_POI_CAT.equals(hitId)) {
            editCategory = editCategory.next();
            return true;
        }
        if (BTN_POI_SAVE.equals(hitId) && selectedPoiId != null) {
            sendUpsertSelected(ctx.teamId());
            return true;
        }
        if (BTN_POI_DEL.equals(hitId) && selectedPoiId != null) {
            ClientPlayNetworking.send(new PoiActionPayload(
                    PoiActionPayload.ACTION_DELETE, ctx.teamId(), selectedPoiId,
                    "", 0, 0, "", "", ""));
            selectedPoiId = null;
            return true;
        }
        if (hitId.startsWith(TacticalMapRenderer.POI_HIT_PREFIX)) {
            try {
                UUID id = UUID.fromString(hitId.substring(TacticalMapRenderer.POI_HIT_PREFIX.length()));
                TacticalPoi poi = findPoi(ctx.teamId(), ctx.dimId(), id);
                if (poi != null) {
                    selectedPoiId = poi.id();
                    editTitle = poi.title();
                    editPriority = poi.priority();
                    editCategory = poi.category();
                    editX = poi.x();
                    editZ = poi.z();
                    dropPoiMode = false;
                    showPoiDrawer = true;
                    // Arm drag-and-drop repositioning
                    draggingPoiId = poi.id();
                    poiDragStartCanvasX = exactCanvasX;
                    poiDragStartCanvasY = exactCanvasY;
                    poiDragMoved = false;
                    dragPreviewX = poi.x();
                    dragPreviewZ = poi.z();
                    return true;
                }
            } catch (IllegalArgumentException ignored) {
                // Ignore malformed POI hit ID
            }
        }
        return false;
    }

    @Override
    public boolean onBodyClick(double exactCanvasX, double exactCanvasY, int button, Context ctx) {
        editingTitle = false;
        boolean inMap = exactCanvasX >= mapX && exactCanvasX < mapX + mapW
                && exactCanvasY >= mapY && exactCanvasY < mapY + mapH;

        if (!inMap) {
            ctxMenuOpen = false;
            return false;
        }

        double wx = screenToWorldX(exactCanvasX);
        double wz = screenToWorldZ(exactCanvasY);

        // Right-click opens the map context menu at clicked point
        if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
            dropPoiMode = false;
            ctxMenuOpen = true;
            ctxMenuX = (int) Math.round(exactCanvasX);
            ctxMenuY = (int) Math.round(exactCanvasY);
            ctxWorldX = (int) Math.round(wx);
            ctxWorldZ = (int) Math.round(wz);
            ctx.playClick().run();
            return true;
        }

        // Left-click closes any open context menu first
        if (ctxMenuOpen && button == InputConstants.MOUSE_BUTTON_LEFT) {
            ctxMenuOpen = false;
            return true;
        }

        if (button == InputConstants.MOUSE_BUTTON_LEFT && dropPoiMode) {
            createPoiAt((int) Math.round(wx), (int) Math.round(wz), ctx.teamId());
            ctx.playClick().run();
            return true;
        }

        if (button == InputConstants.MOUSE_BUTTON_LEFT || button == InputConstants.MOUSE_BUTTON_MIDDLE) {
            panning = true;
            panMoved = false;
            panStartCanvasX = exactCanvasX;
            panStartCanvasY = exactCanvasY;
            panStartCenterX = centerX;
            panStartCenterZ = centerZ;
            return true;
        }
        return false;
    }

    @Override
    public boolean onMouseDragged(double exactCanvasX, double exactCanvasY,
                                  double dCanvasX, double dCanvasY, Context ctx) {
        if (draggingPoiId != null) {
            double dist = Math.hypot(exactCanvasX - poiDragStartCanvasX, exactCanvasY - poiDragStartCanvasY);
            if (!poiDragMoved && dist >= 3.0) {
                poiDragMoved = true;
            }
            if (poiDragMoved) {
                dragPreviewX = (int) Math.round(screenToWorldX(exactCanvasX));
                dragPreviewZ = (int) Math.round(screenToWorldZ(exactCanvasY));
            }
            return true;
        }
        if (!panning) {
            return false;
        }
        double dx = exactCanvasX - panStartCanvasX;
        double dy = exactCanvasY - panStartCanvasY;
        if (!panMoved && Math.hypot(dx, dy) >= 2.5) {
            panMoved = true;
            ctxMenuOpen = false;
        }
        // Cursor-anchored 1:1 panning (zero floating-point drift)
        double ppb = Math.max(1e-6, pxPerBlock);
        centerX = panStartCenterX - dx / ppb;
        centerZ = panStartCenterZ - dy / ppb;
        return true;
    }

    @Override
    public boolean onMouseReleased(Context ctx) {
        if (draggingPoiId != null) {
            boolean moved = poiDragMoved;
            draggingPoiId = null;
            poiDragMoved = false;
            if (moved && selectedPoiId != null) {
                editX = dragPreviewX;
                editZ = dragPreviewZ;
                sendUpsertSelected(ctx.teamId());
                ctx.playClick().run();
            }
            return true;
        }
        if (panning) {
            boolean wasClick = !panMoved;
            panning = false;
            panMoved = false;
            // Clicking empty map without dragging unselects any currently selected POI
            if (wasClick && selectedPoiId != null) {
                selectedPoiId = null;
                editingTitle = false;
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean onMouseScrolled(double exactCanvasX, double exactCanvasY, double scrollY, Context ctx) {
        if (scrollY == 0.0) {
            return false;
        }
        ctxMenuOpen = false;
        boolean inMap = exactCanvasX >= mapX && exactCanvasX < mapX + mapW
                && exactCanvasY >= mapY && exactCanvasY < mapY + mapH;
        double anchorWx = inMap ? screenToWorldX(exactCanvasX) : centerX;
        double anchorWz = inMap ? screenToWorldZ(exactCanvasY) : centerZ;

        double factor = scrollY > 0 ? 0.80 : 1.25;
        halfSpan = Math.max(24.0, Math.min(3200.0, halfSpan * factor));
        double newPpb = (Math.min(mapW, mapH) * 0.5) / Math.max(8.0, halfSpan);
        if (inMap) {
            centerX = anchorWx - (exactCanvasX - (mapX + mapW * 0.5)) / Math.max(1e-6, newPpb);
            centerZ = anchorWz - (exactCanvasY - (mapY + mapH * 0.5)) / Math.max(1e-6, newPpb);
        }
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent event, Context ctx) {
        if (!editingTitle) {
            return false;
        }
        char ch = (char) event.codepoint();
        if (ch >= 32 && ch != 127 && editTitle.length() < TacticalPoi.MAX_TITLE_LEN) {
            editTitle += ch;
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event, Context ctx) {
        int key = event.key();
        if (ctxMenuOpen && key == InputConstants.KEY_ESCAPE) {
            ctxMenuOpen = false;
            return true;
        }
        if (!editingTitle) {
            return false;
        }
        if (key == InputConstants.KEY_ESCAPE) {
            editingTitle = false;
            return true;
        }
        if (key == InputConstants.KEY_BACKSPACE && !editTitle.isEmpty()) {
            editTitle = editTitle.substring(0, editTitle.length() - 1);
            return true;
        }
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            sendUpsertSelected(ctx.teamId());
            editingTitle = false;
            return true;
        }
        return true;
    }

    @Override
    public boolean isCapturingTextInput() {
        return editingTitle;
    }

    private double screenToWorldX(double cx) {
        return centerX + (cx - (mapX + mapW * 0.5)) / Math.max(1e-6, pxPerBlock);
    }

    private double screenToWorldZ(double cy) {
        return centerZ + (cy - (mapY + mapH * 0.5)) / Math.max(1e-6, pxPerBlock);
    }

    private void createPoiAt(int wx, int wz, String teamId) {
        selectedPoiId = UUID.randomUUID();
        editX = wx;
        editZ = wz;
        editTitle = "TGT-" + Math.abs((editX * 31 + editZ) % 90 + 10);
        editPriority = TacticalPoi.Priority.HIGH_HOSTILE;
        editCategory = TacticalPoi.Category.TARGET;
        dropPoiMode = false;
        showPoiDrawer = true;
        editingTitle = true;
        sendUpsertSelected(teamId);
    }

    private void sendUpsertSelected(String teamId) {
        if (selectedPoiId == null) {
            return;
        }
        ClientPlayNetworking.send(new PoiActionPayload(
                PoiActionPayload.ACTION_UPSERT,
                teamId,
                selectedPoiId,
                editTitle,
                editX, editZ,
                editPriority.id(),
                editCategory.id(),
                ""));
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
}
