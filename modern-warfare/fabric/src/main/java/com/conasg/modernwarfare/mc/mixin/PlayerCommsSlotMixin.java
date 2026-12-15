package com.conasg.modernwarfare.mc.mixin;

import com.conasg.modernwarfare.mc.comms.CommsSlotHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds the self-contained Comms/IFF and EUD Tablet equipment bays directly onto {@link Player},
 * with full world persistence and death-drop handling.
 */
@Mixin(Player.class)
public abstract class PlayerCommsSlotMixin implements CommsSlotHolder {

    @Unique
    private ItemStack mw$commsItem = ItemStack.EMPTY;

    @Unique
    private ItemStack mw$tabletItem = ItemStack.EMPTY;

    @Override
    public ItemStack mw$getCommsItem() {
        return mw$commsItem;
    }

    @Override
    public void mw$setCommsItem(ItemStack stack) {
        this.mw$commsItem = (stack == null || stack.isEmpty()) ? ItemStack.EMPTY : stack;
    }

    @Override
    public ItemStack mw$getTabletItem() {
        return mw$tabletItem;
    }

    @Override
    public void mw$setTabletItem(ItemStack stack) {
        this.mw$tabletItem = (stack == null || stack.isEmpty()) ? ItemStack.EMPTY : stack;
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void mw$saveCommsSlot(ValueOutput out, CallbackInfo ci) {
        if (!mw$commsItem.isEmpty()) {
            out.store("MwCommsSlot", ItemStack.OPTIONAL_CODEC, mw$commsItem);
        }
        if (!mw$tabletItem.isEmpty()) {
            out.store("MwTabletSlot", ItemStack.OPTIONAL_CODEC, mw$tabletItem);
        }
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void mw$loadCommsSlot(ValueInput in, CallbackInfo ci) {
        mw$commsItem = in.read("MwCommsSlot", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        mw$tabletItem = in.read("MwTabletSlot", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
    }

    @Inject(method = "dropEquipment", at = @At("TAIL"))
    private void mw$dropCommsSlot(ServerLevel level, CallbackInfo ci) {
        if (Boolean.TRUE.equals(level.getGameRules().get(GameRules.KEEP_INVENTORY))) {
            return;
        }
        Player self = (Player) (Object) this;
        if (!mw$commsItem.isEmpty()) {
            Containers.dropItemStack(level, self.getX(), self.getY(), self.getZ(), mw$commsItem.copy());
            mw$commsItem = ItemStack.EMPTY;
        }
        if (!mw$tabletItem.isEmpty()) {
            Containers.dropItemStack(level, self.getX(), self.getY(), self.getZ(), mw$tabletItem.copy());
            mw$tabletItem = ItemStack.EMPTY;
        }
    }
}
