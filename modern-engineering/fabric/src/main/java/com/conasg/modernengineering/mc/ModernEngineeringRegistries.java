package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.core.CableTension;
import com.conasg.modernengineering.core.CableType;
import com.conasg.modernengineering.core.Diesel;
import com.conasg.modernengineering.mc.industrial.CrusherBlockEntity;
import com.conasg.modernengineering.mc.industrial.EngineeringMaterials;
import com.conasg.modernengineering.mc.industrial.GasCentrifugeBlockEntity;
import com.conasg.modernengineering.mc.industrial.IndustrialMachineBlock;
import com.conasg.modernengineering.mc.industrial.IndustrialMachineMenu;
import com.conasg.modernengineering.mc.industrial.MixerBlockEntity;
import com.conasg.modernengineering.mc.industrial.RefineryBlockEntity;
import com.conasg.modernengineering.mc.industrial.ShieldedContainerBlock;
import com.conasg.modernengineering.mc.industrial.ShieldedContainerBlockEntity;
import com.conasg.modernengineering.mc.industrial.SmelterBlockEntity;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import team.reborn.energy.api.EnergyStorage;

import java.util.function.Consumer;
import java.util.function.Function;

/** All Fabric 26.3 registry entries & EnergyStorage bindings for Flexible Cables. */
public final class ModernEngineeringRegistries {

    private ModernEngineeringRegistries() {
    }

    // --- Data Components ---

    public static final DataComponentType<CableAnchorData> CABLE_ANCHOR =
            registerDataComponent("cable_anchor", CableAnchorData.CODEC, CableAnchorData.STREAM_CODEC);

    public static final DataComponentType<CableTension> CABLE_TENSION =
            registerDataComponent(
                    "cable_tension",
                    Codec.STRING.xmap(CableTension::byId, CableTension::id),
                    ByteBufCodecs.STRING_UTF8.map(CableTension::byId, CableTension::id)
            );

    public static final DataComponentType<String> TESTER_MODE =
            registerDataComponent("tester_mode", Codec.STRING, ByteBufCodecs.STRING_UTF8);

    public static final DataComponentType<ConfiguratorProfile> CONFIGURATOR_PROFILE =
            registerDataComponent("configurator_profile", ConfiguratorProfile.CODEC, ConfiguratorProfile.STREAM_CODEC);

    /** What is in a jerrycan. An empty one has none. */
    public static final DataComponentType<Integer> DIESEL_LITRES =
            registerDataComponent("diesel_litres", Codec.INT, ByteBufCodecs.VAR_INT);

    // --- Routing & Switching Blocks ---

    public static final InsulatorBlock CABLE_INSULATOR =
            registerBlock("cable_insulator", props -> new InsulatorBlock(
                    props.strength(1.5f, 3.0f).sound(SoundType.STONE).noOcclusion()));
    public static final BlockItem CABLE_INSULATOR_ITEM = registerBlockItem("cable_insulator", CABLE_INSULATOR);

    public static final JunctionHubBlock JUNCTION_HUB =
            registerBlock("junction_hub", props -> new JunctionHubBlock(
                    props.strength(2.0f, 4.0f).sound(SoundType.METAL).noOcclusion()));
    public static final BlockItem JUNCTION_HUB_ITEM = registerBlockItem("junction_hub", JUNCTION_HUB);

    public static final ConduitGlandBlock CONDUIT_GLAND =
            registerBlock("conduit_gland", props -> new ConduitGlandBlock(
                    props.strength(3.5f, 6.0f).sound(SoundType.METAL)));
    public static final BlockItem CONDUIT_GLAND_ITEM = registerBlockItem("conduit_gland", CONDUIT_GLAND);

    public static final CableRackBlock CABLE_RACK =
            registerBlock("cable_rack", props -> new CableRackBlock(
                    props.strength(1.5f, 3.0f).sound(SoundType.METAL).noOcclusion()));
    public static final BlockItem CABLE_RACK_ITEM = registerBlockItem("cable_rack", CABLE_RACK);

    public static final BreakerPanelBlock BREAKER_PANEL =
            registerBlock("breaker_panel", props -> new BreakerPanelBlock(
                    props.strength(2.5f, 4.5f).sound(SoundType.METAL).noOcclusion()));
    public static final BlockItem BREAKER_PANEL_ITEM = registerBlockItem("breaker_panel", BREAKER_PANEL);

    public static final PoleTransformerBlock POLE_TRANSFORMER =
            registerBlock("pole_transformer", props -> new PoleTransformerBlock(
                    props.mapColor(MapColor.METAL).strength(3.0f, 5.0f).sound(SoundType.METAL).noOcclusion()));
    public static final BlockItem POLE_TRANSFORMER_ITEM = registerTooltipBlockItem("pole_transformer", POLE_TRANSFORMER,
            "Pole-mounted distribution transformer hub for overhead city powerlines",
            "Supports up to 12 cables · Auto-drapes aerial catenary spans");

    public static final SubstationTransformerBlock SUBSTATION_TRANSFORMER =
            registerBlock("substation_transformer", props -> new SubstationTransformerBlock(
                    props.mapColor(MapColor.METAL).strength(4.5f, 7.0f).sound(SoundType.METAL).noOcclusion()));
    public static final BlockItem SUBSTATION_TRANSFORMER_ITEM = registerTooltipBlockItem("substation_transformer", SUBSTATION_TRANSFORMER,
            "Heavy finned substation transformer hub for power stations & city districts",
            "Supports up to 12 cables · 4 top HV/LV ceramic bushings");

    // --- Modular Industrial Structural & Substation Aesthetic Blocks ---

