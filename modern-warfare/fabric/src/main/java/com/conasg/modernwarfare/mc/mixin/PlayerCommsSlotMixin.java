package com.conasg.modernwarfare.mc.mixin;

import com.conasg.modernwarfare.mc.body.Bodies;
import com.conasg.modernwarfare.mc.comms.CommsSlotHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
 * Adds the self-contained Comms/IFF, EUD Tablet and Parachute equipment bays directly onto {@link Player},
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

    @Unique
    private ItemStack mw$parachute = ItemStack.EMPTY;

    @Override
    public ItemStack mw$getParachute() {
        return mw$parachute;
    }

    @Override
    public void mw$setParachute(ItemStack stack) {
        this.mw$parachute = (stack == null || stack.isEmpty()) ? ItemStack.EMPTY : stack;
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void mw$saveCommsSlot(ValueOutput out, CallbackInfo ci) {
        if (!mw$commsItem.isEmpty()) {
            out.store("MwCommsSlot", ItemStack.OPTIONAL_CODEC, mw$commsItem);
        }
        if (!mw$tabletItem.isEmpty()) {
            out.store("MwTabletSlot", ItemStack.OPTIONAL_CODEC, mw$tabletItem);
        }
        if (!mw$parachute.isEmpty()) {
            out.store("MwParachuteSlot", ItemStack.OPTIONAL_CODEC, mw$parachute);
        }
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void mw$loadCommsSlot(ValueInput in, CallbackInfo ci) {
        mw$commsItem = in.read("MwCommsSlot", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        mw$tabletItem = in.read("MwTabletSlot", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        mw$parachute = in.read("MwParachuteSlot", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
    }

    /** Everything stays on their body. */
    @Inject(method = "dropEquipment", at = @At("HEAD"))
    private void modernWarfare$leaveBody(ServerLevel level, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player) {
            Bodies.leave(level, player);
        }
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
        if (!mw$parachute.isEmpty()) {
            Containers.dropItemStack(level, self.getX(), self.getY(), self.getZ(), mw$parachute.copy());
            mw$parachute = ItemStack.EMPTY;
        }
    }
}
