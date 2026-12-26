package com.conasg.modernwarfare.mc.munition;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.function.Consumer;

/** A bomb to hang under a plane. What is in it is put in at the Assembly Bench. */
public final class GravityBombItem extends Item {

    public GravityBombItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        MunitionConfig.appendModularTooltip(stack, tooltip, WarheadKind.AirframeKind.BOMB);
        tooltip.accept(Component.translatable("tooltip.modern_warfare.gravity_bomb"));
    }
}
