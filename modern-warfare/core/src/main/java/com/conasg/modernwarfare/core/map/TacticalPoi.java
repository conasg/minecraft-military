package com.conasg.modernwarfare.core.map;

import java.util.Locale;
import java.util.UUID;

/**
 * NATO APP-6 inspired Point of Interest shared across a team's tactical maps and strike consoles.
 */
public record TacticalPoi(
        UUID id,
        String title,
        int x,
        int z,
        Priority priority,
        Category category,
        String ownerName,
        long createdAtTick,
        String notes
) {
    public static final int MAX_TITLE_LEN = 24;
    public static final int MAX_NOTES_LEN = 64;

    /** Priority color &amp; NATO affiliation frame shape. */
    public enum Priority {
        HIGH_HOSTILE("high", "HOSTILE / HIGH", 0xFFFF4848),   // Red Diamond
        MEDIUM_SUSPECT("med", "SUSPECT / MED", 0xFFFFB020),   // Amber Bracket
        FRIENDLY("friendly", "FRIENDLY", 0xFF33DDFF),         // Cyan Rectangle
        LOW_INFO("info", "INFO / LOW", 0xFF33FF66);           // Green Square

        private final String id;
        private final String label;
        private final int argb;

        Priority(String id, String label, int argb) {
            this.id = id;
            this.label = label;
            this.argb = argb;
        }

        public String id() {
            return id;
        }

        public String label() {
            return label;
        }

        public int argb() {
            return argb;
        }

        public Priority next() {
            Priority[] v = values();
            return v[(ordinal() + 1) % v.length];
        }

        public static Priority byId(String raw) {
            if (raw != null) {
                String n = raw.trim().toLowerCase(Locale.ROOT);
                for (Priority p : values()) {
                    if (p.id.equals(n) || p.name().equalsIgnoreCase(n)) {
                        return p;
                    }
                }
            }
            return HIGH_HOSTILE;
        }
    }

    /** NATO category glyph drawn inside/beside the priority frame. */
    public enum Category {
        TARGET("target", "TARGET", "TGT"),
        BASE("base", "BASE / FORT", "BAS"),
        SAM("sam", "AIR DEF / SAM", "SAM"),
        RADAR("radar", "RADAR / EW", "RDR"),
        INFANTRY("infantry", "INFANTRY", "INF"),
        SUPPLY("supply", "SUPPLY / FUEL", "SUP"),
        RALLY("rally", "LZ / RALLY", "LZ"),
        INTEL("intel", "OBSERVATION", "OBS");

        private final String id;
        private final String label;
        private final String shortCode;

        Category(String id, String label, String shortCode) {
            this.id = id;
            this.label = label;
            this.shortCode = shortCode;
        }

        public String id() {
            return id;
        }

        public String label() {
            return label;
        }

        public String shortCode() {
            return shortCode;
        }

        public Category next() {
            Category[] v = values();
            return v[(ordinal() + 1) % v.length];
        }

        public static Category byId(String raw) {
            if (raw != null) {
                String n = raw.trim().toLowerCase(Locale.ROOT);
                for (Category c : values()) {
                    if (c.id.equals(n) || c.name().equalsIgnoreCase(n)) {
                        return c;
                    }
                }
            }
            return TARGET;
        }
    }

    public TacticalPoi {
        id = id == null ? UUID.randomUUID() : id;
        title = sanitize(title, MAX_TITLE_LEN, "TGT");
        priority = priority == null ? Priority.HIGH_HOSTILE : priority;
        category = category == null ? Category.TARGET : category;
        ownerName = ownerName == null ? "" : ownerName.trim();
        notes = sanitize(notes, MAX_NOTES_LEN, "");
    }

    private static String sanitize(String raw, int max, String fallback) {
        String s = raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
        if (s.length() > max) {
            s = s.substring(0, max).trim();
        }
        return s.isEmpty() ? fallback : s;
    }
}
