package com.conasg.modernwarfare.mc.registry;

import com.conasg.modernengineering.mc.industrial.EngineeringMaterials;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.overpressure.mc.api.OverpressureRadiation;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

import java.util.function.Function;

/**
 * Registers Modern Warfare's military-specific components &amp; weapons-grade nuclear fissile
 * materials, while aliasing civilian ores, base metals (Steel/Lead), shared sub-assemblies, and
 * civilian nuclear fuel-cycle intermediates cleanly from Modern Engineering
 * ({@link EngineeringMaterials}) so there is strictly one canonical item of each across the
 * ecosystem.
 */
public final class IndustrialMaterials {

    // --- Radiation Rates (µSv/h) ---
    public static final float URANIUM_ORE_USV_H = EngineeringMaterials.URANIUM_ORE_USV_H;
    public static final float CRUSHED_URANIUM_USV_H = EngineeringMaterials.CRUSHED_URANIUM_USV_H;
    public static final float YELLOWCAKE_USV_H = EngineeringMaterials.YELLOWCAKE_USV_H;
    public static final float UF6_CANISTER_USV_H = EngineeringMaterials.UF6_CANISTER_USV_H;
    public static final float LEU_USV_H = EngineeringMaterials.LEU_USV_H;
    public static final float DEPLETED_URANIUM_USV_H = EngineeringMaterials.DEPLETED_URANIUM_USV_H;
    public static final float ENRICHED_DUST_USV_H = 950.0f;       // hazardous in inventory / wooden chests
    public static final float ENRICHED_INGOT_USV_H = 2_400.0f;    // dangerous without CBRN / lead storage
    public static final float FISSILE_CORE_USV_H = 4_500.0f;      // critical hazard until encased in warhead

    // --- Civilian Ores & Storage Blocks (owned by Modern Engineering / flexcables) ---
    public static final Block LEAD_ORE = EngineeringMaterials.LEAD_ORE;
    public static final BlockItem LEAD_ORE_ITEM = EngineeringMaterials.LEAD_ORE_ITEM;
    public static final Block DEEPSLATE_LEAD_ORE = EngineeringMaterials.DEEPSLATE_LEAD_ORE;
    public static final BlockItem DEEPSLATE_LEAD_ORE_ITEM = EngineeringMaterials.DEEPSLATE_LEAD_ORE_ITEM;
    public static final Block URANIUM_ORE = EngineeringMaterials.URANIUM_ORE;
    public static final BlockItem URANIUM_ORE_ITEM = EngineeringMaterials.URANIUM_ORE_ITEM;
    public static final Block DEEPSLATE_URANIUM_ORE = EngineeringMaterials.DEEPSLATE_URANIUM_ORE;
    public static final BlockItem DEEPSLATE_URANIUM_ORE_ITEM = EngineeringMaterials.DEEPSLATE_URANIUM_ORE_ITEM;
    public static final Block LEAD_BLOCK = EngineeringMaterials.LEAD_BLOCK;
    public static final BlockItem LEAD_BLOCK_ITEM = EngineeringMaterials.LEAD_BLOCK_ITEM;
    public static final Block STEEL_BLOCK = EngineeringMaterials.STEEL_BLOCK;
    public static final BlockItem STEEL_BLOCK_ITEM = EngineeringMaterials.STEEL_BLOCK_ITEM;

