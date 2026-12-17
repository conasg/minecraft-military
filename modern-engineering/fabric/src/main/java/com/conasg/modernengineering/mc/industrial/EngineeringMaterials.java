package com.conasg.modernengineering.mc.industrial;

import com.conasg.modernengineering.api.industrial.IndustrialRecipes;
import com.conasg.modernengineering.mc.ModernEngineering;
import com.conasg.overpressure.mc.api.OverpressureRadiation;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.material.MapColor;

import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Canonical single-source-of-truth industrial ores, base alloys (Steel &amp; Lead), shared
 * mechanical/electronic sub-assemblies, civilian nuclear fuel-cycle intermediates (UF6 -> LEU),
 * Overpressure radiation signatures, and terrain-mod-safe Overworld ore worldgen owned by
 * Modern Engineering ({@code flexcables}).
 */
public final class EngineeringMaterials {

    // --- Radiation Rates (µSv/h) ---
    public static final float URANIUM_ORE_USV_H = 35.0f;
    public static final float CRUSHED_URANIUM_USV_H = 60.0f;
    public static final float YELLOWCAKE_USV_H = 140.0f;
    public static final float UF6_CANISTER_USV_H = 320.0f;
    public static final float LEU_USV_H = 540.0f;
    public static final float DEPLETED_URANIUM_USV_H = 25.0f;

    // --- Placed Feature Keys (Worldgen) ---
    public static final ResourceKey<PlacedFeature> ORE_LEAD_PLACED =
            ResourceKey.create(Registries.PLACED_FEATURE, ModernEngineering.id("ore_lead"));
    public static final ResourceKey<PlacedFeature> ORE_LEAD_KARST_PLACED =
            ResourceKey.create(Registries.PLACED_FEATURE, ModernEngineering.id("ore_lead_karst"));
    public static final ResourceKey<PlacedFeature> ORE_URANIUM_BASELINE_PLACED =
            ResourceKey.create(Registries.PLACED_FEATURE, ModernEngineering.id("ore_uranium_baseline"));
    public static final ResourceKey<PlacedFeature> ORE_URANIUM_HOTSPOT_PLACED =
            ResourceKey.create(Registries.PLACED_FEATURE, ModernEngineering.id("ore_uranium_hotspot"));

    // --- Ores & Metal Storage Blocks ---
    public static final Block LEAD_ORE = registerBlock("lead_ore",
            props -> new DropExperienceBlock(UniformInt.of(0, 2),
                    props.mapColor(MapColor.STONE).requiresCorrectToolForDrops().strength(3.0f, 3.0f).sound(SoundType.STONE)));
    public static final BlockItem LEAD_ORE_ITEM = registerBlockItem("lead_ore", LEAD_ORE);

    public static final Block DEEPSLATE_LEAD_ORE = registerBlock("deepslate_lead_ore",
            props -> new DropExperienceBlock(UniformInt.of(0, 2),
                    props.mapColor(MapColor.DEEPSLATE).requiresCorrectToolForDrops().strength(4.5f, 3.0f).sound(SoundType.DEEPSLATE)));
    public static final BlockItem DEEPSLATE_LEAD_ORE_ITEM = registerBlockItem("deepslate_lead_ore", DEEPSLATE_LEAD_ORE);

    public static final Block URANIUM_ORE = registerBlock("uranium_ore",
            props -> new DropExperienceBlock(UniformInt.of(2, 5),
                    props.mapColor(MapColor.TERRACOTTA_LIGHT_GRAY).requiresCorrectToolForDrops().strength(4.0f, 4.0f).sound(SoundType.STONE)));
    public static final BlockItem URANIUM_ORE_ITEM = registerBlockItem("uranium_ore", URANIUM_ORE);

    public static final Block DEEPSLATE_URANIUM_ORE = registerBlock("deepslate_uranium_ore",
            props -> new DropExperienceBlock(UniformInt.of(2, 5),
                    props.mapColor(MapColor.DEEPSLATE).requiresCorrectToolForDrops().strength(5.5f, 4.5f).sound(SoundType.DEEPSLATE)));
    public static final BlockItem DEEPSLATE_URANIUM_ORE_ITEM = registerBlockItem("deepslate_uranium_ore", DEEPSLATE_URANIUM_ORE);

    public static final Block LEAD_BLOCK = registerBlock("lead_block",
            props -> new Block(props.mapColor(MapColor.COLOR_BLUE).requiresCorrectToolForDrops().strength(5.0f, 6.0f).sound(SoundType.METAL)));
    public static final BlockItem LEAD_BLOCK_ITEM = registerBlockItem("lead_block", LEAD_BLOCK);