    public static final Block INDUSTRIAL_CASING =
            registerBlock("industrial_casing", props -> new Block(
                    props.mapColor(MapColor.METAL).requiresCorrectToolForDrops().strength(4.0f, 9.0f).sound(SoundType.METAL)));
    public static final BlockItem INDUSTRIAL_CASING_ITEM = registerTooltipBlockItem("industrial_casing", INDUSTRIAL_CASING,
            "Heavy riveted steel hull plate for modular transformers, tanks & machinery",
            "Pair with Cooling Radiators, Pressurized Drums & HV Bushings");

    public static final CoolingRadiatorBlock COOLING_RADIATOR =
            registerBlock("cooling_radiator", props -> new CoolingRadiatorBlock(
                    props.mapColor(MapColor.METAL).requiresCorrectToolForDrops().strength(3.0f, 6.0f).sound(SoundType.METAL).noOcclusion()));
    public static final BlockItem COOLING_RADIATOR_ITEM = registerTooltipBlockItem("cooling_radiator", COOLING_RADIATOR,
            "Finned oil/air cooling bank for multi-block transformers, chillers & reactor halls",
            "Mounts flush against casings with outward cooling fins");

    public static final RotatedPillarBlock INDUSTRIAL_DRUM =
            registerBlock("industrial_drum", props -> new RotatedPillarBlock(
                    props.mapColor(MapColor.METAL).requiresCorrectToolForDrops().strength(3.5f, 7.0f).sound(SoundType.METAL).noOcclusion()));
    public static final BlockItem INDUSTRIAL_DRUM_ITEM = registerTooltipBlockItem("industrial_drum", INDUSTRIAL_DRUM,
            "Cylindrical steel conservator / pressure tank (horizontal or vertical)",
            "Ideal atop large substation transformers or chained as industrial tanks");

    public static final HvBushingBlock HV_BUSHING =
            registerBlock("hv_bushing", props -> new HvBushingBlock(
                    props.mapColor(MapColor.TERRACOTTA_ORANGE).requiresCorrectToolForDrops().strength(2.5f, 5.0f).sound(SoundType.METAL).noOcclusion()));
    public static final BlockItem HV_BUSHING_ITEM = registerTooltipBlockItem("hv_bushing", HV_BUSHING,
            "Tall 6-way porcelain high-voltage insulator stack with live copper terminal lug",
            "Accepts overhead catenary cables · Link internally with Wiring Tool");

    public static final SteelTrussBlock STEEL_TRUSS =
            registerBlock("steel_truss", props -> new SteelTrussBlock(
                    props.mapColor(MapColor.METAL).requiresCorrectToolForDrops().strength(3.0f, 7.0f).sound(SoundType.METAL).noOcclusion()));
    public static final BlockItem STEEL_TRUSS_ITEM = registerTooltipBlockItem("steel_truss", STEEL_TRUSS,
            "Open cross-braced structural steel girder for substation gantries & towers",
            "Climbable like a ladder · Seamlessly merges into hollow multi-block gantries");

    public static final SteelTrussColumnBlock STEEL_TRUSS_COLUMN =
            registerBlock("steel_truss_column", props -> new SteelTrussColumnBlock(
                    props.mapColor(MapColor.METAL).requiresCorrectToolForDrops().strength(3.0f, 7.0f).sound(SoundType.METAL).noOcclusion()));
    public static final BlockItem STEEL_TRUSS_COLUMN_ITEM = registerTooltipBlockItem("steel_truss_column", STEEL_TRUSS_COLUMN,
            "Narrow wall-width 8x16x8 steel lattice column (vertical or horizontal beam)",
            "Climbable like a ladder · Ideal for utility pylons, antenna masts & cross-arms");

    public static final IndustrialFacadeBlock INDUSTRIAL_VENT =
            registerBlock("industrial_vent", props -> new IndustrialFacadeBlock(
                    props.mapColor(MapColor.METAL).requiresCorrectToolForDrops().strength(3.5f, 7.0f).sound(SoundType.METAL)));
    public static final BlockItem INDUSTRIAL_VENT_ITEM = registerTooltipBlockItem("industrial_vent", INDUSTRIAL_VENT,
            "Louvered industrial exhaust/intake grille for generator rooms & bunkers",
            "Matches Industrial Steel Casing for seamless machinery facades");

    public static final SteelCatwalkBlock STEEL_CATWALK =
            registerBlock("steel_catwalk", props -> new SteelCatwalkBlock(
                    props.mapColor(MapColor.METAL).requiresCorrectToolForDrops().strength(2.5f, 6.0f).sound(SoundType.METAL).noOcclusion()));
    public static final BlockItem STEEL_CATWALK_ITEM = registerTooltipBlockItem("steel_catwalk", STEEL_CATWALK,
            "Perforated industrial steel grating walkway deck (top or bottom half)",
            "Span machinery bays, substation decks & reactor galleries");

    public static final Block HAZARD_CASING =
            registerBlock("hazard_casing", props -> new Block(
                    props.mapColor(MapColor.COLOR_YELLOW).requiresCorrectToolForDrops().strength(4.0f, 9.0f).sound(SoundType.METAL)));
    public static final BlockItem HAZARD_CASING_ITEM = registerTooltipBlockItem("hazard_casing", HAZARD_CASING,
            "Steel safety-stripe hazard block for high-voltage bays, blast doors & docks",
            "Industrial caution trim matching Modern Engineering machinery");

    // --- Hardened Bunker Suite: Reinforced Concrete (Obsidian Hardness & Blast Resistance) ---

    public static final Block REINFORCED_CONCRETE =
            registerBlock("reinforced_concrete", props -> new Block(
                    props.mapColor(MapColor.STONE).requiresCorrectToolForDrops().strength(50.0f, 1200.0f).sound(SoundType.STONE)));
    public static final BlockItem REINFORCED_CONCRETE_ITEM = registerTooltipBlockItem("reinforced_concrete", REINFORCED_CONCRETE,
            "Steel-rebar bunker concrete · Obsidian mining hardness & blast resistance",
            "Stops standard Bunker Busters · Requires DU Bunker Buster or Diamond Pickaxe");

