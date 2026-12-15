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

    private static volatile Runnable clientScreenOpener = () -> {};

    public TacticalRadioItem(Properties properties) {
        super(properties);
    }

    public static void setClientScreenOpener(Runnable opener) {
        clientScreenOpener = opener != null ? opener : () -> {};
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

    /** Finds the player's active radio: prefers Comms slot, falls back to held hand for pre-tuning. */
    public static ItemStack findAccessibleRadio(Player player) {
        if (player == null) {
            return ItemStack.EMPTY;
        }
        ItemStack comms = CommsSlotContainer.getCommsItem(player);
        if (comms.getItem() instanceof TacticalRadioItem) {
            return comms;
        }
        if (player.getMainHandItem().getItem() instanceof TacticalRadioItem) {
            return player.getMainHandItem();
        }
        if (player.getOffhandItem().getItem() instanceof TacticalRadioItem) {
            return player.getOffhandItem();
        }
        var inv = player.getInventory();
        for (int i = 0; i < 9; i++) {
            ItemStack s = inv.getItem(i);
            if (s.getItem() instanceof TacticalRadioItem) {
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
        RadioChannel ch = channelOf(stack);
        tooltip.accept(Component.literal(ch.shortLabel() + " · " + ch.frequencyMhz() + " MHz · VOL " + ch.volumePercent() + "%")
                .withStyle(ch.poweredOn() ? ChatFormatting.AQUA : ChatFormatting.RED));
        tooltip.accept(Component.literal("Equip in Comms slot for Team IFF + Map + Voice/SMS")
                .withStyle(ChatFormatting.GREEN));
        tooltip.accept(Component.literal("Press [Tab] or RMB to open handheld VHF radio · [V] PTT")
                .withStyle(ChatFormatting.GRAY));
    }
}
