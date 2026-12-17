package com.conasg.modernwarfare.mc.client;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.mc.client.display.CrtGuiPrimitives;
import com.conasg.modernwarfare.mc.BatteryBlockEntity;
import com.conasg.modernwarfare.mc.BatteryMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/** Ruggedized phosphor-CRT loading bay screen for SAM / ABM interceptor batteries. */
public class BatteryScreen extends AbstractContainerScreen<BatteryMenu> {

    public BatteryScreen(BatteryMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, 166);
    }

    @Override
    protected void init() {
        super.init();
        this.titleLabelX = 8;
        this.titleLabelY = 5;
        this.inventoryLabelX = 8;
        this.inventoryLabelY = this.imageHeight - 94;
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

        CrtGuiPrimitives.drawContainerChassis(g, x, y, imageWidth, imageHeight, y + 66);

        int loaded = 0;
        for (int i = 0; i < BatteryBlockEntity.CAPACITY && i < menu.slots.size(); i++) {
            Slot s = menu.slots.get(i);
            boolean hasRound = s.hasItem();
            if (hasRound) {
                loaded++;
            }
            CrtGuiPrimitives.drawSlotFrame(g, x + s.x, y + s.y, true,
                    hasRound ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.BORDER_DIM);
        }

        boolean scrambled = minecraft != null && DimensionInterference.isScrambled(minecraft.level);
        String status = scrambled
                ? "GUIDANCE SCRAMBLED"
                : (loaded > 0 ? ("CELLS " + loaded + "/" + BatteryBlockEntity.CAPACITY) : "EMPTY");
        int col = scrambled || loaded == 0 ? CrtGuiPrimitives.RED
                : (loaded * 2 >= BatteryBlockEntity.CAPACITY ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.AMBER);
        g.text(font, status, x + (imageWidth - font.width(status)) / 2, y + 48, col, false);

        for (int i = BatteryBlockEntity.CAPACITY; i < menu.slots.size(); i++) {
            Slot s = menu.slots.get(i);
            CrtGuiPrimitives.drawSlotFrame(g, x + s.x, y + s.y, true, CrtGuiPrimitives.SLOT_BORDER);
        }
    }
}
