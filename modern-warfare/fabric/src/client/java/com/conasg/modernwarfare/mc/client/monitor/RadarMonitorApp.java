package com.conasg.modernwarfare.mc.client.monitor;

import com.conasg.modernwarfare.core.intercept.WeaponPriority;
import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernengineering.mc.client.display.CrtPixelFont;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.PanelBlockEntity;
import com.conasg.modernwarfare.mc.airdefense.FireDoctrine;
import com.conasg.modernwarfare.mc.airdefense.LayerMode;
import com.conasg.modernwarfare.mc.network.AirDefenseCommandPayload;
import com.conasg.modernwarfare.mc.network.MonitorActionPayload;
import com.conasg.modernwarfare.mc.network.RadarConfigPayload;
import com.conasg.modernwarfare.mc.radar.CoastedBlip;
import com.conasg.modernwarfare.mc.radar.HeardBlip;
import com.conasg.modernwarfare.mc.radar.ScopeBlip;
import com.conasg.modernwarfare.mc.radar.SiteAsset;
import com.conasg.modernwarfare.mc.radar.TargetCategory;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static com.conasg.modernengineering.mc.client.display.CrtCanvas.*;

/**
 * Modern NATO Integrated Air Defence Console: full-bleed zoomable & pannable rectangular tactical
 * grid, plotted friendly radars/batteries with coverage envelopes and live ammo, Weapons Control
 * Status ({@code WPN FREE / TIGHT / HOLD}), per-layer & per-site overrides, direct single-track
 * and {@code ENGAGE ALL} saturation fire, and counter-battery {@code RELAY POO} handoff.
 */
public final class RadarMonitorApp {

    private static final String BTN_EMCON = "radar:emcon";
    private static final String BTN_CAT_PREFIX = "radar:cat:";
    private static final String BTN_BLIP_PREFIX = "radar:blip:";
    private static final String BTN_ASSET_PREFIX = "radar:asset:";
    private static final String BTN_RELAY_POO = "radar:relay_poo";
    private static final String BTN_ENGAGE_AUTO = "radar:engage_auto";
    private static final String BTN_ENGAGE_SITE = "radar:engage_site";
    private static final String BTN_ENGAGE_ALL = "radar:engage_all";
    private static final String BTN_DOC_PREFIX = "radar:doc:";
    private static final String BTN_LAYER_SAM = "radar:layer_sam";
    private static final String BTN_LAYER_ABM = "radar:layer_abm";
    private static final String BTN_LAYER_LSR = "radar:layer_lsr";
    private static final String BTN_LAYER_CWS = "radar:layer_cws";
    private static final String BTN_LAYER_ECM = "radar:layer_ecm";
    private static final String BTN_PRIORITY = "radar:priority";
    private static final int PURPLE = 0xFFC866FF;
    private static final String BTN_SITE_RENAME = "radar:site_rename";
    private static final String BTN_SITE_SAVE = "radar:site_save";
    private static final String BTN_SITE_MODE = "radar:site_mode";
    private static final String BTN_SITE_PREV = "radar:site_prev";
    private static final String BTN_SITE_NEXT = "radar:site_next";
    private static final String BTN_MAP_ZOOM_IN = "radar:zoom_in";
    private static final String BTN_MAP_ZOOM_OUT = "radar:zoom_out";
    private static final String BTN_MAP_CTR = "radar:map_ctr";
    private static final String BTN_MAP_FIT = "radar:map_fit";
    private static final String BTN_MAP_COV = "radar:map_cov";
    private static final String BTN_MAP_ROT = "radar:map_rot";

    /** A direction is drawn this many blocks long, which is off any map. */
    private static final double HEARD_LINE = 4000;

    private static final int MAX_CALLSIGN_LEN = 16;

    private RadarMonitorApp() {
    }

    public static void render(CrtCanvas c, PanelBlockEntity panel, MonitorViewState state,
                              int x, int y, int w, int h, double gameTime) {
        boolean op = panel.radarCount() > 0 && panel.anyOperational();
        double range = panel.displayRange();
        List<ScopeBlip> blips = op ? panel.scopeBlips() : List.of();
        List<CoastedBlip> coasted = panel.radarCount() > 0 ? panel.coastedBlips() : List.of();
        List<SiteAsset> assets = panel.siteAssets();
        net.minecraft.core.Direction facing = panel.getBlockState()
                .getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING);
        state.ensureMapInitialized(range, facing);
        state.updateTrails(blips, coasted);
        checkNewHostileAlert(state, blips, coasted, panel.heardBlips());

