package com.conasg.modernwarfare.mc;

import com.conasg.modernwarfare.core.gun.Attachment;
import com.conasg.modernwarfare.mc.gun.AttachmentItem;
import com.conasg.modernwarfare.mc.gun.WeaponBenchBlock;
import com.conasg.modernwarfare.mc.gun.WeaponBenchMenu;
import com.conasg.modernwarfare.core.uniform.CamoPattern;
import com.conasg.modernwarfare.core.vehicle.VehiclePaint;
import com.conasg.modernwarfare.mc.comms.BaseStationBlock;
import com.conasg.modernwarfare.mc.comms.BaseStationBlockEntity;
import com.conasg.modernwarfare.mc.parachute.ParachuteItem;
import com.conasg.modernwarfare.mc.uniform.CamoKitItem;
import com.conasg.modernwarfare.mc.vehicle.VehiclePaintKitItem;
import com.conasg.modernwarfare.mc.uniform.UniformItem;
import net.minecraft.world.item.equipment.ArmorType;
import com.conasg.modernwarfare.core.gun.GunKind;
import com.conasg.modernwarfare.mc.gun.GunItem;
import com.conasg.modernwarfare.mc.jammer.JammerBatteryItem;
import com.conasg.modernwarfare.core.charge.ChargeKind;
import com.conasg.modernwarfare.mc.charge.DetonatorItem;
import com.conasg.modernwarfare.mc.charge.ChargeItem;
import com.conasg.modernwarfare.mc.charge.ChargeEntity;
import com.conasg.modernwarfare.core.grenade.GrenadeKind;
import com.conasg.modernwarfare.mc.grenade.GrenadeItem;
import com.conasg.modernwarfare.mc.grenade.GrenadeEntity;
import com.conasg.modernwarfare.core.obstacle.TankTrap;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.mc.launch.SiloHatchBlockEntity;
import com.conasg.modernwarfare.mc.launch.SiloHatchBlock;
import com.conasg.modernwarfare.core.warhead.AirburstWarhead;
import com.conasg.modernwarfare.core.warhead.BunkerBusterWarhead;
import com.conasg.modernwarfare.core.warhead.ChemicalAgent;
import com.conasg.modernwarfare.core.warhead.ChemicalWarhead;
import com.conasg.modernwarfare.core.warhead.ClusterWarhead;
import com.conasg.modernwarfare.core.warhead.HighExplosiveWarhead;
import com.conasg.modernwarfare.core.warhead.InertWarhead;
import com.conasg.modernwarfare.core.warhead.MarkerWarhead;
import com.conasg.modernwarfare.core.warhead.NapalmWarhead;
import com.conasg.modernwarfare.core.warhead.Warhead;
import com.conasg.modernwarfare.mc.cctv.CctvMonitorBlock;
import com.conasg.modernwarfare.mc.cctv.CctvMonitorBlockEntity;
import com.conasg.modernwarfare.mc.cctv.FieldCameraBlock;
import com.conasg.modernwarfare.mc.cctv.FieldCameraBlockEntity;
import com.conasg.modernwarfare.mc.cctv.SecurityCameraBlock;
import com.conasg.modernwarfare.mc.cctv.SecurityCameraBlockEntity;
import com.conasg.modernwarfare.mc.munition.GravityBombItem;
import com.conasg.modernwarfare.mc.munition.AssemblyBenchBlock;
import com.conasg.modernwarfare.mc.munition.AssemblyBenchMenu;
import com.conasg.modernwarfare.mc.munition.MirvBallisticMissileItem;
import com.conasg.modernwarfare.mc.munition.MunitionConfig;
import com.conasg.modernwarfare.mc.munition.MunitionModuleItem;
import com.conasg.modernwarfare.mc.munition.MunitionModuleKind;
import com.conasg.modernwarfare.mc.munition.WarheadItem;
import com.conasg.modernwarfare.mc.munition.WarheadKind;
import com.conasg.modernwarfare.mc.obstacle.BarbedWireBlock;
import com.conasg.modernwarfare.mc.obstacle.BarbedWireItem;
import com.conasg.modernwarfare.mc.obstacle.TankTrapBlock;
import com.conasg.modernwarfare.mc.airfield.RunwayLightBlock;
import com.conasg.modernwarfare.mc.strike.StrikeMonitorBlock;
import com.conasg.modernwarfare.mc.strike.StrikeMonitorBlockEntity;
import com.conasg.modernwarfare.mc.survey.DroneTerminalBlock;
import com.conasg.modernwarfare.mc.survey.DroneTerminalBlockEntity;
import com.conasg.modernwarfare.mc.mortar.MortarEntity;
import com.conasg.modernwarfare.mc.mortar.MortarItem;
import com.conasg.modernwarfare.mc.survey.LandingPadBlock;
import com.conasg.modernwarfare.mc.survey.LandingPadBlockEntity;
import com.conasg.modernwarfare.mc.airfield.RunwayLightBlockEntity;
import com.conasg.modernwarfare.mc.registry.ModernWarfareCreativeTab;
import com.conasg.modernwarfare.mc.registry.RadarRegistrations;
import com.conasg.modernwarfare.mc.vehicle.GuidedBombEntity;
import com.conasg.modernwarfare.mc.vehicle.HunterMissileEntity;
import com.conasg.modernwarfare.mc.vehicle.ShellBoxItem;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import com.conasg.modernwarfare.core.vehicle.PodKind;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.mc.vehicle.VehicleBayBlock;
import com.conasg.modernwarfare.mc.vehicle.VehicleBayBlockEntity;
import com.conasg.modernwarfare.mc.vehicle.VehicleBayMenu;
import com.conasg.modernwarfare.mc.vehicle.FallingTreeEntity;
import com.conasg.modernwarfare.mc.vehicle.RocketPodEntity;
import com.conasg.modernwarfare.mc.vehicle.RocketPodItem;
import com.conasg.modernwarfare.mc.vehicle.SmokeGrenadeEntity;
import com.conasg.modernwarfare.mc.vehicle.TowMissileEntity;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

/** All Fabric 26.3 registry entries for ModernWarfare. */
public final class ModernWarfareRegistries {

    private ModernWarfareRegistries() {
    }

    // --- Data Components ---

