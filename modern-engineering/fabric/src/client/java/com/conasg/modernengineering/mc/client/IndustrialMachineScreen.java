package com.conasg.modernengineering.mc.client;

import com.conasg.modernengineering.mc.client.display.CrtGuiPrimitives;
import com.conasg.modernengineering.mc.industrial.IndustrialMachineMenu;
import com.conasg.modernengineering.mc.industrial.IndustrialMachineMenu.MachineKind;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

import java.util.Locale;

/**
 * Shared ruggedized phosphor-CRT panel for Modern Engineering's Ore Crusher, Chemical Mixer,
 * and Induction Smelter, as well as Modern Warfare's Gas Centrifuge.
 */
public final class IndustrialMachineScreen extends AbstractContainerScreen<IndustrialMachineMenu> {

    public IndustrialMachineScreen(IndustrialMachineMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 196, 192);
    }

    @Override
    protected void init() {
        super.init();
        this.titleLabelX = 8;
        this.titleLabelY = 5;
        this.inventoryLabelX = 18;
        this.inventoryLabelY = 97;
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

        CrtGuiPrimitives.drawContainerChassis(g, x, y, imageWidth, imageHeight, y + 95);
        drawStatusLamp(g, x + imageWidth - 54, y + 3, 48, 11);

        int pwrX = (menu.kind() == MachineKind.CRUSHER || menu.kind() == MachineKind.SMELTER) ? x + 13 : x + 11;
        int pwrW = (menu.kind() == MachineKind.CRUSHER || menu.kind() == MachineKind.SMELTER) ? 12 : 10;
        CrtGuiPrimitives.drawVerticalGauge(g, font, pwrX, y + 31, pwrW, 49,
                menu.energyStored(), menu.energyCapacity(),
                (menu.isPowerStarved() || menu.isEmpDisabled()) ? CrtGuiPrimitives.RED : CrtGuiPrimitives.GREEN,
                0xFF0E1D15, "E");

        switch (menu.kind()) {
            case CRUSHER -> drawCrusherBay(g, x, y);
            case MIXER -> drawMixerBay(g, x, y);
            case SMELTER -> drawSmelterBay(g, x, y);
            case CENTRIFUGE -> drawCentrifugeBay(g, x, y);
            case REFINERY -> drawRefineryBay(g, x, y);
        }

        String pwrText = menu.isEmpDisabled()
                ? "EMP FAULT"
                : (menu.isPowerRequired()
                ? String.format(Locale.ROOT, "PWR %,d / %,d E (%d E/t)",
                        menu.energyStored(), menu.energyCapacity(), menu.fePerTick())
                : String.format(Locale.ROOT, "PWR %,d / %,d E",
                        menu.energyStored(), menu.energyCapacity()));
        int pwrColor = (menu.isPowerStarved() || menu.isEmpDisabled()) ? CrtGuiPrimitives.RED : CrtGuiPrimitives.DIM;
        g.text(font, pwrText, x + 11, y + 84, pwrColor, false);

        for (int i = menu.machineSlotCount(); i < menu.slots.size(); i++) {
            Slot s = menu.slots.get(i);
            CrtGuiPrimitives.drawSlotFrame(g, x + s.x, y + s.y, CrtGuiPrimitives.SLOT_BORDER);
        }
    }

    private void drawCrusherBay(GuiGraphicsExtractor g, int x, int y) {
        g.text(font, "IN", x + 61, y + 31, CrtGuiPrimitives.DIM, false);
        g.text(font, "OUT", x + 129, y + 31, CrtGuiPrimitives.DIM, false);
        CrtGuiPrimitives.drawSlotFrame(g, x + 58, y + 42, CrtGuiPrimitives.BORDER);
        CrtGuiPrimitives.drawSlotFrame(g, x + 130, y + 42, CrtGuiPrimitives.AMBER);

        int pct = menu.progressPercent();
        CrtGuiPrimitives.drawHorizontalBar(g, x + 80, y + 46, 44, 8, pct,
                menu.isActive() ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.GREEN_DIM);
        String pctText = pct + "%";
        g.text(font, pctText, x + 102 - font.width(pctText) / 2, y + 34,
                menu.isActive() ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.DIM, false);
    }

    private void drawSmelterBay(GuiGraphicsExtractor g, int x, int y) {
        g.text(font, "IN", x + 61, y + 31, CrtGuiPrimitives.DIM, false);
        g.text(font, "OUT", x + 129, y + 31, CrtGuiPrimitives.DIM, false);
        CrtGuiPrimitives.drawSlotFrame(g, x + 58, y + 42, CrtGuiPrimitives.AMBER);
        CrtGuiPrimitives.drawSlotFrame(g, x + 130, y + 42, CrtGuiPrimitives.AMBER);

        int pct = menu.progressPercent();
        CrtGuiPrimitives.drawHorizontalBar(g, x + 80, y + 46, 44, 8, pct,
                menu.isActive() ? CrtGuiPrimitives.AMBER : CrtGuiPrimitives.AMBER_DIM);
        String pctText = pct + "%";
        g.text(font, pctText, x + 102 - font.width(pctText) / 2, y + 34,
                menu.isActive() ? CrtGuiPrimitives.AMBER : CrtGuiPrimitives.DIM, false);

        String temp = menu.isActive() ? "TEMP 1450 C" : "TEMP 22 C";
        g.text(font, temp, x + 102 - font.width(temp) / 2, y + 66,
                menu.isActive() ? CrtGuiPrimitives.AMBER : CrtGuiPrimitives.MUTED, false);
    }

    private void drawMixerBay(GuiGraphicsExtractor g, int x, int y) {
        CrtGuiPrimitives.drawVerticalGauge(g, font, x + 25, y + 31, 10, 49,
                menu.waterMb(), Math.max(1, menu.maxWaterMb()),
                CrtGuiPrimitives.CYAN, 0xFF0C1E24, "H2O");

        g.text(font, "BKT", x + 38, y + 60, CrtGuiPrimitives.CYAN, false);
        CrtGuiPrimitives.drawSlotFrame(g, x + 38, y + 70, CrtGuiPrimitives.CYAN_DIM);

        g.text(font, "IN", x + 75, y + 31, CrtGuiPrimitives.DIM, false);
        g.text(font, "OUT", x + 139, y + 31, CrtGuiPrimitives.DIM, false);
        CrtGuiPrimitives.drawSlotFrame(g, x + 72, y + 42, CrtGuiPrimitives.BORDER);
        CrtGuiPrimitives.drawSlotFrame(g, x + 140, y + 42, CrtGuiPrimitives.AMBER);

        int pct = menu.progressPercent();
        CrtGuiPrimitives.drawHorizontalBar(g, x + 93, y + 46, 41, 8, pct,
                menu.isActive() ? CrtGuiPrimitives.CYAN : CrtGuiPrimitives.CYAN_DIM);
        String pctText = pct + "%";
        g.text(font, pctText, x + 113 - font.width(pctText) / 2, y + 34,
                menu.isActive() ? CrtGuiPrimitives.CYAN : CrtGuiPrimitives.DIM, false);

        String waterLine = String.format(Locale.ROOT, "H2O %d / %d mB",
                menu.waterMb(), menu.maxWaterMb());
        g.text(font, waterLine, x + 68, y + 68,
                menu.waterMb() < 100 ? CrtGuiPrimitives.AMBER : CrtGuiPrimitives.CYAN, false);
    }

    private void drawRefineryBay(GuiGraphicsExtractor g, int x, int y) {
        g.text(font, "IN", x + 43, y + 31, CrtGuiPrimitives.DIM, false);
        g.text(font, "CAN", x + 157, y + 31, CrtGuiPrimitives.DIM, false);
        CrtGuiPrimitives.drawSlotFrame(g, x + 40, y + 42, CrtGuiPrimitives.BORDER);
        CrtGuiPrimitives.drawSlotFrame(g, x + 158, y + 42, CrtGuiPrimitives.AMBER);

        int pct = menu.progressPercent();
        CrtGuiPrimitives.drawHorizontalBar(g, x + 63, y + 46, 48, 8, pct,
                menu.isActive() ? CrtGuiPrimitives.AMBER : CrtGuiPrimitives.AMBER_DIM);
        String pctText = pct + "%";
        g.text(font, pctText, x + 87 - font.width(pctText) / 2, y + 34,
                menu.isActive() ? CrtGuiPrimitives.AMBER : CrtGuiPrimitives.DIM, false);
        CrtGuiPrimitives.drawVerticalGauge(g, font, x + 128, y + 31, 12, 49, menu.waterMb(), Math.max(1, menu.maxWaterMb()),
                CrtGuiPrimitives.AMBER, 0xFF21140B, "L");
        boolean full = menu.waterMb() >= menu.maxWaterMb();
        String tank = full ? "TANK FULL" : "DIESEL " + menu.waterMb() + " L";
        g.text(font, tank, x + 40, y + 68, full ? CrtGuiPrimitives.CYAN : CrtGuiPrimitives.AMBER, false);
    }

    private void drawCentrifugeBay(GuiGraphicsExtractor g, int x, int y) {
        g.text(font, "UF6", x + 45, y + 33, CrtGuiPrimitives.CYAN, false);
        CrtGuiPrimitives.drawSlotFrame(g, x + 46, y + 44, CrtGuiPrimitives.CYAN_DIM);
        g.text(font, "x4", x + 49, y + 64, CrtGuiPrimitives.DIM, false);

        int px = x + 67;
        int py = y + 23;
        int pw = 79;
        int ph = 57;
        g.fill(px, py, px + pw, py + ph, CrtGuiPrimitives.PANEL_BG);
        CrtGuiPrimitives.drawBorder(g, px, py, pw, ph,
                menu.isActive() ? CrtGuiPrimitives.BORDER : CrtGuiPrimitives.BORDER_DIM);

        int max = menu.maxProgress();
        double exactPct = max > 0 ? Math.min(100.0, (menu.progress() * 100.0) / max) : 0.0;
        String pctStr = String.format(Locale.ROOT, "%.1f%%", exactPct);
        int pctColor = (menu.isPowerStarved() || menu.isEmpDisabled()) ? CrtGuiPrimitives.RED
                : (menu.isActive() ? CrtGuiPrimitives.GREEN
                : (menu.hasWaitingOutput() ? CrtGuiPrimitives.CYAN : CrtGuiPrimitives.DIM));
        g.text(font, pctStr, px + (pw - font.width(pctStr)) / 2, py + 5, pctColor, false);

        int segments = 12;
        int filled = (int) Math.round((exactPct / 100.0) * segments);
        int segX = px + 5;
        int segY = py + 17;
        for (int i = 0; i < segments; i++) {
            int sx = segX + i * 6;
            int col = i < filled ? (menu.isPowerStarved() ? CrtGuiPrimitives.RED : CrtGuiPrimitives.GREEN) : 0xFF122219;
            g.fill(sx, segY, sx + 4, segY + 8, col);
        }

        int remSec = menu.remainingSeconds();
        String timeStr;
        int timeColor;
        if (menu.isEmpDisabled()) {
            timeStr = "EMP FAULT";
            timeColor = CrtGuiPrimitives.RED;
        } else if (menu.isPowerStarved()) {
            timeStr = "NO PWR";
            timeColor = CrtGuiPrimitives.RED;
        } else if (menu.isActive()) {
            timeStr = String.format(Locale.ROOT, "REM %02d:%02d", remSec / 60, remSec % 60);
            timeColor = CrtGuiPrimitives.WHITE;
        } else if (menu.hasWaitingOutput()) {
            timeStr = "OUT READY";
            timeColor = CrtGuiPrimitives.CYAN;
        } else {
            timeStr = "FEED 4x UF6/LEU";
            timeColor = CrtGuiPrimitives.MUTED;
        }
        g.text(font, timeStr, px + (pw - font.width(timeStr)) / 2, py + 30, timeColor, false);

        String radStr = "0.1 uSv/h";
        if (menu.isActive()) {
            var recipe = com.conasg.modernengineering.api.industrial.IndustrialRecipes.matchCentrifuge(
                    menu.slots.isEmpty() ? net.minecraft.world.item.ItemStack.EMPTY : menu.slots.get(0).getItem());
            float rad = recipe != null ? recipe.radiationUSvH()
                    : com.conasg.modernengineering.mc.industrial.GasCentrifugeBlockEntity.LEU_RADIATION_USV_H;
            radStr = Math.round(rad) + " uSv/h";
        }
        int radColor = menu.isActive() ? CrtGuiPrimitives.AMBER : CrtGuiPrimitives.MUTED;
        g.text(font, radStr, px + (pw - font.width(radStr)) / 2, py + 43, radColor, false);

        g.text(font, "U-235", x + 148, y + 20, CrtGuiPrimitives.GREEN, false);
        CrtGuiPrimitives.drawSlotFrame(g, x + 152, y + 29, CrtGuiPrimitives.BORDER);

        CrtGuiPrimitives.drawSlotFrame(g, x + 152, y + 60, CrtGuiPrimitives.AMBER_DIM);
        g.text(font, "DU", x + 155, y + 77, CrtGuiPrimitives.AMBER, false);
    }

    private void drawStatusLamp(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        String text;
        int fg;
        int bg;
        if (menu.isEmpDisabled()) {
            text = "EMP FLT";
            fg = CrtGuiPrimitives.RED;
            bg = CrtGuiPrimitives.RED_DIM;
        } else if (menu.isPowerStarved()) {
            text = "NO PWR";
            fg = CrtGuiPrimitives.RED;
            bg = CrtGuiPrimitives.RED_DIM;
        } else if (menu.isActive()) {
            text = "RUN";
            fg = CrtGuiPrimitives.GREEN;
            bg = CrtGuiPrimitives.GREEN_DIM;
        } else if (menu.hasWaitingOutput()) {
            text = "READY";
            fg = CrtGuiPrimitives.CYAN;
            bg = CrtGuiPrimitives.CYAN_DIM;
        } else {
            text = "STBY";
            fg = CrtGuiPrimitives.DIM;
            bg = 0xFF101C16;
        }
        CrtGuiPrimitives.drawStatusLamp(g, font, x, y, w, h, text, fg, bg);
    }
}