        if (w < 360) {
            renderCompact(c, panel, state, x, y, w, h, op, blips, coasted, assets, gameTime);
        } else {
            renderWide(c, panel, state, x, y, w, h, op, blips, coasted, assets, gameTime);
        }
    }

    private static void renderCompact(CrtCanvas c, PanelBlockEntity panel, MonitorViewState state,
                                      int x, int y, int w, int h, boolean op,
                                      List<ScopeBlip> blips, List<CoastedBlip> coasted,
                                      List<SiteAsset> assets, double gameTime) {
        int deckH = 66;
        int mapH = Math.max(72, h - deckH - 4);
        drawTacticalGrid(c, panel, state, x, y, w, mapH, op, blips, coasted, assets, gameTime, false);

        int sy = y + mapH + 3;
        int gap = 3;

        // Row 1: Doctrine (FREE / TIGHT / HOLD) + EMCON
        FireDoctrine doc = panel.doctrine();
        int docBtnW = (w - gap * 4) / 5;
        c.button(BTN_DOC_PREFIX + FireDoctrine.FREE.ordinal(), x, sy, docBtnW, 13,
                "FREE", GREEN, doc == FireDoctrine.FREE, state.isHovered(BTN_DOC_PREFIX + FireDoctrine.FREE.ordinal()), 1);
        c.button(BTN_DOC_PREFIX + FireDoctrine.TIGHT.ordinal(), x + docBtnW + gap, sy, docBtnW, 13,
                "TIGHT", AMBER, doc == FireDoctrine.TIGHT, state.isHovered(BTN_DOC_PREFIX + FireDoctrine.TIGHT.ordinal()), 1);
        c.button(BTN_DOC_PREFIX + FireDoctrine.HOLD.ordinal(), x + (docBtnW + gap) * 2, sy, docBtnW, 13,
                "HOLD", RED, doc == FireDoctrine.HOLD, state.isHovered(BTN_DOC_PREFIX + FireDoctrine.HOLD.ordinal()), 1);
        boolean active = panel.primaryActive();
        int emconX = x + (docBtnW + gap) * 3;
        c.button(BTN_EMCON, emconX, sy, docBtnW, 13,
                active ? "TX" : "EMCN", active ? GREEN : AMBER, !active, state.isHovered(BTN_EMCON), 1);
        WeaponPriority priority = panel.weaponPriority();
        int priorityX = emconX + docBtnW + gap;
        c.button(BTN_PRIORITY, priorityX, sy, x + w - priorityX, 13, "W:" + priority.label().charAt(0),
                priority == WeaponPriority.ALL ? AMBER : GREEN, true, state.isHovered(BTN_PRIORITY), 1);
        sy += 16;

        // Row 2: SAM + ABM + LSR + CWS modes + ENGAGE ALL / ENGAGE selected
        int unengaged = countUnengagedHostiles(blips);
        int layerW = Math.max(26, (w - gap * 4) / 6);
        c.button(BTN_LAYER_SAM, x, sy, layerW, 14,
                "S:" + panel.samMode().shortLabel().substring(0, 1), layerColor(panel.samMode()),
                panel.samMode() != LayerMode.OFF, state.isHovered(BTN_LAYER_SAM), 1);
        c.button(BTN_LAYER_ABM, x + layerW + gap, sy, layerW, 14,
                "A:" + panel.abmMode().shortLabel().substring(0, 1), layerColor(panel.abmMode()),
                panel.abmMode() != LayerMode.OFF, state.isHovered(BTN_LAYER_ABM), 1);
        c.button(BTN_LAYER_LSR, x + (layerW + gap) * 2, sy, layerW, 14,
                "L:" + panel.laserMode().shortLabel().substring(0, 1), layerColor(panel.laserMode()),
                panel.laserMode() != LayerMode.OFF, state.isHovered(BTN_LAYER_LSR), 1);
        c.button(BTN_LAYER_CWS, x + (layerW + gap) * 3, sy, layerW, 14,
                "C:" + panel.ciwsMode().shortLabel().substring(0, 1), layerColor(panel.ciwsMode()),
                panel.ciwsMode() != LayerMode.OFF, state.isHovered(BTN_LAYER_CWS), 1);

        int engX = x + (layerW + gap) * 4;
        int engW = x + w - engX;
        ScopeBlip sel = findSelectedBlip(blips, state.selectedTrackId);
        if (sel != null && !sel.friendly() && !sel.interceptor()) {
            c.button(BTN_ENGAGE_AUTO, engX, sy, engW, 14,
                    "ENG " + trackTag(sel.id()), AMBER, true, state.isHovered(BTN_ENGAGE_AUTO), 1);
        } else {
            boolean hot = unengaged > 0 && doc != FireDoctrine.HOLD;
            int col = hot ? (((int) (gameTime / 6.0) % 2 == 0) ? RED : AMBER) : GREEN_DIM;
            String lbl = unengaged > 0 ? ("ENG ALL(" + unengaged + ")") : "ENG ALL";
            c.button(BTN_ENGAGE_ALL, engX, sy, engW, 14, lbl, col, hot, state.isHovered(BTN_ENGAGE_ALL), 1);
        }
        sy += 17;

        // Row 3: Ammo + Power + IFF strip
        int loaded = panel.ammoLoaded();
        int cap = panel.ammoCapacity();
        c.drawText(x + 2, sy, cap > 0 ? ("INT " + loaded + "/" + cap) : "NO BTY",
                cap == 0 || loaded == 0 ? RED : GREEN, 1);
        if (panel.requiresPower()) {
            int pct = panel.energyCapacity() > 0
                    ? (int) Math.round(100.0 * panel.energyStored() / panel.energyCapacity()) : 0;
            c.drawCenteredText(x + w / 2, sy, "PWR " + pct + "%", pct >= 25 ? GREEN : AMBER, 1);
        }
        String iff = panel.iffCode();
        c.drawRightText(x + w - 2, sy, iff.isEmpty() ? "IFF:--" : "IFF:" + CrtPixelFont.truncate(iff, 44, 1),
                iff.isEmpty() ? MUTED : CYAN, 1);
        sy += 10;

        // Row 4: Target category filter toggles
        TargetCategory[] cats = TargetCategory.values();
        int catW = (w - gap * (cats.length - 1)) / cats.length;
        int mask = panel.categoryMask();
        for (int i = 0; i < cats.length; i++) {
            TargetCategory cat = cats[i];
            boolean on = (mask & cat.bit()) != 0;
            String id = BTN_CAT_PREFIX + cat.ordinal();
            c.button(id, x + i * (catW + gap), sy, catW, 13,
                    shortCatLabel(cat), GREEN, on, state.isHovered(id), 1);
        }
    }

    private static void renderWide(CrtCanvas c, PanelBlockEntity panel, MonitorViewState state,
                                   int x, int y, int w, int h, boolean op,
                                   List<ScopeBlip> blips, List<CoastedBlip> coasted,
                                   List<SiteAsset> assets, double gameTime) {
        int sidebarW = Math.max(176, Math.min(252, (int) (w * 0.37)));
        int mapW = w - sidebarW - 6;

        // Left: Full-bleed rectangular zoomable/pannable NATO tactical grid
        drawTacticalGrid(c, panel, state, x, y, mapW, h, op, blips, coasted, assets, gameTime, mapW >= 260);

        // Right: NATO Battle-Management Sidebar
        int sx = x + mapW + 6;
        c.fillRect(sx, y, sidebarW, h, BG_PANEL);
        c.drawRect(sx, y, sidebarW, h, BORDER_DIM);

        int px = sx + 6;
        int pw = sidebarW - 12;
        int py = y + 5;
        int gap = 3;

        // 1. Weapons Control Status (Global NATO Doctrine) + live air-picture status
        c.drawText(px, py, "WEAPONS CONTROL", GREEN_MID, 1);
        boolean engaging = false;
        boolean hostile = false;
        for (ScopeBlip b : blips) {
            if (!b.interceptor() && !b.friendly()) {
                hostile = true;
                if (b.engaged()) {
                    engaging = true;
                }
            }
        }
        if (engaging) {
            c.drawRightText(px + pw, py, "ENGAGING", ((int) (gameTime / 6.0) % 2 == 0) ? RED : AMBER, 1);
        } else if (hostile) {
            c.drawRightText(px + pw, py, "TRACKING", AMBER, 1);
        } else if (!coasted.isEmpty()) {
            c.drawRightText(px + pw, py, "COASTING", AMBER, 1);
        } else {
            c.drawRightText(px + pw, py, panel.radarCount() + "R/" + countWeaponSites(assets) + "W", MUTED, 1);
        }
        py += 9;

        FireDoctrine doc = panel.doctrine();
        int docW = (pw - gap * 2) / 3;
        c.button(BTN_DOC_PREFIX + FireDoctrine.FREE.ordinal(), px, py, docW, 14,
                "FREE", GREEN, doc == FireDoctrine.FREE,
                state.isHovered(BTN_DOC_PREFIX + FireDoctrine.FREE.ordinal()), 1);
        c.button(BTN_DOC_PREFIX + FireDoctrine.TIGHT.ordinal(), px + docW + gap, py, docW, 14,
                "TIGHT", AMBER, doc == FireDoctrine.TIGHT,
                state.isHovered(BTN_DOC_PREFIX + FireDoctrine.TIGHT.ordinal()), 1);
        c.button(BTN_DOC_PREFIX + FireDoctrine.HOLD.ordinal(), px + (docW + gap) * 2, py,
                pw - (docW + gap) * 2, 14,
                "HOLD", RED, doc == FireDoctrine.HOLD,
                state.isHovered(BTN_DOC_PREFIX + FireDoctrine.HOLD.ordinal()), 1);
        py += 17;

        // 2. Per-Weapon-Layer Modes (SAM / ABM / LSR / CWS in a crisp 2x2 tactical grid)
        int halfLayerW = (pw - gap) / 2;
        c.button(BTN_LAYER_SAM, px, py, halfLayerW, 12,
                "SAM:" + panel.samMode().shortLabel(), layerColor(panel.samMode()),
                panel.samMode() != LayerMode.OFF, state.isHovered(BTN_LAYER_SAM), 1);
        c.button(BTN_LAYER_ABM, px + halfLayerW + gap, py, pw - halfLayerW - gap, 12,
                "ABM:" + panel.abmMode().shortLabel(), layerColor(panel.abmMode()),
                panel.abmMode() != LayerMode.OFF, state.isHovered(BTN_LAYER_ABM), 1);
        py += 14;
        c.button(BTN_LAYER_LSR, px, py, halfLayerW, 12,
                "LSR:" + panel.laserMode().shortLabel(), layerColor(panel.laserMode()),
                panel.laserMode() != LayerMode.OFF, state.isHovered(BTN_LAYER_LSR), 1);
        c.button(BTN_LAYER_CWS, px + halfLayerW + gap, py, pw - halfLayerW - gap, 12,
                "CIWS:" + panel.ciwsMode().shortLabel(), layerColor(panel.ciwsMode()),
                panel.ciwsMode() != LayerMode.OFF, state.isHovered(BTN_LAYER_CWS), 1);
        py += 14;
        WeaponPriority priority = panel.weaponPriority();
        c.button(BTN_PRIORITY, px, py, pw, 12, "WPN CHOICE:" + priority.label(),
                priority == WeaponPriority.ALL ? AMBER : GREEN, true, state.isHovered(BTN_PRIORITY), 1);
        py += 15;

        // 3. Saturation Engagement + ECM Jammer + EMCON row
        int unengaged = countUnengagedHostiles(blips);
        int ecmW = Math.max(40, pw / 4);
        int emconW = Math.max(42, pw / 4);
        int engAllW = pw - ecmW - emconW - gap * 2;
        boolean hot = unengaged > 0 && doc != FireDoctrine.HOLD;
        int engCol = hot ? (((int) (gameTime / 6.0) % 2 == 0) ? RED : AMBER) : GREEN_MID;
        String engLbl = unengaged > 0 ? ("ENG ALL(" + unengaged + ")") : "ENG ALL";
        c.button(BTN_ENGAGE_ALL, px, py, engAllW, 15, engLbl, engCol, hot, state.isHovered(BTN_ENGAGE_ALL), 1);

        boolean ecmOn = panel.jammerEnabled();
        c.button(BTN_LAYER_ECM, px + engAllW + gap, py, ecmW, 15,
                ecmOn ? "ECM ON" : "ECM OFF", ecmOn ? PURPLE : MUTED, ecmOn, state.isHovered(BTN_LAYER_ECM), 1);

        boolean active = panel.primaryActive();
        c.button(BTN_EMCON, px + engAllW + ecmW + gap * 2, py, emconW, 15,
                active ? "TX ON" : "EMCON", active ? GREEN : AMBER, !active, state.isHovered(BTN_EMCON), 1);
        py += 18;

        // 4. Compact Readiness Telemetry Strip (Ammo bar + Power + IFF)
        int loaded = panel.ammoLoaded();
        int cap = panel.ammoCapacity();
        int ammoCol = cap == 0 || loaded == 0 ? RED : (loaded * 2 >= cap ? GREEN : AMBER);
        c.drawText(px, py, cap > 0 ? ("INT " + loaded + "/" + cap) : "NO SAM SITES", ammoCol, 1);
        if (panel.requiresPower()) {
            int pct = panel.energyCapacity() > 0
                    ? (int) Math.round(100.0 * panel.energyStored() / panel.energyCapacity()) : 0;
            c.drawRightText(px + pw, py, "PWR " + pct + "%", pct >= 25 ? GREEN : AMBER, 1);
        } else {
            String iff = panel.iffCode();
            c.drawRightText(px + pw, py, iff.isEmpty() ? "IFF:OFF" : "IFF:" + CrtPixelFont.truncate(iff, 52, 1),
                    iff.isEmpty() ? MUTED : CYAN, 1);
        }
        py += 9;
        if (cap > 0) {
            c.drawBar(px, py, pw, 5, (float) loaded / cap, ammoCol, BG_DARK, BORDER_DIM);
            py += 8;
        }
        c.drawHLine(px, py, pw, BORDER_DIM);
        py += 4;

        // Reserve bottom space for compact target filter strip
        int filterDeckH = 25;
        int filterTop = y + h - filterDeckH;

        // 5. Context Inspector (Selected Live Track, Coasted Track, OR Selected Friendly Site)
        ScopeBlip selectedTrack = findSelectedBlip(blips, state.selectedTrackId);
        CoastedBlip selectedCoasted = selectedTrack == null ? findSelectedCoasted(coasted, state.selectedTrackId) : null;
        SiteAsset selectedAsset = findSelectedAsset(assets, state.selectedAssetPos);
        if (selectedAsset == null) {
            state.renamingAsset = false;
        }
        boolean hasTrackSelection = selectedTrack != null || selectedCoasted != null;
        boolean showAssetCard = selectedAsset != null && (state.inspectingAsset || !hasTrackSelection);

        if (showAssetCard && filterTop - py >= 44) {
            py = drawAssetInspector(c, state, selectedAsset, assets.size() > 1, px, py, pw, gameTime);
        } else if (selectedTrack != null && filterTop - py >= 44) {
            py = drawTrackInspector(c, panel, state, selectedTrack, selectedAsset, px, py, pw);
        } else if (selectedCoasted != null && filterTop - py >= 44) {
            py = drawCoastedInspector(c, state, selectedCoasted, px, py, pw);
        }

        // 6. Urgency-Sorted Air Contact Board (Live contacts + Coasted/Last-Seen memory tracks)
        c.drawText(px, py, "THREAT BOARD", GREEN, 1);
        c.drawRightText(px + pw, py, "TTI/RNG", MUTED, 1);
        py += 9;

        List<ScopeBlip> sorted = sortedContacts(blips);
        int rowH = 11;
        int maxRows = Math.max(1, (filterTop - py - 4) / rowH);
        int shown = 0;
        for (ScopeBlip b : sorted) {
            if (shown >= maxRows) {
                break;
            }
            String rowId = BTN_BLIP_PREFIX + b.id();
            boolean sel = b.id() == state.selectedTrackId;
            boolean hov = state.isHovered(rowId);
            if (sel || hov) {
                c.fillRect(px, py - 1, pw, rowH, sel ? 0x38FFB020 : 0x2433FF66);
            }
            double dist = Math.max(0.1, Math.hypot(b.dx(), b.dz()));
            double closing = -(b.vx() * b.dx() + b.vz() * b.dz()) / dist;
            int rng = (int) Math.round(dist);
            int brg = compassBearing(b.dx(), b.dz());
            boolean critical = !b.friendly() && closing > 4.0 && (dist / closing) <= 10.0;
            String ttiStr = closing > 2.0 ? ((int) Math.max(1, Math.round(dist / closing)) + "S") : "--";
            String tag = b.friendly() ? "FRD" : b.engaged() ? "ENG" : critical ? "CRT" : (b.id() < 0 ? "BAL" : "TRK");
            int col = b.friendly() ? CYAN : critical ? RED : b.engaged() ? AMBER : (b.id() < 0 ? AMBER : GREEN);

            String left = String.format("%s %3dM %03d", trackTag(b.id()), rng, brg);
            c.drawText(px + 2, py + 1, CrtPixelFont.truncate(left, pw - 42, 1), col, 1);
            c.drawRightText(px + pw - 2, py + 1, ttiStr + " " + tag, col, 1);
            c.registerHit(rowId, px, py - 1, pw, rowH);
            py += rowH;
            shown++;
        }
        for (CoastedBlip cb : coasted) {
            if (shown >= maxRows) {
                break;
            }
            String rowId = BTN_BLIP_PREFIX + cb.id();
            boolean sel = cb.id() == state.selectedTrackId;
            boolean hov = state.isHovered(rowId);
            if (sel || hov) {
                c.fillRect(px, py - 1, pw, rowH, sel ? 0x38FFB020 : 0x24FFB020);
            }
            float pdx = cb.predictedDx(0f);
            float pdz = cb.predictedDz(0f);
            int rng = (int) Math.round(Math.hypot(pdx, pdz));
            int brg = compassBearing(pdx, pdz);
            int age = Math.max(1, Math.round(cb.ageSeconds()));
            int col = cb.friendly() ? 0xFF3E8E9E : AMBER_DIM;
            if (sel || cb.ageSeconds() < 5.0f) {
                col = cb.friendly() ? CYAN : 0xFFCC9430;
            }
            String left = String.format("%s %3dM %03d", trackTag(cb.id()), rng, brg);
            c.drawText(px + 2, py + 1, CrtPixelFont.truncate(left, pw - 44, 1), col, 1);
            c.drawRightText(px + pw - 2, py + 1, age + "S CST", col, 1);
            c.registerHit(rowId, px, py - 1, pw, rowH);
            py += rowH;
            shown++;
        }
        if (shown == 0) {
            c.drawText(px + 2, py, panel.primaryActive() ? "AIRSPACE CLEAR" : "RADAR IN EMCON", MUTED, 1);
        }

        // 7. Bottom Filter Bar (single clean row of 5 category switches)
        c.drawHLine(px, filterTop - 2, pw, BORDER_DIM);
        c.drawText(px, filterTop + 1, "TRACK FILTER", MUTED, 1);
        TargetCategory[] cats = TargetCategory.values();
        int catY = filterTop + 10;
        int catW = (pw - gap * (cats.length - 1)) / cats.length;
        int mask = panel.categoryMask();
        for (int i = 0; i < cats.length; i++) {
            TargetCategory cat = cats[i];
            boolean on = (mask & cat.bit()) != 0;
            String id = BTN_CAT_PREFIX + cat.ordinal();
            c.button(id, px + i * (catW + gap), catY, catW, 13,
                    shortCatLabel(cat), GREEN, on, state.isHovered(id), 1);
        }
    }

    private static int drawTrackInspector(CrtCanvas c, PanelBlockEntity panel, MonitorViewState state,
                                          ScopeBlip selected, @Nullable SiteAsset selectedAsset,
                                          int px, int py, int pw) {
        int cardH = 38;
        c.fillRect(px, py, pw, cardH, 0xFF0E1D16);
        c.drawRect(px, py, pw, cardH, selected.friendly() ? CYAN : AMBER_DIM);

        double dist = Math.hypot(selected.dx(), selected.dz());
        int rng = (int) Math.round(dist);
        int brg = compassBearing(selected.dx(), selected.dz());
        int spd = (int) Math.round(Math.hypot(selected.vx(), selected.vz()));
        double closing = dist > 1.0 ? -(selected.vx() * selected.dx() + selected.vz() * selected.dz()) / dist : 0.0;
        String tti = closing > 2.0 ? ("TTI " + (int) Math.max(1, Math.round(dist / closing)) + "S") : ("SPD " + spd);

        String kindTag = selected.friendly() ? "FRD" : selected.id() < 0 ? "BAL" : "HST";
        c.drawText(px + 4, py + 3, trackTag(selected.id()) + " [" + kindTag + "]",
                selected.friendly() ? CYAN : (selected.id() < 0 ? RED : AMBER), 1);
        c.drawRightText(px + pw - 4, py + 3, tti, WHITE, 1);
        c.drawText(px + 4, py + 13, "RNG " + rng + "M  BRG " + String.format("%03d", brg), MUTED, 1);

        int btnY = py + 23;
        int btnH = 12;
        if (selected.friendly()) {
            c.button(BTN_RELAY_POO, px + 4, btnY, pw - 8, btnH,
                    "RELAY POS TO STRIKE", AMBER, true, state.isHovered(BTN_RELAY_POO), 1);
        } else {
            boolean hold = panel.doctrine() == FireDoctrine.HOLD;
            boolean hasWeaponSite = selectedAsset != null && selectedAsset.kind().isWeapon();
            if (hasWeaponSite) {
                int pooW = 30;
                int autoW = 34;
                int siteW = Math.max(40, pw - 8 - pooW - autoW - 4);
                c.button(BTN_ENGAGE_SITE, px + 4, btnY, siteW, btnH,
                        "FIRE:" + selectedAsset.callsign(), hold ? RED_DIM : RED, !hold,
                        state.isHovered(BTN_ENGAGE_SITE), 1);
                c.button(BTN_ENGAGE_AUTO, px + 4 + siteW + 2, btnY, autoW, btnH,
                        "AUTO", hold ? RED_DIM : AMBER, !hold, state.isHovered(BTN_ENGAGE_AUTO), 1);
                c.button(BTN_RELAY_POO, px + 4 + siteW + autoW + 4, btnY, pooW, btnH,
                        "POO", AMBER, true, state.isHovered(BTN_RELAY_POO), 1);
            } else {
                int half = (pw - 10) / 2;
                c.button(BTN_ENGAGE_AUTO, px + 4, btnY, half, btnH,
                        hold ? "WPN HOLD" : "ENGAGE", hold ? RED_DIM : RED, !hold,
                        state.isHovered(BTN_ENGAGE_AUTO), 1);
                c.button(BTN_RELAY_POO, px + 6 + half, btnY, pw - 10 - half, btnH,
                        "RELAY POO", AMBER, true, state.isHovered(BTN_RELAY_POO), 1);
            }
        }
        return py + cardH + 4;
    }

    private static int drawCoastedInspector(CrtCanvas c, MonitorViewState state, CoastedBlip coasted,
                                            int px, int py, int pw) {
        int cardH = 38;
        c.fillRect(px, py, pw, cardH, 0xFF15120A);
        c.drawRect(px, py, pw, cardH, AMBER_DIM);

        float pdx = coasted.predictedDx(0f);
        float pdz = coasted.predictedDz(0f);
        int rng = (int) Math.round(Math.hypot(pdx, pdz));
        int brg = compassBearing(pdx, pdz);
        int spd = (int) Math.round(Math.hypot(coasted.vx(), coasted.vz()));
        int age = Math.max(1, Math.round(coasted.ageSeconds()));

        c.drawText(px + 4, py + 3, trackTag(coasted.id()) + " [COAST " + age + "S]", AMBER, 1);
        c.drawRightText(px + pw - 4, py + 3, "SPD " + spd, MUTED, 1);
        c.drawText(px + 4, py + 13, "EST " + rng + "M  BRG " + String.format("%03d", brg), MUTED, 1);

        int btnY = py + 23;
        int btnH = 12;
        int half = (pw - 10) / 2;
        c.fillRect(px + 4, btnY, half, btnH, BG_DARK);
        c.drawRect(px + 4, btnY, half, btnH, BORDER_DIM);
        c.drawCenteredText(px + 4 + half / 2, btnY + 3, "NO LOCK", MUTED, 1);
        c.button(BTN_RELAY_POO, px + 6 + half, btnY, pw - 10 - half, btnH,
                "RELAY EST", AMBER, true, state.isHovered(BTN_RELAY_POO), 1);
        return py + cardH + 4;
    }

    private static int drawAssetInspector(CrtCanvas c, MonitorViewState state, SiteAsset asset,
                                          boolean hasMultipleSites, int px, int py, int pw, double gameTime) {
        int cardH = 38;
        c.fillRect(px, py, pw, cardH, 0xFF0C1A1D);
        c.drawRect(px, py, pw, cardH, CYAN);

        String role = asset.kind() == SiteAsset.AssetKind.LASER_TURRET
                ? (asset.siteMode() == LayerMode.OFF ? "LSR OFF" : asset.ammoLoaded() > 0 ? "LSR FIRE" : "LSR RDY")
                : asset.kind() == SiteAsset.AssetKind.JAMMER
                ? (asset.operational() ? "ECM TX (" + asset.ammoLoaded() + ")" : "ECM STBY")
                : asset.kind().isWeapon()
                ? (asset.kind().prefix() + " " + asset.ammoLoaded() + "/" + asset.ammoCap())
                : (asset.kind().prefix() + (asset.operational() ? " OK" : " OFF"));
        int navReserve = hasMultipleSites ? 26 : 0;
        c.drawText(px + 4, py + 3, CrtPixelFont.truncate(asset.callsign(), pw - 58 - navReserve, 1), CYAN, 1);
        c.drawRightText(px + pw - 4 - navReserve, py + 3, role, asset.operational() ? GREEN : RED, 1);
        if (hasMultipleSites) {
            c.button(BTN_SITE_PREV, px + pw - 26, py + 2, 11, 10, "<", CYAN, false, state.isHovered(BTN_SITE_PREV), 1);
            c.button(BTN_SITE_NEXT, px + pw - 13, py + 2, 11, 10, ">", CYAN, false, state.isHovered(BTN_SITE_NEXT), 1);
        }
        c.drawText(px + 4, py + 13,
                String.format("POS %d, %d  RNG %dM", asset.pos().getX(), asset.pos().getZ(), (int) asset.range()),
                MUTED, 1);

        int btnY = py + 23;
        int btnH = 12;
        if (state.renamingAsset) {
            int saveW = 34;
            int boxW = pw - 10 - saveW;
            c.fillRect(px + 4, btnY, boxW, btnH, BG_DARK);
            c.drawRect(px + 4, btnY, boxW, btnH, WHITE);
            boolean caret = ((int) (gameTime / 8.0) % 2 == 0);
            String txt = state.renameBuffer + (caret ? "_" : "");
            c.drawText(px + 7, btnY + 3, CrtPixelFont.truncate(txt, boxW - 6, 1), WHITE, 1);
            c.button(BTN_SITE_SAVE, px + 6 + boxW, btnY, saveW, btnH,
                    "SAVE", GREEN, true, state.isHovered(BTN_SITE_SAVE), 1);
        } else if (asset.kind().isWeapon() || asset.kind().isJammer()) {
            int half = (pw - 10) / 2;
            c.button(BTN_SITE_RENAME, px + 4, btnY, half, btnH,
                    "RENAME", CYAN, true, state.isHovered(BTN_SITE_RENAME), 1);
            c.button(BTN_SITE_MODE, px + 6 + half, btnY, pw - 10 - half, btnH,
                    "MODE:" + asset.siteMode().shortLabel(), layerColor(asset.siteMode()),
                    asset.siteMode() != LayerMode.OFF, state.isHovered(BTN_SITE_MODE), 1);
        } else {
            c.button(BTN_SITE_RENAME, px + 4, btnY, pw - 8, btnH,
                    "RENAME CALLSIGN", CYAN, true, state.isHovered(BTN_SITE_RENAME), 1);
        }
        return py + cardH + 4;
    }

    /** Full-bleed rectangular zoomable/pannable/rotatable NATO tactical air-picture grid. */
    private static void drawTacticalGrid(CrtCanvas c, PanelBlockEntity panel, MonitorViewState state,
                                         int mx, int my, int mw, int mh, boolean op,
                                         List<ScopeBlip> blips, List<CoastedBlip> coasted,
                                         List<SiteAsset> assets, double gameTime, boolean detailed) {
        state.mapX = mx;
        state.mapY = my;
        state.mapW = mw;
        state.mapH = mh;
        double pxPerBlock = (Math.min(mw, mh) * 0.5) / Math.max(4.0, state.mapHalfSpan);
        state.mapPixelsPerBlock = pxPerBlock;

        // Tactical recon map background (surface-only per-team tiles + fog-of-war + chunk grid/age + POIs + IFF players)
        c.fillRect(mx, my, mw, mh, 0xFF040A07);
        c.setClip(mx + 1, my + 1, mw - 2, mh - 2);

        BlockPos origin = panel.getBlockPos();
        int rot = state.mapRotQuarter();
        float rotDeg = rot * 90.0f;
        boolean swappedAxes = (rot & 1) != 0;

        String mapTeam = !panel.teamId().isEmpty()
                ? panel.teamId()
                : com.conasg.modernwarfare.mc.client.ClientTeamState.teamId();
        Minecraft mcInst = Minecraft.getInstance();
        String dimId = (mcInst.level != null) ? mcInst.level.dimension().identifier().toString() : "minecraft:overworld";
        long worldTick = (mcInst.level != null) ? mcInst.level.getGameTime() : 0L;
        var mapView = new com.conasg.modernwarfare.mc.client.map.TacticalMapRenderer.ViewParams(
                mx, my, mw, mh,
                origin.getX() + state.mapCenterX,
                origin.getZ() + state.mapCenterZ,
                pxPerBlock,
                rot,
                mapTeam,
                dimId,
                worldTick,
                state.showChunkGrid,
                state.showRelays,
                true,
                true,
                state.selectedPoiId,
                false);
        com.conasg.modernwarfare.mc.client.map.TacticalMapRenderer.renderBaseAndOverlays(c, mapView, gameTime);

        // 1. Adaptive world-aligned metric gridlines (respects 90-degree map rotation)
        double step = chooseGridStep(pxPerBlock);
        double xA = state.screenToRelX(mx, my);
        double xB = state.screenToRelX(mx + mw, my + mh);
        double xC = state.screenToRelX(mx + mw, my);
        double xD = state.screenToRelX(mx, my + mh);
        double minRelX = Math.min(Math.min(xA, xB), Math.min(xC, xD));
        double maxRelX = Math.max(Math.max(xA, xB), Math.max(xC, xD));

        double zA = state.screenToRelZ(mx, my);
        double zB = state.screenToRelZ(mx + mw, my + mh);
        double zC = state.screenToRelZ(mx + mw, my);
        double zD = state.screenToRelZ(mx, my + mh);
        double minRelZ = Math.min(Math.min(zA, zB), Math.min(zC, zD));
        double maxRelZ = Math.max(Math.max(zA, zB), Math.max(zC, zD));

        double firstWorldX = Math.floor((origin.getX() + minRelX) / step) * step;
        for (double wx = firstWorldX; wx <= origin.getX() + maxRelX + step; wx += step) {
            double relX = wx - origin.getX();
            boolean major = Math.abs(Math.round(wx / step)) % 2 == 0;
            int col = major ? 0xFF102A1B : 0xFF0A1B11;
            if (!swappedAxes) {
                int sx = (int) Math.round(state.worldToScreenX(relX, state.mapCenterZ));
                if (sx <= mx || sx >= mx + mw - 1) {
                    continue;
                }
                c.drawVLine(sx, my + 1, mh - 2, col);
                if (detailed && major && sx > mx + 26 && sx < mx + mw - 28) {
                    c.drawText(sx + 2, my + mh - 10, Integer.toString((int) Math.round(wx)), 0xFF28583B, 1);
                }
            } else {
                int sy = (int) Math.round(state.worldToScreenY(relX, state.mapCenterZ));
                if (sy <= my || sy >= my + mh - 1) {
                    continue;
                }
                c.drawHLine(mx + 1, sy, mw - 2, col);
                if (detailed && major && sy > my + 18 && sy < my + mh - 18) {
                    c.drawText(mx + 3, sy + 2, Integer.toString((int) Math.round(wx)), 0xFF28583B, 1);
                }
            }
        }

        double firstWorldZ = Math.floor((origin.getZ() + minRelZ) / step) * step;
        for (double wz = firstWorldZ; wz <= origin.getZ() + maxRelZ + step; wz += step) {
            double relZ = wz - origin.getZ();
            boolean major = Math.abs(Math.round(wz / step)) % 2 == 0;
            int col = major ? 0xFF102A1B : 0xFF0A1B11;
            if (!swappedAxes) {
                int sy = (int) Math.round(state.worldToScreenY(state.mapCenterX, relZ));
                if (sy <= my || sy >= my + mh - 1) {
                    continue;
                }
                c.drawHLine(mx + 1, sy, mw - 2, col);
                if (detailed && major && sy > my + 18 && sy < my + mh - 18) {
                    c.drawText(mx + 3, sy + 2, Integer.toString((int) Math.round(wz)), 0xFF28583B, 1);
                }
            } else {
                int sx = (int) Math.round(state.worldToScreenX(state.mapCenterX, relZ));
                if (sx <= mx || sx >= mx + mw - 1) {
                    continue;
                }
                c.drawVLine(sx, my + 1, mh - 2, col);
                if (detailed && major && sx > mx + 26 && sx < mx + mw - 28) {
                    c.drawText(sx + 2, my + mh - 10, Integer.toString((int) Math.round(wz)), 0xFF28583B, 1);
                }
            }
        }

        // Subtle axes through Command Post (0, 0)
        int cpX = (int) Math.round(state.worldToScreenX(0.0, 0.0));
        int cpY = (int) Math.round(state.worldToScreenY(0.0, 0.0));
        c.drawHLine(mx + 1, cpY, mw - 2, 0xFF143522);
        c.drawVLine(cpX, my + 1, mh - 2, 0xFF143522);

        // 2. Merged Radar Coverage Envelope (boolean union of all operational wired radars)
        if (state.showCoverage) {
            List<com.conasg.modernengineering.core.ui.PixelSurface.CoverageVolume> opVolumes = new ArrayList<>();
            for (SiteAsset asset : assets) {
                if (asset.kind().isRadar() && asset.operational()) {
                    double ax = state.worldToScreenX(asset.dx(), asset.dz());
                    double ay = state.worldToScreenY(asset.dx(), asset.dz());
                    double radPx = asset.range() * pxPerBlock;
                    float bore = (asset.boresightDeg() - rotDeg + 360.0f) % 360.0f;
                    opVolumes.add(new com.conasg.modernengineering.core.ui.PixelSurface.CoverageVolume(
                            ax, ay, radPx, asset.isDirectional(), bore, asset.halfArcDeg()));
                }
            }
            if (!opVolumes.isEmpty()) {
                c.drawMergedCoverage(opVolumes, 0x1633FF66, 0x8033FF66);
            }

            // Faint internal dashed rings for individual radars, red outline for offline radars,
            // and bright cyan highlight for whichever radar or weapon battery is selected.
            for (SiteAsset asset : assets) {
                int ax = (int) Math.round(state.worldToScreenX(asset.dx(), asset.dz()));
                int ay = (int) Math.round(state.worldToScreenY(asset.dx(), asset.dz()));
                int radPx = (int) Math.round(asset.range() * pxPerBlock);
                float bore = (asset.boresightDeg() - rotDeg + 360.0f) % 360.0f;
                boolean selected = asset.pos().equals(state.selectedAssetPos);
                if (asset.kind().isRadar()) {
                    if (!asset.operational()) {
                        int offCol = 0x55AA3030;
                        if (asset.isDirectional()) {
                            c.drawSectorWedge(ax, ay, radPx, bore, asset.halfArcDeg(), 0x0EFF4848, offCol);
                        } else {
                            c.drawDashedCircle(ax, ay, radPx, offCol);
                        }
                    } else if (selected) {
                        if (asset.isDirectional()) {
                            c.drawSectorWedge(ax, ay, radPx, bore, asset.halfArcDeg(), 0x1833DDFF, 0x9933DDFF);
                        } else {
                            c.drawDashedCircle(ax, ay, radPx, 0x9933DDFF);
                        }
                    } else if (!asset.isDirectional()) {
                        // Subtle inner dashed layer ring so short/medium coverage tiers remain readable inside the merged union
                        c.drawDashedCircle(ax, ay, radPx, 0x2A33FF66);
                    }
                } else if (asset.kind().isJammer()) {
                    if (asset.operational()) {
                        c.drawDashedCircle(ax, ay, radPx, selected ? 0xAAC866FF : 0x55B84DFF);
                    } else if (selected) {
                        c.drawDashedCircle(ax, ay, radPx, 0x55AA3030);
                    }
                } else if (selected) {
                    c.drawDashedCircle(ax, ay, radPx, 0x7733DDFF);
                }
            }
        }

        // 3. Command Post (Monitor) Origin Marker
        c.drawRect(cpX - 2, cpY - 2, 5, 5, MUTED);
        if (detailed) {
            c.drawText(cpX + 4, cpY - 3, "CP", MUTED, 1);
        }

        // 4. Plotted Friendly Radars & Weapon Batteries (NATO Symbology)
        for (SiteAsset asset : assets) {
            int ax = (int) Math.round(state.worldToScreenX(asset.dx(), asset.dz()));
            int ay = (int) Math.round(state.worldToScreenY(asset.dx(), asset.dz()));
            boolean sel = asset.pos().equals(state.selectedAssetPos);
            boolean inBounds = ax >= mx + 2 && ax < mx + mw - 2 && ay >= my + 2 && ay < my + mh - 2;

            if (asset.kind().isRadar()) {
                int col = asset.operational() ? CYAN : RED;
                c.drawTriangle(ax, ay, 4, col);
                c.setPixel(ax, ay + 1, col);
                if (sel) {
                    c.drawRect(ax - 7, ay - 7, 15, 15, WHITE);
                }
                if (detailed || sel) {
                    c.drawText(ax + 6, ay - 3, asset.callsign(), col, 1);
                }
            } else if (asset.kind() == SiteAsset.AssetKind.LASER_TURRET) {
                // Directed-Energy Laser NATO optical dome circle + red core dot
                boolean firingLaser = asset.ammoLoaded() > 0;
                int col = !asset.operational() ? RED : (firingLaser ? RED : AMBER);
                c.drawCircle(ax, ay, 4, col);
                c.fillRect(ax - 1, ay - 1, 3, 3, firingLaser ? WHITE : col);
                if (sel) {
                    c.drawRect(ax - 7, ay - 7, 15, 15, WHITE);
                }
                if (detailed || sel) {
                    c.drawText(ax + 6, ay - 4, asset.callsign(), col, 1);
                    String st = asset.siteMode() == LayerMode.OFF ? "OFF" : (firingLaser ? "FIRE" : "HEL");
                    c.drawText(ax + 6, ay + 4, st, firingLaser ? RED : (asset.operational() ? GREEN : RED), 1);
                }
            } else if (asset.kind() == SiteAsset.AssetKind.CIWS_TURRET) {
                // Phalanx CIWS NATO rotary gun icon (amber/white twin-chevron turret)
                int col = !asset.operational() ? RED : AMBER;
                c.drawRect(ax - 3, ay - 3, 7, 7, col);
                c.drawHLine(ax - 1, ay, 3, WHITE);
                c.drawVLine(ax, ay - 2, 5, WHITE);
                if (sel) {
                    c.drawRect(ax - 7, ay - 7, 15, 15, WHITE);
                }
                if (detailed || sel) {
                    c.drawText(ax + 6, ay - 4, asset.callsign(), col, 1);
                    String ammoTxt = asset.siteMode() == LayerMode.OFF
                            ? "OFF" : (asset.ammoLoaded() + "R");
                    int aCol = asset.siteMode() == LayerMode.OFF || asset.ammoLoaded() == 0
                            ? RED : (asset.ammoLoaded() * 3 >= asset.ammoCap() ? GREEN : AMBER);
                    c.drawText(ax + 6, ay + 4, ammoTxt, aCol, 1);
                }
            } else if (asset.kind() == SiteAsset.AssetKind.JAMMER) {
                // Electronic Warfare EM Jammer violet diamond + antenna spike
                int col = asset.operational() ? PURPLE : RED;
                c.drawDiamond(ax, ay, 4, col);
                c.drawVLine(ax, ay - 6, 3, col);
                if (sel) {
                    c.drawRect(ax - 7, ay - 7, 15, 15, WHITE);
                }
                if (detailed || sel) {
                    c.drawText(ax + 6, ay - 4, asset.callsign(), col, 1);
                    String st = asset.siteMode() == LayerMode.OFF ? "OFF" : (asset.operational() ? "JAM" : "STBY");
                    c.drawText(ax + 6, ay + 4, st, asset.operational() ? PURPLE : MUTED, 1);
                }
            } else {
                // SAM / ABM launcher NATO box + roof chevron
                boolean abm = asset.kind() == SiteAsset.AssetKind.ABM_BATTERY;
                int col = !asset.operational() ? RED : (abm ? WHITE : CYAN);
                c.fillRect(ax - 3, ay - 2, 7, 5, 0xCC06181A);
                c.drawRect(ax - 3, ay - 2, 7, 5, col);
                c.drawLine(ax - 3, ay - 2, ax, ay - 5, col);
                c.drawLine(ax + 3, ay - 2, ax, ay - 5, col);
                if (sel) {
                    c.drawRect(ax - 7, ay - 7, 15, 15, WHITE);
                }
                if (detailed || sel) {
                    c.drawText(ax + 6, ay - 4, asset.callsign(), col, 1);
                    String ammoTxt = asset.siteMode() == LayerMode.OFF
                            ? "OFF" : (asset.ammoLoaded() + "/" + asset.ammoCap());
                    int aCol = asset.siteMode() == LayerMode.OFF || asset.ammoLoaded() == 0
                            ? RED : (asset.ammoLoaded() * 2 >= asset.ammoCap() ? GREEN : AMBER);
                    c.drawText(ax + 6, ay + 4, ammoTxt, aCol, 1);
                }
            }
            if (inBounds) {
                int hitR = pxPerBlock >= 10.0 ? 6 : 7;
                c.registerHit(BTN_ASSET_PREFIX + asset.pos().asLong(), ax - hitR, ay - hitR, hitR * 2 + 1, hitR * 2 + 1);
            }
        }

        // 5. Contact Trails (preserved for both live and coasted contacts)
        if (op || !coasted.isEmpty()) {
            Set<Long> coastedIds = new HashSet<>();
            for (CoastedBlip cb : coasted) {
                coastedIds.add(cb.id());
            }
            for (var entry : state.trails().entrySet()) {
                boolean isCoastedTrail = coastedIds.contains(entry.getKey());
                if (!op && !isCoastedTrail) {
                    continue;
                }
                int trailRgb = isCoastedTrail ? (AMBER & 0xFFFFFF) : (GREEN & 0xFFFFFF);
                Deque<MonitorViewState.TrailPoint> history = entry.getValue();
                MonitorViewState.TrailPoint prev = null;
                int idx = 0;
                int size = Math.max(1, history.size());
                for (MonitorViewState.TrailPoint pt : history) {
                    if (prev != null) {
                        int px0 = (int) Math.round(state.worldToScreenX(prev.x(), prev.z()));
                        int py0 = (int) Math.round(state.worldToScreenY(prev.x(), prev.z()));
                        int px1 = (int) Math.round(state.worldToScreenX(pt.x(), pt.z()));
                        int py1 = (int) Math.round(state.worldToScreenY(pt.x(), pt.z()));
                        int baseAlpha = isCoastedTrail ? 22 : 35;
                        int spanAlpha = isCoastedTrail ? 75 : 130;
                        int alpha = baseAlpha + (int) ((double) spanAlpha * idx / size);
                        c.drawLine(px0, py0, px1, py1, (alpha << 24) | trailRgb);
                    }
                    prev = pt;
                    idx++;
                }
            }
        }

        // 5b. Coasted / Last-Seen Memory Tracks + Dead-Reckoning Trajectory Projections
        for (CoastedBlip cb : coasted) {
            float fade = Math.max(0.28f, 1.0f - (cb.ageSeconds() / CoastedBlip.COAST_DURATION_SECONDS) * 0.72f);
            int rgb = cb.friendly() ? (CYAN & 0xFFFFFF) : (AMBER & 0xFFFFFF);
            int alphaMain = Math.min(235, Math.max(70, Math.round(220 * fade)));
            int alphaLine = Math.min(180, Math.max(50, Math.round(160 * fade)));
            int alphaFwd = Math.min(110, Math.max(32, Math.round(95 * fade)));
            int colMain = (alphaMain << 24) | rgb;
            int colLine = (alphaLine << 24) | rgb;
            int colFwd = (alphaFwd << 24) | rgb;

            int lx = (int) Math.round(state.worldToScreenX(cb.lastDx(), cb.lastDz()));
            int ly = (int) Math.round(state.worldToScreenY(cb.lastDx(), cb.lastDz()));
            float pdx = cb.predictedDx(0f);
            float pdz = cb.predictedDz(0f);
            int px = (int) Math.round(state.worldToScreenX(pdx, pdz));
            int py = (int) Math.round(state.worldToScreenY(pdx, pdz));

            // Last-seen anchor X
            c.drawCross(lx, ly, 2, colLine);

            // Dashed dead-reckoning trajectory from last-seen anchor to estimated current position
            if (Math.hypot(px - lx, py - ly) >= 2.0) {
                c.drawDashedLine(lx, ly, px, py, colLine);
            }

            // Forward trajectory projection (+4s ahead of estimated position) to anticipate corridor
            double spd = Math.hypot(cb.vx(), cb.vz());
            if (spd > 1.5) {
                int fdx = (int) Math.round(state.worldToScreenBlocksX(cb.vx(), cb.vz()) * pxPerBlock * 4.0);
                int fdz = (int) Math.round(state.worldToScreenBlocksY(cb.vx(), cb.vz()) * pxPerBlock * 4.0);
                double fLen = Math.hypot(fdx, fdz);
                if (fLen > 48.0) {
                    fdx = (int) Math.round(fdx * 48.0 / fLen);
                    fdz = (int) Math.round(fdz * 48.0 / fLen);
                }
                c.drawDashedLine(px, py, px + fdx, py + fdz, colFwd);
            }

            // Ghosted hollow diamond at dead-reckoned position
            if (cb.friendly()) {
                c.drawRect(px - 3, py - 3, 7, 7, colMain);
            } else {
                c.drawDiamond(px, py, 3, colMain);
                if (cb.id() < 0) {
                    c.drawDiamond(px, py, 6, colLine);
                }
            }
            if (cb.id() == state.selectedTrackId) {
                drawReticle(c, px, py, 7, WHITE);
            }
            if (detailed || cb.id() == state.selectedTrackId) {
                int age = Math.max(1, Math.round(cb.ageSeconds()));
                c.drawText(px + 6, py - 3, trackTag(cb.id()) + " " + age + "S", colMain, 1);
            }
            if (px >= mx + 2 && px < mx + mw - 2 && py >= my + 2 && py < my + mh - 2) {
                c.registerHit(BTN_BLIP_PREFIX + cb.id(), px - 7, py - 7, 15, 15);
            } else if (lx >= mx + 2 && lx < mx + mw - 2 && ly >= my + 2 && ly < my + mh - 2) {
                c.registerHit(BTN_BLIP_PREFIX + cb.id(), lx - 7, ly - 7, 15, 15);
            }
        }

        drawHeard(c, state, panel.heardBlips(), mx, my, mw, mh);

        // 6. Live Air Contacts & Interceptors
        if (op) {
            for (ScopeBlip b : blips) {
                int bx = (int) Math.round(state.worldToScreenX(b.dx(), b.dz()));
                int by = (int) Math.round(state.worldToScreenY(b.dx(), b.dz()));
                if (bx < mx - 12 || bx > mx + mw + 12 || by < my - 12 || by > my + mh + 12) {
                    continue;
                }

                // Velocity lead vector (2s projection capped at 26px)
                int vx = (int) Math.round(state.worldToScreenBlocksX(b.vx(), b.vz()) * pxPerBlock * 2.0);
                int vy = (int) Math.round(state.worldToScreenBlocksY(b.vx(), b.vz()) * pxPerBlock * 2.0);
                double vLen = Math.hypot(vx, vy);
                if (vLen > 26.0) {
                    vx = (int) Math.round(vx * 26.0 / vLen);
                    vy = (int) Math.round(vy * 26.0 / vLen);
                }

                if (b.interceptor()) {
                    c.fillRect(bx - 1, by - 1, 3, 3, CYAN);
                    c.drawLine(bx, by, bx + vx, by + vy, 0xAA33DDFF);
                    continue;
                }

                double dist = Math.max(0.1, Math.hypot(b.dx(), b.dz()));
                double closing = -(b.vx() * b.dx() + b.vz() * b.dz()) / dist;
                boolean critical = !b.friendly() && closing > 4.0 && (dist / closing) <= 10.0;
                boolean ballistic = b.id() < 0;
                int col = b.friendly() ? CYAN : critical ? RED : b.engaged() ? AMBER : (ballistic ? AMBER : GREEN);

                c.drawLine(bx, by, bx + vx, by + vy, 0x99000000 | (col & 0xFFFFFF));

                if (b.friendly()) {
                    c.fillRect(bx - 2, by - 2, 5, 5, CYAN);
                    c.drawRect(bx - 4, by - 4, 9, 9, CYAN);
                } else {
                    c.fillDiamond(bx, by, 3, col);
                    if (ballistic) {
                        c.drawDiamond(bx, by, 6, RED);
                    } else if (b.engaged()) {
                        c.drawRect(bx - 5, by - 5, 11, 11, AMBER);
                    }
                }
                if (b.id() == state.selectedTrackId) {
                    drawReticle(c, bx, by, 7, WHITE);
                }
                if (detailed || b.id() == state.selectedTrackId) {
                    c.drawText(bx + 6, by - 3, trackTag(b.id()), col, 1);
                }
                if (bx >= mx + 2 && bx < mx + mw - 2 && by >= my + 2 && by < my + mh - 2) {
                    c.registerHit(BTN_BLIP_PREFIX + b.id(), bx - 7, by - 7, 15, 15);
                }
            }
        }

        c.clearClip();
        c.drawRect(mx, my, mw, mh, BORDER_DIM);

        // Top-left clickable compass orientation button (cycles N/E/S/W up in 90-degree steps)
        c.button(BTN_MAP_ROT, mx + 3, my + 3, 24, 12, state.mapUpCompassLabel() + "^",
                GREEN, false, state.isHovered(BTN_MAP_ROT), 1);

        // Bottom-left metric scale bar
        int barPx = Math.max(16, Math.min(64, (int) Math.round(step * pxPerBlock)));
        int barX = mx + 5;
        int barY = my + mh - 7;
        c.drawHLine(barX, barY, barPx, GREEN_MID);
        c.drawVLine(barX, barY - 2, 4, GREEN_MID);
        c.drawVLine(barX + barPx, barY - 2, 4, GREEN_MID);
        c.drawText(barX, barY - 10, (int) Math.round(step) + "M", GREEN_DIM, 1);

        // Top-right Map Toolbar overlay: [+][-][CTR][FIT][COV]
        int tbH = 12;
        int tbY = my + 3;
        int tx = mx + mw - 4;
        int covW = 24;
        tx -= covW;
        c.button(BTN_MAP_COV, tx, tbY, covW, tbH, "COV", GREEN, state.showCoverage, state.isHovered(BTN_MAP_COV), 1);
        tx -= 24 + 2;
        c.button(BTN_MAP_FIT, tx, tbY, 24, tbH, "FIT", GREEN_MID, false, state.isHovered(BTN_MAP_FIT), 1);
        if (detailed) {
            tx -= 24 + 2;
            c.button(BTN_MAP_CTR, tx, tbY, 24, tbH, "CTR", GREEN_MID, false, state.isHovered(BTN_MAP_CTR), 1);
        }
        tx -= 14 + 2;
        c.button(BTN_MAP_ZOOM_OUT, tx, tbY, 14, tbH, "-", GREEN, false, state.isHovered(BTN_MAP_ZOOM_OUT), 1);
        tx -= 14 + 2;
        c.button(BTN_MAP_ZOOM_IN, tx, tbY, 14, tbH, "+", GREEN, false, state.isHovered(BTN_MAP_ZOOM_IN), 1);

        // Offline / EMCON status banner (non-blocking over friendly sites)
        if (!op) {
            String msg = panel.radarCount() == 0
                    ? "NO RADAR WIRED"
                    : !panel.primaryActive() ? "EMCON ACTIVE" : "NO POWER";
            int bw = Math.min(mw - 12, 108);
            int bx = mx + (mw - bw) / 2;
            int by = my + (mh - 14) / 2;
            c.fillRect(bx, by, bw, 14, 0xCC120606);
            c.drawRect(bx, by, bw, 14, RED);
            c.drawCenteredText(mx + mw / 2, by + 4, msg, RED, 1);
        }
    }

    /** Other people's radars: a line toward each, or the place itself where two of our own hear it. */
    private static void drawHeard(CrtCanvas c, MonitorViewState state, List<HeardBlip> heard, int mx, int my, int mw, int mh) {
        for (HeardBlip one : heard) {
            int col = one.friendly() ? CYAN : AMBER;
            String name = one.flies() ? "JET RADAR" : "RADAR";
            double x = one.placed() ? one.toX() : one.fromX() + (one.toX() - one.fromX()) * HEARD_LINE;
            double z = one.placed() ? one.toZ() : one.fromZ() + (one.toZ() - one.fromZ()) * HEARD_LINE;
            int fx = (int) Math.round(state.worldToScreenX(one.fromX(), one.fromZ()));
            int fy = (int) Math.round(state.worldToScreenY(one.fromX(), one.fromZ()));
            int tx = (int) Math.round(state.worldToScreenX(x, z));
            int ty = (int) Math.round(state.worldToScreenY(x, z));
            boolean onMap = tx > mx + 4 && tx < mx + mw - 5 && ty > my + 4 && ty < my + mh - 5;
            if (one.placed() && onMap) {
                c.drawDiamond(tx, ty, 4, col);
                c.drawDiamond(tx, ty, 7, col);
                c.drawText(tx + 10, ty - 3, name, col, 1);
                continue;
            }
            if (one.placed()) {
                name += " " + Math.round(Math.hypot(one.toX(), one.toZ())) + "M";
            }
            // Cut off at the edge of the map, where its name goes
            double length = Math.max(1, Math.hypot(tx - fx, ty - fy));
            double ux = (tx - fx) / length;
            double uy = (ty - fy) / length;
            double out = Math.min(reach(fx, ux, mx + 4, mx + mw - 5), reach(fy, uy, my + 4, my + mh - 5));
            if (out <= 0) {
                continue;
            }
            int ex = fx + (int) Math.round(ux * out);
            int ey = fy + (int) Math.round(uy * out);
            c.drawDashedLine(fx, fy, ex, ey, col);
            int wide = name.length() * 6;
            c.drawText(Math.clamp(ex - wide / 2, mx + 4, Math.max(mx + 4, mx + mw - wide - 4)), Math.clamp(ey - 4, my + 18, my + mh - 24), name, col, 1);
        }
    }

    /** How far along one axis until the edge. */
    private static double reach(double from, double step, double low, double high) {
        return Math.abs(step) < 1e-6 ? (from >= low && from <= high ? Double.POSITIVE_INFINITY : 0) : Math.max(0, ((step > 0 ? high : low) - from) / step);
    }

    public static boolean handleClick(PanelBlockEntity panel, MonitorViewState state, String hitId) {
        if (BTN_EMCON.equals(hitId)) {
            ClientPlayNetworking.send(new RadarConfigPayload(
                    panel.getBlockPos(), !panel.primaryActive(), panel.categoryMask()));
            return true;
        }
        if (hitId.startsWith(BTN_CAT_PREFIX)) {
            int ord = Integer.parseInt(hitId.substring(BTN_CAT_PREFIX.length()));
            TargetCategory[] cats = TargetCategory.values();
            if (ord >= 0 && ord < cats.length) {
                int nextMask = panel.categoryMask() ^ cats[ord].bit();
                ClientPlayNetworking.send(new RadarConfigPayload(
                        panel.getBlockPos(), panel.primaryActive(), nextMask));
            }
            return true;
        }
        if (hitId.startsWith(BTN_DOC_PREFIX)) {
            int ord = Integer.parseInt(hitId.substring(BTN_DOC_PREFIX.length()));
            FireDoctrine next = FireDoctrine.byOrdinal(ord);
            ClientPlayNetworking.send(AirDefenseCommandPayload.setDoctrine(
                    panel.getBlockPos(), next, panel.samMode(), panel.abmMode(),
                    panel.laserMode(), panel.ciwsMode(), panel.jammerEnabled()));
            return true;
        }
        if (BTN_LAYER_SAM.equals(hitId)) {
            ClientPlayNetworking.send(AirDefenseCommandPayload.setDoctrine(
                    panel.getBlockPos(), panel.doctrine(), panel.samMode().next(), panel.abmMode(),
                    panel.laserMode(), panel.ciwsMode(), panel.jammerEnabled()));
            return true;
        }
        if (BTN_LAYER_ABM.equals(hitId)) {
            ClientPlayNetworking.send(AirDefenseCommandPayload.setDoctrine(
                    panel.getBlockPos(), panel.doctrine(), panel.samMode(), panel.abmMode().next(),
                    panel.laserMode(), panel.ciwsMode(), panel.jammerEnabled()));
            return true;
        }
        if (BTN_LAYER_LSR.equals(hitId)) {
            ClientPlayNetworking.send(AirDefenseCommandPayload.setDoctrine(
                    panel.getBlockPos(), panel.doctrine(), panel.samMode(), panel.abmMode(),
                    panel.laserMode().next(), panel.ciwsMode(), panel.jammerEnabled()));
            return true;
        }
        if (BTN_LAYER_CWS.equals(hitId)) {
            ClientPlayNetworking.send(AirDefenseCommandPayload.setDoctrine(
                    panel.getBlockPos(), panel.doctrine(), panel.samMode(), panel.abmMode(),
                    panel.laserMode(), panel.ciwsMode().next(), panel.jammerEnabled()));
            return true;
        }
        if (BTN_PRIORITY.equals(hitId)) {
            ClientPlayNetworking.send(AirDefenseCommandPayload.setPriority(
                    panel.getBlockPos(), panel.weaponPriority().next()));
            return true;
        }
        if (BTN_LAYER_ECM.equals(hitId)) {
            ClientPlayNetworking.send(AirDefenseCommandPayload.setDoctrine(
                    panel.getBlockPos(), panel.doctrine(), panel.samMode(), panel.abmMode(),
                    panel.laserMode(), panel.ciwsMode(), !panel.jammerEnabled()));
            return true;
        }
        if (BTN_ENGAGE_ALL.equals(hitId)) {
            ClientPlayNetworking.send(AirDefenseCommandPayload.engageAll(panel.getBlockPos()));
            return true;
        }
        if (BTN_ENGAGE_AUTO.equals(hitId)) {
            ScopeBlip selected = findSelectedBlip(panel.scopeBlips(), state.selectedTrackId);
            if (selected != null) {
                ClientPlayNetworking.send(AirDefenseCommandPayload.engageTrack(
                        panel.getBlockPos(), (int) selected.id(), null));
            }
            return true;
        }
        if (BTN_ENGAGE_SITE.equals(hitId)) {
            ScopeBlip selected = findSelectedBlip(panel.scopeBlips(), state.selectedTrackId);
            if (selected != null && state.selectedAssetPos != null) {
                ClientPlayNetworking.send(AirDefenseCommandPayload.engageTrack(
                        panel.getBlockPos(), (int) selected.id(), state.selectedAssetPos));
            }
            return true;
        }
        if (BTN_RELAY_POO.equals(hitId)) {
            BlockPos origin = panel.getBlockPos();
            ScopeBlip selected = findSelectedBlip(panel.scopeBlips(), state.selectedTrackId);
            if (selected != null) {
                int tx = origin.getX() + Math.round(selected.dx());
                int ty = origin.getY();
                int tz = origin.getZ() + Math.round(selected.dz());
                ClientPlayNetworking.send(MonitorActionPayload.relayTarget(origin, tx, ty, tz));
                return true;
            }
            CoastedBlip coasted = findSelectedCoasted(panel.coastedBlips(), state.selectedTrackId);
            if (coasted != null) {
                int tx = origin.getX() + Math.round(coasted.predictedDx(0f));
                int ty = origin.getY();
                int tz = origin.getZ() + Math.round(coasted.predictedDz(0f));
                ClientPlayNetworking.send(MonitorActionPayload.relayTarget(origin, tx, ty, tz));
            }
            return true;
        }
        if (hitId.startsWith(BTN_BLIP_PREFIX)) {
            long id = Long.parseLong(hitId.substring(BTN_BLIP_PREFIX.length()));
            state.selectedTrackId = (state.selectedTrackId == id) ? Long.MIN_VALUE : id;
            state.inspectingAsset = false;
            state.renamingAsset = false;
            return true;
        }
        if (hitId.startsWith(BTN_ASSET_PREFIX)) {
            BlockPos pos = BlockPos.of(Long.parseLong(hitId.substring(BTN_ASSET_PREFIX.length())));
            if (pos.equals(state.selectedAssetPos) && state.inspectingAsset) {
                state.selectedAssetPos = null;
                state.inspectingAsset = false;
                state.renamingAsset = false;
            } else {
                state.selectedAssetPos = pos;
                state.inspectingAsset = true;
                state.renamingAsset = false;
            }
            return true;
        }
        if (BTN_SITE_RENAME.equals(hitId)) {
            SiteAsset asset = findSelectedAsset(panel.siteAssets(), state.selectedAssetPos);
            if (asset != null) {
                state.renamingAsset = true;
                state.renameBuffer = asset.callsign();
            }
            return true;
        }
        if (BTN_SITE_SAVE.equals(hitId)) {
            commitRename(panel, state);
            return true;
        }
        if (BTN_SITE_MODE.equals(hitId)) {
            if (state.selectedAssetPos != null) {
                ClientPlayNetworking.send(AirDefenseCommandPayload.cycleSiteMode(
                        panel.getBlockPos(), state.selectedAssetPos));
            }
            return true;
        }
        if (BTN_SITE_PREV.equals(hitId) || BTN_SITE_NEXT.equals(hitId)) {
            List<SiteAsset> assets = panel.siteAssets();
            if (!assets.isEmpty()) {
                int idx = 0;
                for (int i = 0; i < assets.size(); i++) {
                    if (assets.get(i).pos().equals(state.selectedAssetPos)) {
                        idx = i;
                        break;
                    }
                }
                int step = BTN_SITE_NEXT.equals(hitId) ? 1 : -1;
                int nextIdx = (idx + step + assets.size()) % assets.size();
                state.selectedAssetPos = assets.get(nextIdx).pos();
                state.inspectingAsset = true;
                state.renamingAsset = false;
            }
            return true;
        }
        if (BTN_MAP_ROT.equals(hitId)) {
            state.rotateMapCW();
            return true;
        }
        if (BTN_MAP_ZOOM_IN.equals(hitId)) {
            state.zoomMap(0.72, state.mapCenterX, state.mapCenterZ);
            return true;
        }
        if (BTN_MAP_ZOOM_OUT.equals(hitId)) {
            state.zoomMap(1.38, state.mapCenterX, state.mapCenterZ);
            return true;
        }
        if (BTN_MAP_CTR.equals(hitId)) {
            state.resetMap(panel.displayRange());
            return true;
        }
        if (BTN_MAP_FIT.equals(hitId)) {
            state.fitMap(panel.siteAssets(), panel.scopeBlips(), panel.coastedBlips(), panel.displayRange());
            return true;
        }
        if (BTN_MAP_COV.equals(hitId)) {
            state.showCoverage = !state.showCoverage;
            return true;
        }
        return false;
    }

    public static boolean handleChar(MonitorViewState state, char ch) {
        if (!state.renamingAsset) {
            return false;
        }
        if (state.renameBuffer.length() >= MAX_CALLSIGN_LEN) {
            return true;
        }
        if (Character.isLetterOrDigit(ch) || ch == '-' || ch == '_' || ch == ' ') {
            state.renameBuffer += Character.toUpperCase(ch);
            return true;
        }
        return true;
    }

    public static boolean handleKey(PanelBlockEntity panel, MonitorViewState state, int keyCode) {
        if (!state.renamingAsset) {
            if (keyCode == InputConstants.KEY_R) {
                state.rotateMapCW();
                return true;
            }
            return false;
        }
        if (keyCode == InputConstants.KEY_BACKSPACE) {
            if (!state.renameBuffer.isEmpty()) {
                state.renameBuffer = state.renameBuffer.substring(0, state.renameBuffer.length() - 1);
            }
            return true;
        }
        if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) {
            commitRename(panel, state);
            return true;
        }
        if (keyCode == InputConstants.KEY_ESCAPE) {
            state.renamingAsset = false;
            return true;
        }
        return true; // swallow hotkeys like 'E' while typing a callsign
    }

    private static void commitRename(PanelBlockEntity panel, MonitorViewState state) {
        if (state.selectedAssetPos != null) {
            ClientPlayNetworking.send(AirDefenseCommandPayload.renameAsset(
                    panel.getBlockPos(), state.selectedAssetPos, state.renameBuffer.trim().toUpperCase(Locale.ROOT)));
        }
        state.renamingAsset = false;
    }

    private static void checkNewHostileAlert(MonitorViewState state, List<ScopeBlip> blips,
                                             List<CoastedBlip> coasted, List<HeardBlip> heard) {
        Set<Long> current = new HashSet<>();
        boolean hasNew = false;
        for (ScopeBlip b : blips) {
            if (!b.friendly() && !b.interceptor()) {
                current.add(b.id());
                if (state.hostilesInitialized && !state.seenHostileIds.contains(b.id())) {
                    hasNew = true;
                }
            }
        }
        for (HeardBlip one : heard) {
            if (!one.friendly()) {
                current.add(one.id());
                hasNew |= state.hostilesInitialized && !state.seenHostileIds.contains(one.id());
            }
        }
        // Keep coasted hostile IDs in seen set so flickering LOS across hills doesn't re-chime
        for (CoastedBlip cb : coasted) {
            if (!cb.friendly()) {
                current.add(cb.id());
            }
        }
        state.seenHostileIds.clear();
        state.seenHostileIds.addAll(current);
        if (!state.hostilesInitialized) {
            state.hostilesInitialized = true;
            return;
        }
        long now = System.currentTimeMillis();
        if (hasNew && now - state.lastAlertMs > 1500L) {
            state.lastAlertMs = now;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                mc.player.playSound(ModernWarfareSounds.CONSOLE_CLICK, 0.35f, 1.65f);
            }
        }
    }

    private static void drawReticle(CrtCanvas c, int cx, int cy, int r, int argb) {
        int arm = 3;
        c.drawHLine(cx - r, cy - r, arm, argb);
        c.drawVLine(cx - r, cy - r, arm, argb);
        c.drawHLine(cx + r - arm + 1, cy - r, arm, argb);
        c.drawVLine(cx + r, cy - r, arm, argb);
        c.drawHLine(cx - r, cy + r, arm, argb);
        c.drawVLine(cx - r, cy + r - arm + 1, arm, argb);
        c.drawHLine(cx + r - arm + 1, cy + r, arm, argb);
        c.drawVLine(cx + r, cy + r - arm + 1, arm, argb);
    }

    private static double chooseGridStep(double pxPerBlock) {
        double[] steps = {2, 5, 10, 25, 50, 100, 200, 250, 500, 1000};
        for (double s : steps) {
            if (s * pxPerBlock >= 28.0) {
                return s;
            }
        }
        return 1000.0;
    }

    private static int compassBearing(float dx, float dz) {
        return (((int) Math.round(Math.toDegrees(Math.atan2(dx, -dz)))) + 360) % 360;
    }

    private static String trackTag(long id) {
        return id < 0 ? ("BM" + Math.abs(id)) : ("#" + (id % 1000));
    }

    private static int layerColor(LayerMode mode) {
        return switch (mode) {
            case AUTO -> GREEN;
            case MANUAL -> AMBER;
            case OFF -> RED;
        };
    }

    private static int countUnengagedHostiles(List<ScopeBlip> blips) {
        int n = 0;
        for (ScopeBlip b : blips) {
            if (!b.friendly() && !b.interceptor() && !b.engaged()) {
                n++;
            }
        }
        return n;
    }

    private static int countWeaponSites(List<SiteAsset> assets) {
        int n = 0;
        for (SiteAsset a : assets) {
            if (a.kind().isWeapon()) {
                n++;
            }
        }
        return n;
    }

    private static List<ScopeBlip> sortedContacts(List<ScopeBlip> blips) {
        List<ScopeBlip> list = new ArrayList<>();
        for (ScopeBlip b : blips) {
            if (!b.interceptor()) {
                list.add(b);
            }
        }
        list.sort(Comparator.comparingDouble(RadarMonitorApp::urgencyScore));
        return list;
    }

    private static double urgencyScore(ScopeBlip b) {
        if (b.friendly()) {
            return 100_000.0 + Math.hypot(b.dx(), b.dz());
        }
        double dist = Math.max(0.1, Math.hypot(b.dx(), b.dz()));
        double closing = -(b.vx() * b.dx() + b.vz() * b.dz()) / dist;
        double base = closing > 2.0 ? (dist / closing) : (1000.0 + dist);
        if (b.engaged()) {
            base += 300.0;
        }
        return b.id() < 0 ? base * 0.75 : base;
    }

    @Nullable
    private static ScopeBlip findSelectedBlip(List<ScopeBlip> blips, long selectedId) {
        if (selectedId == Long.MIN_VALUE) {
            return null;
        }
        for (ScopeBlip b : blips) {
            if (b.id() == selectedId) {
                return b;
            }
        }
        return null;
    }

    @Nullable
    private static CoastedBlip findSelectedCoasted(List<CoastedBlip> coasted, long selectedId) {
        if (selectedId == Long.MIN_VALUE) {
            return null;
        }
        for (CoastedBlip cb : coasted) {
            if (cb.id() == selectedId) {
                return cb;
            }
        }
        return null;
    }

    @Nullable
    private static SiteAsset findSelectedAsset(List<SiteAsset> assets, @Nullable BlockPos pos) {
        if (pos == null) {
            return null;
        }
        for (SiteAsset a : assets) {
            if (a.pos().equals(pos)) {
                return a;
            }
        }
        return null;
    }

    private static String shortCatLabel(TargetCategory cat) {
        return switch (cat) {
            case MISSILE -> "MSL";
            case HOSTILE_FLYER -> "MOB";
            case GLIDING_PLAYER -> "ELY";
            case AIRCRAFT -> "AIR";
            case DRONE -> "UAV";
        };
    }
}
