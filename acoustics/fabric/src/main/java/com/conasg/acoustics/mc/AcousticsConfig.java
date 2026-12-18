package com.conasg.acoustics.mc;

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
 * Operator config stored as {@code config/acoustics.json}: global opt-in enable switch and
 * maximum audible broadcast radius cap.
 */
public final class AcousticsConfig {

    private static final Logger LOGGER = LoggerFactory.getLogger(AcousticsConfig.class);
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final class Data {
        int configVersion = 1;
        boolean enabled = true;
        double maxAudibleRangeCapBlocks = 4_000.0;
    }

    private static volatile Data current = new Data();

    /** Test-only overrides (null = use config). */
    @Nullable
    public static Boolean enabledOverride = null;
    @Nullable
    public static Double maxAudibleRangeCapOverride = null;

    private AcousticsConfig() {}

    public static void load() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve(Acoustics.MOD_ID + ".json");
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

    public static boolean enabled() {
        return enabledOverride != null ? enabledOverride : current.enabled;
    }

    public static double maxAudibleRangeCapBlocks() {
        double v = maxAudibleRangeCapOverride != null ? maxAudibleRangeCapOverride : current.maxAudibleRangeCapBlocks;
        return Double.isFinite(v) ? Math.max(128.0, Math.min(10_000.0, v)) : 4_000.0;
    }
}
