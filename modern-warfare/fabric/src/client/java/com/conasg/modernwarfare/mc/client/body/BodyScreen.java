package com.conasg.modernwarfare.mc.client.body;

import com.conasg.modernwarfare.mc.body.BodyEntity;
import com.conasg.modernwarfare.mc.body.BodyMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import org.jspecify.annotations.Nullable;

/** What is on a body. It looks like a chest, as that is how it works. */
public final class BodyScreen extends AbstractContainerScreen<BodyMenu> {

    private static final Identifier CHEST = Identifier.withDefaultNamespace("textures/gui/container/generic_54.png");
    private static final int TOP = BodyMenu.ROWS * 18 + 17;
    private static final int BUTTON = 52;

    @Nullable
    private Button takeAll;

    public BodyScreen(BodyMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, TOP + 97);
        inventoryLabelY = imageHeight - 94;
    }

    @Override
    protected void init() {
        super.init();
        takeAll = addRenderableWidget(Button.builder(Component.translatable("gui.modern_warfare.body.take_all"), b -> {
            if (minecraft.gameMode != null) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, BodyMenu.TAKE_ALL);
            }
        }).bounds(leftPos + imageWidth - BUTTON - 7, topPos + 3, BUTTON, 13).build());
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (takeAll != null) {
            takeAll.active = menu.slots.stream().limit(BodyEntity.SLOTS).anyMatch(slot -> slot.hasItem());
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
        super.extractBackground(g, mouseX, mouseY, partial);
        g.blit(RenderPipelines.GUI_TEXTURED, CHEST, leftPos, topPos, 0, 0, imageWidth, TOP, 256, 256);
        g.blit(RenderPipelines.GUI_TEXTURED, CHEST, leftPos, topPos + TOP, 0, 126, imageWidth, 96, 256, 256);
    }
}
