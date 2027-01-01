package com.conasg.modernwarfare.mc.charge;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.function.Consumer;

/** Works for as long as it is in the main hand. Each player's own game works out what it feels, as it knows of all mines nearby. */
public final class MineDetectorItem extends Item {

    public MineDetectorItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    public static boolean holds(Player player) {
        return player.getMainHandItem().getItem() instanceof MineDetectorItem;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
        lines.accept(Component.translatable("tooltip.modern_warfare.mine_detector.1").withStyle(ChatFormatting.GRAY));
        lines.accept(Component.translatable("tooltip.modern_warfare.mine_detector.2").withStyle(ChatFormatting.GRAY));
    }
}
