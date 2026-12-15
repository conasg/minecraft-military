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
 * Ruggedized tactical EUD tablet: equip in the dedicated Tablet slot for an always-on top-right
 * tactical minimap, press {@code [Tab]} to open the Tactical Workspace, or right-click while held
 * in your hotbar to open the tablet standalone.
 */
public class TacticalTabletItem extends Item {

    private static volatile Runnable clientScreenOpener = () -> {};

    public TacticalTabletItem(Properties properties) {
        super(properties);
    }

    public static void setClientScreenOpener(Runnable opener) {
        clientScreenOpener = opener != null ? opener : () -> {};
    }

    /** True when the player has a Tactical Tablet equipped in the dedicated Tablet slot. */
    public static boolean hasEquippedTablet(Player player) {
        return player != null && CommsSlotContainer.getTabletItem(player).getItem() instanceof TacticalTabletItem;
    }

    /** Finds an accessible Tablet: prefers dedicated Tablet slot, then main/offhand, then hotbar. */
    public static ItemStack findAccessibleTablet(Player player) {
        if (player == null) {
            return ItemStack.EMPTY;
        }
        ItemStack slotted = CommsSlotContainer.getTabletItem(player);
        if (slotted.getItem() instanceof TacticalTabletItem) {
            return slotted;
        }
        if (player.getMainHandItem().getItem() instanceof TacticalTabletItem) {
            return player.getMainHandItem();
        }
        if (player.getOffhandItem().getItem() instanceof TacticalTabletItem) {
            return player.getOffhandItem();
        }
        var inv = player.getInventory();
        for (int i = 0; i < 9; i++) {
            ItemStack s = inv.getItem(i);
            if (s.getItem() instanceof TacticalTabletItem) {
                return s;
            }
        }
        return ItemStack.EMPTY;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide()) {
            clientScreenOpener.run();
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.literal("Live team surface recon map, NATO POIs, Teams & Comms")
                .withStyle(ChatFormatting.GREEN));
        tooltip.accept(Component.literal("Equip in Tablet slot for always-on minimap · [Tab] Tactical UI")
                .withStyle(ChatFormatting.GRAY));
    }
}