    public static final DataComponentType<BlockPos> DESIGNATED_TARGET =
            registerDataComponent("designated_target", BlockPos.CODEC, BlockPos.STREAM_CODEC);
    public static final DataComponentType<UUID> PAIRED_DRONE =
            registerDataComponent("paired_drone", UUIDUtil.CODEC, UUIDUtil.STREAM_CODEC);
    /** The rocket launcher a tablet works. */
    public static final DataComponentType<UUID> PAIRED_LAUNCHER =
            registerDataComponent("paired_launcher", UUIDUtil.CODEC, UUIDUtil.STREAM_CODEC);
    /** Which tubes of a part-used launch pod are full, one bit for each. */
    public static final DataComponentType<Integer> POD_TUBES = registerDataComponent("pod_tubes", Codec.INT,
            net.minecraft.network.codec.ByteBufCodecs.VAR_INT);
    public static final DataComponentType<Integer> GUN_ROUNDS = registerDataComponent("gun_rounds", Codec.INT,
            net.minecraft.network.codec.ByteBufCodecs.VAR_INT);
    public static final DataComponentType<Boolean> GUN_AUTOMATIC = registerDataComponent("gun_automatic", Codec.BOOL,
            net.minecraft.network.codec.ByteBufCodecs.BOOL);
    /** Whether a gun that takes two kinds of round is loaded with armour-piercing ones. */
    public static final DataComponentType<Boolean> GUN_PIERCING = registerDataComponent("gun_piercing", Codec.BOOL,
            net.minecraft.network.codec.ByteBufCodecs.BOOL);
    /** The sight of a gun, by the name of its {@link com.conasg.modernwarfare.core.gun.Attachment}, if it is not the one the gun was made with. */
    public static final DataComponentType<String> GUN_SIGHT = registerDataComponent("gun_sight", Codec.STRING,
            net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8);
    /** What else has been changed on a gun: the attachment at each place, by their ids, or "none". */
    public static final DataComponentType<java.util.Map<String, String>> GUN_PARTS = registerDataComponent("gun_parts", Codec.unboundedMap(Codec.STRING, Codec.STRING),
            net.minecraft.network.codec.ByteBufCodecs.map(java.util.HashMap::new, net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8, net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8));
    /** There while the torch or laser on a gun is on. */
    public static final DataComponentType<Boolean> GUN_SHINES = registerDataComponent("gun_shines", Codec.BOOL,
            net.minecraft.network.codec.ByteBufCodecs.BOOL);
    /** There if a suppressor is on a gun's muzzle. */
    public static final DataComponentType<Boolean> GUN_SUPPRESSED = registerDataComponent("gun_suppressed", Codec.BOOL,
            net.minecraft.network.codec.ByteBufCodecs.BOOL);
    /** There if a thermal camera sits in front of a gun's scope. */
    public static final DataComponentType<Boolean> GUN_THERMAL = registerDataComponent("gun_thermal", Codec.BOOL,
            net.minecraft.network.codec.ByteBufCodecs.BOOL);
    public static final DataComponentType<MunitionConfig> MUNITION_CONFIG =
            registerDataComponent("munition_config", MunitionConfig.CODEC, MunitionConfig.STREAM_CODEC);
    public static final DataComponentType<Double> FIELD_BATTERY_CHARGE =
            registerDataComponent("field_battery_charge", Codec.DOUBLE, net.minecraft.network.codec.ByteBufCodecs.DOUBLE);
    public static final DataComponentType<com.conasg.modernwarfare.core.comms.RadioChannel> RADIO_CHANNEL =
            registerDataComponent("radio_channel",
                    com.mojang.serialization.codecs.RecordCodecBuilder.create(inst -> inst.group(
                            Codec.INT.optionalFieldOf("active", 1).forGetter(com.conasg.modernwarfare.core.comms.RadioChannel::activeChannel),
                            Codec.INT.optionalFieldOf("guard", 0).forGetter(com.conasg.modernwarfare.core.comms.RadioChannel::guardChannel),
                            Codec.BOOL.optionalFieldOf("powered", true).forGetter(com.conasg.modernwarfare.core.comms.RadioChannel::poweredOn),
                            Codec.INT.optionalFieldOf("volume", com.conasg.modernwarfare.core.comms.RadioChannel.DEFAULT_VOLUME)
                                    .forGetter(com.conasg.modernwarfare.core.comms.RadioChannel::volumePercent)
                    ).apply(inst, com.conasg.modernwarfare.core.comms.RadioChannel::new)),
                    StreamCodec.composite(
                            net.minecraft.network.codec.ByteBufCodecs.VAR_INT,
                            com.conasg.modernwarfare.core.comms.RadioChannel::activeChannel,
                            net.minecraft.network.codec.ByteBufCodecs.VAR_INT,
                            com.conasg.modernwarfare.core.comms.RadioChannel::guardChannel,
                            net.minecraft.network.codec.ByteBufCodecs.BOOL,
                            com.conasg.modernwarfare.core.comms.RadioChannel::poweredOn,
                            net.minecraft.network.codec.ByteBufCodecs.VAR_INT,
                            com.conasg.modernwarfare.core.comms.RadioChannel::volumePercent,
                            com.conasg.modernwarfare.core.comms.RadioChannel::new));

    /** The camouflage of a piece of uniform. */
    public static final DataComponentType<CamoPattern> CAMO = registerDataComponent("camo",
            Codec.STRING.xmap(CamoPattern::byId, CamoPattern::id),
            net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8.map(CamoPattern::byId, CamoPattern::id).cast());

    public static final DataComponentType<Boolean> THERMAL_ACTIVE =
            registerDataComponent("thermal_active", Codec.BOOL, net.minecraft.network.codec.ByteBufCodecs.BOOL);

    // --- Entities ---

    public static final EntityType<CruiseMissileEntity> CRUISE_MISSILE =
            registerEntity("cruise_missile", CruiseMissileEntity::new, 2.4f, 0.7f, 24, 1);
    public static final EntityType<BombletEntity> BOMBLET =
            registerEntity("bomblet", BombletEntity::new, 0.25f, 0.25f, 8, 2);
    public static final EntityType<GrenadeEntity> GRENADE = registerEntity("grenade", GrenadeEntity::new, 0.2f, 0.2f, 8, 2);
    public static final EntityType<com.conasg.modernwarfare.mc.drone.DroppedPayloadEntity> DROPPED_PAYLOAD =
            registerEntity("dropped_payload", com.conasg.modernwarfare.mc.drone.DroppedPayloadEntity::new, 0.25f, 0.2f, 8, 2);
    public static final EntityType<MortarEntity> MORTAR_ENTITY = registerEntity("mortar", MortarEntity::new, 0.9f, 1.2f, 12, 1);
    public static final EntityType<com.conasg.modernwarfare.mc.body.BodyEntity> BODY = registerEntity("body", com.conasg.modernwarfare.mc.body.BodyEntity::new, 1.8f, 0.6f, 32, 1);
    public static final EntityType<ChargeEntity> CHARGE = registerEntity("charge", ChargeEntity::new, 0.5f, 0.2f, 8, 10);
    public static final EntityType<SmokeGrenadeEntity> SMOKE_GRENADE =
            registerEntity("smoke_grenade", SmokeGrenadeEntity::new, 0.2f, 0.2f, 8, 2);
    public static final EntityType<TowMissileEntity> TOW_MISSILE_ENTITY =
            registerEntity("tow_missile", TowMissileEntity::new, 0.3f, 0.3f, 26, 1);
    public static final EntityType<HunterMissileEntity> HUNTER_MISSILE_ENTITY =
            registerEntity("hunter_missile", HunterMissileEntity::new, 0.3f, 0.3f, 26, 1);
    public static final EntityType<HunterMissileEntity> RADAR_MISSILE_ENTITY =
            registerEntity("radar_missile", HunterMissileEntity::new, 0.3f, 0.3f, 26, 1);
    public static final EntityType<HunterMissileEntity> JAVELIN_MISSILE_ENTITY =
            registerEntity("javelin_missile", HunterMissileEntity::new, 0.3f, 0.3f, 26, 1);
    public static final EntityType<GravityBombEntity> GRAVITY_BOMB =
            registerEntity("gravity_bomb", GravityBombEntity::new, 0.4f, 0.4f, 24, 1);
    public static final EntityType<DroneEntity> DRONE =
            registerEntity("drone", DroneEntity::new, 0.6f, 0.3f);
    public static final EntityType<OwaDroneEntity> OWA_DRONE =
            registerEntity("owa_drone", OwaDroneEntity::new, 2.5f, 0.65f, 24, 1);
    public static final EntityType<BallisticMissileEntity> BALLISTIC_MISSILE =
            registerEntity("ballistic_missile", BallisticMissileEntity::new, 0.6f, 0.6f, 32, 1);
    public static final EntityType<VehicleEntity> UTILITY_TRUCK = registerEntity("utility_truck",
            (type, level) -> new VehicleEntity(type, level, Vehicles.UTILITY_TRUCK), 2.4f, 2.4f, 16, 20);
    public static final EntityType<VehicleEntity> LARS = registerEntity("lars",
            (type, level) -> new VehicleEntity(type, level, Vehicles.LARS), 2.6f, 3.0f, 16, 20);
    public static final EntityType<VehicleEntity> HIMARS = registerEntity("himars",
            (type, level) -> new VehicleEntity(type, level, Vehicles.HIMARS), 2.5f, 3.0f, 16, 20);
    public static final EntityType<VehicleEntity> BRADLEY = registerEntity("bradley",
            (type, level) -> new VehicleEntity(type, level, Vehicles.BRADLEY), 3.2f, 2.9f, 16, 20);
    public static final EntityType<VehicleEntity> LEOPARD = registerEntity("leopard",
            (type, level) -> new VehicleEntity(type, level, Vehicles.LEOPARD), 3.7f, 2.9f, 16, 20);
    public static final EntityType<VehicleEntity> PZH = registerEntity("pzh",
            (type, level) -> new VehicleEntity(type, level, Vehicles.PZH), 3.6f, 3.2f, 16, 20);
    public static final EntityType<VehicleEntity> GEPARD = registerEntity("gepard",
            (type, level) -> new VehicleEntity(type, level, Vehicles.GEPARD), 3.5f, 2.9f, 16, 20);
    public static final EntityType<VehicleEntity> APACHE = registerEntity("apache",
            (type, level) -> new VehicleEntity(type, level, Vehicles.APACHE), 5.2f, 4.0f, 32, 20);
    public static final EntityType<VehicleEntity> CHINOOK = registerEntity("chinook",
            (type, level) -> new VehicleEntity(type, level, Vehicles.CHINOOK), 7.0f, 5.6f, 32, 20);
    public static final EntityType<VehicleEntity> A400M = registerEntity("a400m",
            (type, level) -> new VehicleEntity(type, level, Vehicles.A400M), 10.0f, 6.0f, 48, 20);
    public static final EntityType<VehicleEntity> GRIPEN = registerEntity("gripen",
            (type, level) -> new VehicleEntity(type, level, Vehicles.GRIPEN), 6.0f, 4.4f, 32, 20);
    public static final EntityType<VehicleEntity> RIB = registerEntity("rib",
            (type, level) -> new VehicleEntity(type, level, Vehicles.RIB), 2.6f, 2.0f, 20, 20);
    public static final EntityType<VehicleEntity> VBAT = registerEntity("vbat",
            (type, level) -> new VehicleEntity(type, level, Vehicles.VBAT), 1.4f, 3.5f, 32, 20);
    public static final EntityType<VehicleEntity> TB2 = registerEntity("tb2",
            (type, level) -> new VehicleEntity(type, level, Vehicles.TB2), 3.0f, 2.3f, 32, 20);
    public static final EntityType<GuidedBombEntity> GUIDED_BOMB_ENTITY =
            registerEntity("guided_bomb", GuidedBombEntity::new, 0.3f, 0.3f, 26, 1);
    public static final EntityType<FallingTreeEntity> FALLING_TREE =
            registerEntity("falling_tree", FallingTreeEntity::new, 2.0f, 2.0f, 10, 20);
    public static final EntityType<RocketPodEntity> ROCKET_POD_ENTITY =
            registerEntity("rocket_pod", RocketPodEntity::new, 1.06f, 0.84f, 10, 3);

