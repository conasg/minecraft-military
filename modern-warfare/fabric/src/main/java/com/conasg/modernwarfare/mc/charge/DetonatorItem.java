package com.conasg.modernwarfare.mc.charge;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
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

/** Sets off everything linked to whoever holds it. */
public final class DetonatorItem extends Item {

    private static final int PAUSE = 10;

    public DetonatorItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        level.playSound(player, player.blockPosition(), SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, 0.5f, 1.5f);
        if (level instanceof ServerLevel server) {
            int fired = ChargeEffects.fireLinked(server, player);
            player.sendOverlayMessage(fired == 0 ? Component.translatable("message.modern_warfare.charge.none")
                    : Component.translatable("message.modern_warfare.charge.fired", fired));
            player.getCooldowns().addCooldown(player.getItemInHand(hand), PAUSE);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("tooltip.modern_warfare.detonator.1").withStyle(ChatFormatting.GRAY));
        tooltip.accept(Component.translatable("tooltip.modern_warfare.detonator.2").withStyle(ChatFormatting.GRAY));
    }
}
