package com.conasg.modernwarfare.mc.registry;

import com.conasg.modernwarfare.mc.flag.Flags;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.industrial.IndustrialMachines;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

import java.util.List;

/** Defines the curated display order for the mod's creative inventory tab. */
public final class ModernWarfareCreativeTab {

    private ModernWarfareCreativeTab() {
    }

    public static CreativeModeTab register() {
        return Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, ModernWarfare.id("modern_warfare"),
                FabricCreativeModeTab.builder()
                        .title(Component.translatable("itemGroup.modern_warfare"))
                        .icon(() -> {
                            ItemStack icon = new ItemStack(ModernWarfareRegistries.MISSILE_ITEM);
                            icon.set(DataComponents.ITEM_MODEL, ModernWarfare.id("tab_icon"));
                            return icon;
                        })
                        .displayItems((parameters, output) ->
                                items().forEach(item -> {
                                    output.accept(item);
                                    if (item == ModernWarfareRegistries.GUN_SUPPRESSOR) {
                                        ModernWarfareRegistries.GUN_PARTS_ITEMS.values().forEach(output::accept);
                                    }
                                }))
                        .build());
    }

    private static List<ItemLike> items() {
        return List.of(
                // Launchers & Command
                ModernWarfareRegistries.ASSEMBLY_BENCH_ITEM,
                ModernWarfareRegistries.WEAPON_BENCH_ITEM,
                ModernWarfareRegistries.VEHICLE_BAY_ITEM,
                ModernWarfareRegistries.LAUNCHER_ITEM,
                ModernWarfareRegistries.BALLISTIC_LAUNCHER_ITEM,
                ModernWarfareRegistries.SILO_HATCH_ITEM,
                ModernWarfareRegistries.DRONE_RAIL_ITEM,
                ModernWarfareRegistries.CONSOLE_ITEM,
                ModernWarfareRegistries.PANEL_ITEM,
                ModernWarfareRegistries.STRIKE_MONITOR_ITEM,
                ModernWarfareRegistries.UAV_MONITOR_ITEM,
                ModernWarfareRegistries.DRONE_TERMINAL_ITEM,
                ModernWarfareRegistries.COMBAT_DRONE_MONITOR_ITEM,
                ModernWarfareRegistries.CCTV_MONITOR_ITEM,
                ModernWarfareRegistries.SECURITY_CAMERA_ITEM,
                ModernWarfareRegistries.FIELD_CAMERA_ITEM,
                // Air Defence & Sensors
                ModernWarfareRegistries.RADAR_ITEM,
                ModernWarfareRegistries.RADAR_MEDIUM_ITEM,
                ModernWarfareRegistries.RADAR_ARRAY_ITEM,
                ModernWarfareRegistries.BATTERY_ITEM,
                ModernWarfareRegistries.INTERCEPTOR_ROCKET_ITEM,
                ModernWarfareRegistries.ABM_BATTERY_ITEM,
                ModernWarfareRegistries.ABM_ROCKET_ITEM,
                ModernWarfareRegistries.LASER_TURRET_ITEM,
                ModernWarfareRegistries.CIWS_ITEM,
                ModernWarfareRegistries.CIWS_AMMO_ITEM,
                ModernWarfareRegistries.JAMMER_ITEM,
                ModernWarfareRegistries.ARTILLERY_ROCKET_ITEM,
                ModernWarfareRegistries.ARTILLERY_INCENDIARY_ROCKET,
                ModernWarfareRegistries.ARTILLERY_MINE_ROCKET,
                ModernWarfareRegistries.ASSAULT_RIFLE,
                ModernWarfareRegistries.LIGHT_MACHINE_GUN,
                ModernWarfareRegistries.MARKSMAN_RIFLE,
                ModernWarfareRegistries.ANTI_TANK_LAUNCHER,
                ModernWarfareRegistries.JAVELIN,
                ModernWarfareRegistries.JAVELIN_TUBE,
                ModernWarfareRegistries.STINGER,
                ModernWarfareRegistries.STINGER_TUBE,
                ModernWarfareRegistries.DRONE_JAMMER,
                ModernWarfareRegistries.JAMMER_BATTERY,
                ModernWarfareRegistries.DEFIBRILLATOR,
                ModernWarfareRegistries.GUN_RED_DOT,
                ModernWarfareRegistries.GUN_SCOPE,
                ModernWarfareRegistries.GUN_LONG_SCOPE,
                ModernWarfareRegistries.GUN_SUPPRESSOR,
                ModernWarfareRegistries.RIFLE_ROUNDS,
                ModernWarfareRegistries.MARKSMAN_ROUNDS,
                ModernWarfareRegistries.PIERCING_ROUNDS,
                ModernWarfareRegistries.FRAG_GRENADE,
                ModernWarfareRegistries.SMOKE_GRENADE_ITEM,
                ModernWarfareRegistries.INCENDIARY_GRENADE,
                ModernWarfareRegistries.FLASHBANG,
                ModernWarfareRegistries.TEAR_GAS_GRENADE,
                ModernWarfareRegistries.ANTI_TANK_MINE,
                ModernWarfareRegistries.ANTI_PERSONNEL_MINE,
                ModernWarfareRegistries.CLAYMORE,
                ModernWarfareRegistries.C4,
                ModernWarfareRegistries.DETONATOR,
                ModernWarfareRegistries.MINE_DETECTOR,
                Flags.SMALL_ITEM,
                Flags.LARGE_ITEM,
                Flags.BANNER_ITEM,
                ModernWarfareRegistries.BARBED_WIRE_ITEM,
                ModernWarfareRegistries.STEEL_HEDGEHOG_ITEM,
                ModernWarfareRegistries.DRAGONS_TOOTH_ITEM,
                ModernWarfareRegistries.ARMOUR_PIERCING_SHELLS,
                ModernWarfareRegistries.EXPLOSIVE_SHELLS,
                ModernWarfareRegistries.MACHINE_GUN_BELT,
                ModernWarfareRegistries.TOW_MISSILE,
                ModernWarfareRegistries.HEAT_ROUND,
                ModernWarfareRegistries.SABOT_ROUND,
                ModernWarfareRegistries.HOWITZER_SHELL,
                ModernWarfareRegistries.HOWITZER_INCENDIARY_SHELL,
                ModernWarfareRegistries.HOWITZER_MINE_SHELL,
                ModernWarfareRegistries.HOWITZER_SMOKE_SHELL,
                ModernWarfareRegistries.HOWITZER_ILLUMINATION_SHELL,
                ModernWarfareRegistries.MORTAR,
                ModernWarfareRegistries.MORTAR_ROUND,
                ModernWarfareRegistries.MORTAR_INCENDIARY_ROUND,
                ModernWarfareRegistries.MORTAR_SMOKE_ROUND,
                ModernWarfareRegistries.MORTAR_ILLUMINATION_ROUND,
                ModernWarfareRegistries.MAGNESIUM_THERMITE,
                ModernWarfareRegistries.CHAIN_GUN_ROUNDS,
                ModernWarfareRegistries.FIGHTER_GUN_ROUNDS,
                ModernWarfareRegistries.FLAK_ROUNDS,
                ModernWarfareRegistries.FLAK_PIERCING_ROUNDS,
                ModernWarfareRegistries.AIRCRAFT_ROCKETS,
                ModernWarfareRegistries.HUNTER_MISSILE,
                ModernWarfareRegistries.RADAR_MISSILE,
                ModernWarfareRegistries.GRAVITY_BOMB_ITEM,
                ModernWarfareRegistries.GUIDED_BOMB,
                ModernWarfareRegistries.GUIDED_ROCKET,
                ModernWarfareRegistries.TUNGSTEN_ROCKET,
                ModernWarfareRegistries.TACTICAL_MISSILE,
                ModernWarfareRegistries.ROCKET_POD,
                ModernWarfareRegistries.TUNGSTEN_POD,
                ModernWarfareRegistries.MISSILE_POD,
                ModernWarfareRegistries.EMPTY_POD,
                // Infrastructure & Tools
                ModernWarfareRegistries.SIREN_ITEM,
                ModernWarfareRegistries.RUNWAY_LIGHT_ITEM,
                ModernWarfareRegistries.LANDING_PAD_ITEM,
                ModernWarfareRegistries.PARACHUTE,
                ModernWarfareRegistries.BASE_STATION_ITEM,
                ModernWarfareRegistries.FIELD_RELAY_ITEM,
                ModernWarfareRegistries.TACTICAL_TABLET,
                ModernWarfareRegistries.DESIGNATOR,
                ModernWarfareRegistries.TRANSPONDER,
                ModernWarfareRegistries.TACTICAL_RADIO,
                // Modular Airframes & Drones
                ModernWarfareRegistries.MISSILE_ITEM,
                ModernWarfareRegistries.BALLISTIC_MISSILE_ITEM,
                ModernWarfareRegistries.MIRV_BALLISTIC_MISSILE_ITEM,
                ModernWarfareRegistries.OWA_DRONE_ITEM,
                ModernWarfareRegistries.DRONE_ITEM,
                ModernWarfareRegistries.DRONE_STRIKE_ITEM,
                ModernWarfareRegistries.DRONE_BOMBER_ITEM,
                ModernWarfareRegistries.BOMBLET_ITEM,
                ModernWarfareRegistries.ANTI_TANK_WARHEAD,
                ModernWarfareRegistries.DRONE_CONTROLLER,
                // Modular Warheads
                ModernWarfareRegistries.WARHEAD_DUMMY,
                ModernWarfareRegistries.WARHEAD_HE,
                ModernWarfareRegistries.WARHEAD_AIRBURST,
                ModernWarfareRegistries.WARHEAD_CLUSTER,
                ModernWarfareRegistries.WARHEAD_BUNKER_BUSTER,
                ModernWarfareRegistries.WARHEAD_HEAVY_BUNKER_BUSTER,
                ModernWarfareRegistries.WARHEAD_NAPALM,
                ModernWarfareRegistries.WARHEAD_THERMOBARIC_LIGHT,
                ModernWarfareRegistries.WARHEAD_THERMOBARIC,
                ModernWarfareRegistries.WARHEAD_BLISTER,
                ModernWarfareRegistries.WARHEAD_NERVE,
                ModernWarfareRegistries.WARHEAD_NUCLEAR,
                ModernWarfareRegistries.WARHEAD_NUCLEAR_AIRBURST,
                ModernWarfareRegistries.WARHEAD_NUCLEAR_EMP,
                ModernWarfareRegistries.WARHEAD_NUCLEAR_SALTED,
                ModernWarfareRegistries.WARHEAD_NUCLEAR_NEUTRON,
                // Upgrade / Countermeasure & Comms Modules
                ModernWarfareRegistries.MOD_ECCM,
                ModernWarfareRegistries.MOD_STEALTH,
                ModernWarfareRegistries.MOD_CHAFF,
                ModernWarfareRegistries.MOD_MARV,
                ModernWarfareRegistries.MOD_RADIO_LINK,
                ModernWarfareRegistries.MOD_SATCOM_LINK,
                ModernWarfareRegistries.MOD_THERMAL_OPTICS,
                // Tactical Headgear & Military Camo CBRN Suit
                ModernWarfareRegistries.COMBAT_HELMET,
                ModernWarfareRegistries.THERMAL_HELMET,
                ModernWarfareRegistries.BODY_ARMOUR,
                ModernWarfareRegistries.COMBAT_TROUSERS,
                ModernWarfareRegistries.COMBAT_BOOTS,
                ModernWarfareRegistries.WOODLAND_CAMO_KIT,
                ModernWarfareRegistries.DESERT_CAMO_KIT,
                ModernWarfareRegistries.ARCTIC_CAMO_KIT,
                ModernWarfareRegistries.FACTORY_PAINT_KIT,
                ModernWarfareRegistries.WOODLAND_PAINT_KIT,
                ModernWarfareRegistries.DESERT_PAINT_KIT,
                ModernWarfareRegistries.ARCTIC_PAINT_KIT,
                IndustrialMachines.CAMO_CBRN_HELMET,
                IndustrialMachines.CAMO_CBRN_CHESTPLATE,
                IndustrialMachines.CAMO_CBRN_LEGGINGS,
                IndustrialMachines.CAMO_CBRN_BOOTS,
                // Military ModernWarfare Components & Weapons-Grade Nuclear Materials
                IndustrialMaterials.SOLID_PROPELLANT,
                IndustrialMaterials.GUIDANCE_COMPUTER,
                IndustrialMaterials.ROCKET_MOTOR,
                IndustrialMaterials.WARHEAD_SHELL,
                IndustrialMaterials.CBRN_FABRIC,
                IndustrialMaterials.ENRICHED_URANIUM_DUST,
                IndustrialMaterials.ENRICHED_URANIUM_INGOT,
                IndustrialMaterials.FISSILE_CORE);
    }
}
