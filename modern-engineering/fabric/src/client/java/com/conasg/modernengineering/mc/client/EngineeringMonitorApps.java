package com.conasg.modernengineering.mc.client;

import com.conasg.modernengineering.api.DeviceStatus;
import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.mc.ModernEngineering;
import com.conasg.modernengineering.mc.EngineeringMonitorBlockEntity;
import com.conasg.modernengineering.mc.MonitorKind;
import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernengineering.mc.client.display.WallDisplayCache;
import com.conasg.modernengineering.mc.network.MonitorActionPayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Renders the tactical wall-screen apps onto {@link CrtCanvas} and handles all mouse and
 * keyboard interactions 100% inside the retro military phosphor-CRT interface (zero vanilla
 * Minecraft widgets):
 * <ul>
 *   <li>Data Monitor: {@code DEVICES} scrollable list (SIGNAL LOST at top with [DEL], online
 *       devices with [ON]/[OFF]), {@code DIAGRAM} topology map, and immersive {@code CFG}
 *       settings screen (VLAN &amp; optional Network Key).</li>
 *   <li>Power Monitor: {@code TELEMETRY} analog needle dials + 60-sample rolling trend graph,
 *       and {@code DIAGRAM} power grid schematic.</li>
 * </ul>
 */
public final class EngineeringMonitorApps {

    public static final WallDisplayCache<EngineeringMonitorBlockEntity, ViewState> CACHE =
            new WallDisplayCache<>(
                    ModernEngineering.MOD_ID,
                    "flexmon",
                    120L,
                    12_000L,
                    240,
                    240,
                    720,
                    480,
                    ViewState::new,
                    s -> s.localFocused,
                    (canvas, master, state, gameTime) -> render(canvas, master, state)
            );

    private EngineeringMonitorApps() {
    }

    public static final class ViewState {
        public int scrollOffset = 0;
        @Nullable
        public String hoveredId = null;
        public boolean localFocused = false;

        // Immersive in-CRT Settings page state (Data Monitor)
        public boolean settingsOpen = false;
        public int activeField = 0; // 0 = none, 1 = VLAN, 2 = KEY
        public String draftVlan = "";
        public String draftKey = "";
        public boolean clearKeyQueued = false;
    }

    public static void render(CrtCanvas c, EngineeringMonitorBlockEntity master, ViewState state) {
        if (master.isEmpDisabled()) {
            c.drawEmpBlackout("NO SIGNAL");
            return;
        }
        if (!master.isPowered()) {
            c.drawPowerBlackout();
            return;
        }
        if (DimensionInterference.isScrambled(master.getLevel())) {
            c.drawScrambledStatic(DimensionInterference.SHORT_TAG,
                    DimensionInterference.detailWarning(master.getLevel()));
            return;
        }
        if (master.kind() == MonitorKind.POWER) {
            renderPowerMonitor(c, master, state);
        } else {
            renderDataMonitor(c, master, state);
        }
    }

