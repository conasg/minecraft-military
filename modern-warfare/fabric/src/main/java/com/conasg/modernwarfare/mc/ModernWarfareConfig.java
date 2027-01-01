package com.conasg.modernwarfare.mc;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Operator config stored as {@code config/modern_warfare.json}: power requirement, trackable
 * aircraft entity patterns, SAM/Laser/CIWS tumble probabilities, and Gas Centrifuge cycle duration.
 */
public final class ModernWarfareConfig {

    private static final Logger LOGGER = LoggerFactory.getLogger(ModernWarfareConfig.class);
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final List<String> DEFAULT_AIRCRAFT = List.of(
            "create:*contraption*", "create_aeronautics:*", "sable:*", "immersive_aircraft:*");

    private static final class Data {
        int configVersion = 1;
        boolean requirePower = false;
        /** Whether vehicles burn diesel. If not, their tanks stay full. */
        boolean vehiclesNeedFuel = true;
        /** Whether a team may use a picture of its own as its flag or emblem. */
        boolean playersOwnPictures = true;
        /** How long somebody shot down can still be brought back. 0 to let them die at once. */
        int woundedSeconds = 30;
        /** How long a body stays once somebody has taken something from it. Until then it stays for good. 0 to drop everything as the game does. */
        int bodyMinutes = 30;
        List<String> trackedAircraftTypes = DEFAULT_AIRCRAFT;
        double samTumbleChance = 0.20;
        double laserTumbleChance = 0.65;
        double ciwsTumbleChance = 0.55;
        /** Default Gas Centrifuge enrichment cycle duration: 30 minutes (36,000 ticks at 20 TPS). */
        int centrifugeCycleTicks = 36_000;
    }

    private static volatile Data current = new Data();

    /** Test-only overrides — GameTests can force these without touching disk. null = use config. */
    @Nullable
    public static Boolean requirePowerOverride = null;
    @Nullable
    public static List<String> aircraftTypesOverride = null;
    @Nullable
    public static Double samTumbleChanceOverride = null;
    @Nullable
    public static Double laserTumbleChanceOverride = null;
    @Nullable
    public static Double ciwsTumbleChanceOverride = null;
    @Nullable
    public static Integer centrifugeCycleTicksOverride = null;

    private ModernWarfareConfig() {
    }

    public static void load() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve(ModernWarfare.MOD_ID + ".json");
        if (Files.exists(file)) {
            try (Reader reader = Files.newBufferedReader(file)) {
                Data parsed = GSON.fromJson(reader, Data.class);
                if (parsed != null) {
                    if (parsed.configVersion > 1) {
                        LOGGER.warn("Loading {} configVersion {} with v1 reader", file, parsed.configVersion);
                    }
                    if (parsed.trackedAircraftTypes == null) {
                        parsed.trackedAircraftTypes = DEFAULT_AIRCRAFT;
                    } else {
                        parsed.trackedAircraftTypes = parsed.trackedAircraftTypes.stream()
                                .filter(s -> s != null && !s.isBlank())
                                .toList();
                    }
                    current = parsed;
                    return;
                }
            } catch (Exception e) {
                LOGGER.warn("Failed to read {}; using defaults", file, e);
            }
        }
        current = new Data();
        save(file, current);
    }

    private static void save(Path file, Data data) {
        try {
            Path parent = file.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            try (Writer writer = Files.newBufferedWriter(file)) {
                GSON.toJson(data, writer);
            }
        } catch (IOException e) {
            LOGGER.warn("Failed to write default config to {}", file, e);
        }
    }

    /** Whether power is required right now (test override wins; otherwise the loaded config). */
    public static boolean requirePower() {
        if (requirePowerOverride != null) {
            return requirePowerOverride;
        }
        return current.requirePower;
    }

    public static boolean playersOwnPictures() {
        return current.playersOwnPictures;
    }

    public static int bodyMinutes() {
        return Math.clamp(current.bodyMinutes, 0, 100_000);
    }

    public static int woundedSeconds() {
        return Math.clamp(current.woundedSeconds, 0, 600);
    }

    public static boolean vehiclesNeedFuel() {
        return current.vehiclesNeedFuel;
    }

    /** The configured AIRCRAFT entity-type patterns (test override wins). */
    public static List<? extends String> aircraftTypes() {
        if (aircraftTypesOverride != null) {
            return aircraftTypesOverride;
        }
        return current.trackedAircraftTypes;
    }

    /** Probability [0..1] that a SAM shootdown cripples the target into a ballistic crash instead of mid-air cook-off. */
    public static double samTumbleChance() {
        return clamp01(samTumbleChanceOverride != null ? samTumbleChanceOverride : current.samTumbleChance);
    }

    /** Probability [0..1] that a High-Energy Laser kill cripples the target into a ballistic crash. */
    public static double laserTumbleChance() {
        return clamp01(laserTumbleChanceOverride != null ? laserTumbleChanceOverride : current.laserTumbleChance);
    }

    /** Probability [0..1] that a CIWS Gatling kill cripples the target into a ballistic crash. */
    public static double ciwsTumbleChance() {
        return clamp01(ciwsTumbleChanceOverride != null ? ciwsTumbleChanceOverride : current.ciwsTumbleChance);
    }

    /** Gas Centrifuge cycle duration in server ticks (default 36,000 ticks = 30 minutes). */
    public static int centrifugeCycleTicks() {
        int val = centrifugeCycleTicksOverride != null ? centrifugeCycleTicksOverride : current.centrifugeCycleTicks;
        return Math.max(20, val);
    }

    private static double clamp01(double v) {
        return Double.isNaN(v) ? 0.0 : Math.max(0.0, Math.min(1.0, v));
    }
}