    public static final Block STEEL_BLOCK = registerBlock("steel_block",
            props -> new Block(props.mapColor(MapColor.METAL).requiresCorrectToolForDrops().strength(5.5f, 8.0f).sound(SoundType.METAL)));
    public static final BlockItem STEEL_BLOCK_ITEM = registerBlockItem("steel_block", STEEL_BLOCK);

    // --- Base Metals & Alloys ---
    public static final Item RAW_LEAD = registerItem("raw_lead", Item::new);
    public static final Item LEAD_INGOT = registerItem("lead_ingot", Item::new);
    public static final Item STEEL_COMPOUND = registerItem("steel_compound", Item::new);
    public static final Item STEEL_INGOT = registerItem("steel_ingot", Item::new);
    public static final Item STEEL_PLATE = registerItem("steel_plate", Item::new);
    public static final Item LEAD_PLATE = registerItem("lead_plate", Item::new);

    // --- Shared Mechanical & Electronic Sub-Assemblies ---
    public static final Item STEEL_CASING = registerItem("steel_casing", Item::new);
    public static final Item CIRCUIT_BOARD = registerItem("circuit_board", Item::new);
    public static final Item SERVO_ACTUATOR = registerItem("servo_actuator", Item::new);
    public static final Item OPTICAL_ASSEMBLY = registerItem("optical_assembly", Item::new);
    public static final Item HIGH_SPEED_ROTOR = registerItem("high_speed_rotor", Item::new);
    public static final Item PRESSURIZED_CANISTER = registerItem("pressurized_canister", Item::new);

    // --- Civilian Nuclear Fuel-Cycle Intermediates ---
    public static final Item CRUSHED_URANIUM = registerRadItem("crushed_uranium", CRUSHED_URANIUM_USV_H,
            "Wash in Chemical Mixer (with Water) -> Yellowcake Powder", 64);
    public static final Item YELLOWCAKE_POWDER = registerRadItem("yellowcake_powder", YELLOWCAKE_USV_H,
            "Refine in Induction Smelter -> Uranium Gas Canister (UF6)", 64);
    public static final Item URANIUM_GAS_CANISTER = registerRadItem("uranium_gas_canister", UF6_CANISTER_USV_H,
            "Centrifuge Pass 1 (4x UF6) -> Low-Enriched Uranium (LEU) + DU", 16);
    public static final Item LOW_ENRICHED_URANIUM = registerRadItem("low_enriched_uranium", LEU_USV_H,
            "Reactor-grade fuel (SMR) — or re-feed 4x into Centrifuge if Modern Warfare is installed", 64);
    public static final Item DEPLETED_URANIUM_DUST = registerRadItem("depleted_uranium_dust", DEPLETED_URANIUM_USV_H,
            "Dense shielding & kinetic byproduct from uranium enrichment", 64);

    private EngineeringMaterials() {
    }

