package com.conasg.modernwarfare.mc.mixin;

import com.conasg.modernwarfare.mc.TransponderItem;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.comms.CommsSlotContainer;
import com.conasg.modernwarfare.mc.comms.GearSlotContainer;
import com.conasg.modernwarfare.mc.comms.GearSlotHolder;
import com.conasg.modernwarfare.mc.map.TacticalTabletItem;
import net.minecraft.world.Container;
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
 * Adds the dedicated slots for comms/IFF at {@code (77, 44)}, the EUD Tablet at {@code (77, 26)} and a parachute at
 * {@code (77, 8)}, in a column above the vanilla Offhand slot {@code (77, 62)} inside {@link InventoryMenu}.
 */
@Mixin(InventoryMenu.class)
public abstract class InventoryMenuCommsSlotMixin implements GearSlotHolder {

    @Unique
    private static final int GEAR = 3;

    /** Of the first of them. */
    @Unique
    private int mw$gearIndex = -1;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void mw$addGearSlots(Inventory playerInventory, boolean active, Player owner, CallbackInfo ci) {
        mw$gearIndex = ((AbstractContainerMenu) (Object) this).slots.size();
        mw$add(new CommsSlotContainer(owner), 44);
        mw$add(new GearSlotContainer(owner, CommsSlotContainer::getTabletItem, CommsSlotContainer::setTabletItem,
                stack -> stack.getItem() instanceof TacticalTabletItem), 26);
        mw$add(new GearSlotContainer(owner, CommsSlotContainer::getParachute, CommsSlotContainer::setParachute,
                stack -> stack.is(ModernWarfareRegistries.PARACHUTE)), 8);
    }

    @Override
    public int mw$firstGearSlot() {
        return mw$gearIndex;
    }

    @Unique
    private void mw$add(Container container, int y) {
        ((AbstractContainerMenuInvoker) this).mw$invokeAddSlot(new Slot(container, 0, 77, y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return container.canPlaceItem(0, stack);
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });
    }

    @Inject(method = "quickMoveStack", at = @At("HEAD"), cancellable = true)
    private void mw$quickMoveGear(Player player, int index, CallbackInfoReturnable<ItemStack> cir) {
        AbstractContainerMenu self = (AbstractContainerMenu) (Object) this;
        if (index < 0 || index >= self.slots.size() || !self.slots.get(index).hasItem()) {
            return;
        }
        Slot clicked = self.slots.get(index);
        ItemStack stack = clicked.getItem();
        ItemStack before = stack.copy();
        boolean worn = index >= mw$gearIndex && index < mw$gearIndex + GEAR;
        AbstractContainerMenuInvoker inv = (AbstractContainerMenuInvoker) self;
        if (worn) {
            if (!inv.mw$invokeMoveItemStackTo(stack, 9, 45, false)) {
                cir.setReturnValue(ItemStack.EMPTY);
                return;
            }
        } else if (index < 9 || index > 45 || !inv.mw$invokeMoveItemStackTo(stack, mw$gearIndex, mw$gearIndex + GEAR, false)) {
            return; // nothing for these places, or they are taken
        }
        if (stack.isEmpty()) {
            clicked.setByPlayer(ItemStack.EMPTY);
        } else {
            clicked.setChanged();
        }
        cir.setReturnValue(before);
    }
}
