package com.conasg.modernengineering.mc;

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

/**
 * Operator config stored as {@code config/modern_engineering.json}: per-dimension cable limit,
 * broadcast radius, loose-cable despawn timer, and Nether/End RF scrambling toggle.
 */
public final class ModernEngineeringConfig {

    private static final Logger LOGGER = LoggerFactory.getLogger(ModernEngineeringConfig.class);
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final class Data {
        int configVersion = 1;
        int maxCablesPerDimension = 4_096;
        double cableBroadcastRangeBlocks = 160.0;
        int looseCableDespawnTicks = 300;
        boolean enableDimensionScrambling = true;
    }

    private static volatile Data current = new Data();

    /** Test-only overrides (null = use config). */
    @Nullable
    public static Integer maxCablesPerDimensionOverride = null;
    @Nullable
    public static Boolean enableDimensionScramblingOverride = null;

    private ModernEngineeringConfig() {}

    public static void load() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve(ModernEngineering.MOD_ID + ".json");
        if (Files.exists(file)) {
            try (Reader reader = Files.newBufferedReader(file)) {
                Data parsed = GSON.fromJson(reader, Data.class);
                if (parsed != null) {
                    if (parsed.configVersion > 1) {
                        LOGGER.warn("Loading {} configVersion {} with v1 reader", file, parsed.configVersion);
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

    public static int maxCablesPerDimension() {
        int v = maxCablesPerDimensionOverride != null ? maxCablesPerDimensionOverride : current.maxCablesPerDimension;
        return Math.max(64, Math.min(65_536, v));
    }

    public static double cableBroadcastRangeBlocks() {
        double v = current.cableBroadcastRangeBlocks;
        return Double.isFinite(v) ? Math.max(32.0, Math.min(512.0, v)) : 160.0;
    }

    public static int looseCableDespawnTicks() {
        return Math.max(20, Math.min(72_000, current.looseCableDespawnTicks));
    }

    public static boolean enableDimensionScrambling() {
        return enableDimensionScramblingOverride != null
                ? enableDimensionScramblingOverride : current.enableDimensionScrambling;
    }
}
