package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.mc.client.GearSlots;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the slots for parachute, tablet and radio in a column above the one for the other hand. */
@Mixin(InventoryScreen.class)
public abstract class InventoryScreenCommsSlotMixin {

    @Inject(method = "extractBackground", at = @At("TAIL"))
    private void mw$drawGearSlots(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        AbstractContainerScreenAccessor screen = (AbstractContainerScreenAccessor) this;
        int x = screen.mw$leftPos() + 76;
        int y = screen.mw$topPos();
        GearSlots.PARACHUTE.draw(g, x, y + 7);
        GearSlots.TABLET.draw(g, x, y + 25);
        GearSlots.COMMS.draw(g, x, y + 43);
    }
}
