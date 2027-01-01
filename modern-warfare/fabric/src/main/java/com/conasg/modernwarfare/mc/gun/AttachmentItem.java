package com.conasg.modernwarfare.mc.gun;

import com.conasg.modernwarfare.core.gun.Attachment;
import com.conasg.modernwarfare.core.gun.GunKind;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.function.Consumer;

/** Something for a gun, as it lies in a pocket. It goes on and comes off at a weapon bench. */
public final class AttachmentItem extends Item {

    private final Attachment attachment;

    public AttachmentItem(Properties properties, Attachment attachment) {
        super(properties.stacksTo(16));
        this.attachment = attachment;
    }

    /** The item of an attachment. The thermal camera is the one that drones and cameras take too. */
    public static Item of(Attachment attachment) {
        return switch (attachment) {
            case RED_DOT -> ModernWarfareRegistries.GUN_RED_DOT;
            case SCOPE -> ModernWarfareRegistries.GUN_SCOPE;
            case LONG_SCOPE -> ModernWarfareRegistries.GUN_LONG_SCOPE;
            case THERMAL_OPTICS -> ModernWarfareRegistries.MOD_THERMAL_OPTICS;
            case SUPPRESSOR -> ModernWarfareRegistries.GUN_SUPPRESSOR;
            default -> ModernWarfareRegistries.GUN_PARTS_ITEMS.get(attachment);
        };
    }

    @Override
    @SuppressWarnings("deprecation")
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("tooltip.modern_warfare.attachment." + attachment.shortId(), attachment.rounds()).withStyle(ChatFormatting.GRAY));
        MutableComponent guns = Component.empty();
        for (GunKind kind : GunKind.values()) {
            if (attachment.fits(kind)) {
                guns.append(guns.getSiblings().isEmpty() ? "" : ", ").append(Component.translatable("item.modern_warfare." + kind.id()));
            }
        }
        tooltip.accept(Component.translatable("tooltip.modern_warfare.attachment.fits", guns).withStyle(ChatFormatting.GOLD));
        tooltip.accept(Component.translatable("tooltip.modern_warfare.attachment.bench").withStyle(ChatFormatting.DARK_GRAY));
    }
}
