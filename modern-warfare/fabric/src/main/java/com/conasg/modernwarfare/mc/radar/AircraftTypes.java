package com.conasg.modernwarfare.mc.radar;

import com.conasg.modernwarfare.mc.ModernWarfareConfig;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Matches entity types against the configured AIRCRAFT id patterns (simple {@code *} wildcards,
 * e.g. {@code create:*contraption*}). Compiled patterns are cached and rebuilt whenever the
 * config list changes (it's reloadable via the TOML file watcher), so the per-entity check the
 * radar runs every tick stays cheap.
 */
public final class AircraftTypes {

    private static List<? extends String> cachedRaw = List.of();
    private static List<Pattern> compiled = List.of();

    private AircraftTypes() {
    }

    public static boolean matches(Entity e) {
        List<? extends String> raw = ModernWarfareConfig.aircraftTypes();
        if (raw.isEmpty()) {
            return false;
        }
        if (!raw.equals(cachedRaw)) {
            recompile(raw);
        }
        String id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
        for (Pattern p : compiled) {
            if (p.matcher(id).matches()) {
                return true;
            }
        }
        return false;
    }

    private static void recompile(List<? extends String> raw) {
        List<Pattern> out = new ArrayList<>(raw.size());
        for (String entry : raw) {
            // Quote the literal segments, join with ".*" — each '*' becomes a wildcard.
            String[] parts = entry.split("\\*", -1);
            StringBuilder regex = new StringBuilder();
            for (int i = 0; i < parts.length; i++) {
                if (i > 0) {
                    regex.append(".*");
                }
                if (!parts[i].isEmpty()) {
                    regex.append(Pattern.quote(parts[i]));
                }
            }
            out.add(Pattern.compile(regex.toString()));
        }
        compiled = out;
        cachedRaw = List.copyOf(raw);
    }
}
