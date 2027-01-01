package com.conasg.modernwarfare.mc;

import net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import team.reborn.energy.api.EnergyStorage;

/**
 * Exposes ModernWarfare block inventories and energy buffers via Fabric Transfer API and
 * Team Reborn Energy, so hoppers, Create Fly belts/funnels, and Create: Crafts & Additions
 * wires interoperate natively.
 */
public final class ModernWarfareStorage {

    private ModernWarfareStorage() {
    }

    public static void register() {
        ItemStorage.SIDED.registerForBlockEntity(
                (be, side) -> ContainerStorage.of(be.magazine(), side),
                ModernWarfareRegistries.BATTERY_BE);
        ItemStorage.SIDED.registerForBlockEntity(
                (be, side) -> ContainerStorage.of(be.magazine(), side),
                ModernWarfareRegistries.ABM_BATTERY_BE);
        ItemStorage.SIDED.registerForBlockEntity(
                (be, side) -> ContainerStorage.of(be.magazine(), side),
                ModernWarfareRegistries.LAUNCHER_BE);
        ItemStorage.SIDED.registerForBlockEntity(
                (be, side) -> ContainerStorage.of(be.magazine(), side),
                ModernWarfareRegistries.DRONE_RAIL_BE);
        ItemStorage.SIDED.registerForBlockEntity(
                (be, side) -> ContainerStorage.of(be.magazine(), side),
                ModernWarfareRegistries.BALLISTIC_LAUNCHER_BE);
        ItemStorage.SIDED.registerForBlockEntity(
                (be, side) -> ContainerStorage.of(be.magazine(), side),
                ModernWarfareRegistries.MLRS_BE);

        ItemStorage.SIDED.registerForBlockEntity(
                (be, side) -> ContainerStorage.of(be.store(), side),
                ModernWarfareRegistries.VEHICLE_BAY_BE);

        // Every radar tier and command monitor can receive power from ModernEngineering or external conduits.
        EnergyStorage.SIDED.registerForBlockEntity(
                (be, side) -> be.getEnergy(),
                ModernWarfareRegistries.RADAR_BE);
        EnergyStorage.SIDED.registerForBlockEntity(
                (be, side) -> be.getEnergy(),
                ModernWarfareRegistries.RADAR_MEDIUM_BE);
        EnergyStorage.SIDED.registerForBlockEntity(
                (be, side) -> be.getEnergy(),
                ModernWarfareRegistries.RADAR_ARRAY_BE);

        EnergyStorage.SIDED.registerForBlockEntity((be, side) -> be.getScreenEnergy(), ModernWarfareRegistries.PANEL_BE);
        EnergyStorage.SIDED.registerForBlockEntity((be, side) -> be.getScreenEnergy(), ModernWarfareRegistries.CONSOLE_BE);
        EnergyStorage.SIDED.registerForBlockEntity((be, side) -> be.energy(), ModernWarfareRegistries.DRONE_TERMINAL_BE);
        EnergyStorage.SIDED.registerForBlockEntity((be, side) -> be.energy(), ModernWarfareRegistries.COMBAT_DRONE_MONITOR_BE);
        EnergyStorage.SIDED.registerForBlockEntity((be, side) -> be.energy(), ModernWarfareRegistries.VEHICLE_BAY_BE);
        EnergyStorage.SIDED.registerForBlockEntity((be, side) -> be.energy(), ModernWarfareRegistries.CCTV_MONITOR_BE);
        EnergyStorage.SIDED.registerForBlockEntity((be, side) -> be.energy(), ModernWarfareRegistries.SECURITY_CAMERA_BE);
        EnergyStorage.SIDED.registerForBlockEntity((be, side) -> be.energy(), ModernWarfareRegistries.FIELD_CAMERA_BE);
        EnergyStorage.SIDED.registerForBlockEntity((be, side) -> be.energy(), ModernWarfareRegistries.BASE_STATION_BE);
    }
}
