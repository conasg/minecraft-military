package com.conasg.overpressure.mc;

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
 * Operator config stored as {@code config/overpressure.json}: terrain destruction toggle,
 * blast radius cap, per-tick server mutation time budgets, and fallout/radiation toggle.
 */
public final class OverpressureConfig {

    private static final Logger LOGGER = LoggerFactory.getLogger(OverpressureConfig.class);
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final class Data {
        int configVersion = 1;
        boolean allowTerrainDestruction = true;
        double maxBlastRadiusCapBlocks = 240.0;
        double tickBudgetMillis = 3.0;
        double burstBudgetMillis = 8.0;
        boolean enableFalloutAndRadiation = true;
        int maxBlastChunkLoadRadius = 12;
    }

    private static volatile Data current = new Data();

    /** Test-only overrides (null = use config). */
    @Nullable
    public static Boolean allowTerrainDestructionOverride = null;
    @Nullable
    public static Double maxBlastRadiusCapOverride = null;
    @Nullable
    public static Boolean enableFalloutAndRadiationOverride = null;
    @Nullable
    public static Integer maxBlastChunkLoadRadiusOverride = null;

    private OverpressureConfig() {}

    public static void load() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve(Overpressure.MOD_ID + ".json");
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

    public static boolean allowTerrainDestruction() {
        return allowTerrainDestructionOverride != null
                ? allowTerrainDestructionOverride : current.allowTerrainDestruction;
    }

    public static double maxBlastRadiusCapBlocks() {
        double v = maxBlastRadiusCapOverride != null
                ? maxBlastRadiusCapOverride : current.maxBlastRadiusCapBlocks;
        return Double.isFinite(v) ? Math.max(16.0, Math.min(512.0, v)) : 240.0;
    }

    public static long tickBudgetNanos() {
        double ms = Double.isFinite(current.tickBudgetMillis)
                ? Math.max(0.5, Math.min(20.0, current.tickBudgetMillis)) : 3.0;
        return (long) (ms * 1_000_000.0);
    }

    public static long burstBudgetNanos() {
        double ms = Double.isFinite(current.burstBudgetMillis)
                ? Math.max(1.0, Math.min(25.0, current.burstBudgetMillis)) : 8.0;
        return (long) (ms * 1_000_000.0);
    }

    public static boolean enableFalloutAndRadiation() {
        return enableFalloutAndRadiationOverride != null
                ? enableFalloutAndRadiationOverride : current.enableFalloutAndRadiation;
    }

    /**
     * Maximum chunk radius around a detonation that Overpressure may asynchronously ticket-load
     * while a blast job is active (0 = never load chunks automatically, 12 = ±192 blocks default,
     * 16 = ±256 blocks ceiling).
     */
    public static int maxBlastChunkLoadRadius() {
        int r = maxBlastChunkLoadRadiusOverride != null
                ? maxBlastChunkLoadRadiusOverride : current.maxBlastChunkLoadRadius;
        return Math.max(0, Math.min(16, r));
    }
}
