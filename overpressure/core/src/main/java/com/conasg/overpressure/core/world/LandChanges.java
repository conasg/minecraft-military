package com.conasg.overpressure.core.world;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Remembers where explosions have changed the land, until it has come to rest there. Only then is it worth telling somebody
 * far away what it looks like now. A few blocks are not, but they are kept: many small holes make a crater too.
 */
public final class LandChanges {

    /** So many blocks in one chunk can be made out from afar. */
    public static final int WORTH_TELLING = 10;
    /** Rubble falls and light spreads for a while. In ticks. */
    public static final int SETTLED = 60;
    /** A forest burns for minutes. Somebody watching should not have to wait until the end. */
    public static final int LONGEST = 400;
    private static final int FORGOTTEN = 12_000;

    /** Part of a chunk, with its lowest and highest section, all counted in sixteens of blocks. */
    public record Patch(int chunkX, int chunkZ, int lowest, int highest) {
    }

    private record Column(int x, int z) {
    }

    private static final class Change {
        private int blocks;
        private int lowest = Integer.MAX_VALUE;
        private int highest = Integer.MIN_VALUE;
        private final long since;
        private long last;

        private Change(long since) {
            this.since = since;
        }
    }

    private final Map<Column, Change> changes = new HashMap<>();

    /** One block at this place is not what it was. */
    public void note(int x, int y, int z, long tick) {
        Change change = changes.computeIfAbsent(new Column(x >> 4, z >> 4), column -> new Change(tick));
        change.blocks++;
        change.lowest = Math.min(change.lowest, y >> 4);
        change.highest = Math.max(change.highest, y >> 4);
        change.last = tick;
    }

    /** Takes out what is ready to be told. */
    public List<Patch> settled(long tick) {
        List<Patch> ready = new ArrayList<>();
        for (Iterator<Map.Entry<Column, Change>> it = changes.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Column, Change> entry = it.next();
            Change change = entry.getValue();
            if (change.blocks < WORTH_TELLING) {
                if (tick - change.last > FORGOTTEN) {
                    it.remove();
                }
            } else if (tick - change.last >= SETTLED || tick - change.since >= LONGEST) {
                it.remove();
                ready.add(new Patch(entry.getKey().x, entry.getKey().z, change.lowest, change.highest));
            }
        }
        return ready;
    }

    public boolean isEmpty() {
        return changes.isEmpty();
    }
}