    // --- Blocks, BlockEntities & BlockItems ---

    private static final BlockEntityRegistration<LauncherBlock, LauncherBlockEntity> LAUNCHER_REG =
            registerBlockEntity("launcher", LauncherBlock::new, 3.0f, 2.5f, true, LauncherBlockEntity::new);
    public static final LauncherBlock LAUNCHER = LAUNCHER_REG.block();
    public static final BlockEntityType<LauncherBlockEntity> LAUNCHER_BE = LAUNCHER_REG.blockEntity();
    public static final BlockItem LAUNCHER_ITEM = LAUNCHER_REG.item();

    private static final BlockEntityRegistration<BallisticLauncherBlock, BallisticLauncherBlockEntity> BALLISTIC_LAUNCHER_REG =
            registerBlockEntity("ballistic_launcher", BallisticLauncherBlock::new, 3.5f, 3.0f, true, BallisticLauncherBlockEntity::new);
    public static final BallisticLauncherBlock BALLISTIC_LAUNCHER = BALLISTIC_LAUNCHER_REG.block();
    public static final BlockEntityType<BallisticLauncherBlockEntity> BALLISTIC_LAUNCHER_BE = BALLISTIC_LAUNCHER_REG.blockEntity();
    public static final BlockItem BALLISTIC_LAUNCHER_ITEM = BALLISTIC_LAUNCHER_REG.item();

    private static final BlockEntityRegistration<DroneRailBlock, DroneRailBlockEntity> DRONE_RAIL_REG =
            registerBlockEntity("drone_rail", DroneRailBlock::new, 3.0f, 2.5f, true, DroneRailBlockEntity::new);
    public static final DroneRailBlock DRONE_RAIL = DRONE_RAIL_REG.block();
    public static final BlockEntityType<DroneRailBlockEntity> DRONE_RAIL_BE = DRONE_RAIL_REG.blockEntity();
    public static final BlockItem DRONE_RAIL_ITEM = DRONE_RAIL_REG.item();

    private static final BlockEntityRegistration<SiloHatchBlock, SiloHatchBlockEntity> SILO_HATCH_REG =
            registerBlockEntity("silo_hatch", SiloHatchBlock::new, 8.0f, 1200.0f, true, SiloHatchBlockEntity::new);
    public static final SiloHatchBlock SILO_HATCH = SILO_HATCH_REG.block();
    public static final BlockEntityType<SiloHatchBlockEntity> SILO_HATCH_BE = SILO_HATCH_REG.blockEntity();
    public static final BlockItem SILO_HATCH_ITEM = SILO_HATCH_REG.item();

    // Radar family facade aliases
    public static final RadarBlock RADAR = RadarRegistrations.RADAR;
    public static final BlockEntityType<RadarBlockEntity> RADAR_BE = RadarRegistrations.RADAR_BE;
    public static final BlockItem RADAR_ITEM = RadarRegistrations.RADAR_ITEM;
    public static final RadarBlock RADAR_MEDIUM = RadarRegistrations.RADAR_MEDIUM;
    public static final BlockEntityType<RadarBlockEntity> RADAR_MEDIUM_BE = RadarRegistrations.RADAR_MEDIUM_BE;
    public static final BlockItem RADAR_MEDIUM_ITEM = RadarRegistrations.RADAR_MEDIUM_ITEM;
    public static final ArrayRadarBlock RADAR_ARRAY = RadarRegistrations.RADAR_ARRAY;
    public static final BlockEntityType<RadarBlockEntity> RADAR_ARRAY_BE = RadarRegistrations.RADAR_ARRAY_BE;
    public static final BlockItem RADAR_ARRAY_ITEM = RadarRegistrations.RADAR_ARRAY_ITEM;

    public static final PanelBlock PANEL = registerBlock("panel",
            props -> new PanelBlock(props.strength(2.5f, 1.0f).noOcclusion(),
                    com.conasg.modernwarfare.mc.monitor.MonitorMode.RADAR));
    public static final BlockItem PANEL_ITEM = registerBlockItem("panel", PANEL);

    public static final PanelBlock STRIKE_MONITOR = registerBlock("strike_monitor",
            props -> new PanelBlock(props.strength(2.5f, 1.0f).noOcclusion(),
                    com.conasg.modernwarfare.mc.monitor.MonitorMode.STRIKE));
    public static final BlockItem STRIKE_MONITOR_ITEM = registerBlockItem("strike_monitor", STRIKE_MONITOR);

    public static final PanelBlock UAV_MONITOR = registerBlock("uav_monitor",
            props -> new PanelBlock(props.strength(2.5f, 1.0f).noOcclusion(),
                    com.conasg.modernwarfare.mc.monitor.MonitorMode.UAV));
    public static final BlockItem UAV_MONITOR_ITEM = registerBlockItem("uav_monitor", UAV_MONITOR);

