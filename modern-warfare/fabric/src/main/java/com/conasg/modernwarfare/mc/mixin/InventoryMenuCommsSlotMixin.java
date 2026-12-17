package com.conasg.modernwarfare.mc.mixin;

import com.conasg.modernwarfare.mc.TransponderItem;
import com.conasg.modernwarfare.mc.comms.CommsSlotContainer;
import com.conasg.modernwarfare.mc.map.TacticalTabletItem;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Adds the dedicated Comms/IFF slot at {@code (77, 44)} and EUD Tablet slot at {@code (77, 26)}
 * directly above the vanilla Offhand slot {@code (77, 62)} inside {@link InventoryMenu}.
 */
@Mixin(InventoryMenu.class)
public abstract class InventoryMenuCommsSlotMixin {

    @Unique
    private int mw$commsSlotIndex = -1;

    @Unique
    private int mw$tabletSlotIndex = -1;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void mw$addCommsSlot(Inventory playerInventory, boolean active, Player owner, CallbackInfo ci) {
        AbstractContainerMenu self = (AbstractContainerMenu) (Object) this;
        AbstractContainerMenuInvoker inv = (AbstractContainerMenuInvoker) self;

        CommsSlotContainer commsContainer = new CommsSlotContainer(owner);
        Slot commsSlot = new Slot(commsContainer, 0, 77, 44) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return stack.getItem() instanceof TransponderItem;
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        };
        mw$commsSlotIndex = self.slots.size();
        inv.mw$invokeAddSlot(commsSlot);

        CommsSlotContainer.TabletSlotContainer tabletContainer = new CommsSlotContainer.TabletSlotContainer(owner);
        Slot tabletSlot = new Slot(tabletContainer, 0, 77, 26) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return stack.getItem() instanceof TacticalTabletItem;
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        };
        mw$tabletSlotIndex = self.slots.size();
        inv.mw$invokeAddSlot(tabletSlot);
    }

    @Inject(method = "quickMoveStack", at = @At("HEAD"), cancellable = true)
    private void mw$quickMoveCommsSlot(Player player, int index, CallbackInfoReturnable<ItemStack> cir) {
        AbstractContainerMenu self = (AbstractContainerMenu) (Object) this;
        if (index < 0 || index >= self.slots.size()) {
            return;
        }
        Slot clicked = self.slots.get(index);
        if (!clicked.hasItem()) {
            return;
        }
        ItemStack stack = clicked.getItem();
        AbstractContainerMenuInvoker inv = (AbstractContainerMenuInvoker) self;

        if (index == mw$commsSlotIndex || index == mw$tabletSlotIndex) {
            // Shift-click out of Comms or Tablet slot -> player inventory
            ItemStack copy = stack.copy();
            if (!inv.mw$invokeMoveItemStackTo(stack, 9, 45, false)) {
                cir.setReturnValue(ItemStack.EMPTY);
                return;
            }
            if (stack.isEmpty()) {
                clicked.setByPlayer(ItemStack.EMPTY);
            } else {
                clicked.setChanged();
            }
            cir.setReturnValue(copy);
            return;
        }

        if (index >= 9 && index <= 45) {
            if (mw$commsSlotIndex >= 0 && stack.getItem() instanceof TransponderItem) {
                Slot commsSlot = self.slots.get(mw$commsSlotIndex);
                if (!commsSlot.hasItem()) {
                    ItemStack copy = stack.copy();
                    if (inv.mw$invokeMoveItemStackTo(stack, mw$commsSlotIndex, mw$commsSlotIndex + 1, false)) {
                        if (stack.isEmpty()) {
                            clicked.setByPlayer(ItemStack.EMPTY);
                        } else {
                            clicked.setChanged();
                        }
                        cir.setReturnValue(copy);
                        return;
                    }
                }
            }
            if (mw$tabletSlotIndex >= 0 && stack.getItem() instanceof TacticalTabletItem) {
                Slot tabletSlot = self.slots.get(mw$tabletSlotIndex);
                if (!tabletSlot.hasItem()) {
                    ItemStack copy = stack.copy();
                    if (inv.mw$invokeMoveItemStackTo(stack, mw$tabletSlotIndex, mw$tabletSlotIndex + 1, false)) {
                        if (stack.isEmpty()) {
                            clicked.setByPlayer(ItemStack.EMPTY);
                        } else {
                            clicked.setChanged();
                        }
                        cir.setReturnValue(copy);
                    }
                }
            }
        }
    }
}
