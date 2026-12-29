package com.conasg.modernwarfare.core.survey;

import com.conasg.modernwarfare.core.map.TacticalPoi;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Something that a drone has seen from high up by itself. It knows roughly what and roughly where: good enough to send
 * somebody to look, not to shoot at.
 *
 * @param key  tells it apart from everything else, for as long as it is there
 * @param tick when it was last seen
 */
public record Sighting(String key, Kind kind, int x, int z, long tick) {

    public enum Kind {
        RADAR(TacticalPoi.Category.RADAR, false),
        AIR_DEFENCE(TacticalPoi.Category.SAM, false),
        LAUNCHER(TacticalPoi.Category.TARGET, false),
        JAMMER(TacticalPoi.Category.RADAR, false),
        VEHICLE(TacticalPoi.Category.TARGET, true),
        MOBILE_AIR_DEFENCE(TacticalPoi.Category.SAM, true),
        PERSON(TacticalPoi.Category.INFANTRY, true);

        private final TacticalPoi.Category category;
        private final boolean moves;

        Kind(TacticalPoi.Category category, boolean moves) {
            this.category = category;
            this.moves = moves;
        }

        public TacticalPoi.Category category() {
            return category;
        }

        public boolean moves() {
            return moves;
        }

        String title() {
            return "? " + name().replace('_', ' ');
        }
    }

    /** Who a mark on the map says it is from. */
    public static final String FROM = "DRONE";
    /** Blocks that it may be out by. */
    public static final int ROUGH = 15;
    /** After this many ticks something that moves will have moved. */
    public static final long STALE = 3600;

    /** The same thing has the same mark, however often it is seen. */
    public UUID mark(String team) {
        return UUID.nameUUIDFromBytes((team + "/" + key).getBytes(StandardCharsets.UTF_8));
    }

    /** What goes on the map. It is out by the same amount every time, or somebody could wait and work out the middle. */
    public TacticalPoi poi(String team) {
        UUID id = mark(team);
        double angle = Math.floorMod(id.getLeastSignificantBits(), 6283) / 1000.0;
        double off = 5 + Math.floorMod(id.getMostSignificantBits(), 90) / 10.0;
        return new TacticalPoi(id, kind.title(), (int) Math.round(x + Math.cos(angle) * off), (int) Math.round(z + Math.sin(angle) * off),
                TacticalPoi.Priority.MEDIUM_SUSPECT, kind.category(), FROM, tick, "SEEN FROM THE AIR, WITHIN " + ROUGH + " BLOCKS");
    }

    /** Whether a mark on the map is one that nobody has looked into yet. */
    public static boolean isOpen(TacticalPoi poi) {
        return FROM.equals(poi.ownerName()) && poi.priority() == TacticalPoi.Priority.MEDIUM_SUSPECT;
    }

    /** Whether whatever it marks has probably gone elsewhere by now. */
    public static boolean isStale(TacticalPoi poi, long now) {
        return isOpen(poi) && now - poi.createdAtTick() > STALE
                && (poi.category() == TacticalPoi.Category.INFANTRY || poi.title().equals(Kind.VEHICLE.title())
                || poi.title().equals(Kind.MOBILE_AIR_DEFENCE.title()));
    }
}
