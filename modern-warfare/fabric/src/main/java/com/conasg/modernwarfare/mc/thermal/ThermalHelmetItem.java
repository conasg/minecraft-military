package com.conasg.modernwarfare.mc.thermal;

import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.uniform.UniformItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.equipment.ArmorType;

import java.util.function.Consumer;

/**
 * The combat helmet with night vision goggles on it. Whether they are down before the eyes is kept in
 * {@link ModernWarfareRegistries#THERMAL_ACTIVE} on the helmet, so the game saves it and tells everybody near. How they get
 * there is up to each player's game.
 */
public final class ThermalHelmetItem extends UniformItem {

    public ThermalHelmetItem(Properties properties) {
        super(properties, ArmorType.HELMET);
    }

    public static boolean isThermalHelmet(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof ThermalHelmetItem;
    }

    public static boolean isWearingThermalHelmet(LivingEntity entity) {
        return entity != null && isThermalHelmet(entity.getItemBySlot(EquipmentSlot.HEAD));
    }

    public static boolean isFlippedDown(ItemStack stack) {
        if (!isThermalHelmet(stack)) {
            return false;
        }
        return Boolean.TRUE.equals(stack.get(ModernWarfareRegistries.THERMAL_ACTIVE));
    }

    public static void setFlippedDown(ItemStack stack, boolean active) {
        if (!isThermalHelmet(stack)) {
            return;
        }
        if (active) {
            stack.set(ModernWarfareRegistries.THERMAL_ACTIVE, Boolean.TRUE);
        } else {
            stack.remove(ModernWarfareRegistries.THERMAL_ACTIVE);
        }
    }

    public static boolean toggleFlippedDown(ItemStack stack) {
        boolean next = !isFlippedDown(stack);
        setFlippedDown(stack, next);
        return next;
    }

    /** True when the entity is wearing a Thermal Helmet with its goggles flipped down over the eyes. */
    public static boolean isThermalGogglesActive(LivingEntity entity) {
        return entity != null && isFlippedDown(entity.getItemBySlot(EquipmentSlot.HEAD));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, display, tooltip, flag);
        boolean down = isFlippedDown(stack);
        tooltip.accept(Component.translatable(down
                        ? "tooltip.modern_warfare.thermal_helmet.state_down"
                        : "tooltip.modern_warfare.thermal_helmet.state_up")
                .withStyle(down ? ChatFormatting.GOLD : ChatFormatting.GRAY));
        tooltip.accept(Component.translatable("tooltip.modern_warfare.thermal_helmet.desc")
                .withStyle(ChatFormatting.AQUA));
        tooltip.accept(Component.translatable("tooltip.modern_warfare.thermal_helmet.hint")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
