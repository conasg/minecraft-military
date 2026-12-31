package com.conasg.modernwarfare.mc.parachute;

import com.conasg.modernwarfare.mc.comms.CommsSlotContainer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

import java.util.function.Consumer;

/** A parachute in its pack. It has a place of its own, so that it goes over any armour. */
public final class ParachuteItem extends Item {

    public ParachuteItem(Properties properties) {
        super(properties);
    }

    /** Puts it on, in exchange for one already worn. */
    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!level.isClientSide()) {
            ItemStack worn = CommsSlotContainer.getParachute(player);
            CommsSlotContainer.setParachute(player, player.getItemInHand(hand).copy());
            player.setItemInHand(hand, worn);
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 1.0f, 1.0f);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("tooltip.modern_warfare.parachute", Component.keybind("key.jump")).withStyle(ChatFormatting.GRAY));
    }
}
