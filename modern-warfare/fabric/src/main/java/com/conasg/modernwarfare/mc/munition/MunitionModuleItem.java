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

/** Standalone munition upgrade module installed at the ModernWarfare Assembly Bench. */
public final class MunitionModuleItem extends Item {

    private final MunitionModuleKind kind;

    public MunitionModuleItem(Properties properties, MunitionModuleKind kind) {
        super(properties);
        this.kind = kind;
    }

    public MunitionModuleKind kind() {
        return kind;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.literal(kind.description()).withStyle(ChatFormatting.GRAY));
        List<String> fits = new ArrayList<>();
        if (kind.fits(WarheadKind.AirframeKind.CRUISE)) {
            fits.add("Cruise");
        }
        if (kind.fits(WarheadKind.AirframeKind.BALLISTIC)) {
            fits.add("Ballistic / MIRV");
        }
        if (kind.fits(WarheadKind.AirframeKind.OWA)) {
            fits.add("Kamikaze Drone");
        }
        if (kind.fits(WarheadKind.AirframeKind.FPV_DRONE)) {
            fits.add("FPV Drone");
        }
        if (kind == MunitionModuleKind.THERMAL) {
            fits.add("Assault Rifle & Marksman Rifle (with a scope)");
        }
        tooltip.accept(Component.literal("Fits: " + String.join(", ", fits))
                .withStyle(ChatFormatting.GOLD));
    }
}
