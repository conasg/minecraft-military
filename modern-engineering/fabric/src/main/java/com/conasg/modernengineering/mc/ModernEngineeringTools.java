package com.conasg.modernengineering.mc;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Shared helper so interactive blocks pass right-clicks cleanly through to wiring tools. */
public final class ModernEngineeringTools {

    private ModernEngineeringTools() {
    }

    public static boolean isWiringTool(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        Item item = stack.getItem();
        return item instanceof CableSpoolItem
                || item instanceof ConcealedWiringToolItem
                || item instanceof CableCuttersItem
                || item instanceof CableTensionerItem
                || item instanceof CableTesterItem
                || item instanceof WrenchItem
                || item instanceof NetworkConfiguratorItem;
    }

    public static boolean isHoldingWiringTool(Player player) {
        return isWiringTool(player.getMainHandItem()) || isWiringTool(player.getOffhandItem());
    }
}
