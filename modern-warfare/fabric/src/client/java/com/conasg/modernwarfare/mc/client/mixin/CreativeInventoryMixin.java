package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.mc.client.GearSlots;
import com.conasg.modernwarfare.mc.comms.GearSlotHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.CreativeModeTab;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Puts the slots for radio, tablet and parachute beside the armour on the inventory page of creative mode. The game itself
 * would lay any slot it does not know over the hotbar.
 */
@Mixin(CreativeModeInventoryScreen.class)
public abstract class CreativeInventoryMixin {

    @Unique
    private static final int LEFT = 132;
    @Unique
    private static final int TOP = 33;

    @Shadow
    private static CreativeModeTab selectedTab;

    @Inject(method = "selectTab", at = @At("TAIL"))
    private void mw$placeGearSlots(CreativeModeTab tab, CallbackInfo ci) {
        if (tab.getType() != CreativeModeTab.Type.INVENTORY || Minecraft.getInstance().player == null) {
            return;
        }
        // This page shows the slots of the player's own inventory, in the same order
        int first = ((GearSlotHolder) Minecraft.getInstance().player.inventoryMenu).mw$firstGearSlot();
        List<Slot> slots = ((AbstractContainerScreen<?>) (Object) this).getMenu().slots;
        for (int i = 0; i < GearSlots.values().length && first + i < slots.size(); i++) {
            SlotAccessor slot = (SlotAccessor) slots.get(first + i);
            slot.mw$setX(LEFT + 18 * i);
            slot.mw$setY(TOP);
        }
    }

    @Inject(method = "extractBackground", at = @At("TAIL"))
    private void mw$drawGearSlots(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        if (selectedTab.getType() != CreativeModeTab.Type.INVENTORY) {
            return;
        }
        AbstractContainerScreenAccessor screen = (AbstractContainerScreenAccessor) this;
        for (GearSlots slot : GearSlots.values()) {
            slot.draw(g, screen.mw$leftPos() + LEFT - 1 + 18 * slot.ordinal(), screen.mw$topPos() + TOP - 1);
        }
    }
}
