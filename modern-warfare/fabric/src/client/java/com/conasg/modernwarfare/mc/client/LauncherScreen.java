package com.conasg.modernwarfare.mc.client;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.mc.client.display.CrtGuiPrimitives;
import com.conasg.modernwarfare.mc.LauncherMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/** Ruggedized phosphor-CRT loading bay screen for cruise and ballistic launch tubes. */
public class LauncherScreen extends AbstractContainerScreen<LauncherMenu> {

    public LauncherScreen(LauncherMenu menu, Inventory inventory, Component title) {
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

        boolean loaded = !menu.slots.isEmpty() && menu.slots.getFirst().hasItem();
        if (!menu.slots.isEmpty()) {
            Slot s = menu.slots.getFirst();
            CrtGuiPrimitives.drawSlotFrame(g, x + s.x, y + s.y, true,
                    loaded ? CrtGuiPrimitives.AMBER : CrtGuiPrimitives.BORDER_DIM);
        }

        boolean scrambled = minecraft != null && DimensionInterference.isScrambled(minecraft.level);
        String status = scrambled ? "GUIDANCE SCRAMBLED" : (loaded ? "TUBE LOADED" : "TUBE EMPTY");
        int col = scrambled ? CrtGuiPrimitives.RED : (loaded ? CrtGuiPrimitives.AMBER : CrtGuiPrimitives.MUTED);
        g.text(font, status, x + (imageWidth - font.width(status)) / 2, y + 48, col, false);

        for (int i = 1; i < menu.slots.size(); i++) {
            Slot s = menu.slots.get(i);
            CrtGuiPrimitives.drawSlotFrame(g, x + s.x, y + s.y, true, CrtGuiPrimitives.SLOT_BORDER);
        }
    }
}
