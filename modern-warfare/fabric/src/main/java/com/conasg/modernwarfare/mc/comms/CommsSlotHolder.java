package com.conasg.modernwarfare.mc.comms;

import net.minecraft.world.item.ItemStack;

/**
 * Duck interface mixed into {@link net.minecraft.world.entity.player.Player} providing the
 * self-contained Tactical Equipment bays (Comms/IFF slot + EUD Tablet slot + Parachute slot, zero external
 * slot-mod dependency on MC 26.3).
 */
public interface CommsSlotHolder {

    ItemStack mw$getCommsItem();

    void mw$setCommsItem(ItemStack stack);

    ItemStack mw$getTabletItem();

    void mw$setTabletItem(ItemStack stack);

    ItemStack mw$getParachute();

    void mw$setParachute(ItemStack stack);
}
