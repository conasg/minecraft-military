package com.conasg.modernwarfare.mc.uniform;

import com.conasg.modernwarfare.core.uniform.CamoPattern;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.equipment.Equippable;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.function.Consumer;

/** A helmet, body armour, trousers or boots. Each piece keeps its own camouflage. */
public class UniformItem extends Item {

    private final ArmorType type;

    private static final ArmorMaterial MATERIAL = new ArmorMaterial(
            30,
            Map.of(ArmorType.HELMET, 3, ArmorType.CHESTPLATE, 8, ArmorType.LEGGINGS, 5, ArmorType.BOOTS, 3, ArmorType.BODY, 8),
            12,
            SoundEvents.ARMOR_EQUIP_LEATHER,
            2.0f,
            0.0f,
            ItemTags.REPAIRS_IRON_ARMOR,
            ResourceKey.create(EquipmentAssets.ROOT_ID, ModernWarfare.id("uniform")));

    public UniformItem(Properties properties, ArmorType type) {
        this(properties, type, null);
    }

    /** @param view what somebody wearing it sees round the edge of the screen, or null */
    protected UniformItem(Properties properties, ArmorType type, @Nullable Identifier view) {
        super(looking(properties.humanoidArmor(MATERIAL, type).component(ModernWarfareRegistries.CAMO, CamoPattern.WOODLAND), type, view));
        this.type = type;
    }

    private static Properties looking(Properties properties, ArmorType type, @Nullable Identifier view) {
        return view == null ? properties : properties.component(DataComponents.EQUIPPABLE, Equippable.builder(type.getSlot())
                .setEquipSound(MATERIAL.equipSound()).setAsset(MATERIAL.assetId()).setCameraOverlay(view).build());
    }

    public static boolean isUniform(ItemStack stack) {
        return stack.getItem() instanceof UniformItem;
    }

    public static CamoPattern camoOf(ItemStack stack) {
        return stack.getOrDefault(ModernWarfareRegistries.CAMO, CamoPattern.WOODLAND);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("camo.modern_warfare." + camoOf(stack).id()).withStyle(ChatFormatting.GRAY));
        if (type == ArmorType.HELMET || type == ArmorType.CHESTPLATE) {
            tooltip.accept(Component.translatable("tooltip.modern_warfare.stops_bullets").withStyle(ChatFormatting.GRAY));
        }
    }
}
