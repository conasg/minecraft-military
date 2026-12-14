package com.conasg.modernengineering.mc.client;

import com.conasg.modernengineering.mc.CoalGeneratorMenu;
import com.conasg.modernengineering.mc.client.display.CrtGuiPrimitives;
import com.conasg.modernengineering.mc.network.ToggleGeneratorPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

import java.util.Locale;

/** Ruggedized phosphor-CRT control panel for the Coal Generator. */
public final class CoalGeneratorScreen extends AbstractContainerScreen<CoalGeneratorMenu> {

    private static final int FLAME = 0xFFE86A24;
    private static final int BTN_X = 10;
    private static final int BTN_Y = 43;
    private static final int BTN_W = 38;
    private static final int BTN_H = 18;

    public CoalGeneratorScreen(CoalGeneratorMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 196, 188);
    }

    @Override
    protected void init() {
        super.init();
        this.titleLabelX = 8;
        this.titleLabelY = 5;
        this.inventoryLabelX = 18;
        this.inventoryLabelY = 93;
        addRenderableWidget(new PowerToggleButton(leftPos + BTN_X, topPos + BTN_Y, BTN_W, BTN_H));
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

        CrtGuiPrimitives.drawContainerChassis(g, x, y, imageWidth, imageHeight, y + 90);

        boolean emp = menu.isEmpDisabled();
        boolean enabled = menu.isEnabled();
        boolean burning = menu.isBurning();
        int lampBg = emp ? CrtGuiPrimitives.RED_DIM
                : (!enabled ? 0xFF28180C : (burning ? CrtGuiPrimitives.GREEN_DIM : 0xFF101C16));
        int lampFg = emp ? CrtGuiPrimitives.RED
                : (!enabled ? CrtGuiPrimitives.AMBER : (burning ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.DIM));
        String lampText = emp ? "EMP FLT" : (!enabled ? "OFFLINE" : (burning ? "ACTIVE" : "STANDBY"));
        CrtGuiPrimitives.drawStatusLamp(g, font, x + imageWidth - 58, y + 3, 52, 11, lampText, lampFg, lampBg);

        // Power switch label (the real interactive button widget renders on top in extractRenderState)
        g.text(font, "PWR", x + BTN_X + (BTN_W - font.width("PWR")) / 2, y + 32, CrtGuiPrimitives.DIM, false);

        // Fuel feed bay
        g.text(font, "FUEL", x + 56 + (16 - font.width("FUEL")) / 2, y + 32, CrtGuiPrimitives.DIM, false);
        CrtGuiPrimitives.drawSlotFrame(g, x + 56, y + 44, burning ? CrtGuiPrimitives.AMBER : CrtGuiPrimitives.SLOT_BORDER);

        int burnBarX = x + 56;
        int burnBarY = y + 66;
        int burnBarW = 16;
        int burnBarH = 12;
        g.fill(burnBarX - 1, burnBarY - 1, burnBarX + burnBarW + 1, burnBarY + burnBarH + 1, CrtGuiPrimitives.BORDER_DIM);
        g.fill(burnBarX, burnBarY, burnBarX + burnBarW, burnBarY + burnBarH, CrtGuiPrimitives.PANEL_BG);
        if (burning && menu.burnTicksTotal() > 0) {
            int filled = Math.max(1, (burnBarH * menu.burnTicksLeft()) / menu.burnTicksTotal());
            g.fill(burnBarX, burnBarY + burnBarH - filled, burnBarX + burnBarW, burnBarY + burnBarH, FLAME);
            g.fill(burnBarX + 2, burnBarY + burnBarH - filled, burnBarX + burnBarW - 2,
                    burnBarY + burnBarH - Math.max(0, filled - 3), CrtGuiPrimitives.AMBER);
        }

        // Output telemetry bay
        int px = x + 84;
        int py = y + 25;
        int pw = 100;
        int ph = 59;
        g.fill(px, py, px + pw, py + ph, CrtGuiPrimitives.PANEL_BG);
        CrtGuiPrimitives.drawBorder(g, px, py, pw, ph,
                emp ? CrtGuiPrimitives.RED : (burning ? CrtGuiPrimitives.BORDER : CrtGuiPrimitives.BORDER_DIM));

        String genLine = burning ? "OUT +40" : "OUT +0";
        String useLine = "LD " + menu.drawFePerTick();
        g.text(font, genLine, px + 6, py + 6, burning ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.DIM, false);
        int useCol = menu.drawFePerTick() > 40 ? CrtGuiPrimitives.RED
                : (menu.drawFePerTick() > 0 ? CrtGuiPrimitives.AMBER : CrtGuiPrimitives.DIM);
        g.text(font, useLine, px + pw - 6 - font.width(useLine), py + 6, useCol, false);

        int pct = menu.energyCapacity() > 0 ? (menu.energyStored() * 100) / menu.energyCapacity() : 0;
        int barCol = !enabled ? CrtGuiPrimitives.MUTED : CrtGuiPrimitives.GREEN;
        CrtGuiPrimitives.drawHorizontalBar(g, px + 6, py + 19, pw - 12, 9, pct, barCol);

        String capShort = (menu.energyCapacity() % 1000 == 0)
                ? (menu.energyCapacity() / 1000) + "k"
                : String.format(Locale.ROOT, "%,d", menu.energyCapacity());
        String energyStr = String.format(Locale.ROOT, "%,d / %s E", menu.energyStored(), capShort);
        g.text(font, energyStr, px + 6, py + 33, !enabled ? CrtGuiPrimitives.DIM : CrtGuiPrimitives.WHITE, false);

        int burnSec = menu.burnTicksLeft() / 20;
        String fuelStr = String.format(Locale.ROOT, "FUEL %02d:%02d", burnSec / 60, burnSec % 60);
        String nodesStr = "N:" + menu.connectedConsumers();
        g.text(font, fuelStr, px + 6, py + 46, CrtGuiPrimitives.DIM, false);
        g.text(font, nodesStr, px + pw - 6 - font.width(nodesStr), py + 46, CrtGuiPrimitives.DIM, false);

        for (int i = 1; i < menu.slots.size(); i++) {
            Slot s = menu.slots.get(i);
            CrtGuiPrimitives.drawSlotFrame(g, x + s.x, y + s.y, CrtGuiPrimitives.SLOT_BORDER);
        }
    }

    private final class PowerToggleButton extends AbstractButton {

        PowerToggleButton(int x, int y, int width, int height) {
            super(x, y, width, height, Component.literal("PWR"));
        }

        @Override
        public void onPress(InputWithModifiers input) {
            boolean next = !menu.isEnabled();
            menu.setClientEnabled(next);
            ClientPlayNetworking.send(new ToggleGeneratorPayload(menu.blockPos()));
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            boolean enabled = menu.isEnabled();
            boolean hovered = isHoveredOrFocused();
            int bx = getX();
            int by = getY();
            int bw = getWidth();
            int bh = getHeight();

            int bg = enabled
                    ? (hovered ? 0xFF1A4E2F : 0xFF10321E)
                    : (hovered ? 0xFF4A2515 : 0xFF2C150C);
            int border = hovered ? CrtGuiPrimitives.WHITE : (enabled ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.AMBER);
            int fg = enabled ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.AMBER;

            g.fill(bx, by, bx + bw, by + bh, bg);
            // Small status LED bar on left edge of toggle switch
            g.fill(bx + 3, by + 4, bx + 6, by + bh - 4, fg);
            CrtGuiPrimitives.drawBorder(g, bx, by, bw, bh, border);

            String label = enabled ? "ON" : "OFF";
            g.text(font, label, bx + 8 + (bw - 9 - font.width(label)) / 2, by + 5, fg, false);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
