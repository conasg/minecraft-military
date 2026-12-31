package com.conasg.modernwarfare.core.team;

import java.util.List;
import java.util.Locale;

/**
 * What somebody is in their team, from the lowest up. The codes are NATO's, but the symbols are our own: every country has
 * others. A team has exactly one general, who commands it.
 */
public enum TeamRank {
    PRIVATE("Private", "PVT", "OR-1",
            ".......",
            ".......",
            ".......",
            "...#...",
            "..###..",
            ".##.##.",
            "##...##",
            "#.....#",
            ".......",
            ".......",
            "......."),
    SERGEANT("Sergeant", "SGT", "OR-5",
            "...#...",
            "..#.#..",
            ".#...#.",
            "#..#..#",
            "..#.#..",
            ".#...#.",
            "#..#..#",
            "..#.#..",
            ".#...#.",
            "#.....#",
            "......."),
    LIEUTENANT("Lieutenant", "LT", "OF-1",
            ".......",
            ".......",
            "..###..",
            "..###..",
            "..###..",
            "..###..",
            "..###..",
            "..###..",
            "..###..",
            ".......",
            "......."),
    CAPTAIN("Captain", "CPT", "OF-2",
            ".......",
            ".......",
            "##...##",
            "##...##",
            "##...##",
            "##...##",
            "##...##",
            "##...##",
            "##...##",
            ".......",
            "......."),
    GENERAL("General", "GEN", "OF-9",
            ".......",
            ".......",
            "...#...",
            "...#...",
            "#######",
            ".#####.",
            "..###..",
            ".##.##.",
            ".#...#.",
            ".......",
            ".......");

    /** The size of every symbol, in dots. It is upright, like the patch on the chest that it is worn on. */
    public static final int SYMBOL_WIDTH = 7;
    public static final int SYMBOL_HEIGHT = 11;

    private final String title;
    private final String abbreviation;
    private final String natoCode;
    private final List<String> symbol;

    TeamRank(String title, String abbreviation, String natoCode, String... symbol) {
        this.title = title;
        this.abbreviation = abbreviation;
        this.natoCode = natoCode;
        this.symbol = List.of(symbol);
    }

    public String title() {
        return title;
    }

    public String abbreviation() {
        return abbreviation;
    }

    public String natoCode() {
        return natoCode;
    }

    /** Whether the symbol has a dot there, counted from the top left. */
    public boolean hasDot(int x, int y) {
        return symbol.get(y).charAt(x) == '#';
    }

    public boolean isOfficer() {
        return ordinal() >= LIEUTENANT.ordinal();
    }

    public boolean outranks(TeamRank other) {
        return ordinal() > other.ordinal();
    }

    /** The next rank up, or this one at the top. */
    public TeamRank above() {
        return values()[Math.min(ordinal() + 1, values().length - 1)];
    }

    /** The next rank down, or this one at the bottom. */
    public TeamRank below() {
        return values()[Math.max(ordinal() - 1, 0)];
    }

    /** By name, title or abbreviation. Worlds from before there were ranks have the roles LEADER, OFFICER and MEMBER. */
    public static TeamRank byName(String raw) {
        String name = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        for (TeamRank rank : values()) {
            if (rank.name().equals(name) || rank.abbreviation.equals(name)) {
                return rank;
            }
        }
        return switch (name) {
            case "LEADER" -> GENERAL;
            case "OFFICER" -> LIEUTENANT;
            default -> PRIVATE;
        };
    }
}
