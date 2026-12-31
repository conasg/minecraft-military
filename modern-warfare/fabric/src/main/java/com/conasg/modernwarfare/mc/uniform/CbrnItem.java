package com.conasg.modernwarfare.mc.uniform;

import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.equipment.ArmorType;

import java.util.function.Consumer;

/** The uniform against gas and fallout. It protects from blows like the ordinary one, and its helmet has no room for goggles. */
public final class CbrnItem extends UniformItem {

    private final boolean mask;

    public CbrnItem(Properties properties, ArmorType type) {
        super(properties, type, type == ArmorType.HELMET ? ModernWarfare.id("misc/respirator_view") : null);
        mask = type == ArmorType.HELMET;
    }

    /** Whether it is the helmet with the respirator. */
    public static boolean isRespirator(ItemStack stack) {
        return stack.getItem() instanceof CbrnItem item && item.mask;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, display, tooltip, flag);
        if (mask) {
            tooltip.accept(Component.translatable("tooltip.modern_warfare.cbrn.mask").withStyle(ChatFormatting.GRAY));
        }
        tooltip.accept(Component.translatable("tooltip.modern_warfare.cbrn.suit").withStyle(ChatFormatting.GRAY));
    }
}
