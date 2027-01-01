package com.conasg.modernwarfare.mc;

import com.conasg.modernwarfare.core.vehicle.Alarms;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

import java.util.Locale;
import java.util.EnumMap;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Every mod sound event, plus the volume/pitch/timing constants that shape them.
 */
public final class ModernWarfareSounds {

    public static final SoundEvent COLD_LAUNCH = registerSound("cold_launch");
    public static final SoundEvent MISSILE_LAUNCH = registerSound("missile_launch");
    public static final SoundEvent MISSILE_FLIGHT = registerSound("missile_flight");
    public static final SoundEvent MISSILE_FLIGHT_DISTANT = registerSound("missile_flight_distant");
    public static final SoundEvent INTERCEPTOR_LAUNCH = registerSound("interceptor_launch");
    public static final SoundEvent INTERCEPTOR_FLIGHT = registerSound("interceptor_flight");
    public static final SoundEvent RADAR_DETECT = registerSound("radar_detect");
    public static final SoundEvent CONSOLE_CLICK = registerSound("console_click");
    public static final SoundEvent CONSOLE_LAUNCH = registerSound("console_launch");
    public static final SoundEvent SIREN = registerSound("siren");
    public static final SoundEvent DRONE_ROTOR = registerSound("drone_rotor");
    public static final SoundEvent TRACK_CLATTER = registerSound("track_clatter");
    public static final SoundEvent ROTOR_BLADES = registerSound("rotor_blades");
    public static final SoundEvent ROTOR_FAR = registerSound("rotor_far");
    public static final SoundEvent TANDEM_ROTOR_BLADES = registerSound("tandem_rotor_blades");
    public static final SoundEvent TANDEM_ROTOR_FAR = registerSound("tandem_rotor_far");
    public static final SoundEvent TANDEM_ROTOR_SLAP = registerSound("tandem_rotor_slap");
    public static final SoundEvent TANDEM_TURBINE = registerSound("tandem_turbine");
    public static final SoundEvent ROTOR_TURBINE = registerSound("rotor_turbine");
    public static final SoundEvent FAN_NEAR = registerSound("fan_near");
    public static final SoundEvent FAN_FAR = registerSound("fan_far");
    public static final SoundEvent PROPELLER_NEAR = registerSound("propeller_near");
    public static final SoundEvent PROPELLER_FAR = registerSound("propeller_far");
    public static final SoundEvent TURBOPROP_NEAR = registerSound("turboprop_near");
    public static final SoundEvent TURBOPROP_FAR = registerSound("turboprop_far");
    public static final SoundEvent JET_ROAR = registerSound("jet_roar");
    public static final SoundEvent JET_FAR = registerSound("jet_far");
    public static final SoundEvent JET_WHINE = registerSound("jet_whine");
    public static final SoundEvent JET_BURNER = registerSound("jet_burner");
    public static final SoundEvent JET_WIND = registerSound("jet_wind");
    public static final SoundEvent WARNING_RADAR = registerSound("warning_radar");
    public static final SoundEvent WARNING_LOCK = registerSound("warning_lock");
    public static final SoundEvent WARNING_MISSILE = registerSound("warning_missile");
    /** The voice in an aircraft, and its tones for what is after it. */
    public static final Map<Alarms.Sound, SoundEvent> ALARMS = alarms();
    public static final SoundEvent JET_NEW_AIR = registerSound("jet_new_air");
    public static final SoundEvent JET_NEW_GROUND = registerSound("jet_new_ground");
    public static final SoundEvent JET_CONTACT = registerSound("jet_contact");
    public static final SoundEvent SEEKER_SEARCH = registerSound("seeker_search");
    public static final SoundEvent SEEKER_LOCKED = registerSound("seeker_locked");
    public static final SoundEvent LAUNCHER_MOTOR = registerSound("launcher_motor");
    /** By vehicle: idling, pulling and flat out, then the same three with the driver's foot off the pedal. */
    public static final Map<String, List<SoundEvent>> ENGINES = Map.of(
            Vehicles.UTILITY_TRUCK.voice().recordings(), engine(Vehicles.UTILITY_TRUCK),
            Vehicles.LARS.voice().recordings(), engine(Vehicles.LARS),
            Vehicles.RIB.voice().recordings(), engine(Vehicles.RIB));
    public static final SoundEvent BOAT_WASH = registerSound("boat_wash");
    public static final SoundEvent OWA_FLIGHT = registerSound("owa_flight");
    public static final SoundEvent OWA_DIVE = registerSound("owa_dive");
    public static final SoundEvent OWA_LAUNCH = registerSound("owa_launch");
    public static final SoundEvent BALLISTIC_FLIGHT = registerSound("ballistic_flight");
    public static final SoundEvent BALLISTIC_INCOMING = registerSound("ballistic_incoming");
    public static final SoundEvent IMPACT = registerSound("impact");
    public static final SoundEvent IMPACT_BUNKER = registerSound("impact_bunker");
    public static final SoundEvent IMPACT_CLUSTER = registerSound("impact_cluster");
    public static final SoundEvent IMPACT_CHEMICAL = registerSound("impact_chemical");
    public static final SoundEvent CIWS_FIRE = registerSound("ciws_fire");
    public static final SoundEvent CIWS_TAIL = registerSound("ciws_tail");
    public static final SoundEvent CANNON_FIRE = registerSound("cannon_fire");
    public static final SoundEvent CANNON_FAR = registerSound("cannon_far");
    public static final SoundEvent CANNON_INSIDE = registerSound("cannon_inside");
    public static final SoundEvent TANK_GUN_FIRE = registerSound("tank_gun_fire");
    public static final SoundEvent TANK_GUN_FAR = registerSound("tank_gun_far");
    public static final SoundEvent TANK_GUN_INSIDE = registerSound("tank_gun_inside");
    public static final SoundEvent HOWITZER_FIRE = registerSound("howitzer_fire");
    public static final SoundEvent HOWITZER_FAR = registerSound("howitzer_far");
    public static final SoundEvent HOWITZER_INSIDE = registerSound("howitzer_inside");
    public static final SoundEvent MACHINE_GUN = registerSound("machine_gun");
    public static final SoundEvent MACHINE_GUN_INSIDE = registerSound("machine_gun_inside");
    public static final SoundEvent MACHINE_GUN_END = registerSound("machine_gun_end");
    public static final SoundEvent FLAK_GUNS = registerSound("flak_guns");
    public static final SoundEvent FLAK_GUNS_INSIDE = registerSound("flak_guns_inside");
    public static final SoundEvent FLAK_GUNS_END = registerSound("flak_guns_end");
    public static final SoundEvent FIGHTER_GUN = registerSound("fighter_gun");
    public static final SoundEvent FIGHTER_GUN_INSIDE = registerSound("fighter_gun_inside");
    public static final SoundEvent FIGHTER_GUN_END = registerSound("fighter_gun_end");
    public static final SoundEvent TRUCK_HORN = registerSound("truck_horn");
    public static final SoundEvent MASK_IN = registerSound("mask_in");
    public static final SoundEvent MASK_OUT = registerSound("mask_out");
    public static final SoundEvent TOW_LAUNCH = registerSound("tow_launch");
    public static final SoundEvent TOW_LAUNCH_INSIDE = registerSound("tow_launch_inside");
    public static final SoundEvent TOW_FLIGHT = registerSound("tow_flight");
    public static final SoundEvent SHELL_BURST = registerSound("shell_burst");
    public static final SoundEvent SHELL_CLANG = registerSound("shell_clang");
    public static final SoundEvent SHELL_THUD = registerSound("shell_thud");
    public static final SoundEvent RIFLE_FIRE = registerSound("rifle_fire");
    public static final SoundEvent RIFLE_FAR = registerSound("rifle_far");
    public static final SoundEvent RIFLE_MAGAZINE_OUT = registerSound("rifle_magazine_out");
    public static final SoundEvent RIFLE_MAGAZINE_IN = registerSound("rifle_magazine_in");
    public static final SoundEvent RIFLE_BOLT = registerSound("rifle_bolt");
    public static final SoundEvent RIFLE_EMPTY = registerSound("rifle_empty");
    public static final SoundEvent RIFLE_SUPPRESSED = registerSound("rifle_suppressed");
    public static final SoundEvent MARKSMAN_RIFLE_SUPPRESSED = registerSound("marksman_rifle_suppressed");
    public static final SoundEvent LIGHT_MACHINE_GUN_SUPPRESSED = registerSound("light_machine_gun_suppressed_fire");
    public static final SoundEvent LIGHT_MACHINE_GUN_SUPPRESSED_LOOP = registerSound("light_machine_gun_suppressed");
    public static final SoundEvent LIGHT_MACHINE_GUN_SUPPRESSED_END = registerSound("light_machine_gun_suppressed_end");
    public static final SoundEvent MARKSMAN_RIFLE_FIRE = registerSound("marksman_rifle_fire");
    public static final SoundEvent MARKSMAN_RIFLE_FAR = registerSound("marksman_rifle_far");
    public static final SoundEvent ANTI_TANK_LAUNCHER_FIRE = registerSound("anti_tank_launcher_fire");
    public static final SoundEvent ANTI_TANK_LAUNCHER_FAR = registerSound("anti_tank_launcher_far");
    public static final SoundEvent JAVELIN_TUBE_IN = registerSound("javelin_tube_in");
    // Javelin shot, from near and from far
    public static final SoundEvent JAVELIN_FIRE = registerSound("javelin_fire");
    public static final SoundEvent JAVELIN_FAR = registerSound("javelin_far");
    public static final SoundEvent MORTAR_DROP = registerSound("mortar_drop");
    public static final SoundEvent MORTAR_FIRE = registerSound("mortar_fire");
    public static final SoundEvent MORTAR_FAR = registerSound("mortar_far");
    public static final SoundEvent JAMMER_START = registerSound("jammer_start");
    public static final SoundEvent DEFIBRILLATOR_CHARGE = registerSound("defibrillator_charge");
    public static final SoundEvent DEFIBRILLATOR_SHOCK = registerSound("defibrillator_shock");
    public static final SoundEvent JAMMER_HUM = registerSound("jammer_hum");
    public static final SoundEvent RIFLE_RUSTLE = registerSound("rifle_rustle");
    public static final SoundEvent LIGHT_MACHINE_GUN_FIRE = registerSound("light_machine_gun_fire");
    public static final SoundEvent LIGHT_MACHINE_GUN_LOOP = registerSound("light_machine_gun");
    public static final SoundEvent LIGHT_MACHINE_GUN_END = registerSound("light_machine_gun_end");
    public static final SoundEvent LIGHT_MACHINE_GUN_OPEN = registerSound("light_machine_gun_open");
    public static final SoundEvent LIGHT_MACHINE_GUN_CLOSE = registerSound("light_machine_gun_close");
    public static final SoundEvent LIGHT_MACHINE_GUN_BOX_OUT = registerSound("light_machine_gun_box_out");
    public static final SoundEvent LIGHT_MACHINE_GUN_BOX_IN = registerSound("light_machine_gun_box_in");
    public static final SoundEvent LIGHT_MACHINE_GUN_BOLT = registerSound("light_machine_gun_bolt");
    public static final SoundEvent GRENADE_PIN = registerSound("grenade_pin");
    public static final SoundEvent FLASHBANG = registerSound("flashbang");
    public static final SoundEvent GRENADE_HISS = registerSound("grenade_hiss");
    public static final SoundEvent MINE_DETECTOR_BEEP = registerSound("mine_detector_beep");
    public static final SoundEvent MINE_DETECTOR_TONE = registerSound("mine_detector_tone");
    /** Reaches about 110 blocks. */
    public static final float TUNGSTEN_HAIL_VOLUME = 7f;
    public static final SoundEvent TUNGSTEN_HAIL = registerSound("tungsten_hail");
    public static final SoundEvent SMOKE_SHELL_OPENS = registerSound("smoke_shell_opens");
    public static final SoundEvent SMOKE_CANISTER = registerSound("smoke_canister");
    public static final SoundEvent FLARE_LIGHTS = registerSound("flare_lights");
    public static final SoundEvent FLARE_BURNS = registerSound("flare_burns");
    public static final SoundEvent INCENDIARY_BURN = registerSound("incendiary_burn");
    public static final SoundEvent EARS_RINGING = registerSound("ears_ringing");

