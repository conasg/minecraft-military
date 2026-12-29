package com.conasg.modernwarfare.core.vehicle;

import java.util.List;

/**
 * What it takes to build a vehicle.
 *
 * @param seconds how long it takes with enough power
 * @param power   energy used per tick
 */
public record Blueprint(VehicleSpec vehicle, Kind kind, List<Material> materials, int seconds, int power) {

    /** Every vehicle players can build, in the order the controller lists them. */
    public static final List<Blueprint> ALL = List.of(
            new Blueprint(Vehicles.UTILITY_TRUCK, Kind.LAND, List.of(
            new Material("modern_engineering:steel_plate", 32),
            new Material("modern_engineering:steel_ingot", 16),
            new Material("minecraft:iron_ingot", 16),
            new Material("modern_engineering:high_speed_rotor", 1),
            new Material("modern_engineering:servo_actuator", 4),
            new Material("modern_engineering:circuit_board", 2),
            new Material("minecraft:glass_pane", 6),
            new Material("minecraft:leather", 8)), 60, 80),
            new Blueprint(Vehicles.LARS, Kind.LAND, List.of(
            new Material("modern_engineering:steel_plate", 64),
            new Material("modern_engineering:steel_ingot", 48),
            new Material("minecraft:iron_ingot", 32),
            new Material("modern_engineering:high_speed_rotor", 2),
            new Material("modern_engineering:servo_actuator", 8),
            new Material("modern_engineering:circuit_board", 6),
            new Material("minecraft:glass_pane", 6),
            new Material("minecraft:leather", 12)), 150, 80),
            new Blueprint(Vehicles.HIMARS, Kind.LAND, List.of(
            new Material("modern_engineering:steel_plate", 96),
            new Material("modern_engineering:steel_ingot", 48),
            new Material("minecraft:iron_ingot", 32),
            new Material("modern_engineering:high_speed_rotor", 3),
            new Material("modern_engineering:servo_actuator", 14),
            new Material("modern_engineering:circuit_board", 12),
            new Material("modern_warfare:guidance_computer", 1),
            new Material("minecraft:glass_pane", 6),
            new Material("minecraft:leather", 12)), 200, 80),
            new Blueprint(Vehicles.BRADLEY, Kind.LAND, List.of(
            new Material("modern_engineering:steel_plate", 160),
            new Material("modern_engineering:steel_ingot", 96),
            new Material("minecraft:iron_ingot", 64),
            new Material("modern_engineering:high_speed_rotor", 3),
            new Material("modern_engineering:servo_actuator", 12),
            new Material("modern_engineering:circuit_board", 12),
            new Material("minecraft:glass_pane", 12),
            new Material("minecraft:leather", 24)), 260, 80),
            new Blueprint(Vehicles.LEOPARD, Kind.LAND, List.of(
            new Material("modern_engineering:steel_plate", 288),
            new Material("modern_engineering:steel_ingot", 160),
            new Material("minecraft:iron_ingot", 96),
            new Material("modern_engineering:high_speed_rotor", 4),
            new Material("modern_engineering:servo_actuator", 14),
            new Material("modern_engineering:circuit_board", 16),
            new Material("minecraft:glass_pane", 12),
            new Material("minecraft:leather", 12)), 360, 80),
            new Blueprint(Vehicles.PZH, Kind.LAND, List.of(
            new Material("modern_engineering:steel_plate", 256),
            new Material("modern_engineering:steel_ingot", 176),
            new Material("minecraft:iron_ingot", 96),
            new Material("modern_engineering:high_speed_rotor", 4),
            new Material("modern_engineering:servo_actuator", 18),
            new Material("modern_engineering:circuit_board", 20),
            new Material("minecraft:glass_pane", 14),
            new Material("minecraft:leather", 15)), 360, 80),
            new Blueprint(Vehicles.GEPARD, Kind.LAND, List.of(
            new Material("modern_engineering:steel_plate", 208),
            new Material("modern_engineering:steel_ingot", 144),
            new Material("minecraft:iron_ingot", 96),
            new Material("modern_engineering:high_speed_rotor", 5),
            new Material("modern_engineering:servo_actuator", 18),
            new Material("modern_engineering:circuit_board", 32),
            new Material("modern_warfare:guidance_computer", 1),
            new Material("minecraft:glass_pane", 9),
            new Material("minecraft:leather", 9)), 340, 80),
            new Blueprint(Vehicles.RIB, Kind.SEA, List.of(
            new Material("modern_engineering:steel_plate", 12),
            new Material("modern_engineering:steel_ingot", 12),
            new Material("minecraft:dried_kelp_block", 8),
            new Material("minecraft:leather", 16),
            new Material("modern_engineering:high_speed_rotor", 2),
            new Material("modern_engineering:servo_actuator", 2),
            new Material("modern_engineering:circuit_board", 3),
            new Material("minecraft:glass_pane", 2)), 60, 80),
            new Blueprint(Vehicles.VBAT, Kind.AIR, List.of(
            new Material("modern_engineering:steel_plate", 10),
            new Material("modern_engineering:steel_ingot", 8),
            new Material("minecraft:copper_ingot", 12),
            new Material("modern_engineering:high_speed_rotor", 2),
            new Material("modern_engineering:servo_actuator", 5),
            new Material("modern_engineering:circuit_board", 10),
            new Material("minecraft:glass_pane", 1)), 60, 80),
            new Blueprint(Vehicles.APACHE, Kind.AIR, List.of(
            new Material("modern_engineering:steel_plate", 96),
            new Material("modern_engineering:steel_ingot", 64),
            new Material("minecraft:copper_ingot", 64),
            new Material("modern_engineering:high_speed_rotor", 8),
            new Material("modern_engineering:servo_actuator", 20),
            new Material("modern_engineering:circuit_board", 28),
            new Material("minecraft:glass_pane", 16),
            new Material("minecraft:leather", 6)), 360, 80),
            new Blueprint(Vehicles.CHINOOK, Kind.AIR, List.of(
            new Material("modern_engineering:steel_plate", 128),
            new Material("modern_engineering:steel_ingot", 96),
            new Material("minecraft:copper_ingot", 64),
            new Material("modern_engineering:high_speed_rotor", 12),
            new Material("modern_engineering:servo_actuator", 20),
            new Material("modern_engineering:circuit_board", 20),
            new Material("minecraft:glass_pane", 16),
            new Material("minecraft:leather", 24)), 420, 80),
            new Blueprint(Vehicles.A400M, Kind.AIR, List.of(
            new Material("modern_engineering:steel_plate", 256),
            new Material("modern_engineering:steel_ingot", 192),
            new Material("minecraft:copper_ingot", 128),
            new Material("modern_engineering:high_speed_rotor", 16),
            new Material("modern_engineering:servo_actuator", 32),
            new Material("modern_engineering:circuit_board", 32),
            new Material("minecraft:glass_pane", 16),
            new Material("minecraft:leather", 28)), 600, 80),
            new Blueprint(Vehicles.GRIPEN, Kind.AIR, List.of(
            new Material("modern_engineering:steel_plate", 80),
            new Material("modern_engineering:steel_ingot", 80),
            new Material("minecraft:copper_ingot", 96),
            new Material("modern_engineering:high_speed_rotor", 12),
            new Material("modern_engineering:servo_actuator", 24),
            new Material("modern_engineering:circuit_board", 40),
            new Material("minecraft:glass_pane", 12),
            new Material("minecraft:leather", 4)), 420, 80),
            new Blueprint(Vehicles.TB2, Kind.AIR, List.of(
            new Material("modern_engineering:steel_plate", 28),
            new Material("modern_engineering:steel_ingot", 20),
            new Material("minecraft:copper_ingot", 24),
            new Material("modern_engineering:high_speed_rotor", 1),
            new Material("modern_engineering:servo_actuator", 8),
            new Material("modern_engineering:circuit_board", 20),
            new Material("minecraft:glass_pane", 2)), 150, 80));

    /** What sort of vehicle it is. The controller has a tab for each. */
    public enum Kind {
        LAND, SEA, AIR
    }

    /** @param item an item's full name */
    public record Material(String item, int count) {
    }

    public Blueprint {
        materials = List.copyOf(materials);
    }

    /** Whether it can be built in a zone on water, or one on land. Aircraft are built on land. */
    public boolean suits(boolean water) {
        return water == (kind == Kind.SEA);
    }

    public int ticks() {
        return seconds * 20;
    }
}
