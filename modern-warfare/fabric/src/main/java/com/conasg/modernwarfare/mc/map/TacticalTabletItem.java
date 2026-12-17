package com.conasg.modernwarfare.mc.map;

import com.conasg.modernwarfare.mc.comms.CommsSlotContainer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

import java.util.function.Consumer;

/**
 * Ruggedized tactical EUD tablet: equip in the dedicated Tablet slot (or right-click while held
 * to equip) for an always-on tactical minimap, surface recon, Teams, POIs, and the Tactical
 * Workspace.
 */
public class TacticalTabletItem extends Item {

    public TacticalTabletItem(Properties properties) {
        super(properties);
    }

    /** True when the player has a Tactical Tablet equipped in the dedicated Tablet slot. */
    public static boolean hasEquippedTablet(Player player) {
        return player != null && CommsSlotContainer.getTabletItem(player).getItem() instanceof TacticalTabletItem;
    }

    /** Returns the Tactical Tablet equipped in the player's dedicated Tablet slot, or {@link ItemStack#EMPTY}. */
    public static ItemStack findAccessibleTablet(Player player) {
        if (player == null) {
            return ItemStack.EMPTY;
        }
        ItemStack slotted = CommsSlotContainer.getTabletItem(player);
        return slotted.getItem() instanceof TacticalTabletItem ? slotted : ItemStack.EMPTY;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (!level.isClientSide()) {
            ItemStack prev = CommsSlotContainer.getTabletItem(player);
            CommsSlotContainer.setTabletItem(player, held.copyWithCount(1));
            if (held.getCount() <= 1) {
                player.setItemInHand(hand, prev);
            } else {
                held.shrink(1);
                if (!prev.isEmpty() && !player.getInventory().add(prev)) {
                    net.minecraft.world.Containers.dropItemStack(level, player.getX(), player.getY(), player.getZ(), prev);
                }
            }
            player.sendOverlayMessage(Component.literal("Equipped Tactical EUD Tablet in Tablet slot")
                    .withStyle(ChatFormatting.GREEN));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.literal("Live team surface recon map, NATO POIs, Teams & Comms")
                .withStyle(ChatFormatting.GREEN));
        tooltip.accept(Component.literal("Equip in Tablet slot (or RMB) · [")
                .append(Component.keybind("key.modern_warfare.tactical_workspace"))
                .append("] Tactical Workspace")
                .withStyle(ChatFormatting.GRAY));
    }
}