    // --- timing / level constants ---

    public static final float SIREN_VOLUME = 0.5f;

    public static final float LAUNCH_VOLUME = 1.55f;

    public static final float IMPACT_VOLUME_BASE = 2.6f;
    public static final float IMPACT_VOLUME_PER_POWER = 1.0f;
    public static final float IMPACT_VOLUME_MAX = 10.0f;
    public static final float IMPACT_PITCH_BASE = 0.9f;
    public static final float IMPACT_PITCH_PER_POWER = 0.045f;
    public static final float IMPACT_BUNKER_VOLUME = 7.5f;
    public static final float IMPACT_BUNKER_PITCH = 0.5f;
    public static final float IMPACT_CLUSTER_VOLUME = 4.5f;
    public static final float IMPACT_CLUSTER_PITCH = 0.9f;
    /** Heard as far as 16 blocks for each 1. */
    public static final float SMOKE_SHELL_VOLUME = 12f;
    public static final float FLARE_LIGHTS_VOLUME = 16f;
    public static final float IMPACT_CHEMICAL_VOLUME = 3.8f;
    public static final float IMPACT_CHEMICAL_PITCH = 0.7f;

    public static final float DRONE_ROTOR_VOLUME = 0.85f;
    public static final double DRONE_SPOOL_UP_SECONDS = 1.3;
    public static final double DRONE_SPOOL_DOWN_SECONDS = 1.7;
    public static final float DRONE_ROTOR_IDLE_PITCH = 0.5f;
    public static final float DRONE_ROTOR_PITCH_PER_SPEED = 0.02f;

