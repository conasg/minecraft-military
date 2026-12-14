package com.conasg.modernwarfare.mc.munition;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Standalone modular warhead item installed into airframes at the ModernWarfare Assembly Bench. */
public final class WarheadItem extends Item {

    private final WarheadKind kind;

    public WarheadItem(Properties properties, WarheadKind kind) {
        super(properties);
        this.kind = kind;
    }

    public WarheadKind kind() {
        return kind;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.literal(kind.description()).withStyle(ChatFormatting.GRAY));
        List<String> fits = new ArrayList<>();
        if (kind.fitsCruise()) {
            fits.add("Cruise");
        }
        if (kind.fitsBallistic()) {
            fits.add("Ballistic / MIRV");
        }
        if (kind.fitsOwa()) {
            fits.add("Kamikaze Drone");
        }
        tooltip.accept(Component.literal("Fits: " + String.join(", ", fits))
                .withStyle(ChatFormatting.DARK_AQUA));
    }
}
