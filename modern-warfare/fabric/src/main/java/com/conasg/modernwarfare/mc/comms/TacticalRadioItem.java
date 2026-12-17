package com.conasg.modernwarfare.mc.comms;

import com.conasg.modernwarfare.core.comms.RadioChannel;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.TransponderItem;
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
 * Modern digital handheld VHF tactical radio (AN/PRC-152 class).
 *
 * <p>Extends {@link TransponderItem} so equipping it in the Comms slot provides full team IFF
 * squawking, live team map tracking, and surface recon while powered ON — PLUS multi-channel
 * modulated voice chat (Simple Voice Chat) and digital SMS messaging via the handheld radio GUI.
 */
public class TacticalRadioItem extends TransponderItem {

    public TacticalRadioItem(Properties properties) {
        super(properties);
    }

    public static RadioChannel channelOf(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return RadioChannel.DEFAULT;
        }
        RadioChannel ch = stack.get(ModernWarfareRegistries.RADIO_CHANNEL);
        return ch != null ? ch : RadioChannel.DEFAULT;
    }

    public static void setChannel(ItemStack stack, RadioChannel channel) {
        if (stack != null && !stack.isEmpty()) {
            stack.set(ModernWarfareRegistries.RADIO_CHANNEL, channel != null ? channel : RadioChannel.DEFAULT);
        }
    }

    /** Returns the Tactical Radio equipped in the player's dedicated Comms slot, or {@link ItemStack#EMPTY}. */
    public static ItemStack findAccessibleRadio(Player player) {
        if (player == null) {
            return ItemStack.EMPTY;
        }
        ItemStack comms = CommsSlotContainer.getCommsItem(player);
        return comms.getItem() instanceof TacticalRadioItem ? comms : ItemStack.EMPTY;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (!level.isClientSide()) {
            ItemStack prev = CommsSlotContainer.getCommsItem(player);
            CommsSlotContainer.setCommsItem(player, held.copyWithCount(1));
            if (held.getCount() <= 1) {
                player.setItemInHand(hand, prev);
            } else {
                held.shrink(1);
                if (!prev.isEmpty() && !player.getInventory().add(prev)) {
                    net.minecraft.world.Containers.dropItemStack(level, player.getX(), player.getY(), player.getZ(), prev);
                }
            }
            player.sendOverlayMessage(Component.literal("Equipped Tactical Radio in Comms slot")
                    .withStyle(ChatFormatting.AQUA));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        RadioChannel ch = channelOf(stack);
        tooltip.accept(Component.literal(ch.shortLabel() + " · " + ch.frequencyMhz() + " MHz · VOL " + ch.volumePercent() + "%")
                .withStyle(ch.poweredOn() ? ChatFormatting.AQUA : ChatFormatting.RED));
        tooltip.accept(Component.literal("Equip in Comms slot (or RMB) for Team IFF, Voice & SMS")
                .withStyle(ChatFormatting.GREEN));
        tooltip.accept(Component.literal("[")
                .append(Component.keybind("key.modern_warfare.tactical_workspace"))
                .append("] Tactical Workspace · [")
                .append(Component.keybind("key.modern_warfare.radio_ptt"))
                .append("] PTT")
                .withStyle(ChatFormatting.GRAY));
    }
}