    public static final SlabBlock REINFORCED_CONCRETE_SLAB =
            registerBlock("reinforced_concrete_slab", props -> new SlabBlock(
                    props.mapColor(MapColor.STONE).requiresCorrectToolForDrops().strength(50.0f, 1200.0f).sound(SoundType.STONE)));
    public static final BlockItem REINFORCED_CONCRETE_SLAB_ITEM = registerBlockItem("reinforced_concrete_slab", REINFORCED_CONCRETE_SLAB);

    public static final ReinforcedStairBlock REINFORCED_CONCRETE_STAIRS =
            registerBlock("reinforced_concrete_stairs", props -> new ReinforcedStairBlock(
                    REINFORCED_CONCRETE.defaultBlockState(),
                    props.mapColor(MapColor.STONE).requiresCorrectToolForDrops().strength(50.0f, 1200.0f).sound(SoundType.STONE)));
    public static final BlockItem REINFORCED_CONCRETE_STAIRS_ITEM = registerBlockItem("reinforced_concrete_stairs", REINFORCED_CONCRETE_STAIRS);

    public static final WallBlock REINFORCED_CONCRETE_WALL =
            registerBlock("reinforced_concrete_wall", props -> new WallBlock(
                    props.mapColor(MapColor.STONE).requiresCorrectToolForDrops().strength(50.0f, 1200.0f).sound(SoundType.STONE)));
    public static final BlockItem REINFORCED_CONCRETE_WALL_ITEM = registerBlockItem("reinforced_concrete_wall", REINFORCED_CONCRETE_WALL);

    public static final FenceBlock REINFORCED_CONCRETE_FENCE =
            registerBlock("reinforced_concrete_fence", props -> new FenceBlock(
                    props.mapColor(MapColor.STONE).requiresCorrectToolForDrops().strength(50.0f, 1200.0f).sound(SoundType.STONE)));
    public static final BlockItem REINFORCED_CONCRETE_FENCE_ITEM = registerBlockItem("reinforced_concrete_fence", REINFORCED_CONCRETE_FENCE);

    public static final ConnectedPillarBlock REINFORCED_CONCRETE_PILLAR =
            registerBlock("reinforced_concrete_pillar", props -> new ConnectedPillarBlock(
                    props.mapColor(MapColor.STONE).requiresCorrectToolForDrops().strength(50.0f, 1200.0f).sound(SoundType.STONE)));
    public static final BlockItem REINFORCED_CONCRETE_PILLAR_ITEM = registerBlockItem("reinforced_concrete_pillar", REINFORCED_CONCRETE_PILLAR);

    public static final ReinforcedConcreteBarrierBlock REINFORCED_CONCRETE_BARRIER =
            registerBlock("reinforced_concrete_barrier", props -> new ReinforcedConcreteBarrierBlock(
                    props.mapColor(MapColor.STONE).requiresCorrectToolForDrops().strength(50.0f, 1200.0f).sound(SoundType.STONE).noOcclusion()));
    public static final BlockItem REINFORCED_CONCRETE_BARRIER_ITEM = registerTooltipBlockItem("reinforced_concrete_barrier", REINFORCED_CONCRETE_BARRIER,
            "Heavy sloped concrete Jersey / blast perimeter barrier",
            "Obsidian-grade bunker hardness & explosion resistance");

    // --- Tamper-Proof Lockable Blast Doors ---

    public static final BlastDoorBlock BLAST_DOOR =
            registerBlock("blast_door", props -> new BlastDoorBlock(
                    props.mapColor(MapColor.METAL).requiresCorrectToolForDrops().strength(50.0f, 1200.0f).sound(SoundType.METAL).noOcclusion()));
    public static final BlockItem BLAST_DOOR_ITEM = registerTooltipBlockItem("blast_door", BLAST_DOOR,
            "Armored 1x2 Personnel Blast Door · Dual-side PIN keypad · Outage-proof",
            "Sneak + Right-Click to set PIN · Wire Wall Switches only while unlocked");

    public static final HeavyBlastDoorBlock HEAVY_BLAST_DOOR =
            registerBlock("heavy_blast_door", props -> new HeavyBlastDoorBlock(
                    props.mapColor(MapColor.METAL).requiresCorrectToolForDrops().strength(50.0f, 1200.0f).sound(SoundType.METAL).noOcclusion()));
    public static final BlockItem HEAVY_BLAST_DOOR_ITEM = registerTooltipBlockItem("heavy_blast_door", HEAVY_BLAST_DOOR,
            "Massive 3x3 Vault / Hangar Blast Door · Dual-side PIN keypad · Outage-proof",
            "Place at bottom-center of a clear 3x3 opening · Obsidian blast resistance");