    public static final CctvMonitorBlock CCTV_MONITOR = registerBlock("cctv_monitor",
            props -> new CctvMonitorBlock(props.strength(2.5f, 1.0f).noOcclusion()));
    public static final BlockItem CCTV_MONITOR_ITEM = registerBlockItem("cctv_monitor", CCTV_MONITOR);
    public static final BlockEntityType<CctvMonitorBlockEntity> CCTV_MONITOR_BE = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE,
            ModernWarfare.id("cctv_monitor"),
            FabricBlockEntityTypeBuilder.create(CctvMonitorBlockEntity::new, CCTV_MONITOR).build());

    private static final BlockEntityRegistration<SecurityCameraBlock, SecurityCameraBlockEntity> SECURITY_CAMERA_REG =
            registerBlockEntity("security_camera", SecurityCameraBlock::new, 1.5f, 1.0f, true, SecurityCameraBlockEntity::new);
    public static final SecurityCameraBlock SECURITY_CAMERA = SECURITY_CAMERA_REG.block();
    public static final BlockEntityType<SecurityCameraBlockEntity> SECURITY_CAMERA_BE = SECURITY_CAMERA_REG.blockEntity();
    public static final BlockItem SECURITY_CAMERA_ITEM = SECURITY_CAMERA_REG.item();

    private static final BlockEntityRegistration<FieldCameraBlock, FieldCameraBlockEntity> FIELD_CAMERA_REG =
            registerBlockEntity("field_camera", FieldCameraBlock::new, 1.0f, 1.0f, true, FieldCameraBlockEntity::new);
    public static final FieldCameraBlock FIELD_CAMERA = FIELD_CAMERA_REG.block();
    public static final BlockEntityType<FieldCameraBlockEntity> FIELD_CAMERA_BE = FIELD_CAMERA_REG.blockEntity();
    public static final BlockItem FIELD_CAMERA_ITEM = FIELD_CAMERA_REG.item();

    public static final BlockEntityType<PanelBlockEntity> PANEL_BE = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE,
            ModernWarfare.id("panel"),
            FabricBlockEntityTypeBuilder.create(PanelBlockEntity::new, PANEL, STRIKE_MONITOR, UAV_MONITOR).build());

    private static final BlockEntityRegistration<BatteryBlock, BatteryBlockEntity> BATTERY_REG =
            registerBlockEntity("battery", BatteryBlock::new, 3.5f, 2.5f, true, BatteryBlockEntity::new);
    public static final BatteryBlock BATTERY = BATTERY_REG.block();
    public static final BlockEntityType<BatteryBlockEntity> BATTERY_BE = BATTERY_REG.blockEntity();
    public static final BlockItem BATTERY_ITEM = BATTERY_REG.item();

    private static final BlockEntityRegistration<MlrsBlock, MlrsBlockEntity> MLRS_REG =
            registerBlockEntity("mlrs", MlrsBlock::new, 3.5f, 2.5f, true, MlrsBlockEntity::new);
    public static final MlrsBlock MLRS = MLRS_REG.block();
    public static final BlockEntityType<MlrsBlockEntity> MLRS_BE = MLRS_REG.blockEntity();
    public static final BlockItem MLRS_ITEM = MLRS_REG.item();

    private static final BlockEntityRegistration<AbmBatteryBlock, AbmBatteryBlockEntity> ABM_BATTERY_REG =
            registerBlockEntity("abm_battery", AbmBatteryBlock::new, 3.5f, 2.5f, true, AbmBatteryBlockEntity::new);
    public static final AbmBatteryBlock ABM_BATTERY = ABM_BATTERY_REG.block();
    public static final BlockEntityType<AbmBatteryBlockEntity> ABM_BATTERY_BE = ABM_BATTERY_REG.blockEntity();
    public static final BlockItem ABM_BATTERY_ITEM = ABM_BATTERY_REG.item();

    private static final BlockEntityRegistration<LaserTurretBlock, LaserTurretBlockEntity> LASER_TURRET_REG =
            registerBlockEntity("laser_turret", LaserTurretBlock::new, 3.5f, 2.5f, true, LaserTurretBlockEntity::new);
    public static final LaserTurretBlock LASER_TURRET = LASER_TURRET_REG.block();
    public static final BlockEntityType<LaserTurretBlockEntity> LASER_TURRET_BE = LASER_TURRET_REG.blockEntity();
    public static final BlockItem LASER_TURRET_ITEM = LASER_TURRET_REG.item();

    private static final BlockEntityRegistration<CiwsBlock, CiwsBlockEntity> CIWS_REG =
            registerBlockEntity("ciws", CiwsBlock::new, 3.5f, 2.5f, true, CiwsBlockEntity::new);
    public static final CiwsBlock CIWS = CIWS_REG.block();
    public static final BlockEntityType<CiwsBlockEntity> CIWS_BE = CIWS_REG.blockEntity();
    public static final BlockItem CIWS_ITEM = CIWS_REG.item();

    private static final BlockEntityRegistration<JammerBlock, JammerBlockEntity> JAMMER_REG =
            registerBlockEntity("jammer", JammerBlock::new, 3.5f, 2.5f, true, JammerBlockEntity::new);
    public static final JammerBlock JAMMER = JAMMER_REG.block();
    public static final BlockEntityType<JammerBlockEntity> JAMMER_BE = JAMMER_REG.blockEntity();
    public static final BlockItem JAMMER_ITEM = JAMMER_REG.item();

    private static final BlockEntityRegistration<SirenBlock, SirenBlockEntity> SIREN_REG =
            registerBlockEntity("siren",
                    props -> new SirenBlock(props.lightLevel(state -> state.getValue(SirenBlock.LIT) ? 7 : 0)),
                    2.5f, 1.0f, true, SirenBlockEntity::new);
    private static final BlockEntityRegistration<RunwayLightBlock, RunwayLightBlockEntity> RUNWAY_LIGHT_REG =
            registerBlockEntity("runway_light",
                    props -> new RunwayLightBlock(props.noCollision().lightLevel(state -> state.getValue(RunwayLightBlock.LIT) ? RunwayLightBlock.BRIGHTNESS : 0)),
                    0.3f, 0.5f, true, RunwayLightBlockEntity::new);
    public static final BlockEntityType<RunwayLightBlockEntity> RUNWAY_LIGHT_BE = RUNWAY_LIGHT_REG.blockEntity();
    public static final BlockItem RUNWAY_LIGHT_ITEM = RUNWAY_LIGHT_REG.item();
    public static final SirenBlock SIREN = SIREN_REG.block();
    public static final BlockEntityType<SirenBlockEntity> SIREN_BE = SIREN_REG.blockEntity();
    public static final BlockItem SIREN_ITEM = SIREN_REG.item();

    private static final BlockEntityRegistration<ConsoleBlock, ConsoleBlockEntity> CONSOLE_REG =
            registerBlockEntity("console", ConsoleBlock::new, 3.0f, 1.5f, true, ConsoleBlockEntity::new);
    public static final ConsoleBlock CONSOLE = CONSOLE_REG.block();
    public static final BlockEntityType<ConsoleBlockEntity> CONSOLE_BE = CONSOLE_REG.blockEntity();
    public static final BlockItem CONSOLE_ITEM = CONSOLE_REG.item();

    private static final BlockEntityRegistration<LandingPadBlock, LandingPadBlockEntity> LANDING_PAD_REG =
            registerBlockEntity("landing_pad", LandingPadBlock::new, 2.5f, 3.0f, true, LandingPadBlockEntity::new);
    public static final LandingPadBlock LANDING_PAD = LANDING_PAD_REG.block();
    public static final BlockEntityType<LandingPadBlockEntity> LANDING_PAD_BE = LANDING_PAD_REG.blockEntity();
    public static final BlockItem LANDING_PAD_ITEM = LANDING_PAD_REG.item();

    public static final DroneTerminalBlock DRONE_TERMINAL = registerBlock("drone_terminal",
            props -> new DroneTerminalBlock(props.strength(2.5f, 1.0f).noOcclusion()));
    public static final BlockItem DRONE_TERMINAL_ITEM = registerBlockItem("drone_terminal", DRONE_TERMINAL);
    public static final BlockEntityType<DroneTerminalBlockEntity> DRONE_TERMINAL_BE = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE,
            ModernWarfare.id("drone_terminal"),
            FabricBlockEntityTypeBuilder.create(DroneTerminalBlockEntity::new, DRONE_TERMINAL).build());

    public static final StrikeMonitorBlock COMBAT_DRONE_MONITOR = registerBlock("combat_drone_monitor",
            props -> new StrikeMonitorBlock(props.strength(2.5f, 1.0f).noOcclusion()));
    public static final BlockItem COMBAT_DRONE_MONITOR_ITEM = registerBlockItem("combat_drone_monitor", COMBAT_DRONE_MONITOR);
    public static final BlockEntityType<StrikeMonitorBlockEntity> COMBAT_DRONE_MONITOR_BE = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE,
            ModernWarfare.id("combat_drone_monitor"),
            FabricBlockEntityTypeBuilder.create(StrikeMonitorBlockEntity::new, COMBAT_DRONE_MONITOR).build());

    private static final BlockEntityRegistration<VehicleBayBlock, VehicleBayBlockEntity> VEHICLE_BAY_REG =
            registerBlockEntity("vehicle_bay", VehicleBayBlock::new, 3.0f, 3.0f, true, VehicleBayBlockEntity::new);
    public static final VehicleBayBlock VEHICLE_BAY = VEHICLE_BAY_REG.block();
    public static final BlockEntityType<VehicleBayBlockEntity> VEHICLE_BAY_BE = VEHICLE_BAY_REG.blockEntity();
    public static final BlockItem VEHICLE_BAY_ITEM = VEHICLE_BAY_REG.item();

    public static final AssemblyBenchBlock ASSEMBLY_BENCH = registerBlock("assembly_bench",
            props -> new AssemblyBenchBlock(props.strength(3.0f, 3.0f).requiresCorrectToolForDrops()));
    public static final BlockItem ASSEMBLY_BENCH_ITEM = registerBlockItem("assembly_bench", ASSEMBLY_BENCH);

    public static final WeaponBenchBlock WEAPON_BENCH = registerBlock("weapon_bench",
            props -> new WeaponBenchBlock(props.strength(3.0f, 3.0f).requiresCorrectToolForDrops().noOcclusion()));
    public static final BlockItem WEAPON_BENCH_ITEM = registerBlockItem("weapon_bench", WEAPON_BENCH);

    private static final BlockEntityRegistration<com.conasg.modernwarfare.mc.comms.FieldRelayBlock,
            com.conasg.modernwarfare.mc.comms.FieldRelayBlockEntity> FIELD_RELAY_REG =
            registerBlockEntity("field_relay",
                    com.conasg.modernwarfare.mc.comms.FieldRelayBlock::new,
                    1.5f, 1.5f, true,
                    com.conasg.modernwarfare.mc.comms.FieldRelayBlockEntity::new);
    public static final com.conasg.modernwarfare.mc.comms.FieldRelayBlock FIELD_RELAY = FIELD_RELAY_REG.block();
    public static final BlockEntityType<com.conasg.modernwarfare.mc.comms.FieldRelayBlockEntity> FIELD_RELAY_BE =
            FIELD_RELAY_REG.blockEntity();
    public static final BlockItem FIELD_RELAY_ITEM = FIELD_RELAY_REG.item();

    private static final BlockEntityRegistration<BaseStationBlock, BaseStationBlockEntity> BASE_STATION_REG =
            registerBlockEntity("base_station",
                    props -> new BaseStationBlock(props.lightLevel(state -> state.getValue(BaseStationBlock.LIT) ? 3 : 0)),
                    2.5f, 3.0f, true, BaseStationBlockEntity::new);
    public static final BaseStationBlock BASE_STATION = BASE_STATION_REG.block();
    public static final BlockEntityType<BaseStationBlockEntity> BASE_STATION_BE = BASE_STATION_REG.blockEntity();
    public static final BlockItem BASE_STATION_ITEM = BASE_STATION_REG.item();

    // --- Obstacles ---

    /** As hard as stone: a charge or a big shell breaks one, a hand grenade does not. */
    private static final float TRAP_RESISTANCE = 8.0f;

    public static final BarbedWireBlock BARBED_WIRE = registerBlock("barbed_wire",
            props -> new BarbedWireBlock(props.strength(2.0f, 1.0f).noCollision().noOcclusion().sound(SoundType.CHAIN).mapColor(MapColor.METAL)));
    public static final BlockItem BARBED_WIRE_ITEM = registerItem("barbed_wire",
            props -> new BarbedWireItem(BARBED_WIRE, props.useBlockDescriptionPrefix()));
    public static final TankTrapBlock STEEL_HEDGEHOG = registerBlock("steel_hedgehog",
            props -> new TankTrapBlock(props.strength(6.0f, TRAP_RESISTANCE).requiresCorrectToolForDrops().noOcclusion().sound(SoundType.METAL)
                    .mapColor(MapColor.TERRACOTTA_BROWN), Block.box(1, 0, 1, 15, 18, 15), trap(TankTrap.HALF)));
    public static final BlockItem STEEL_HEDGEHOG_ITEM = registerBlockItem("steel_hedgehog", STEEL_HEDGEHOG);
    public static final TankTrapBlock DRAGONS_TOOTH = registerBlock("dragons_tooth",
            props -> new TankTrapBlock(props.strength(6.0f, TRAP_RESISTANCE).requiresCorrectToolForDrops().noOcclusion().sound(SoundType.STONE)
                    .mapColor(MapColor.STONE), Block.box(1, 0, 1, 15, 19, 15), Shapes.or(Block.box(1, 0, 1, 15, 8, 15), trap(TankTrap.HALF))));
    public static final BlockItem DRAGONS_TOOTH_ITEM = registerBlockItem("dragons_tooth", DRAGONS_TOOTH);

    // --- Items ---

    public static final DroneItem DRONE_ITEM = registerDrone("drone_surveillance", DroneType.SURVEILLANCE);
    public static final DroneItem DRONE_STRIKE_ITEM = registerDrone("drone_strike", DroneType.STRIKE);
    public static final DroneItem DRONE_BOMBER_ITEM = registerDrone("drone_bomber", DroneType.BOMBER);
    public static final DroneControllerItem DRONE_CONTROLLER =
            registerItem("drone_controller", props -> new DroneControllerItem(props.stacksTo(1)));
    public static final com.conasg.modernwarfare.mc.map.TacticalTabletItem TACTICAL_TABLET =
            registerItem("tactical_tablet", props -> new com.conasg.modernwarfare.mc.map.TacticalTabletItem(props.stacksTo(1)));
    public static final com.conasg.modernwarfare.mc.comms.TacticalRadioItem TACTICAL_RADIO =
            registerItem("tactical_radio", props -> new com.conasg.modernwarfare.mc.comms.TacticalRadioItem(props.stacksTo(1)));
    public static final Item BOMBLET_ITEM = registerItem("bomblet", Item::new);
    /** The front of an Anti-Tank Launcher's rocket, with fins, for a bomber drone. */
    public static final Item ANTI_TANK_WARHEAD = registerItem("anti_tank_warhead", Item::new);
    public static final OwaDroneItem OWA_DRONE_ITEM =
            registerItem("owa_drone", props -> new OwaDroneItem(props, InertWarhead::new));

    // Modular airframes (configured at the ModernWarfare Assembly Bench)
    public static final BallisticMissileItem BALLISTIC_MISSILE_ITEM =
            registerBallisticRound("ballistic_missile", InertWarhead::new);
    public static final MirvBallisticMissileItem MIRV_BALLISTIC_MISSILE_ITEM =
            registerItem("mirv_ballistic_missile", MirvBallisticMissileItem::new);

    // Modular Warheads
    public static final WarheadItem WARHEAD_DUMMY = registerWarhead("warhead_dummy", WarheadKind.DUMMY);
    public static final WarheadItem WARHEAD_HE = registerWarhead("warhead_he", WarheadKind.HE);
    public static final WarheadItem WARHEAD_AIRBURST = registerWarhead("warhead_airburst", WarheadKind.AIRBURST);
    public static final WarheadItem WARHEAD_CLUSTER = registerWarhead("warhead_cluster", WarheadKind.CLUSTER);
    public static final WarheadItem WARHEAD_BUNKER_BUSTER = registerWarhead("warhead_bunker_buster", WarheadKind.BUNKER_BUSTER);
    public static final WarheadItem WARHEAD_HEAVY_BUNKER_BUSTER = registerWarhead("warhead_heavy_bunker_buster", WarheadKind.HEAVY_BUNKER_BUSTER);
    public static final WarheadItem WARHEAD_NAPALM = registerWarhead("warhead_napalm", WarheadKind.NAPALM);
    public static final WarheadItem WARHEAD_THERMOBARIC_LIGHT =
            registerWarhead("warhead_thermobaric_light", WarheadKind.THERMOBARIC_LIGHT);
    public static final WarheadItem WARHEAD_THERMOBARIC = registerWarhead("warhead_thermobaric", WarheadKind.THERMOBARIC);
    public static final WarheadItem WARHEAD_BLISTER = registerWarhead("warhead_blister", WarheadKind.BLISTER);
    public static final WarheadItem WARHEAD_NERVE = registerWarhead("warhead_nerve", WarheadKind.NERVE);
    public static final WarheadItem WARHEAD_NUCLEAR = registerWarhead("warhead_nuclear", WarheadKind.NUCLEAR);
    public static final WarheadItem WARHEAD_NUCLEAR_AIRBURST = registerWarhead("warhead_nuclear_airburst", WarheadKind.NUCLEAR_AIRBURST);
    public static final WarheadItem WARHEAD_NUCLEAR_EMP = registerWarhead("warhead_nuclear_emp", WarheadKind.NUCLEAR_EMP);
    public static final WarheadItem WARHEAD_NUCLEAR_SALTED = registerWarhead("warhead_nuclear_salted", WarheadKind.NUCLEAR_SALTED);
    public static final WarheadItem WARHEAD_NUCLEAR_NEUTRON = registerWarhead("warhead_nuclear_neutron", WarheadKind.NUCLEAR_NEUTRON);

    // Modular Upgrade / Countermeasure Modules
    public static final MunitionModuleItem MOD_ECCM = registerModule("mod_eccm", MunitionModuleKind.ECCM);
    public static final MunitionModuleItem MOD_STEALTH = registerModule("mod_stealth", MunitionModuleKind.STEALTH);
    public static final MunitionModuleItem MOD_CHAFF = registerModule("mod_chaff", MunitionModuleKind.CHAFF);
    public static final MunitionModuleItem MOD_MARV = registerModule("mod_marv", MunitionModuleKind.MARV);
    public static final MunitionModuleItem MOD_RADIO_LINK = registerModule("mod_radio_link", MunitionModuleKind.RADIO_LINK);
    public static final MunitionModuleItem MOD_SATCOM_LINK = registerModule("mod_satcom_link", MunitionModuleKind.SATCOM_LINK);
    public static final MunitionModuleItem MOD_THERMAL_OPTICS = registerModule("mod_thermal_optics", MunitionModuleKind.THERMAL);

    // Tactical Optics & Headgear
    public static final com.conasg.modernwarfare.mc.thermal.ThermalHelmetItem THERMAL_HELMET =
            registerItem("thermal_helmet", com.conasg.modernwarfare.mc.thermal.ThermalHelmetItem::new);
    public static final UniformItem COMBAT_HELMET = registerItem("combat_helmet", props -> new UniformItem(props, ArmorType.HELMET));
    public static final UniformItem BODY_ARMOUR = registerItem("body_armour", props -> new UniformItem(props, ArmorType.CHESTPLATE));
    public static final UniformItem COMBAT_TROUSERS = registerItem("combat_trousers", props -> new UniformItem(props, ArmorType.LEGGINGS));
    public static final UniformItem COMBAT_BOOTS = registerItem("combat_boots", props -> new UniformItem(props, ArmorType.BOOTS));
    public static final CamoKitItem WOODLAND_CAMO_KIT = registerItem("woodland_camo_kit", props -> new CamoKitItem(props, CamoPattern.WOODLAND));
    public static final CamoKitItem DESERT_CAMO_KIT = registerItem("desert_camo_kit", props -> new CamoKitItem(props, CamoPattern.DESERT));
    public static final CamoKitItem ARCTIC_CAMO_KIT = registerItem("arctic_camo_kit", props -> new CamoKitItem(props, CamoPattern.ARCTIC));
    public static final VehiclePaintKitItem FACTORY_PAINT_KIT = registerItem("factory_paint_kit", props -> new VehiclePaintKitItem(props, VehiclePaint.FACTORY));
    public static final VehiclePaintKitItem WOODLAND_PAINT_KIT = registerItem("woodland_paint_kit", props -> new VehiclePaintKitItem(props, VehiclePaint.WOODLAND));
    public static final VehiclePaintKitItem DESERT_PAINT_KIT = registerItem("desert_paint_kit", props -> new VehiclePaintKitItem(props, VehiclePaint.DESERT));
    public static final VehiclePaintKitItem ARCTIC_PAINT_KIT = registerItem("arctic_paint_kit", props -> new VehiclePaintKitItem(props, VehiclePaint.ARCTIC));

    // Legacy pre-baked variants (kept registered for existing world save & test compatibility; hidden from Creative Tab)
    public static final BallisticMissileItem BALLISTIC_HE =
            registerBallisticRound("ballistic_missile_he", () -> new HighExplosiveWarhead(7.0, 10.0, true));
    public static final BallisticMissileItem BALLISTIC_CLUSTER =
            registerBallisticRound("ballistic_missile_cluster", ClusterWarhead::new);
    public static final BallisticMissileItem BALLISTIC_BUNKER_BUSTER =
            registerBallisticRound("ballistic_missile_bunker_buster", BunkerBusterWarhead::new);
    public static final BallisticMissileItem BALLISTIC_BLISTER =
            registerBallisticRound("ballistic_missile_blister", () -> new ChemicalWarhead(ChemicalAgent.BLISTER, 15.0, 10.0));
    public static final BallisticMissileItem BALLISTIC_NERVE =
            registerBallisticRound("ballistic_missile_nerve", () -> new ChemicalWarhead(ChemicalAgent.NERVE, 15.0, 10.0));
    public static final BallisticMissileItem BALLISTIC_NAPALM =
            registerBallisticRound("ballistic_missile_napalm", () -> new NapalmWarhead(16.0, 6.0));

    public static final CruiseMissileItem MISSILE_ITEM =
            registerCruiseRound("cruise_missile", MarkerWarhead::new);
    public static final CruiseMissileItem MISSILE_HE =
            registerCruiseRound("cruise_missile_he", HighExplosiveWarhead::new);
    public static final CruiseMissileItem MISSILE_INERT =
            registerCruiseRound("cruise_missile_inert", InertWarhead::new);
    public static final CruiseMissileItem MISSILE_AIRBURST =
            registerCruiseRound("cruise_missile_airburst", AirburstWarhead::new);
    public static final CruiseMissileItem MISSILE_BLISTER =
            registerCruiseRound("cruise_missile_blister", () -> new ChemicalWarhead(ChemicalAgent.BLISTER, 10.0, 10.0));
    public static final CruiseMissileItem MISSILE_NERVE =
            registerCruiseRound("cruise_missile_nerve", () -> new ChemicalWarhead(ChemicalAgent.NERVE, 10.0, 10.0));
    public static final CruiseMissileItem MISSILE_BUNKER_BUSTER =
            registerCruiseRound("cruise_missile_bunker_buster", BunkerBusterWarhead::new);
    public static final CruiseMissileItem MISSILE_CLUSTER =
            registerCruiseRound("cruise_missile_cluster", ClusterWarhead::new);
    public static final CruiseMissileItem MISSILE_NAPALM =
            registerCruiseRound("cruise_missile_napalm", () -> new NapalmWarhead(12.0, 6.0));

    public static final Item INTERCEPTOR_ROCKET_ITEM = registerItem("interceptor_rocket", Item::new);
    public static final Item ASSAULT_RIFLE = registerItem("assault_rifle", props -> new GunItem(props, GunKind.ASSAULT_RIFLE));
    public static final Item LIGHT_MACHINE_GUN = registerItem("light_machine_gun", props -> new GunItem(props, GunKind.LIGHT_MACHINE_GUN));
    public static final Item MARKSMAN_RIFLE = registerItem("marksman_rifle", props -> new GunItem(props, GunKind.MARKSMAN_RIFLE));
    public static final Item MARKSMAN_ROUNDS = registerItem("marksman_rounds", Item::new);
    public static final Item PIERCING_ROUNDS = registerItem("piercing_rounds", Item::new);
    public static final Item ANTI_TANK_LAUNCHER = registerItem("anti_tank_launcher", props -> new GunItem(props, GunKind.ANTI_TANK_LAUNCHER));
    /** What is left of a launcher. */
    public static final Item EMPTY_LAUNCHER_TUBE = registerItem("empty_launcher_tube", props -> new Item(props.stacksTo(16)));
    /** Only the sight. It is kept, and a new {@link #JAVELIN_TUBE} goes on for each shot. */
    public static final Item JAVELIN = registerItem("javelin", props -> new GunItem(props, GunKind.JAVELIN));
    public static final Item JAVELIN_TUBE = registerItem("javelin_tube", props -> new Item(props.stacksTo(4)));
    /** Gripstock with open ring sight and IFF antenna. A fresh {@link #STINGER_TUBE} clips on for each shot. */
    public static final Item STINGER = registerItem("stinger", props -> new GunItem(props, GunKind.STINGER));
    public static final Item STINGER_TUBE = registerItem("stinger_tube", props -> new Item(props.stacksTo(4)));
    /** Fires nothing: it breaks the radio link of a drone in front of it. */
    public static final Item DRONE_JAMMER = registerItem("drone_jammer", props -> new GunItem(props, GunKind.DRONE_JAMMER));
    public static final Item DEFIBRILLATOR = registerItem("defibrillator", com.conasg.modernwarfare.mc.medic.DefibrillatorItem::new);
    public static final Item JAMMER_BATTERY = registerItem("jammer_battery", JammerBatteryItem::new);
    public static final AttachmentItem GUN_RED_DOT = registerAttachment(Attachment.RED_DOT);
    public static final AttachmentItem GUN_SCOPE = registerAttachment(Attachment.SCOPE);
    public static final AttachmentItem GUN_LONG_SCOPE = registerAttachment(Attachment.LONG_SCOPE);
    public static final AttachmentItem GUN_SUPPRESSOR = registerAttachment(Attachment.SUPPRESSOR);

    /** The stocks, grips, magazines and the bipod, which nothing asks for by name. */
    public static final java.util.Map<Attachment, AttachmentItem> GUN_PARTS_ITEMS = registerParts();

    private static java.util.Map<Attachment, AttachmentItem> registerParts() {
        java.util.Map<Attachment, AttachmentItem> parts = new java.util.EnumMap<>(Attachment.class);
        for (Attachment attachment : Attachment.values()) {
            switch (attachment.place()) {
                case SIGHT, FRONT, MUZZLE -> { } // above
                case STOCK, REAR_GRIP, MAGAZINE, LOWER_RAIL, SIDE_RAIL -> parts.put(attachment, registerAttachment(attachment));
            }
        }
        return java.util.Collections.unmodifiableMap(parts);
    }

    private static AttachmentItem registerAttachment(Attachment attachment) {
        return registerItem("gun_" + attachment.id(), props -> new AttachmentItem(props, attachment));
    }

    /** Up to 99 in one place, as a belt takes 200. */
    public static final Item RIFLE_ROUNDS = registerItem("rifle_rounds", props -> new Item(props.stacksTo(99)));
    public static final Item FRAG_GRENADE = registerGrenade(GrenadeKind.FRAG);
    /** Also what a vehicle's smoke tubes take. */
    public static final Item SMOKE_GRENADE_ITEM = registerGrenade(GrenadeKind.SMOKE);
    public static final Item INCENDIARY_GRENADE = registerGrenade(GrenadeKind.INCENDIARY);
    public static final Item FLASHBANG = registerGrenade(GrenadeKind.FLASHBANG);
    public static final Item TEAR_GAS_GRENADE = registerGrenade(GrenadeKind.TEAR_GAS);
    public static final Item ANTI_TANK_MINE = registerCharge(ChargeKind.ANTI_TANK_MINE);
    public static final Item ANTI_PERSONNEL_MINE = registerCharge(ChargeKind.ANTI_PERSONNEL_MINE);
    public static final Item CLAYMORE = registerCharge(ChargeKind.CLAYMORE);
    public static final Item C4 = registerCharge(ChargeKind.C4);
    public static final Item MINE_DETECTOR = registerItem("mine_detector", com.conasg.modernwarfare.mc.charge.MineDetectorItem::new);
    public static final Item DETONATOR = registerItem("detonator", props -> new DetonatorItem(props.stacksTo(1)));
    public static final Item ARMOUR_PIERCING_SHELLS = registerItem("armour_piercing_shells",
            props -> new ShellBoxItem(props.stacksTo(16), ShellKind.ARMOUR_PIERCING));
    public static final Item EXPLOSIVE_SHELLS = registerItem("explosive_shells",
            props -> new ShellBoxItem(props.stacksTo(16), ShellKind.EXPLOSIVE));
    public static final Item MACHINE_GUN_BELT = registerItem("machine_gun_belt",
            props -> new ShellBoxItem(props.stacksTo(16), ShellKind.BULLET));
    public static final Item TOW_MISSILE = registerItem("tow_missile",
            props -> new ShellBoxItem(props.stacksTo(4), ShellKind.MISSILE));
    public static final Item HEAT_ROUND = registerItem("heat_round",
            props -> new ShellBoxItem(props.stacksTo(8), ShellKind.HEAT));
    public static final Item SABOT_ROUND = registerItem("sabot_round",
            props -> new ShellBoxItem(props.stacksTo(8), ShellKind.SABOT));
    public static final Item HOWITZER_SHELL = registerItem("howitzer_shell",
            props -> new ShellBoxItem(props.stacksTo(16), ShellKind.HOWITZER));
    public static final Item HOWITZER_INCENDIARY_SHELL = registerItem("howitzer_incendiary_shell",
            props -> new ShellBoxItem(props.stacksTo(16), ShellKind.THERMITE));
    public static final Item HOWITZER_MINE_SHELL = registerItem("howitzer_mine_shell",
            props -> new ShellBoxItem(props.stacksTo(16), ShellKind.MINES));
    public static final Item HOWITZER_SMOKE_SHELL = registerItem("howitzer_smoke_shell",
            props -> new ShellBoxItem(props.stacksTo(16), ShellKind.SMOKE));
    public static final Item HOWITZER_ILLUMINATION_SHELL = registerItem("howitzer_illumination_shell",
            props -> new ShellBoxItem(props.stacksTo(16), ShellKind.ILLUMINATION));
    /** What goes into {@link #HOWITZER_INCENDIARY_SHELL} and {@link #MORTAR_INCENDIARY_ROUND}. */
    public static final Item MAGNESIUM_THERMITE = registerItem("magnesium_thermite", Item::new);
    /** Folded up; it is set down on the ground and picked up again. */
    public static final Item MORTAR = registerItem("mortar", props -> new MortarItem(props.stacksTo(1)));
    public static final Item MORTAR_ROUND = registerItem("mortar_round", props -> new Item(props.stacksTo(16)));
    public static final Item MORTAR_INCENDIARY_ROUND = registerItem("mortar_incendiary_round", props -> new Item(props.stacksTo(16)));
    public static final Item MORTAR_SMOKE_ROUND = registerItem("mortar_smoke_round", props -> new Item(props.stacksTo(16)));
    public static final Item MORTAR_ILLUMINATION_ROUND = registerItem("mortar_illumination_round", props -> new Item(props.stacksTo(16)));
    public static final Item CHAIN_GUN_ROUNDS = registerItem("chain_gun_rounds",
            props -> new ShellBoxItem(props.stacksTo(16), ShellKind.CHAIN_GUN));
    public static final Item FIGHTER_GUN_ROUNDS = registerItem("fighter_gun_rounds",
            props -> new ShellBoxItem(props.stacksTo(16), ShellKind.FIGHTER_GUN));
    public static final Item FLAK_ROUNDS = registerItem("flak_rounds",
            props -> new ShellBoxItem(props.stacksTo(16), ShellKind.FLAK));
    public static final Item FLAK_PIERCING_ROUNDS = registerItem("flak_piercing_rounds",
            props -> new ShellBoxItem(props.stacksTo(16), ShellKind.FLAK_PIERCING));
    public static final Item AIRCRAFT_ROCKETS = registerItem("aircraft_rockets",
            props -> new ShellBoxItem(props.stacksTo(16), ShellKind.ROCKET));
    public static final Item HUNTER_MISSILE = registerItem("hunter_missile",
            props -> new ShellBoxItem(props.stacksTo(4), ShellKind.HUNTER));
    public static final Item GUIDED_BOMB = registerItem("guided_bomb",
            props -> new ShellBoxItem(props.stacksTo(4), ShellKind.GUIDED_BOMB));
    public static final Item RADAR_MISSILE = registerItem("radar_missile",
            props -> new ShellBoxItem(props.stacksTo(4), ShellKind.HARM));
    public static final Item GRAVITY_BOMB_ITEM = registerItem("gravity_bomb",
            props -> new GravityBombItem(props.stacksTo(16)));
    public static final Item PARACHUTE = registerItem("parachute",
            props -> new ParachuteItem(props.durability(40).repairable(net.minecraft.tags.ItemTags.WOOL)));
    public static final Item ARTILLERY_ROCKET_ITEM = registerItem("artillery_rocket", Item::new);
    public static final Item ARTILLERY_INCENDIARY_ROCKET = registerItem("artillery_incendiary_rocket", Item::new);
    public static final Item ARTILLERY_MINE_ROCKET = registerItem("artillery_mine_rocket", Item::new);
    public static final Item GUIDED_ROCKET = registerItem("guided_rocket", props -> new Item(props.stacksTo(16)));
    public static final Item TUNGSTEN_ROCKET = registerItem("tungsten_rocket", props -> new Item(props.stacksTo(16)));
    public static final Item TACTICAL_MISSILE = registerItem("tactical_missile", props -> new Item(props.stacksTo(4)));
    public static final Item ROCKET_POD = registerItem("rocket_pod",
            props -> new RocketPodItem(props.stacksTo(1), PodKind.ROCKETS, PodKind.ROCKETS.full()));
    public static final Item MISSILE_POD = registerItem("missile_pod",
            props -> new RocketPodItem(props.stacksTo(1), PodKind.MISSILE, PodKind.MISSILE.full()));
    public static final Item TUNGSTEN_POD = registerItem("tungsten_pod",
            props -> new RocketPodItem(props.stacksTo(1), PodKind.TUNGSTEN, PodKind.TUNGSTEN.full()));
    public static final Item EMPTY_POD = registerItem("empty_pod",
            props -> new RocketPodItem(props.stacksTo(1), PodKind.ROCKETS, 0));
    public static final Item ABM_ROCKET_ITEM = registerItem("abm_rocket", Item::new);
    public static final Item CIWS_AMMO_ITEM = registerItem("ciws_ammo", props -> new Item(props.stacksTo(16)));
    public static final DesignatorItem DESIGNATOR =
            registerItem("target_designator", props -> new DesignatorItem(props.stacksTo(1)));
    public static final TransponderItem TRANSPONDER =
            registerItem("iff_transponder", props -> new TransponderItem(props.stacksTo(1)));

    // --- Menus ---

    public static final MenuType<BatteryMenu> BATTERY_MENU =
            registerBlockMenu("battery", BatteryMenu::new);
    public static final MenuType<LauncherMenu> LAUNCHER_MENU =
            registerBlockMenu("launcher", LauncherMenu::new);
    public static final MenuType<AssemblyBenchMenu> ASSEMBLY_BENCH_MENU =
            registerBlockMenu("assembly_bench", AssemblyBenchMenu::new);
    public static final MenuType<WeaponBenchMenu> WEAPON_BENCH_MENU =
            registerBlockMenu("weapon_bench", WeaponBenchMenu::new);

    public static final MenuType<com.conasg.modernwarfare.mc.body.BodyMenu> BODY_MENU = Registry.register(BuiltInRegistries.MENU, ModernWarfare.id("body"),
            new ExtendedMenuType<>(com.conasg.modernwarfare.mc.body.BodyMenu::new, net.minecraft.network.codec.ByteBufCodecs.VAR_INT));
    public static final MenuType<VehicleBayMenu> VEHICLE_BAY_MENU =
            registerBlockMenu("vehicle_bay", VehicleBayMenu::new);

    // --- Creative Tab ---

    public static final CreativeModeTab TAB = ModernWarfareCreativeTab.register();

    public static void register() {
        RadarRegistrations.register();
        // Items that older worlds still hold
        BuiltInRegistries.ITEM.addAlias(ModernWarfare.id("warhead_he_medium"), ModernWarfare.id("warhead_he"));
        BuiltInRegistries.ITEM.addAlias(ModernWarfare.id("warhead_he_heavy"), ModernWarfare.id("warhead_he"));
        BuiltInRegistries.ITEM.addAlias(ModernWarfare.id("warhead_du_bunker_buster"), ModernWarfare.id("warhead_heavy_bunker_buster"));
        BuiltInRegistries.ITEM.addAlias(ModernWarfare.id("cruise_missile_he_medium"), ModernWarfare.id("cruise_missile_he"));
        BuiltInRegistries.ITEM.addAlias(ModernWarfare.id("cruise_missile_he_heavy"), ModernWarfare.id("cruise_missile_he"));
    }

    // --- Helpers ---

    private static <T extends Entity> EntityType<T> registerEntity(
            String name, EntityType.EntityFactory<T> factory, float width, float height) {
        return registerEntity(name, factory, width, height, 12, 1);
    }

    private static <T extends Entity> EntityType<T> registerEntity(
            String name, EntityType.EntityFactory<T> factory, float width, float height,
            int trackingRange, int updateInterval) {
        Identifier id = ModernWarfare.id(name);
        ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, id);
        return Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
                EntityType.Builder.of(factory, MobCategory.MISC)
                        .sized(width, height)
                        .clientTrackingRange(trackingRange)
                        .updateInterval(updateInterval)
                        .build(key));
    }

    private static <T> DataComponentType<T> registerDataComponent(
            String name, Codec<T> codec,
            StreamCodec<? super RegistryFriendlyByteBuf, T> streamCodec) {
        return Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, ModernWarfare.id(name),
                DataComponentType.<T>builder()
                        .persistent(codec)
                        .networkSynchronized(streamCodec)
                        .build());
    }

    private static <I extends Item> I registerItem(String name, Function<Item.Properties, I> factory) {
        Identifier id = ModernWarfare.id(name);
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id);
        return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(new Item.Properties().setId(key)));
    }

    private static <B extends Block> B registerBlock(String name, Function<BlockBehaviour.Properties, B> factory) {
        Identifier id = ModernWarfare.id(name);
        ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, id);
        return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(BlockBehaviour.Properties.of().setId(key)));
    }

    /** As thick as this and too high to jump over. */
    private static VoxelShape trap(double half) {
        return Shapes.box(0.5 - half, 0, 0.5 - half, 0.5 + half, TankTrap.HEIGHT, 0.5 + half);
    }

    private static BlockItem registerBlockItem(String name, Block block) {
        Identifier id = ModernWarfare.id(name);
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id);
        return Registry.register(BuiltInRegistries.ITEM, key,
                new BlockItem(block, new Item.Properties().setId(key).useBlockDescriptionPrefix()));
    }

    private static Item registerCharge(ChargeKind kind) {
        return registerItem(kind.id(), props -> new ChargeItem(props.stacksTo(16), kind));
    }

    private static Item registerGrenade(GrenadeKind kind) {
        return registerItem(kind.item(), props -> new GrenadeItem(props.stacksTo(16), kind));
    }

    private static DroneItem registerDrone(String name, DroneType type) {
        return registerItem(name, props -> new DroneItem(props, type));
    }

    private static CruiseMissileItem registerCruiseRound(String name, Supplier<Warhead> warheadFactory) {
        return registerItem(name, props -> new CruiseMissileItem(props, warheadFactory));
    }

    private static BallisticMissileItem registerBallisticRound(String name, Supplier<Warhead> warheadFactory) {
        return registerItem(name, props -> new BallisticMissileItem(props, warheadFactory));
    }

    private static WarheadItem registerWarhead(String name, WarheadKind kind) {
        return registerItem(name, props -> new WarheadItem(props.stacksTo(16), kind));
    }

    private static MunitionModuleItem registerModule(String name, MunitionModuleKind kind) {
        return registerItem(name, props -> new MunitionModuleItem(props.stacksTo(16), kind));
    }

    private static <M extends AbstractContainerMenu> MenuType<M> registerBlockMenu(
            String name, BlockMenuFactory<M> factory) {
        return Registry.register(BuiltInRegistries.MENU, ModernWarfare.id(name),
                new ExtendedMenuType<>(factory::create, BlockPos.STREAM_CODEC));
    }

    private static <B extends Block, E extends BlockEntity> BlockEntityRegistration<B, E> registerBlockEntity(
            String name,
            Function<BlockBehaviour.Properties, ? extends B> blockFactory,
            float destroyTime,
            float explosionResistance,
            boolean noOcclusion,
            FabricBlockEntityTypeBuilder.Factory<E> blockEntityFactory) {
        Identifier id = ModernWarfare.id(name);
        ResourceKey<Block> blockKey = ResourceKey.create(Registries.BLOCK, id);
        BlockBehaviour.Properties props = BlockBehaviour.Properties.of()
                .setId(blockKey)
                .strength(destroyTime, explosionResistance);
        if (noOcclusion) {
            props = props.noOcclusion();
        } else {
            props = props.requiresCorrectToolForDrops();
        }
        B block = Registry.register(BuiltInRegistries.BLOCK, blockKey, blockFactory.apply(props));
        BlockEntityType<E> blockEntity = Registry.register(
                BuiltInRegistries.BLOCK_ENTITY_TYPE, id,
                FabricBlockEntityTypeBuilder.create(blockEntityFactory, block).build());
        BlockItem item = registerBlockItem(name, block);
        return new BlockEntityRegistration<>(block, blockEntity, item);
    }

    private record BlockEntityRegistration<B extends Block, E extends BlockEntity>(
            B block,
            BlockEntityType<E> blockEntity,
            BlockItem item) {
    }

    @FunctionalInterface
    private interface BlockMenuFactory<M extends AbstractContainerMenu> {
        M create(int windowId, Inventory inventory, BlockPos blockPos);
    }
}