    public static boolean handleClick(EngineeringMonitorBlockEntity master, ViewState state, int cx, int cy, CrtCanvas canvas) {
        if (master.isEmpDisabled() || !master.isPowered() || DimensionInterference.isScrambled(master.getLevel())) {
            return false;
        }
        String id = canvas.hitTest(cx, cy);
        if (id == null) {
            if (state.settingsOpen) {
                state.activeField = 0;
                return true;
            }
            return false;
        }
        BlockPos mPos = master.getBlockPos();
        if ("mode:0".equals(id)) {
            state.settingsOpen = false;
            state.activeField = 0;
            ClientPlayNetworking.send(new MonitorActionPayload(mPos, MonitorActionPayload.ACTION_SET_MODE, BlockPos.ZERO, "0", ""));
            return true;
        }
        if ("mode:1".equals(id)) {
            state.settingsOpen = false;
            state.activeField = 0;
            ClientPlayNetworking.send(new MonitorActionPayload(mPos, MonitorActionPayload.ACTION_SET_MODE, BlockPos.ZERO, "1", ""));
            return true;
        }
        if ("cfg:open".equals(id)) {
            state.settingsOpen = !state.settingsOpen;
            state.activeField = state.settingsOpen ? 1 : 0;
            if (state.settingsOpen) {
                state.draftVlan = master.vlan();
                state.draftKey = "";
                state.clearKeyQueued = false;
            }
            return true;
        }
        if ("cfg:back".equals(id)) {
            state.settingsOpen = false;
            state.activeField = 0;
            return true;
        }
        if ("cfg:vlan".equals(id)) {
            state.activeField = 1;
            return true;
        }
        if ("cfg:key".equals(id)) {
            state.activeField = 2;
            state.clearKeyQueued = false;
            return true;
        }
        if ("cfg:clearkey".equals(id)) {
            state.draftKey = "";
            state.clearKeyQueued = true;
            ClientPlayNetworking.send(new MonitorActionPayload(
                    mPos, MonitorActionPayload.ACTION_SET_VLAN, BlockPos.ZERO, state.draftVlan, ""));
            return true;
        }
        if ("cfg:save".equals(id)) {
            String keyArg = state.clearKeyQueued ? "" : (state.draftKey.isEmpty() ? "__KEEP__" : state.draftKey);
            ClientPlayNetworking.send(new MonitorActionPayload(
                    mPos, MonitorActionPayload.ACTION_SET_VLAN, BlockPos.ZERO, state.draftVlan, keyArg));
            state.draftKey = "";
            state.clearKeyQueued = false;
            state.settingsOpen = false;
            state.activeField = 0;
            return true;
        }
        if ("scroll:up".equals(id)) {
            state.scrollOffset = Math.max(0, state.scrollOffset - 1);
            return true;
        }
        if ("scroll:dn".equals(id)) {
            state.scrollOffset = state.scrollOffset + 1;
            return true;
        }
        if ("clear_lost".equals(id)) {
            ClientPlayNetworking.send(new MonitorActionPayload(mPos, MonitorActionPayload.ACTION_CLEAR_ALL_LOST, BlockPos.ZERO, "", ""));
            return true;
        }
        if (id.startsWith("tog:")) {
            int idx = parseIdx(id.substring(4));
            List<EngineeringMonitorBlockEntity.DataRow> rows = master.dataRows();
            if (idx >= 0 && idx < rows.size()) {
                ClientPlayNetworking.send(new MonitorActionPayload(
                        mPos, MonitorActionPayload.ACTION_TOGGLE_DEVICE, rows.get(idx).pos(), "", ""));
                return true;
            }
        }
        if (id.startsWith("del:")) {
            int idx = parseIdx(id.substring(4));
            List<EngineeringMonitorBlockEntity.DataRow> rows = master.dataRows();
            if (idx >= 0 && idx < rows.size()) {
                ClientPlayNetworking.send(new MonitorActionPayload(
                        mPos, MonitorActionPayload.ACTION_DELETE_LOST, rows.get(idx).pos(), "", ""));
                return true;
            }
        }
        return false;
    }

    public static boolean handleChar(ViewState state, char ch) {
        if (!state.settingsOpen || state.activeField == 0) {
            return false;
        }
        if (ch < 32 || ch > 126) {
            return false;
        }
        if (state.activeField == 1 && state.draftVlan.length() < 20) {
            state.draftVlan += ch;
            return true;
        }
        if (state.activeField == 2 && state.draftKey.length() < 28) {
            state.draftKey += ch;
            state.clearKeyQueued = false;
            return true;
        }
        return false;
    }