    public static final BlockEntityType<BlastDoorBlockEntity> BLAST_DOOR_BE =
            Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, ModernEngineering.id("blast_door"),
                    FabricBlockEntityTypeBuilder.create(BlastDoorBlockEntity::new, BLAST_DOOR, HEAVY_BLAST_DOOR).build());

    // --- Electric Lighting, Auto-On Emergency Red Lights & Room Wall Switches ---

    public static final LightFixtureBlock PANEL_LIGHT =
            registerBlock("panel_light", props -> new LightFixtureBlock(
                    LightFixtureBlock.Kind.PANEL,
                    props.mapColor(MapColor.QUARTZ).strength(1.5f, 3.0f).sound(SoundType.GLASS).noOcclusion()));
    public static final BlockItem PANEL_LIGHT_ITEM = registerTooltipBlockItem("panel_light", PANEL_LIGHT,
            "Electric ceiling/wall LED panel (Light 15 · 1 E/t when ON, 0 E/t when switched off)",
            "Wire through a Wall Switch to toggle whole rooms");

    public static final LightFixtureBlock INDUSTRIAL_BULB =
            registerBlock("industrial_bulb", props -> new LightFixtureBlock(
                    LightFixtureBlock.Kind.BULB,
                    props.mapColor(MapColor.METAL).strength(1.5f, 3.0f).sound(SoundType.METAL).noOcclusion()));
    public static final BlockItem INDUSTRIAL_BULB_ITEM = registerTooltipBlockItem("industrial_bulb", INDUSTRIAL_BULB,
            "Caged industrial bunker work lamp (Light 14 · 1 E/t when ON)",
            "Mounts on ceiling, walls, or floors · Daisy-chain with Wiring Tool");

    public static final LightFixtureBlock EMERGENCY_LIGHT =
            registerBlock("emergency_light", props -> new LightFixtureBlock(
                    LightFixtureBlock.Kind.EMERGENCY,
                    props.mapColor(MapColor.COLOR_RED).strength(2.0f, 4.0f).sound(SoundType.METAL).noOcclusion()));
    public static final BlockItem EMERGENCY_LIGHT_ITEM = registerTooltipBlockItem("emergency_light", EMERGENCY_LIGHT,
            "Auto-On Red Emergency Light (Light 7 dim red · Battery backup)",
            "Stays OFF while grid power is live · Ignites automatically on blackout or EMP");

    public static final BlockEntityType<LightFixtureBlockEntity> LIGHT_FIXTURE_BE =
            Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, ModernEngineering.id("light_fixture"),
                    FabricBlockEntityTypeBuilder.create(LightFixtureBlockEntity::new, PANEL_LIGHT, INDUSTRIAL_BULB, EMERGENCY_LIGHT).build());

    public static final LightSwitchBlock LIGHT_SWITCH =
            registerBlock("light_switch", props -> new LightSwitchBlock(
                    props.mapColor(MapColor.METAL).strength(1.5f, 3.5f).sound(SoundType.METAL).noOcclusion()));
    public static final BlockItem LIGHT_SWITCH_ITEM = registerTooltipBlockItem("light_switch", LIGHT_SWITCH,
            "Wall-mounted industrial Light & Blast Door Switch",
            "Wire in-line to toggle room lights · Pair to unlocked Blast Doors for remote control");

    // --- Power & Network Blocks + BlockEntities ---

    public static final SolarPanelBlock SOLAR_PANEL =
            registerBlock("solar_panel", props -> new SolarPanelBlock(
                    props.strength(2.0f, 3.5f).sound(SoundType.METAL).noOcclusion()));
    public static final BlockEntityType<SolarPanelBlockEntity> SOLAR_PANEL_BE =
            registerBlockEntity("solar_panel", SolarPanelBlockEntity::new, SOLAR_PANEL);
    public static final BlockItem SOLAR_PANEL_ITEM = registerBlockItem("solar_panel", SOLAR_PANEL);

    public static final GeneratorBlock COAL_GENERATOR =
            registerBlock("coal_generator", props -> new GeneratorBlock(
                    props.strength(3.5f, 4.5f).sound(SoundType.METAL).requiresCorrectToolForDrops(),
                    () -> ModernEngineeringRegistries.COAL_GENERATOR_BE, CoalGeneratorBlockEntity::new, null));
    public static final BlockEntityType<CoalGeneratorBlockEntity> COAL_GENERATOR_BE =
            registerBlockEntity("coal_generator", CoalGeneratorBlockEntity::new, COAL_GENERATOR);
    public static final BlockItem COAL_GENERATOR_ITEM = registerBlockItem("coal_generator", COAL_GENERATOR);

    public static final GeneratorBlock DIESEL_GENERATOR =
            registerBlock("diesel_generator", props -> new GeneratorBlock(
                    props.mapColor(MapColor.COLOR_YELLOW).strength(4.0f, 6.0f).sound(SoundType.METAL)
                            .requiresCorrectToolForDrops().noOcclusion(),
                    () -> ModernEngineeringRegistries.DIESEL_GENERATOR_BE, DieselGeneratorBlockEntity::new,
                    new Vec3(0.24, 1.02, 0.72)));
    public static final BlockEntityType<DieselGeneratorBlockEntity> DIESEL_GENERATOR_BE =
            registerBlockEntity("diesel_generator", DieselGeneratorBlockEntity::new, DIESEL_GENERATOR);
    public static final BlockItem DIESEL_GENERATOR_ITEM = registerTooltipBlockItem("diesel_generator", DIESEL_GENERATOR,
            "Four times the power of a Coal Generator (160 E/t)",
            "Holds 200 L of diesel · Click with a Jerrycan, or feed them by hopper");

    public static final MenuType<GeneratorMenu> GENERATOR_MENU =
            Registry.register(BuiltInRegistries.MENU, ModernEngineering.id("generator"),
                    new ExtendedMenuType<>(GeneratorMenu::new, BlockPos.STREAM_CODEC));

    public static final BatteryBankBlock BATTERY_BANK =
            registerBlock("battery_bank", props -> new BatteryBankBlock(
                    props.strength(3.0f, 5.0f).sound(SoundType.METAL)));
    public static final BlockEntityType<BatteryBankBlockEntity> BATTERY_BANK_BE =
            registerBlockEntity("battery_bank", BatteryBankBlockEntity::new, BATTERY_BANK);
    public static final BlockItem BATTERY_BANK_ITEM = registerBlockItem("battery_bank", BATTERY_BANK);

    public static final WirelessTransceiverBlock WIRELESS_TRANSCEIVER =
            registerBlock("wireless_transceiver", props -> new WirelessTransceiverBlock(
                    props.strength(2.5f, 4.0f).sound(SoundType.METAL).noOcclusion()));
    public static final BlockEntityType<WirelessTransceiverBlockEntity> WIRELESS_TRANSCEIVER_BE =
            registerBlockEntity("wireless_transceiver", WirelessTransceiverBlockEntity::new, WIRELESS_TRANSCEIVER);
    public static final BlockItem WIRELESS_TRANSCEIVER_ITEM = registerBlockItem("wireless_transceiver", WIRELESS_TRANSCEIVER);

    public static final ShortRangeAntennaBlock SHORT_ANTENNA =
            registerBlock("short_antenna", props -> new ShortRangeAntennaBlock(
                    props.strength(1.5f, 3.0f).sound(SoundType.METAL).noOcclusion()));
    public static final BlockItem SHORT_ANTENNA_ITEM = registerTooltipBlockItem("short_antenna", SHORT_ANTENNA,
            "Compact VHF/UHF Dipole Antenna (150 m range · 4 E/t)",
            "Wire to a Radio Base for short-range links & local UAV control");

    public static final LongRangeAntennaBlock LONG_ANTENNA =
            registerBlock("long_antenna", props -> new LongRangeAntennaBlock(
                    props.strength(2.5f, 4.5f).sound(SoundType.METAL).noOcclusion()));
    public static final BlockItem LONG_ANTENNA_ITEM = registerTooltipBlockItem("long_antenna", LONG_ANTENNA,
            "3-Block Elevated RF Mast Antenna (850 m range · 16 E/t)",
            "Wire to a Radio Base for long-range bridges & Radio-equipped UAVs");

    public static final SatelliteDishBlock SATELLITE_DISH =
            registerBlock("satellite_dish", props -> new SatelliteDishBlock(
                    props.strength(3.5f, 6.0f).sound(SoundType.METAL).noOcclusion()));
    public static final BlockItem SATELLITE_DISH_ITEM = registerTooltipBlockItem("satellite_dish", SATELLITE_DISH,
            "Global SATCOM Orbital Uplink Dish (Unlimited range · 56 E/t · ~70% Jam Resistant)",
            "Requires 100% unobstructed sky overhead · Wire to Radio Base for SATCOM UAVs & bridges");

    public static final EngineeringMonitorBlock NETWORK_MONITOR =
            registerBlock("network_monitor", props -> new EngineeringMonitorBlock(
                    props.strength(2.5f, 4.0f).sound(SoundType.METAL).noOcclusion(), MonitorKind.DATA));
    public static final BlockItem NETWORK_MONITOR_ITEM = registerBlockItem("network_monitor", NETWORK_MONITOR);

    public static final EngineeringMonitorBlock POWER_MONITOR =
            registerBlock("power_monitor", props -> new EngineeringMonitorBlock(
                    props.strength(2.5f, 4.0f).sound(SoundType.METAL).noOcclusion(), MonitorKind.POWER));
    public static final BlockItem POWER_MONITOR_ITEM = registerBlockItem("power_monitor", POWER_MONITOR);

    public static final BlockEntityType<EngineeringMonitorBlockEntity> FLEX_MONITOR_BE =
            Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, ModernEngineering.id("network_monitor"),
                    FabricBlockEntityTypeBuilder.create(EngineeringMonitorBlockEntity::new, NETWORK_MONITOR, POWER_MONITOR).build());

    // --- Industrial Processing Machines ---

    public static final IndustrialMachineBlock CRUSHER =
            registerBlock("crusher", props -> new IndustrialMachineBlock(
                    props.mapColor(MapColor.METAL).requiresCorrectToolForDrops().strength(4.5f, 6.0f).sound(SoundType.METAL),
                    () -> ModernEngineeringRegistries.CRUSHER_BE, CrusherBlockEntity::new));
    public static final BlockItem CRUSHER_ITEM = registerTooltipBlockItem("crusher", CRUSHER,
            "Doubles ores, mills stone/gravel/sand/bones/blaze rods & presses plates",
            "Electric (20 E/t) · Hopper & Cable compatible");
    public static final BlockEntityType<CrusherBlockEntity> CRUSHER_BE =
            registerBlockEntity("crusher", CrusherBlockEntity::new, CRUSHER);

    public static final IndustrialMachineBlock MIXER =
            registerBlock("mixer", props -> new IndustrialMachineBlock(
                    props.mapColor(MapColor.METAL).requiresCorrectToolForDrops().strength(4.5f, 6.0f).sound(SoundType.METAL),
                    () -> ModernEngineeringRegistries.MIXER_BE, MixerBlockEntity::new));
    public static final BlockItem MIXER_ITEM = registerTooltipBlockItem("mixer", MIXER,
            "Hardens concrete powder, washes mud/clay/flint & chemical slurries",
            "Electric (25 E/t) · Click with Water Bucket or place beside Water");
    public static final BlockEntityType<MixerBlockEntity> MIXER_BE =
            registerBlockEntity("mixer", MixerBlockEntity::new, MIXER);

    public static final IndustrialMachineBlock SMELTER =
            registerBlock("induction_smelter", props -> new IndustrialMachineBlock(
                    props.mapColor(MapColor.METAL).requiresCorrectToolForDrops().strength(4.5f, 6.5f).sound(SoundType.METAL),
                    () -> ModernEngineeringRegistries.SMELTER_BE, SmelterBlockEntity::new));
    public static final BlockItem SMELTER_ITEM = registerTooltipBlockItem("induction_smelter", SMELTER,
            "3x electric furnace for all smelting recipes, alloys & chemical refining",
            "Electric (30 E/t) · Zero fuel required · Hopper & Cable compatible");
    public static final BlockEntityType<SmelterBlockEntity> SMELTER_BE =
            registerBlockEntity("induction_smelter", SmelterBlockEntity::new, SMELTER);

    public static final IndustrialMachineBlock FUEL_REFINERY =
            registerBlock("fuel_refinery", props -> new IndustrialMachineBlock(
                    props.mapColor(MapColor.METAL).requiresCorrectToolForDrops().strength(4.5f, 6.0f).sound(SoundType.METAL)
                            .noOcclusion(),
                    () -> ModernEngineeringRegistries.FUEL_REFINERY_BE, RefineryBlockEntity::new));
    public static final BlockItem FUEL_REFINERY_ITEM = registerTooltipBlockItem("fuel_refinery", FUEL_REFINERY,
            "Turns coal or crops into diesel · 1 coal = 2 L, 4 crops = 1 L",
            "Electric (40 E/t) · Holds 100 L · Fill Jerrycans by hand or hopper");
    public static final BlockEntityType<RefineryBlockEntity> FUEL_REFINERY_BE =
            registerBlockEntity("fuel_refinery", RefineryBlockEntity::new, FUEL_REFINERY);

    public static final IndustrialMachineBlock GAS_CENTRIFUGE =
            registerBlock("gas_centrifuge", props -> new IndustrialMachineBlock(
                    props.mapColor(MapColor.METAL).requiresCorrectToolForDrops().strength(5.5f, 9.0f).sound(SoundType.METAL),
                    () -> ModernEngineeringRegistries.GAS_CENTRIFUGE_BE, GasCentrifugeBlockEntity::new));
    public static final BlockItem GAS_CENTRIFUGE_ITEM = registerTooltipBlockItem("gas_centrifuge", GAS_CENTRIFUGE,
            "Dual-use isotope centrifuge · Pass 1: 4 UF6 -> 2 LEU + 2 DU",
            "WARNING: Emits 220–650 µSv/h while spinning — shield inside bunker walls!");
    public static final BlockEntityType<GasCentrifugeBlockEntity> GAS_CENTRIFUGE_BE =
            registerBlockEntity("gas_centrifuge", GasCentrifugeBlockEntity::new, GAS_CENTRIFUGE);

    // --- Radiation-Shielded Nuclear Storage (#overpressure:radiation_shielded_containers) ---

    public static final ShieldedContainerBlock LEAD_CHEST =
            registerBlock("lead_chest", props -> new ShieldedContainerBlock(
                    props.mapColor(MapColor.COLOR_BLUE).requiresCorrectToolForDrops().strength(5.0f, 12.0f).sound(SoundType.METAL),
                    ShieldedContainerBlockEntity::leadChest));
    public static final BlockItem LEAD_CHEST_ITEM = registerTooltipBlockItem("lead_chest", LEAD_CHEST,
            "Radiation-Shielded Vault — blocks 100% of stored radiation",
            "Safe for LEU, Enriched Uranium, Fissile Cores & Contaminated Rubble");
    public static final BlockEntityType<ShieldedContainerBlockEntity> LEAD_CHEST_BE =
            registerBlockEntity("lead_chest", ShieldedContainerBlockEntity::leadChest, LEAD_CHEST);

    public static final ShieldedContainerBlock WASTE_BARREL =
            registerBlock("waste_barrel", props -> new ShieldedContainerBlock(
                    props.mapColor(MapColor.COLOR_YELLOW).requiresCorrectToolForDrops().strength(5.0f, 12.0f).sound(SoundType.METAL),
                    ShieldedContainerBlockEntity::wasteBarrel));
    public static final BlockItem WASTE_BARREL_ITEM = registerTooltipBlockItem("waste_barrel", WASTE_BARREL,
            "Radiation-Shielded Disposal Drum — blocks 100% of stored radiation",
            "Safe for Spent Fuel, Contaminated Rubble & nuclear waste");
    public static final BlockEntityType<ShieldedContainerBlockEntity> WASTE_BARREL_BE =
            registerBlockEntity("waste_barrel", ShieldedContainerBlockEntity::wasteBarrel, WASTE_BARREL);

    public static final MenuType<IndustrialMachineMenu> INDUSTRIAL_MACHINE_MENU =
            Registry.register(BuiltInRegistries.MENU, ModernEngineering.id("industrial_machine"),
                    new ExtendedMenuType<>(IndustrialMachineMenu::new, BlockPos.STREAM_CODEC));

    // --- Unified Cable & Lineman Tools ---

    public static final CableSpoolItem CABLE =
            registerItem("cable", props -> new CableSpoolItem(props.stacksTo(1), CableType.COMBINED));

    public static final ConcealedWiringToolItem WIRING_TOOL =
            registerItem("wiring_tool", props -> new ConcealedWiringToolItem(props.stacksTo(1)));

    public static final CableCuttersItem CABLE_CUTTERS =
            registerItem("cable_cutters", props -> new CableCuttersItem(props.stacksTo(1)));

    public static final CableTensionerItem CABLE_TENSIONER =
            registerItem("cable_tensioner", props -> new CableTensionerItem(props.stacksTo(1)));

    public static final CableTesterItem CABLE_TESTER =
            registerItem("cable_tester", props -> new CableTesterItem(props.stacksTo(1)));

    public static final WrenchItem WRENCH =
            registerItem("wrench", props -> new WrenchItem(props.stacksTo(1)));

    public static final JerrycanItem JERRYCAN =
            registerItem("jerrycan", props -> new JerrycanItem(props.stacksTo(1)));

    public static final NetworkConfiguratorItem NETWORK_CONFIGURATOR =
            registerItem("network_configurator", props -> new NetworkConfiguratorItem(props.stacksTo(1)));

    public static final CreativeModeTab CREATIVE_TAB =
            Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, ModernEngineering.id("main"),
                    FabricCreativeModeTab.builder()
                            .title(Component.translatable("itemGroup.modern_engineering"))
                            .icon(() -> {
                                ItemStack icon = new ItemStack(WRENCH);
                                icon.set(DataComponents.ITEM_MODEL, ModernEngineering.id("tab_icon"));
                                return icon;
                            })
                            .displayItems((params, output) -> {
                                // Lineman Tools & Cabling
                                output.accept(CABLE);
                                output.accept(WIRING_TOOL);
                                output.accept(CABLE_CUTTERS);
                                output.accept(CABLE_TENSIONER);
                                output.accept(CABLE_TESTER);
                                output.accept(NETWORK_CONFIGURATOR);
                                output.accept(WRENCH);
                                output.accept(CABLE_INSULATOR_ITEM);
                                output.accept(JUNCTION_HUB_ITEM);
                                output.accept(CABLE_RACK_ITEM);
                                output.accept(CONDUIT_GLAND_ITEM);
                                output.accept(BREAKER_PANEL_ITEM);
                                output.accept(POLE_TRANSFORMER_ITEM);
                                output.accept(SUBSTATION_TRANSFORMER_ITEM);
                                // Power, Machines & Shielded Storage
                                output.accept(COAL_GENERATOR_ITEM);
                                output.accept(DIESEL_GENERATOR_ITEM);
                                output.accept(SOLAR_PANEL_ITEM);
                                output.accept(BATTERY_BANK_ITEM);
                                output.accept(CRUSHER_ITEM);
                                output.accept(MIXER_ITEM);
                                output.accept(SMELTER_ITEM);
                                output.accept(FUEL_REFINERY_ITEM);
                                output.accept(JERRYCAN);
                                output.accept(JerrycanItem.holding(Diesel.JERRYCAN_LITRES));
                                output.accept(GAS_CENTRIFUGE_ITEM);
                                output.accept(LEAD_CHEST_ITEM);
                                output.accept(WASTE_BARREL_ITEM);
                                // Radio & Network Monitors
                                output.accept(WIRELESS_TRANSCEIVER_ITEM);
                                output.accept(SHORT_ANTENNA_ITEM);
                                output.accept(LONG_ANTENNA_ITEM);
                                output.accept(SATELLITE_DISH_ITEM);
                                output.accept(NETWORK_MONITOR_ITEM);
                                output.accept(POWER_MONITOR_ITEM);
                                // Ores, Base Metals, Engineering Components & Nuclear Fuel Cycle
                                output.accept(EngineeringMaterials.LEAD_ORE_ITEM);
                                output.accept(EngineeringMaterials.DEEPSLATE_LEAD_ORE_ITEM);
                                output.accept(EngineeringMaterials.URANIUM_ORE_ITEM);
                                output.accept(EngineeringMaterials.DEEPSLATE_URANIUM_ORE_ITEM);
                                output.accept(EngineeringMaterials.LEAD_BLOCK_ITEM);
                                output.accept(EngineeringMaterials.STEEL_BLOCK_ITEM);
                                output.accept(EngineeringMaterials.RAW_LEAD);
                                output.accept(EngineeringMaterials.LEAD_INGOT);
                                output.accept(EngineeringMaterials.LEAD_PLATE);
                                output.accept(EngineeringMaterials.STEEL_COMPOUND);
                                output.accept(EngineeringMaterials.STEEL_INGOT);
                                output.accept(EngineeringMaterials.STEEL_PLATE);
                                output.accept(EngineeringMaterials.STEEL_CASING);
                                output.accept(EngineeringMaterials.CIRCUIT_BOARD);
                                output.accept(EngineeringMaterials.SERVO_ACTUATOR);
                                output.accept(EngineeringMaterials.OPTICAL_ASSEMBLY);
                                output.accept(EngineeringMaterials.HIGH_SPEED_ROTOR);
                                output.accept(EngineeringMaterials.PRESSURIZED_CANISTER);
                                output.accept(EngineeringMaterials.CRUSHED_URANIUM);
                                output.accept(EngineeringMaterials.YELLOWCAKE_POWDER);
                                output.accept(EngineeringMaterials.URANIUM_GAS_CANISTER);
                                output.accept(EngineeringMaterials.LOW_ENRICHED_URANIUM);
                                output.accept(EngineeringMaterials.DEPLETED_URANIUM_DUST);
                            })
                            .build());

    public static final CreativeModeTab STRUCTURES_TAB =
            Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, ModernEngineering.id("structures"),
                    FabricCreativeModeTab.builder()
                            .title(Component.translatable("itemGroup.modern_engineering.structures"))
                            .icon(() -> new ItemStack(REINFORCED_CONCRETE_ITEM))
                            .displayItems((params, output) -> {
                                // Modular Industrial Structural & Substation Kit
                                output.accept(INDUSTRIAL_CASING_ITEM);
                                output.accept(COOLING_RADIATOR_ITEM);
                                output.accept(INDUSTRIAL_DRUM_ITEM);
                                output.accept(HV_BUSHING_ITEM);
                                output.accept(STEEL_TRUSS_ITEM);
                                output.accept(STEEL_TRUSS_COLUMN_ITEM);
                                output.accept(INDUSTRIAL_VENT_ITEM);
                                output.accept(STEEL_CATWALK_ITEM);
                                output.accept(HAZARD_CASING_ITEM);
                                // Reinforced Concrete Bunker Suite
                                output.accept(REINFORCED_CONCRETE_ITEM);
                                output.accept(REINFORCED_CONCRETE_SLAB_ITEM);
                                output.accept(REINFORCED_CONCRETE_STAIRS_ITEM);
                                output.accept(REINFORCED_CONCRETE_WALL_ITEM);
                                output.accept(REINFORCED_CONCRETE_FENCE_ITEM);
                                output.accept(REINFORCED_CONCRETE_PILLAR_ITEM);
                                output.accept(REINFORCED_CONCRETE_BARRIER_ITEM);
                                // Lockable Blast Doors
                                output.accept(BLAST_DOOR_ITEM);
                                output.accept(HEAVY_BLAST_DOOR_ITEM);
                                // Electric & Emergency Lighting + Wall Switches
                                output.accept(PANEL_LIGHT_ITEM);
                                output.accept(INDUSTRIAL_BULB_ITEM);
                                output.accept(EMERGENCY_LIGHT_ITEM);
                                output.accept(LIGHT_SWITCH_ITEM);
                            })
                            .build());

    public static void register() {
        // Expose Team Reborn Energy & Transfer storage for native interop with Modern Warfare, Create, and PowerGridRouter
        EnergyStorage.SIDED.registerForBlockEntity((be, side) -> be.energyStorage(), SOLAR_PANEL_BE);
        EnergyStorage.SIDED.registerForBlockEntity((be, side) -> be.getEnergy(), COAL_GENERATOR_BE);
        EnergyStorage.SIDED.registerForBlockEntity((be, side) -> be.getEnergy(), DIESEL_GENERATOR_BE);
        EnergyStorage.SIDED.registerForBlockEntity((be, side) -> be.energyStorage(), BATTERY_BANK_BE);
        EnergyStorage.SIDED.registerForBlockEntity((be, side) -> be.energyStorage(), WIRELESS_TRANSCEIVER_BE);
        EnergyStorage.SIDED.registerForBlockEntity((be, side) -> be.energyStorage(), FLEX_MONITOR_BE);
        EnergyStorage.SIDED.registerForBlockEntity((be, side) -> be.getEnergy(), CRUSHER_BE);
        EnergyStorage.SIDED.registerForBlockEntity((be, side) -> be.getEnergy(), MIXER_BE);
        EnergyStorage.SIDED.registerForBlockEntity((be, side) -> be.getEnergy(), SMELTER_BE);
        EnergyStorage.SIDED.registerForBlockEntity((be, side) -> be.getEnergy(), FUEL_REFINERY_BE);
        EnergyStorage.SIDED.registerForBlockEntity((be, side) -> be.getEnergy(), GAS_CENTRIFUGE_BE);
        EnergyStorage.SIDED.registerForBlockEntity((be, side) -> be.energyStorage(), LIGHT_FIXTURE_BE);
        ItemStorage.SIDED.registerForBlockEntity((be, side) -> ContainerStorage.of(be.fuelContainer(), side), COAL_GENERATOR_BE);
        ItemStorage.SIDED.registerForBlockEntity((be, side) -> ContainerStorage.of(be.fuelContainer(), side), DIESEL_GENERATOR_BE);
        ItemStorage.SIDED.registerForBlockEntity((be, side) -> ContainerStorage.of(be, side), CRUSHER_BE);
        ItemStorage.SIDED.registerForBlockEntity((be, side) -> ContainerStorage.of(be, side), MIXER_BE);
        ItemStorage.SIDED.registerForBlockEntity((be, side) -> ContainerStorage.of(be, side), SMELTER_BE);
        ItemStorage.SIDED.registerForBlockEntity((be, side) -> ContainerStorage.of(be, side), FUEL_REFINERY_BE);
        ItemStorage.SIDED.registerForBlockEntity((be, side) -> ContainerStorage.of(be, side), GAS_CENTRIFUGE_BE);
        ItemStorage.SIDED.registerForBlockEntity((be, side) -> ContainerStorage.of(be, side), LEAD_CHEST_BE);
        ItemStorage.SIDED.registerForBlockEntity((be, side) -> ContainerStorage.of(be, side), WASTE_BARREL_BE);
    }

    private static <T> DataComponentType<T> registerDataComponent(
            String name, Codec<T> codec, StreamCodec<? super net.minecraft.network.RegistryFriendlyByteBuf, T> streamCodec) {
        return Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, ModernEngineering.id(name),
                DataComponentType.<T>builder()
                        .persistent(codec)
                        .networkSynchronized(streamCodec)
                        .build());
    }

    private static <I extends Item> I registerItem(String name, Function<Item.Properties, I> factory) {
        Identifier id = ModernEngineering.id(name);
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id);
        return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(new Item.Properties().setId(key)));
    }

    private static <B extends Block> B registerBlock(String name, Function<BlockBehaviour.Properties, B> factory) {
        Identifier id = ModernEngineering.id(name);
        ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, id);
        return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(BlockBehaviour.Properties.of().setId(key)));
    }

    private static <E extends BlockEntity> BlockEntityType<E> registerBlockEntity(
            String name, FabricBlockEntityTypeBuilder.Factory<E> factory, Block block) {
        return Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, ModernEngineering.id(name),
                FabricBlockEntityTypeBuilder.create(factory, block).build());
    }

    private static BlockItem registerBlockItem(String name, Block block) {
        Identifier id = ModernEngineering.id(name);
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id);
        return Registry.register(BuiltInRegistries.ITEM, key,
                new BlockItem(block, new Item.Properties().setId(key).useBlockDescriptionPrefix()));
    }

    private static BlockItem registerTooltipBlockItem(String name, Block block, String line1, String line2) {
        Identifier id = ModernEngineering.id(name);
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id);
        return Registry.register(BuiltInRegistries.ITEM, key,
                new BlockItem(block, new Item.Properties().setId(key).useBlockDescriptionPrefix()) {
                    @Override
                    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                                Consumer<Component> tooltip, TooltipFlag flag) {
                        tooltip.accept(Component.literal(line1).withStyle(ChatFormatting.GRAY));
                        tooltip.accept(Component.literal(line2).withStyle(ChatFormatting.DARK_AQUA));
                    }
                });
    }
}
