package com.conasg.modernwarfare.mc.team;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.mc.TransponderItem;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.function.Function;

/**
 * Abstraction over a player's active Comms/IFF equipment slot.
 *
 * <p>In Phase 1, defaults to checking for a {@link TransponderItem} carried by the player.
 * In Phase 5, the dedicated self-contained Comms equipment slot plugs in via
 * {@link #setProvider(Function)} so only the item equipped in the Comms slot broadcasts.
 */
public final class PlayerCommsAccess {

    private static volatile Function<Player, ItemStack> provider = PlayerCommsAccess::legacyInventoryLookup;

    private PlayerCommsAccess() {
    }

    public static void setProvider(Function<Player, ItemStack> customProvider) {
        provider = customProvider != null ? customProvider : PlayerCommsAccess::legacyInventoryLookup;
    }

    /** Returns the player's currently equipped IFF Transponder or Tactical Radio, or {@link ItemStack#EMPTY}. */
    public static ItemStack activeCommsItem(Player player) {
        if (player == null) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = provider.apply(player);
        return stack == null ? ItemStack.EMPTY : stack;
    }

    /** True if the player currently has a powered-on IFF-squawking item equipped (Transponder or Radio). */
    public static boolean hasActiveTransponder(Player player) {
        if (player == null || DimensionInterference.isScrambled(player.level())) {
            return false;
        }
        ItemStack comms = activeCommsItem(player);
        if (comms.isEmpty()) {
            return false;
        }
        if (comms.getItem() instanceof com.conasg.modernwarfare.mc.comms.TacticalRadioItem) {
            return com.conasg.modernwarfare.mc.comms.TacticalRadioItem.channelOf(comms).poweredOn();
        }
        return true;
    }

    private static ItemStack legacyInventoryLookup(Player player) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.getItem() instanceof TransponderItem) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }
}