    public static boolean handleKey(EngineeringMonitorBlockEntity master, ViewState state, int key) {
        if (!state.settingsOpen || DimensionInterference.isScrambled(master.getLevel())) {
            return false;
        }
        if (key == InputConstants.KEY_TAB) {
            state.activeField = (state.activeField == 1) ? 2 : 1;
            return true;
        }
        if (key == InputConstants.KEY_BACKSPACE) {
            if (state.activeField == 1 && !state.draftVlan.isEmpty()) {
                state.draftVlan = state.draftVlan.substring(0, state.draftVlan.length() - 1);
                return true;
            }
            if (state.activeField == 2 && !state.draftKey.isEmpty()) {
                state.draftKey = state.draftKey.substring(0, state.draftKey.length() - 1);
                return true;
            }
            return state.activeField != 0;
        }
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            String keyArg = state.clearKeyQueued ? "" : (state.draftKey.isEmpty() ? "__KEEP__" : state.draftKey);
            ClientPlayNetworking.send(new MonitorActionPayload(
                    master.getBlockPos(), MonitorActionPayload.ACTION_SET_VLAN, BlockPos.ZERO, state.draftVlan, keyArg));
            state.draftKey = "";
            state.clearKeyQueued = false;
            state.settingsOpen = false;
            state.activeField = 0;
            return true;
        }
        if (key == InputConstants.KEY_ESCAPE) {
            state.settingsOpen = false;
            state.activeField = 0;
            return true;
        }
        return state.activeField != 0;
    }

    // ==================== DATA NETWORK MONITOR ====================

    private static void renderDataMonitor(CrtCanvas c, EngineeringMonitorBlockEntity master, ViewState state) {
        int w = c.width();
        List<EngineeringMonitorBlockEntity.DataRow> rows = master.dataRows();

        int onlineCount = 0;
        int lostCount = 0;
        for (EngineeringMonitorBlockEntity.DataRow r : rows) {
            if (r.online()) onlineCount++;
            else lostCount++;
        }
        boolean alert = lostCount > 0 && !state.settingsOpen;
        c.clear(alert ? CrtCanvas.BG_ALERT : CrtCanvas.BG_DARK);

        // Header bar
        int hdrH = 26;
        c.fillRect(0, 0, w, hdrH, alert ? 0xFF280D0D : CrtCanvas.BG_HEADER);
        c.fillRect(0, hdrH, w, 2, alert ? CrtCanvas.BORDER_RED : CrtCanvas.BORDER_BRIGHT);

        c.drawText("DATA NET", 6, 5, alert ? CrtCanvas.RED : CrtCanvas.GREEN);
        String stats = onlineCount + " OK / " + lostCount + " LOST";
        c.drawText(stats, 6, 15, alert ? CrtCanvas.RED : CrtCanvas.MUTED);

        // Mode tabs + immersive [CFG] settings button in top-right header
        int mode = master.displayMode();
        int cfgW = 30;
        int btnW = w >= 360 ? 56 : 40;
        int cfgX = w - cfgW - 6;
        int b2x = cfgX - btnW - 4;
        int b1x = b2x - btnW - 4;

        c.button("mode:0", b1x, 5, btnW, 16, w >= 360 ? "DEVICES" : "LIST",
                CrtCanvas.GREEN, !state.settingsOpen && mode == 0, "mode:0".equals(state.hoveredId), 1,
                "Connected devices list");
        c.button("mode:1", b2x, 5, btnW, 16, w >= 360 ? "DIAGRAM" : "MAP",
                CrtCanvas.GREEN, !state.settingsOpen && mode == 1, "mode:1".equals(state.hoveredId), 1,
                "Network topology diagram");
        c.button("cfg:open", cfgX, 5, cfgW, 16, "CFG",
                state.settingsOpen ? CrtCanvas.AMBER : CrtCanvas.CYAN, state.settingsOpen, "cfg:open".equals(state.hoveredId), 1,
                "Configure VLAN and network key");

        if (w >= 360 && !state.settingsOpen) {
            String vl = "VL:" + master.vlan().toUpperCase(java.util.Locale.ROOT) + (master.hasKey() ? " [KEY]" : " [OPN]");
            c.drawText(vl, 114, 9, CrtCanvas.CYAN);
        }

        if (state.settingsOpen) {
            renderDataSettingsPage(c, master, state, hdrH + 4, lostCount > 0);
        } else if (mode == 1) {
            renderDataDiagram(c, master, rows, hdrH + 4);
        } else {
            renderDataList(c, rows, state, hdrH + 4, lostCount > 0);
        }

        c.finishCrt(alert ? CrtCanvas.BORDER_RED : CrtCanvas.BORDER_BRIGHT);
    }

    private static void renderDataSettingsPage(CrtCanvas c, EngineeringMonitorBlockEntity master,
                                               ViewState state, int topY, boolean hasLost) {
        int w = c.width();
        int h = c.height();
        int pad = Math.max(12, w / 12);
        int fieldW = w - pad * 2;
        boolean blink = ((System.currentTimeMillis() / 450L) & 1L) == 0L;

        int y = topY + 8;
        c.drawText("NET CONFIG", pad, y, CrtCanvas.AMBER);
        c.fillRect(pad, y + 10, fieldW, 1, CrtCanvas.BORDER_DIM);
        y += 18;

        // VLAN input terminal box
        c.drawText("VLAN", pad, y, CrtCanvas.MUTED);
        y += 10;
        boolean vlanFocused = state.activeField == 1;
        c.fillRect(pad, y, fieldW, 18, vlanFocused ? 0xFF102A1C : 0xFF091610);
        c.drawRect(pad, y, fieldW, 18, vlanFocused ? CrtCanvas.GREEN : CrtCanvas.BORDER_DIM);
        String vlanDisp = "> " + state.draftVlan.toUpperCase(java.util.Locale.ROOT) + (vlanFocused && blink ? "_" : "");
        c.drawText(vlanDisp, pad + 5, y + 5, CrtCanvas.GREEN);
        c.registerHit("cfg:vlan", pad, y, fieldW, 18);
        y += 26;

        // Optional Network Key input box
        String keyHdr = master.hasKey() ? "KEY  [SET]" : "KEY  [OPEN]";
        c.drawText(keyHdr, pad, y, master.hasKey() ? CrtCanvas.CYAN : CrtCanvas.MUTED);
        y += 10;
        boolean keyFocused = state.activeField == 2;
        int keyW = fieldW - 64;
        c.fillRect(pad, y, keyW, 18, keyFocused ? 0xFF102A1C : 0xFF091610);
        c.drawRect(pad, y, keyW, 18, keyFocused ? CrtCanvas.CYAN : CrtCanvas.BORDER_DIM);
        String keyDisp;
        if (!state.draftKey.isEmpty()) {
            keyDisp = "> " + "*".repeat(Math.min(18, state.draftKey.length())) + (keyFocused && blink ? "_" : "");
        } else if (keyFocused) {
            keyDisp = "> " + (blink ? "_" : "");
        } else {
            keyDisp = master.hasKey() ? "[LOADED]" : "[NONE]";
        }
        c.drawText(keyDisp, pad + 5, y + 5, !state.draftKey.isEmpty() || keyFocused ? CrtCanvas.CYAN : CrtCanvas.MUTED);
        c.registerHit("cfg:key", pad, y, keyW, 18);

        c.button("cfg:clearkey", pad + keyW + 4, y, 60, 18, "CLR KEY",
                CrtCanvas.RED, true, "cfg:clearkey".equals(state.hoveredId), 1,
                "Clear network encryption key");
        y += 28;

        // Action row: APPLY / CLR LOST / BACK
        int btnH = 18;
        int saveW = Math.min(92, (fieldW - 8) / 2);
        c.button("cfg:save", pad, y, saveW, btnH, "APPLY",
                CrtCanvas.GREEN, true, "cfg:save".equals(state.hoveredId), 1,
                "Apply VLAN and encryption key");
        c.button("cfg:back", pad + saveW + 8, y, 56, btnH, "BACK",
                CrtCanvas.MUTED, false, "cfg:back".equals(state.hoveredId), 1,
                "Return to monitor view");

        if (hasLost && y + 26 < h - 10) {
            c.button("clear_lost", pad, y + 24, Math.min(96, fieldW), btnH, "CLR LOST",
                    CrtCanvas.RED, true, "clear_lost".equals(state.hoveredId), 1,
                    "Purge all offline devices");
        }
    }

    private static void renderDataList(CrtCanvas c, List<EngineeringMonitorBlockEntity.DataRow> rows,
                                       ViewState state, int topY, boolean hasLost) {
        int w = c.width();
        int h = c.height();
        int footerH = 22;
        int listH = h - topY - footerH - 4;
        int rowH = 18;
        int visibleRows = Math.max(1, listH / rowH);
        int maxScroll = Math.max(0, rows.size() - visibleRows);
        state.scrollOffset = Math.max(0, Math.min(maxScroll, state.scrollOffset));

        if (rows.isEmpty()) {
            c.drawTextCentered("NO LINKED NODES", w / 2, topY + listH / 2 - 4, CrtCanvas.MUTED);
        } else {
            DeviceStatus[] statuses = DeviceStatus.values();
            int y = topY + 2;
            int actionW = 34;
            int actionX = w - actionW - 8;

            for (int i = state.scrollOffset; i < Math.min(rows.size(), state.scrollOffset + visibleRows); i++) {
                EngineeringMonitorBlockEntity.DataRow r = rows.get(i);
                int rowBg = !r.online() ? 0xFF3A1010
                        : (!r.dataEnabled() ? 0xFF28200D
                        : ((i % 2 == 0) ? 0xFF0D1A13 : 0xFF09120E));
                c.fillRect(6, y, w - 12, rowH - 2, rowBg);
                c.drawRect(6, y, w - 12, rowH - 2, !r.online() ? CrtCanvas.RED_DIM : CrtCanvas.BORDER_DIM);

                String badge = !r.online() ? "!" : (r.viaWireless() ? "R" : "+");
                int badgeCol = !r.online() ? CrtCanvas.RED : (r.viaWireless() ? CrtCanvas.CYAN : CrtCanvas.GREEN);
                c.drawText(badge, 10, y + 4, badgeCol);

                int maxNameChars = Math.max(8, (w >= 340) ? 18 : 11);
                String name = r.displayName();
                if (name.length() > maxNameChars) {
                    name = name.substring(0, maxNameChars - 1) + ".";
                }
                int nameCol = !r.online() ? CrtCanvas.RED
                        : (!r.dataEnabled() ? CrtCanvas.AMBER : CrtCanvas.GREEN);
                c.drawText(name, 20, y + 4, nameCol);

                if (w >= 380) {
                    String posStr = r.pos().getX() + "," + r.pos().getY() + "," + r.pos().getZ();
                    c.drawText(posStr, 140, y + 4, CrtCanvas.MUTED);
                }

                String statusStr;
                int statusCol;
                if (!r.online()) {
                    long m = r.lostSeconds() / 60L;
                    long s = r.lostSeconds() % 60L;
                    statusStr = String.format("LOST %02d:%02d", m, s);
                    statusCol = CrtCanvas.RED;
                } else if (!r.dataEnabled()) {
                    statusStr = "DATA OFF";
                    statusCol = CrtCanvas.AMBER;
                } else {
                    DeviceStatus st = statuses[Math.max(0, Math.min(statuses.length - 1, r.statusOrdinal()))];
                    statusStr = r.detail().isEmpty() ? st.name() : r.detail();
                    statusCol = switch (st) {
                        case ONLINE -> CrtCanvas.GREEN;
                        case LOW_POWER -> CrtCanvas.AMBER;
                        case JAMMED, OFFLINE -> CrtCanvas.RED;
                    };
                }
                int statusMaxChars = w >= 340 ? 14 : 10;
                if (statusStr.length() > statusMaxChars) {
                    statusStr = statusStr.substring(0, statusMaxChars);
                }
                int statusX = Math.max(94, actionX - statusStr.length() * 6 - 6);
                c.drawText(statusStr, statusX, y + 4, statusCol);

                if (!r.online()) {
                    String bid = "del:" + i;
                    c.button(bid, actionX, y + 1, actionW, rowH - 4, "DEL",
                            CrtCanvas.RED, true, bid.equals(state.hoveredId), 1,
                            "Remove lost device entry");
                } else {
                    String bid = "tog:" + i;
                    c.button(bid, actionX, y + 1, actionW, rowH - 4, r.dataEnabled() ? "ON" : "OFF",
                            r.dataEnabled() ? CrtCanvas.GREEN : CrtCanvas.AMBER, true, bid.equals(state.hoveredId), 1,
                            r.dataEnabled() ? "Mute device on data network" : "Unmute device on data network");
                }
                y += rowH;
            }
        }

        int fy = h - footerH;
        c.fillRect(0, fy, w, footerH, CrtCanvas.BG_HEADER);
        c.fillRect(0, fy, w, 1, CrtCanvas.BORDER_DIM);

        c.button("scroll:up", 6, fy + 3, 28, 15, "UP",
                CrtCanvas.GREEN, false, "scroll:up".equals(state.hoveredId), 1, "Scroll up");
        c.button("scroll:dn", 38, fy + 3, 28, 15, "DN",
                CrtCanvas.GREEN, false, "scroll:dn".equals(state.hoveredId), 1, "Scroll down");
        if (rows.size() > visibleRows) {
            String pg = (state.scrollOffset + 1) + "-" + Math.min(rows.size(), state.scrollOffset + visibleRows) + "/" + rows.size();
            c.drawText(pg, 72, fy + 7, CrtCanvas.MUTED);
        }
        if (hasLost) {
            c.button("clear_lost", w - 74, fy + 3, 68, 15, "CLR LOST",
                    CrtCanvas.RED, true, "clear_lost".equals(state.hoveredId), 1,
                    "Purge all offline devices");
        }
    }

    private static void renderDataDiagram(CrtCanvas c, EngineeringMonitorBlockEntity master,
                                          List<EngineeringMonitorBlockEntity.DataRow> rows, int topY) {
        int w = c.width();
        int h = c.height();
        int midY = topY + (h - topY) / 2;

        for (int gx = 16; gx < w; gx += 24) c.drawLine(gx, topY, gx, h - 4, 0xFF0A1610);
        for (int gy = topY + 16; gy < h; gy += 24) c.drawLine(4, gy, w - 4, gy, 0xFF0A1610);

        int monW = Math.min(72, w / 4);
        int monH = 34;
        int monX = 12;
        int monY = midY - monH / 2;
        c.fillRect(monX, monY, monW, monH, 0xFF10261A);
        c.drawRect(monX, monY, monW, monH, CrtCanvas.GREEN);
        c.drawTextCentered("MONITOR", monX + monW / 2, monY + 7, CrtCanvas.GREEN);
        String vl = master.vlan().toUpperCase(java.util.Locale.ROOT);
        if (vl.length() > 9) vl = vl.substring(0, 9);
        c.drawTextCentered(vl, monX + monW / 2, monY + 19, CrtCanvas.CYAN);

        List<EngineeringMonitorBlockEntity.DataRow> wired = new ArrayList<>();
        List<EngineeringMonitorBlockEntity.DataRow> wireless = new ArrayList<>();
        for (EngineeringMonitorBlockEntity.DataRow r : rows) {
            if (r.viaWireless()) wireless.add(r);
            else wired.add(r);
        }

        int busX = monX + monW + Math.max(18, w / 9);
        int busW = Math.min(68, w / 4);
        boolean hasBoth = !wired.isEmpty() && !wireless.isEmpty();
        int wiredBusY = hasBoth ? topY + (h - topY) / 3 : midY;
        int radioBusY = hasBoth ? topY + ((h - topY) * 2) / 3 : midY;

        if (!wired.isEmpty() || wireless.isEmpty()) {
            c.drawThickLine(monX + monW, midY, busX, wiredBusY, CrtCanvas.GREEN);
            drawNodeBox(c, busX, wiredBusY - 12, busW, 24, "WIRED BUS",
                    master.glandCount() > 0 ? (master.glandCount() + " GLANDS") : "DIRECT",
                    CrtCanvas.GREEN, 0xFF0E2016);
        }
        if (!wireless.isEmpty()) {
            c.drawDashedLine(monX + monW, midY, busX, radioBusY, 4, CrtCanvas.CYAN);
            drawNodeBox(c, busX, radioBusY - 12, busW, 24, "RF LINK", "ENCRYPTED",
                    CrtCanvas.CYAN, 0xFF0C1E26);
        }

        if (rows.isEmpty()) {
            c.drawTextCentered("NO NODES", (busX + busW + w) / 2, midY - 4, CrtCanvas.MUTED);
            return;
        }
        int devX = busX + busW + Math.max(20, w / 9);
        int devW = Math.max(54, w - devX - 10);
        int maxShown = Math.min(rows.size(), Math.max(3, (h - topY - 14) / 24));
        int slotH = (h - topY - 12) / Math.max(1, maxShown);
        int boxH = Math.min(22, Math.max(15, slotH - 4));

        for (int i = 0; i < maxShown; i++) {
            EngineeringMonitorBlockEntity.DataRow r = rows.get(i);
            int cy = topY + 8 + i * slotH + slotH / 2;
            int srcY = r.viaWireless() ? radioBusY : wiredBusY;
            int col = !r.online() ? CrtCanvas.RED
                    : (!r.dataEnabled() ? CrtCanvas.AMBER
                    : (r.viaWireless() ? CrtCanvas.CYAN : CrtCanvas.GREEN));

            if (!r.online() || !r.dataEnabled()) {
                c.drawDashedLine(busX + busW, srcY, devX, cy, 3, col);
                int mx = (busX + busW + devX) / 2;
                int my = (srcY + cy) / 2;
                c.drawText("X", mx - 2, my - 3, col);
            } else if (r.viaWireless()) {
                c.drawDashedLine(busX + busW, srcY, devX, cy, 4, col);
            } else {
                c.drawLine(busX + busW, srcY, devX, cy, col);
            }

            String label = r.displayName();
            int maxChars = Math.max(6, (devW - 8) / 6);
            if (label.length() > maxChars) label = label.substring(0, maxChars);
            String sub = !r.online() ? "LOST" : (!r.dataEnabled() ? "OFF" : r.detail());
            if (sub.length() > maxChars) sub = sub.substring(0, maxChars);
            drawNodeBox(c, devX, cy - boxH / 2, devW, boxH, label, boxH >= 20 ? sub : "", col,
                    !r.online() ? 0xFF2E0D0D : 0xFF0C1A13);
        }
    }

    // ==================== POWER GRID MONITOR ====================

    private static void renderPowerMonitor(CrtCanvas c, EngineeringMonitorBlockEntity master, ViewState state) {
        int w = c.width();
        long net = master.powerGenRate() - master.powerLoadRate();
        boolean lowBatt = master.batteryCapacity() > 0 && master.batteryPercent() < 15;
        c.clear(CrtCanvas.BG_DARK);

        int hdrH = 26;
        c.fillRect(0, 0, w, hdrH, CrtCanvas.BG_HEADER);
        c.fillRect(0, hdrH, w, 2, lowBatt ? CrtCanvas.AMBER : CrtCanvas.BORDER_BRIGHT);

        c.drawText("POWER GRID", 6, 5, CrtCanvas.GREEN);
        String netStr = "NET: " + (net >= 0 ? "+" : "") + net + " E/T";
        c.drawText(netStr, 6, 15, net >= 0 ? CrtCanvas.GREEN : CrtCanvas.AMBER);

        int mode = master.displayMode();
        int btnW = w >= 320 ? 64 : 48;
        int b1x = w - (btnW * 2 + 12);
        int b2x = w - (btnW + 6);
        c.button("mode:0", b1x, 5, btnW, 16, w >= 320 ? "TELEMETRY" : "DIALS",
                CrtCanvas.GREEN, mode == 0, "mode:0".equals(state.hoveredId), 1,
                "Power telemetry dials & trend");
        c.button("mode:1", b2x, 5, btnW, 16, w >= 320 ? "DIAGRAM" : "GRID",
                CrtCanvas.GREEN, mode == 1, "mode:1".equals(state.hoveredId), 1,
                "Power grid topology schematic");

        if (mode == 1) {
            renderPowerDiagram(c, master, hdrH + 4);
        } else {
            renderPowerTelemetry(c, master, hdrH + 4);
        }

        c.finishCrt(lowBatt ? CrtCanvas.AMBER : CrtCanvas.BORDER_BRIGHT);
    }

    private static void renderPowerTelemetry(CrtCanvas c, EngineeringMonitorBlockEntity master, int topY) {
        int w = c.width();
        int h = c.height();
        int bodyH = h - topY - 6;

        int dialBandH = Math.max(70, (int) (bodyH * 0.46));
        int dialR = Math.max(18, Math.min(w / 8 - 4, dialBandH / 2 - 12));
        int dialCy = topY + dialR + 18;
        int colW = w / 3;

        long gen = master.powerGenRate();
        long load = master.powerLoadRate();
        long scaleMax = Math.max(64L, Math.max(gen, load) * 5 / 4);

        c.drawDial(colW / 2, dialCy, dialR, gen / (double) scaleMax,
                CrtCanvas.GREEN, "GEN", "+" + gen + " E/T", "");
        c.drawDial(colW + colW / 2, dialCy, dialR, load / (double) scaleMax,
                CrtCanvas.AMBER, "LOAD", "-" + load + " E/T", "");

        int batPct = master.batteryPercent();
        int batCol = batPct < 15 ? CrtCanvas.RED : (batPct < 40 ? CrtCanvas.AMBER : CrtCanvas.CYAN);
        String batSub = master.batteryCapacity() > 0
                ? ((master.batteryStored() / 1000L) + "K/" + (master.batteryCapacity() / 1000L) + "K")
                : "NO BATT";
        c.drawDial(colW * 2 + colW / 2, dialCy, dialR, batPct / 100.0,
                batCol, "BATTERY", batPct + "%", batSub);

        int gx = 10;
        int gy = topY + dialBandH + 6;
        int gw = w - 20;
        int gh = h - gy - 8;
        if (gh < 30) {
            return;
        }
        c.fillRect(gx, gy, gw, gh, 0xFF07100C);
        c.drawRect(gx, gy, gw, gh, CrtCanvas.BORDER_DIM);

        for (int k = 1; k < 4; k++) {
            int ly = gy + (gh * k) / 4;
            c.drawLine(gx + 1, ly, gx + gw - 2, ly, 0xFF10241A);
        }
        c.drawText("GEN", gx + 5, gy + 4, CrtCanvas.GREEN);
        c.drawText("LOAD", gx + 32, gy + 4, CrtCanvas.AMBER);
        c.drawText("BATT%", gx + 65, gy + 4, CrtCanvas.CYAN);

        List<Integer> genH = master.genHistory();
        List<Integer> loadH = master.loadHistory();
        List<Integer> battH = master.battHistory();
        int maxGraphPower = 48;
        for (int v : genH) if (v > maxGraphPower) maxGraphPower = v;
        for (int v : loadH) if (v > maxGraphPower) maxGraphPower = v;

        int plotTop = gy + 14;
        int plotH = Math.max(10, gh - 18);
        plotSeries(c, battH, 100, gx + 4, plotTop, gw - 8, plotH, CrtCanvas.CYAN);
        plotSeries(c, loadH, maxGraphPower, gx + 4, plotTop, gw - 8, plotH, CrtCanvas.AMBER);
        plotSeries(c, genH, maxGraphPower, gx + 4, plotTop, gw - 8, plotH, CrtCanvas.GREEN);
    }

    private static void plotSeries(CrtCanvas c, List<Integer> series, int maxVal,
                                   int x0, int y0, int w, int h, int rgb) {
        int n = series.size();
        if (n < 2 || maxVal <= 0) {
            return;
        }
        int slots = Math.max(n - 1, EngineeringMonitorBlockEntity.MAX_HISTORY - 1);
        for (int i = 0; i < n - 1; i++) {
            int px0 = x0 + (i * w) / slots;
            int px1 = x0 + ((i + 1) * w) / slots;
            int py0 = y0 + h - (int) Math.round((Math.min(maxVal, series.get(i)) / (double) maxVal) * h);
            int py1 = y0 + h - (int) Math.round((Math.min(maxVal, series.get(i + 1)) / (double) maxVal) * h);
            c.drawLine(px0, py0, px1, py1, rgb);
        }
    }

    private static void renderPowerDiagram(CrtCanvas c, EngineeringMonitorBlockEntity master, int topY) {
        int w = c.width();
        int h = c.height();

        for (int gx = 16; gx < w; gx += 24) c.drawLine(gx, topY, gx, h - 4, 0xFF0A1610);
        for (int gy = topY + 16; gy < h; gy += 24) c.drawLine(4, gy, w - 4, gy, 0xFF0A1610);

        List<EngineeringMonitorBlockEntity.PowerNodeRow> sources = new ArrayList<>();
        List<EngineeringMonitorBlockEntity.PowerNodeRow> middle = new ArrayList<>();
        List<EngineeringMonitorBlockEntity.PowerNodeRow> loads = new ArrayList<>();

        for (EngineeringMonitorBlockEntity.PowerNodeRow n : master.powerNodes()) {
            switch (n.role()) {
                case "SRC" -> sources.add(n);
                case "BAT", "BRK" -> middle.add(n);
                default -> loads.add(n);
            }
        }

        int colW = (w - 24) / 3;
        int c1x = 8;
        int c2x = 12 + colW;
        int c3x = 16 + colW * 2;
        int boxW = Math.max(44, colW - 8);
        int headerY = topY + 4;

        c.drawTextCentered("SOURCES", c1x + boxW / 2, headerY, CrtCanvas.GREEN);
        c.drawTextCentered("BUS / BATT", c2x + boxW / 2, headerY, CrtCanvas.CYAN);
        c.drawTextCentered("LOADS", c3x + boxW / 2, headerY, CrtCanvas.AMBER);

        int busY = topY + 16 + (h - topY - 22) / 2;

        c.drawThickLine(c1x + boxW, busY, c2x, busY, master.powerGenRate() > 0 ? CrtCanvas.GREEN : CrtCanvas.MUTED);
        c.drawThickLine(c2x + boxW, busY, c3x, busY, master.powerLoadRate() > 0 ? CrtCanvas.AMBER : CrtCanvas.GREEN_DIM);

        drawPowerColumn(c, sources, c1x, boxW, topY + 18, h - 6, c1x + boxW, busY, CrtCanvas.GREEN);
        drawPowerColumn(c, middle, c2x, boxW, topY + 18, h - 6, c2x, busY, CrtCanvas.CYAN);
        drawPowerColumn(c, loads, c3x, boxW, topY + 18, h - 6, c3x, busY, CrtCanvas.AMBER);
    }

    private static void drawPowerColumn(CrtCanvas c, List<EngineeringMonitorBlockEntity.PowerNodeRow> list,
                                        int x, int boxW, int yStart, int yEnd, int tieX, int busY, int defaultCol) {
        if (list.isEmpty()) {
            int mid = (yStart + yEnd) / 2;
            drawNodeBox(c, x, mid - 10, boxW, 20, "NONE", "", CrtCanvas.MUTED, 0xFF0A120E);
            return;
        }
        int availH = Math.max(24, yEnd - yStart);
        int maxShown = Math.min(list.size(), Math.max(2, availH / 26));
        int slotH = availH / maxShown;
        int boxH = Math.min(24, Math.max(16, slotH - 4));

        for (int i = 0; i < maxShown; i++) {
            EngineeringMonitorBlockEntity.PowerNodeRow n = list.get(i);
            int cy = yStart + i * slotH + slotH / 2;
            int col = "BRK".equals(n.role())
                    ? (n.active() ? CrtCanvas.GREEN : CrtCanvas.RED)
                    : (n.active() ? defaultCol : CrtCanvas.MUTED);
            c.drawLine(tieX, cy, tieX, busY, col);
            int maxChars = Math.max(5, (boxW - 6) / 6);
            String title = n.name().length() > maxChars ? n.name().substring(0, maxChars) : n.name();
            String sub = n.detail().length() > maxChars ? n.detail().substring(0, maxChars) : n.detail();
            drawNodeBox(c, x, cy - boxH / 2, boxW, boxH, title, boxH >= 20 ? sub : "", col,
                    (!n.active() && "BRK".equals(n.role())) ? 0xFF320E0E : 0xFF0C1A13);
        }
    }

    private static void drawNodeBox(CrtCanvas c, int x, int y, int w, int h,
                                    String line1, String line2, int borderAndTitle, int bg) {
        c.fillRect(x, y, w, h, bg);
        c.drawRect(x, y, w, h, borderAndTitle);
        if (line2 == null || line2.isEmpty() || h < 19) {
            c.drawTextCentered(line1, x + w / 2, y + (h - 7) / 2, borderAndTitle);
        } else {
            c.drawTextCentered(line1, x + w / 2, y + 3, borderAndTitle);
            c.drawTextCentered(line2, x + w / 2, y + 12, CrtCanvas.MUTED);
        }
    }

    private static int parseIdx(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
