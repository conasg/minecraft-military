package com.conasg.modernwarfare.mc.industrial;

import com.conasg.modernengineering.api.industrial.IndustrialRecipes;
import com.conasg.modernengineering.mc.ModernEngineeringRegistries;
import com.conasg.modernengineering.mc.industrial.EngineeringMaterials;
import com.conasg.modernengineering.mc.industrial.GasCentrifugeBlockEntity;
import com.conasg.modernengineering.mc.industrial.IndustrialMachineBlock;
import com.conasg.modernengineering.mc.industrial.ShieldedContainerBlock;
import com.conasg.modernengineering.mc.industrial.ShieldedContainerBlockEntity;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareConfig;
import com.conasg.modernwarfare.mc.registry.IndustrialMaterials;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.level.block.entity.BlockEntityType;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Registers Modern Warfare's Military Camo CBRN armor and plugs warfare-specific processing
 * recipes (Solid Propellant, HEU Pass 2 in the shared Gas Centrifuge, and Enriched Uranium Ingot
 * smelting) into Modern Engineering's {@link IndustrialRecipes} API.
 *
 * <p>The Gas Centrifuge, Lead-Lined Chest, and Nuclear Waste Barrel themselves are owned by Modern
 * Engineering ({@link ModernEngineeringRegistries}) and aliased here for compatibility.
 */
public final class IndustrialMachines {

    // --- Shared Dual-Use Machines & Shielded Storage (owned by Modern Engineering / flexcables) ---
    public static final IndustrialMachineBlock GAS_CENTRIFUGE = ModernEngineeringRegistries.GAS_CENTRIFUGE;
    public static final BlockItem GAS_CENTRIFUGE_ITEM = ModernEngineeringRegistries.GAS_CENTRIFUGE_ITEM;
    public static final BlockEntityType<GasCentrifugeBlockEntity> GAS_CENTRIFUGE_BE =
            ModernEngineeringRegistries.GAS_CENTRIFUGE_BE;

    public static final ShieldedContainerBlock LEAD_CHEST = ModernEngineeringRegistries.LEAD_CHEST;
    public static final BlockItem LEAD_CHEST_ITEM = ModernEngineeringRegistries.LEAD_CHEST_ITEM;
    public static final BlockEntityType<ShieldedContainerBlockEntity> LEAD_CHEST_BE =
            ModernEngineeringRegistries.LEAD_CHEST_BE;

    public static final ShieldedContainerBlock WASTE_BARREL = ModernEngineeringRegistries.WASTE_BARREL;
    public static final BlockItem WASTE_BARREL_ITEM = ModernEngineeringRegistries.WASTE_BARREL_ITEM;
    public static final BlockEntityType<ShieldedContainerBlockEntity> WASTE_BARREL_BE =
            ModernEngineeringRegistries.WASTE_BARREL_BE;

    // --- Military Camo CBRN Armor Set (#overpressure:radiation_protective) ---
    public static final ResourceKey<EquipmentAsset> CAMO_CBRN_ASSET =
            ResourceKey.create(EquipmentAssets.ROOT_ID, ModernWarfare.id("camo_cbrn"));

    public static final ArmorMaterial CAMO_CBRN_MATERIAL = new ArmorMaterial(
            26,
            createCamoCbrnDefense(),
            12,
            SoundEvents.ARMOR_EQUIP_IRON,
            1.0f,
            0.0f,
            ItemTags.REPAIRS_IRON_ARMOR,
            CAMO_CBRN_ASSET
    );

    public static final Item CAMO_CBRN_HELMET = registerCbrnArmor("camo_cbrn_helmet", ArmorType.HELMET);
    public static final Item CAMO_CBRN_CHESTPLATE = registerCbrnArmor("camo_cbrn_chestplate", ArmorType.CHESTPLATE);
    public static final Item CAMO_CBRN_LEGGINGS = registerCbrnArmor("camo_cbrn_leggings", ArmorType.LEGGINGS);
    public static final Item CAMO_CBRN_BOOTS = registerCbrnArmor("camo_cbrn_boots", ArmorType.BOOTS);

    private IndustrialMachines() {
    }

    public static void register() {
        // Sync Modern Warfare's centrifuge cycle-time / power-requirement config hooks with the
        // shared Gas Centrifuge owned by Modern Engineering.
        IndustrialRecipes.setCentrifugeBaseCycleTicksSupplier(ModernWarfareConfig::centrifugeCycleTicks);
        IndustrialRecipes.setCentrifugePowerRequiredSupplier(ModernWarfareConfig::requirePower);

        // Plug Modern Warfare's military-only recipes into Modern Engineering's machines:
        IndustrialRecipes.registerMixer(Items.GUNPOWDER, 2, 100, IndustrialMaterials.SOLID_PROPELLANT, 2, 80);
        IndustrialRecipes.registerSmelter(IndustrialMaterials.ENRICHED_URANIUM_DUST,
                IndustrialMaterials.ENRICHED_URANIUM_INGOT, 1, 120);

        // Centrifuge Pass 2 (Weapons-Grade HEU): 4x LEU -> 1x Enriched Uranium Dust + 3x DU
        IndustrialRecipes.registerCentrifuge(
                EngineeringMaterials.LOW_ENRICHED_URANIUM, GasCentrifugeBlockEntity.INPUT_BATCH,
                IndustrialMaterials.ENRICHED_URANIUM_DUST, 1,
                EngineeringMaterials.DEPLETED_URANIUM_DUST, 3,
                ModernWarfareConfig::centrifugeCycleTicks,
                GasCentrifugeBlockEntity.ACTIVE_RADIATION_USV_H,
                "HEU");
    }

    private static Map<ArmorType, Integer> createCamoCbrnDefense() {
        Map<ArmorType, Integer> m = new EnumMap<>(ArmorType.class);
        m.put(ArmorType.BOOTS, 3);
        m.put(ArmorType.LEGGINGS, 5);
        m.put(ArmorType.CHESTPLATE, 6);
        m.put(ArmorType.HELMET, 3);
        m.put(ArmorType.BODY, 5);
        return m;
    }

    private static Item registerCbrnArmor(String name, ArmorType armorType) {
        return registerItem(name, props -> new Item(props.humanoidArmor(CAMO_CBRN_MATERIAL, armorType)) {
            @Override
            public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                        Consumer<Component> tooltip, TooltipFlag flag) {
                tooltip.accept(Component.literal("CBRN Protective (21% per piece · 84% full suit)")
                        .withStyle(ChatFormatting.GREEN));
                tooltip.accept(Component.literal("Shields against radiation exposure and toxic chemical plumes")
                        .withStyle(ChatFormatting.GRAY));
            }
        });
    }

    private static <I extends Item> I registerItem(String name, Function<Item.Properties, I> factory) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, ModernWarfare.id(name));
        return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(new Item.Properties().setId(key)));
    }
}