    public static final float DETECT_VOLUME = 0.75f;
    public static final float DETECT_PITCH = 1.6f;

    public static final float FLIGHT_VOLUME = 0.92f;
    public static final float INCOMING_VOLUME = 2.1f;
    public static final double INCOMING_DIVE_FRACTION = 0.5;
    public static final double INCOMING_MIN_SPEED = 45.0;
    public static final int FLIGHT_FADE_IN_TICKS = 42;
    /** A rocket is at full roar almost at once, unlike a jet spooling up. */
    public static final int ROCKET_FADE_IN_TICKS = 8;
    public static final double DOPPLER_SPEED_OF_SOUND = 110.0;

    private ModernWarfareSounds() {
    }

    public static void register() {
        // Static initializers perform registration.
    }

    private static List<SoundEvent> engine(VehicleSpec vehicle) {
        return Stream.of("idle", "mid", "high", "idle_off", "mid_off", "high_off")
                .map(loop -> registerSound(vehicle.voice().recordings() + "_engine_" + loop)).toList();
    }

    private static SoundEvent registerSound(String name) {
        Identifier id = ModernWarfare.id(name);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    private static Map<Alarms.Sound, SoundEvent> alarms() {
        Map<Alarms.Sound, SoundEvent> all = new EnumMap<>(Alarms.Sound.class);
        for (Alarms.Sound one : Alarms.Sound.values()) {
            String name = one.name().toLowerCase(Locale.ROOT);
            all.put(one, registerSound(one.isWord() ? "voice_" + name : one == Alarms.Sound.NEARING ? "jet_missile" : "jet_" + name));
        }
        return Collections.unmodifiableMap(all);
    }
}
