package com.conasg.modernwarfare.mc.client;

import com.conasg.modernengineering.mc.client.display.CrtGuiPrimitives;
import com.conasg.modernwarfare.mc.munition.AssemblyBenchMenu;
import com.conasg.modernwarfare.mc.munition.CommsLinkKind;
import com.conasg.modernwarfare.mc.munition.MunitionConfig;
import com.conasg.modernwarfare.mc.munition.WarheadKind;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

import java.util.List;

/**
 * Dynamic, flow-based phosphor-CRT screen for the Assembly Bench: renders ONLY the active
 * payload &amp; subsystem bays supported by the loaded airframe (hiding all unusable slots
 * completely) and scales cleanly as new subsystems are added.
 */
public final class AssemblyBenchScreen extends AbstractContainerScreen<AssemblyBenchMenu> {

    private static final int WIDTH = 224;
    private static final int HEIGHT = 224;
    private static final int BAY_BOTTOM_OFFSET = 124;

    public AssemblyBenchScreen(AssemblyBenchMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, WIDTH, HEIGHT);
    }

    @Override
    protected void init() {
        super.init();
        this.titleLabelX = 8;
        this.titleLabelY = 5;
        this.inventoryLabelX = 31;
        this.inventoryLabelY = 128;
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        CrtGuiPrimitives.drawContainerLabels(g, font, title, titleLabelX, titleLabelY,
                playerInventoryTitle, inventoryLabelX, inventoryLabelY);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(g, mouseX, mouseY, partialTick);
        int x = leftPos;
        int y = topPos;

        CrtGuiPrimitives.drawContainerChassis(g, x, y, imageWidth, imageHeight, y + BAY_BOTTOM_OFFSET);

        WarheadKind.AirframeKind airframe = menu.currentAirframe();

        // 1. Airframe Bay (always visible, cleanly padded inside CRT bay)
        g.text(font, "FRAME", x + 13, y + 25, CrtGuiPrimitives.DIM, false);
        CrtGuiPrimitives.drawSlotFrame(g, x + AssemblyBenchMenu.FRAME_X, y + AssemblyBenchMenu.FRAME_Y,
                true, CrtGuiPrimitives.CYAN);

        // 2. Payload / Warhead Section (only draw slots actually usable by this airframe!)
        if (airframe == null) {
            g.text(font, "INSERT FRAME", x + 46, y + 39, CrtGuiPrimitives.DIM, false);
            g.text(font, "OR UAV", x + 46, y + 50, CrtGuiPrimitives.MUTED, false);
        } else {
            int maxW = MunitionConfig.maxWarheadSlots(airframe);
            if (maxW > 0) {
                String whLabel = airframe == WarheadKind.AirframeKind.MIRV ? "RVs (1-6)" : "WARHEAD";
                g.text(font, whLabel, x + AssemblyBenchMenu.WARHEAD_X - 1, y + 25, CrtGuiPrimitives.DIM, false);
                for (int i = 0; i < maxW; i++) {
                    int col = i % 3;
                    int row = i / 3;
                    int sx = x + AssemblyBenchMenu.WARHEAD_X + col * AssemblyBenchMenu.WARHEAD_STEP;
                    int sy = y + AssemblyBenchMenu.WARHEAD_Y + row * AssemblyBenchMenu.WARHEAD_STEP;
                    CrtGuiPrimitives.drawSlotFrame(g, sx, sy, true, CrtGuiPrimitives.AMBER);
                }
            } else {
                g.text(font, "PAYLOAD", x + AssemblyBenchMenu.WARHEAD_X - 1, y + 25, CrtGuiPrimitives.MUTED, false);
                g.text(font, "INTEGRATED", x + AssemblyBenchMenu.WARHEAD_X - 1, y + 41, CrtGuiPrimitives.DIM, false);
            }

            // 3. Dynamic Flowing Module Bays (ONLY active bays drawn — zero dead grey slots!)
            List<AssemblyBenchMenu.ModuleBay> bays = menu.activeBays();
            if (!bays.isEmpty()) {
                g.text(font, "MODULES", x + 14, y + 80, CrtGuiPrimitives.DIM, false);
                for (int i = 0; i < bays.size(); i++) {
                    AssemblyBenchMenu.ModuleBay bay = bays.get(i);
                    int sx = x + AssemblyBenchMenu.MOD_X + i * AssemblyBenchMenu.MOD_STEP;
                    int sy = y + AssemblyBenchMenu.MOD_Y;
                    int accent = bay.accentCyan() ? CrtGuiPrimitives.CYAN : CrtGuiPrimitives.BORDER;
                    int ink = bay.accentCyan() ? CrtGuiPrimitives.CYAN : CrtGuiPrimitives.GREEN;
                    CrtGuiPrimitives.drawSlotFrame(g, sx, sy, true, accent);
                    int labelW = font.width(bay.shortLabel());
                    g.text(font, bay.shortLabel(), sx + (16 - labelW) / 2, sy + 19, ink, false);
                }
            }
        }

        // 4. Right-hand Dynamic Telemetry Readout Bay (generously padded, zero overlap)
        int rx = x + 130;
        int ry = y + 26;
        int rw = 82;
        int rh = 92;
        g.fill(rx, ry, rx + rw, ry + rh, CrtGuiPrimitives.PANEL_BG);
        CrtGuiPrimitives.drawBorder(g, rx, ry, rw, rh, CrtGuiPrimitives.BORDER_DIM);

        if (airframe == null) {
            g.text(font, "STANDBY", rx + 18, ry + 36, CrtGuiPrimitives.MUTED, false);
            g.text(font, "NO FRAME", rx + 16, ry + 48, CrtGuiPrimitives.DIM, false);
        } else {
            MunitionConfig cfg = MunitionConfig.of(menu.airframeStack());
            String typeName = switch (airframe) {
                case CRUISE -> "CRUISE MSL";
                case BALLISTIC -> "BALLISTIC";
                case MIRV -> "MIRV BUS";
                case OWA -> "STRIKE UAV";
                case FPV_DRONE -> "FPV DRONE";
                case BOMB -> "AIR BOMB";
            };
            g.text(font, typeName, rx + 5, ry + 6, CrtGuiPrimitives.CYAN, false);
            g.fill(rx + 4, ry + 17, rx + rw - 4, ry + 18, CrtGuiPrimitives.BORDER_DIM);

            int lineY = ry + 22;
            int stepY = 11;

            // Payload line
            if (airframe == WarheadKind.AirframeKind.FPV_DRONE) {
                g.text(font, "PYLD: BUILT", rx + 5, lineY, CrtGuiPrimitives.DIM, false);
            } else if (airframe == WarheadKind.AirframeKind.MIRV) {
                int c = cfg.warheads().isEmpty() ? CrtGuiPrimitives.RED : CrtGuiPrimitives.AMBER;
                g.text(font, "RVs: " + cfg.warheads().size() + "/6", rx + 5, lineY, c, false);
            } else if (cfg.hasWarhead()) {
                WarheadKind whKind = cfg.primaryWarheadKind();
                String code = whKind != null ? whKind.shortCode() : "INERT";
                g.text(font, "WH: " + code, rx + 5, lineY, CrtGuiPrimitives.AMBER, false);
            } else {
                boolean req = airframe == WarheadKind.AirframeKind.BALLISTIC;
                g.text(font, req ? "WH: NONE" : "WH: INERT", rx + 5, lineY,
                        req ? CrtGuiPrimitives.RED : CrtGuiPrimitives.DIM, false);
            }
            lineY += stepY;

            // Show ONLY telemetry lines relevant to this airframe's bays
            List<AssemblyBenchMenu.ModuleBay> bays = menu.activeBays();
            if (bays.contains(AssemblyBenchMenu.ModuleBay.STEALTH)) {
                boolean isOwa = airframe == WarheadKind.AirframeKind.OWA;
                int rcsPct = (int) Math.round(cfg.stealthSignatureMultiplier(isOwa) * 100.0);
                g.text(font, "RCS: " + rcsPct + "%", rx + 5, lineY,
                        cfg.stealth() ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.DIM, false);
                lineY += stepY;
            }
            if (bays.contains(AssemblyBenchMenu.ModuleBay.ECCM) || CommsLinkKind.fitsAirframe(airframe)) {
                int ewPct = (int) Math.round(cfg.ewResistance() * 100.0);
                g.text(font, "EW: " + ewPct + "%", rx + 5, lineY,
                        ewPct > 0 ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.DIM, false);
                lineY += stepY;
            }
            if (CommsLinkKind.fitsAirframe(airframe)) {
                int linkColor = switch (cfg.comms()) {
                    case SATCOM -> CrtGuiPrimitives.AMBER;
                    case RADIO -> CrtGuiPrimitives.GREEN;
                    case SHORT -> CrtGuiPrimitives.DIM;
                };
                g.text(font, "LNK: " + cfg.comms().shortCode(), rx + 5, lineY, linkColor, false);
                lineY += stepY;
            }
            if (bays.contains(AssemblyBenchMenu.ModuleBay.CHAFF)) {
                g.text(font, cfg.chaff() ? "CM: CHAFF" : "CM: NONE", rx + 5, lineY,
                        cfg.chaff() ? CrtGuiPrimitives.AMBER : CrtGuiPrimitives.MUTED, false);
                lineY += stepY;
            } else if (bays.contains(AssemblyBenchMenu.ModuleBay.MARV)) {
                g.text(font, cfg.marv() ? "EVD: MaRV" : "EVD: NONE", rx + 5, lineY,
                        cfg.marv() ? CrtGuiPrimitives.AMBER : CrtGuiPrimitives.MUTED, false);
                lineY += stepY;
            }
            if (bays.contains(AssemblyBenchMenu.ModuleBay.IFF)) {
                String iffText = cfg.hasIff()
                        ? "IFF: " + (cfg.iffCode().length() > 7 ? cfg.iffCode().substring(0, 7) : cfg.iffCode())
                        : "IFF: NONE";
                g.text(font, iffText, rx + 5, lineY,
                        cfg.hasIff() ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.MUTED, false);
            }
        }

        // 5. Player Inventory Slot Frames
        for (int i = AssemblyBenchMenu.BENCH_SLOT_COUNT; i < menu.slots.size(); i++) {
            Slot s = menu.slots.get(i);
            CrtGuiPrimitives.drawSlotFrame(g, x + s.x, y + s.y, true, CrtGuiPrimitives.SLOT_BORDER);
        }
    }

    @Override
    protected void extractTooltip(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        super.extractTooltip(g, mouseX, mouseY);
        if (hoveredSlot != null && hoveredSlot.isActive() && !hoveredSlot.hasItem()) {
            int idx = hoveredSlot.index;
            if (idx == AssemblyBenchMenu.SLOT_AIRFRAME) {
                g.setComponentTooltipForNextFrame(font, List.of(
                        Component.literal("Airframe / UAV Bay").withStyle(ChatFormatting.AQUA),
                        Component.literal("Insert Cruise, Ballistic, MIRV, Strike UAV, or FPV Drone").withStyle(ChatFormatting.GRAY)
                ), mouseX, mouseY);
            } else if (idx >= AssemblyBenchMenu.SLOT_WARHEAD_START
                    && idx < AssemblyBenchMenu.SLOT_WARHEAD_START + AssemblyBenchMenu.SLOT_WARHEAD_COUNT) {
                g.setComponentTooltipForNextFrame(font, List.of(
                        Component.literal("Payload / Warhead Bay").withStyle(ChatFormatting.GOLD),
                        Component.literal("Insert a compatible Warhead item").withStyle(ChatFormatting.GRAY)
                ), mouseX, mouseY);
            } else if (idx >= AssemblyBenchMenu.SLOT_MOD_START && idx < AssemblyBenchMenu.BENCH_SLOT_COUNT) {
                AssemblyBenchMenu.ModuleBay bay = menu.bayAt(idx - AssemblyBenchMenu.SLOT_MOD_START);
                if (bay != null) {
                    g.setComponentTooltipForNextFrame(font, List.of(
                            Component.literal(bay.title()).withStyle(bay.accentCyan() ? ChatFormatting.AQUA : ChatFormatting.GREEN),
                            Component.literal(bay.hint()).withStyle(ChatFormatting.GRAY)
                    ), mouseX, mouseY);
                }
            }
        }
    }
}
