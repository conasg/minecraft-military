package com.conasg.modernengineering.mc.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Per-user local storage for Network Configurator VLAN + Encryption Key presets
 * ({@code <gameDir>/config/modern_engineering_presets.json}). Keys stay private to the user's
 * client and persist across worlds and servers so you never have to retype keys.
 */
public final class ConfiguratorPresetStore {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type LIST_TYPE = new TypeToken<List<Preset>>() { }.getType();

    public record Preset(String name, String vlan, String key) {
        public boolean hasKey() {
            return key != null && !key.isEmpty();
        }
    }

    private static List<Preset> cached;

    private ConfiguratorPresetStore() {
    }

    private static Path filePath() {
        return Minecraft.getInstance().gameDirectory.toPath()
                .resolve("config")
                .resolve("modern_engineering_presets.json");
    }

    public static synchronized List<Preset> loadAll() {
        if (cached != null) {
            return new ArrayList<>(cached);
        }
        Path path = filePath();
        if (Files.exists(path)) {
            try {
                String json = Files.readString(path, StandardCharsets.UTF_8);
                List<Preset> parsed = GSON.fromJson(json, LIST_TYPE);
                if (parsed != null) {
                    cached = new ArrayList<>();
                    for (Preset p : parsed) {
                        if (p != null && p.name() != null && !p.name().isBlank()) {
                            cached.add(new Preset(
                                    p.name().trim(),
                                    p.vlan() == null || p.vlan().isBlank() ? "default" : p.vlan().trim(),
                                    p.key() == null ? "" : p.key().trim()
                            ));
                        }
                    }
                    return new ArrayList<>(cached);
                }
            } catch (Exception ignored) {
                // Corrupt or missing preset file; fall back to defaults
            }
        }
        cached = new ArrayList<>();
        cached.add(new Preset("OPEN DEFAULT", "default", ""));
        saveInternal();
        return new ArrayList<>(cached);
    }

    public static synchronized void saveOrUpdate(String name, String vlan, String key) {
        loadAll();
        String cleanName = (name == null || name.isBlank()) ? "PRESET" : name.trim();
        String cleanVlan = (vlan == null || vlan.isBlank()) ? "default" : vlan.trim();
        String cleanKey = (key == null) ? "" : key.trim();
        Preset next = new Preset(cleanName, cleanVlan, cleanKey);
        for (int i = 0; i < cached.size(); i++) {
            if (cached.get(i).name().equalsIgnoreCase(cleanName)) {
                cached.set(i, next);
                saveInternal();
                return;
            }
        }
        cached.add(next);
        saveInternal();
    }

    public static synchronized void delete(int index) {
        loadAll();
        if (index >= 0 && index < cached.size()) {
            cached.remove(index);
            saveInternal();
        }
    }

    private static void saveInternal() {
        Path path = filePath();
        try {
            Path parent = path.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(path, GSON.toJson(cached, LIST_TYPE), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // Non-fatal client preset persistence failure
        }
    }
}