    // --- Civilian Base Materials, Alloys & Shared Sub-Assemblies (owned by flexcables) ---
    public static final Item RAW_LEAD = EngineeringMaterials.RAW_LEAD;
    public static final Item LEAD_INGOT = EngineeringMaterials.LEAD_INGOT;
    public static final Item STEEL_COMPOUND = EngineeringMaterials.STEEL_COMPOUND;
    public static final Item STEEL_INGOT = EngineeringMaterials.STEEL_INGOT;
    public static final Item STEEL_PLATE = EngineeringMaterials.STEEL_PLATE;
    public static final Item LEAD_PLATE = EngineeringMaterials.LEAD_PLATE;
    public static final Item STEEL_CASING = EngineeringMaterials.STEEL_CASING;
    public static final Item CIRCUIT_BOARD = EngineeringMaterials.CIRCUIT_BOARD;
    public static final Item SERVO_ACTUATOR = EngineeringMaterials.SERVO_ACTUATOR;
    public static final Item OPTICAL_ASSEMBLY = EngineeringMaterials.OPTICAL_ASSEMBLY;
    public static final Item HIGH_SPEED_ROTOR = EngineeringMaterials.HIGH_SPEED_ROTOR;
    public static final Item PRESSURIZED_CANISTER = EngineeringMaterials.PRESSURIZED_CANISTER;

    // --- Civilian Nuclear Fuel-Cycle Intermediates (owned by flexcables) ---
    public static final Item CRUSHED_URANIUM = EngineeringMaterials.CRUSHED_URANIUM;
    public static final Item YELLOWCAKE_POWDER = EngineeringMaterials.YELLOWCAKE_POWDER;
    public static final Item URANIUM_GAS_CANISTER = EngineeringMaterials.URANIUM_GAS_CANISTER;
    public static final Item LOW_ENRICHED_URANIUM = EngineeringMaterials.LOW_ENRICHED_URANIUM;
    public static final Item DEPLETED_URANIUM_DUST = EngineeringMaterials.DEPLETED_URANIUM_DUST;

    // --- Military-Only Components (owned by Modern Warfare / ordnance) ---
    public static final Item SOLID_PROPELLANT = registerItem("solid_propellant", Item::new);
    public static final Item GUIDANCE_COMPUTER = registerItem("guidance_computer", Item::new);
    public static final Item ROCKET_MOTOR = registerItem("rocket_motor", Item::new);
    public static final Item WARHEAD_SHELL = registerItem("warhead_shell", Item::new);
    public static final Item CBRN_FABRIC = registerItem("cbrn_fabric", Item::new);

    // --- Weapons-Grade Nuclear Intermediates (owned by Modern Warfare / ordnance) ---
    public static final Item ENRICHED_URANIUM_DUST = registerRadItem("enriched_uranium_dust", ENRICHED_DUST_USV_H,
            "Refine in Induction Smelter -> Enriched Uranium Ingot", 64);
    public static final Item ENRICHED_URANIUM_INGOT = registerRadItem("enriched_uranium_ingot", ENRICHED_INGOT_USV_H,
            "Craft 4x with Iron & Lead Plates -> Fissile Core", 64);
    public static final Item FISSILE_CORE = registerRadItem("fissile_core", FISSILE_CORE_USV_H,
            "Combine with Warhead Shell & Lead Plates -> Nuclear Warhead", 4);

    private IndustrialMaterials() {}

    public static void register() {
        // Civilian ore worldgen & UF6 -> LEU radiation are registered by EngineeringMaterials.
        // Register weapons-grade radiation signatures owned by Modern Warfare:
        OverpressureRadiation.registerRadioactiveItem(ENRICHED_URANIUM_DUST, ENRICHED_DUST_USV_H);
        OverpressureRadiation.registerRadioactiveItem(ENRICHED_URANIUM_INGOT, ENRICHED_INGOT_USV_H);
        OverpressureRadiation.registerRadioactiveItem(FISSILE_CORE, FISSILE_CORE_USV_H);
    }

    private static <I extends Item> I registerItem(String name, Function<Item.Properties, I> factory) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, ModernWarfare.id(name));
        return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(new Item.Properties().setId(key)));
    }

    private static Item registerRadItem(String name, float rateUSvH, String hint, int maxStack) {
        return registerItem(name, props -> new EngineeringMaterials.RadioactiveMaterialItem(
                props.stacksTo(maxStack), rateUSvH, hint));
    }
}
