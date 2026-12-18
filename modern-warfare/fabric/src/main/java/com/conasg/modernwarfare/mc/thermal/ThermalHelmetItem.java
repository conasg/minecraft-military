package com.conasg.modernwarfare.mc.thermal;

import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Ballistic FAST tactical helmet equipped with articulated flip-down dual-tube LWIR thermal goggles.
 *
 * <p>The deployed/stowed state is stored directly in the {@link ModernWarfareRegistries#THERMAL_ACTIVE}
 * {@code DataComponent} on the worn helmet stack so Minecraft automatically persists it and syncs
 * the goggle visor position (down over eyes vs. flipped up on the helmet brow) to every nearby player.
 */
public final class ThermalHelmetItem extends Item {

    public static final ResourceKey<EquipmentAsset> ASSET =
            ResourceKey.create(EquipmentAssets.ROOT_ID, ModernWarfare.id("thermal_helmet"));

    public static final ArmorMaterial MATERIAL = new ArmorMaterial(
            28,
            createDefense(),
            12,
            SoundEvents.ARMOR_EQUIP_IRON,
            1.0f,
            0.0f,
            ItemTags.REPAIRS_IRON_ARMOR,
            ASSET
    );

    public ThermalHelmetItem(Properties properties) {
        super(properties.humanoidArmor(MATERIAL, ArmorType.HELMET));
    }

    private static Map<ArmorType, Integer> createDefense() {
        Map<ArmorType, Integer> map = new EnumMap<>(ArmorType.class);
        map.put(ArmorType.BOOTS, 2);
        map.put(ArmorType.LEGGINGS, 5);
        map.put(ArmorType.CHESTPLATE, 6);
        map.put(ArmorType.HELMET, 3);
        map.put(ArmorType.BODY, 5);
        return map;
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