    public static void register() {
        // 1. Register Overpressure radiation signatures for Uranium Ore & civilian fuel cycle
        OverpressureRadiation.registerInherentBlock(URANIUM_ORE, URANIUM_ORE_USV_H);
        OverpressureRadiation.registerInherentBlock(DEEPSLATE_URANIUM_ORE, URANIUM_ORE_USV_H);
        OverpressureRadiation.registerRadioactiveItem(URANIUM_ORE_ITEM, URANIUM_ORE_USV_H);
        OverpressureRadiation.registerRadioactiveItem(DEEPSLATE_URANIUM_ORE_ITEM, URANIUM_ORE_USV_H);
        OverpressureRadiation.registerRadioactiveItem(CRUSHED_URANIUM, CRUSHED_URANIUM_USV_H);
        OverpressureRadiation.registerRadioactiveItem(YELLOWCAKE_POWDER, YELLOWCAKE_USV_H);
        OverpressureRadiation.registerRadioactiveItem(URANIUM_GAS_CANISTER, UF6_CANISTER_USV_H);
        OverpressureRadiation.registerRadioactiveItem(LOW_ENRICHED_URANIUM, LEU_USV_H);
        OverpressureRadiation.registerRadioactiveItem(DEPLETED_URANIUM_DUST, DEPLETED_URANIUM_USV_H);

        // 2. Register civilian industrial processing recipes (Crusher, Mixer, Smelter, Centrifuge Pass 1)
        IndustrialRecipes.registerCrusher(URANIUM_ORE_ITEM, CRUSHED_URANIUM, 2, 100);
        IndustrialRecipes.registerCrusher(DEEPSLATE_URANIUM_ORE_ITEM, CRUSHED_URANIUM, 2, 100);
        IndustrialRecipes.registerCrusher(LEAD_ORE_ITEM, RAW_LEAD, 2, 80);
        IndustrialRecipes.registerCrusher(DEEPSLATE_LEAD_ORE_ITEM, RAW_LEAD, 2, 80);
        IndustrialRecipes.registerCrusher(STEEL_INGOT, STEEL_PLATE, 1, 60);
        IndustrialRecipes.registerCrusher(LEAD_INGOT, LEAD_PLATE, 1, 60);

        IndustrialRecipes.registerMixer(CRUSHED_URANIUM, 2, 250, YELLOWCAKE_POWDER, 1, 120);

        IndustrialRecipes.registerSmelter(YELLOWCAKE_POWDER, URANIUM_GAS_CANISTER, 1, 100);
        IndustrialRecipes.registerSmelter(STEEL_COMPOUND, STEEL_INGOT, 1, 80);
        IndustrialRecipes.registerSmelter(RAW_LEAD, LEAD_INGOT, 1, 60);

        // Centrifuge Pass 1 (Civilian Reactor-Grade LEU): ~12x faster than weapons-grade Pass 2
        IndustrialRecipes.registerCentrifuge(
                URANIUM_GAS_CANISTER, GasCentrifugeBlockEntity.INPUT_BATCH,
                LOW_ENRICHED_URANIUM, 2,
                DEPLETED_URANIUM_DUST, 2,
                () -> Math.max(10, IndustrialRecipes.centrifugeBaseCycleTicks() / 12),
                GasCentrifugeBlockEntity.LEU_RADIATION_USV_H,
                "LEU");

        // 3. Register terrain-mod-safe Overworld ore worldgen
        BiomeModifications.addFeature(
                BiomeSelectors.foundInOverworld(),
                GenerationStep.Decoration.UNDERGROUND_ORES,
                ORE_LEAD_PLACED);
        BiomeModifications.addFeature(
                BiomeSelectors.includeByKey(Biomes.DRIPSTONE_CAVES, Biomes.STONY_SHORE)
                        .or(BiomeSelectors.tag(BiomeTags.IS_HILL)),
                GenerationStep.Decoration.UNDERGROUND_ORES,
                ORE_LEAD_KARST_PLACED);

        BiomeModifications.addFeature(
                BiomeSelectors.foundInOverworld(),
                GenerationStep.Decoration.UNDERGROUND_ORES,
                ORE_URANIUM_BASELINE_PLACED);
        BiomeModifications.addFeature(
                BiomeSelectors.tag(BiomeTags.IS_BADLANDS)
                        .or(BiomeSelectors.tag(BiomeTags.IS_MOUNTAIN))
                        .or(BiomeSelectors.includeByKey(Biomes.STONY_PEAKS, Biomes.JAGGED_PEAKS, Biomes.WINDSWEPT_HILLS)),
                GenerationStep.Decoration.UNDERGROUND_ORES,
                ORE_URANIUM_HOTSPOT_PLACED);
    }

    private static <B extends Block> B registerBlock(String name, Function<BlockBehaviour.Properties, B> factory) {
        ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, ModernEngineering.id(name));
        return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(BlockBehaviour.Properties.of().setId(key)));
    }

    private static BlockItem registerBlockItem(String name, Block block) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, ModernEngineering.id(name));
        return Registry.register(BuiltInRegistries.ITEM, key,
                new BlockItem(block, new Item.Properties().setId(key).useBlockDescriptionPrefix()));
    }

    private static <I extends Item> I registerItem(String name, Function<Item.Properties, I> factory) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, ModernEngineering.id(name));
        return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(new Item.Properties().setId(key)));
    }

    private static Item registerRadItem(String name, float rateUSvH, String hint, int maxStack) {
        return registerItem(name, props -> new RadioactiveMaterialItem(props.stacksTo(maxStack), rateUSvH, hint));
    }

    /** Shared radioactive material item with live Overpressure hazard tooltip. */
    public static final class RadioactiveMaterialItem extends Item {
        private final float rateUSvH;
        private final String hint;

        public RadioactiveMaterialItem(Properties properties, float rateUSvH, String hint) {
            super(properties);
            this.rateUSvH = rateUSvH;
            this.hint = hint;
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                    Consumer<Component> tooltip, TooltipFlag flag) {
            boolean dangerous = rateUSvH >= OverpressureRadiation.DAMAGE_THRESHOLD_USV_H;
            ChatFormatting col = rateUSvH >= 2_000.0f ? ChatFormatting.RED
                    : (dangerous ? ChatFormatting.GOLD : ChatFormatting.YELLOW);
            tooltip.accept(Component.literal("Radioactive: " + OverpressureRadiation.formatDoseRate(rateUSvH))
                    .withStyle(col));
            if (dangerous) {
                tooltip.accept(Component.literal("HAZARD: Wear CBRN suit & store in Lead Chest / Waste Barrel!")
                        .withStyle(ChatFormatting.DARK_RED));
            }
            tooltip.accept(Component.literal(hint).withStyle(ChatFormatting.GRAY));
        }
    }
}
