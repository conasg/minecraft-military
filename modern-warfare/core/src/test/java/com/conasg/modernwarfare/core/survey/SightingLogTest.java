package com.conasg.modernwarfare.core.survey;

import com.conasg.modernwarfare.core.map.TacticalPoi;
import com.conasg.modernwarfare.core.map.TeamMapIndex;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a drone tells its team, and what it leaves alone. */
class SightingLogTest {

    private static final String TEAM = "team";
    private final TeamMapIndex map = new TeamMapIndex();
    private final SightingLog log = new SightingLog();

    private static Sighting radar(long tick) {
        return new Sighting("block/7", Sighting.Kind.RADAR, 500, -300, tick);
    }

    private TacticalPoi mark() {
        return map.getPoi(radar(0).mark(TEAM));
    }

    @Test
    void onlyKnowsRoughlyWhere() {
        for (int i = 0; i < 200; i++) {
            Sighting one = new Sighting("block/" + i, Sighting.Kind.LAUNCHER, 100, 100, 0);
            double off = Math.hypot(one.poi(TEAM).x() - 100, one.poi(TEAM).z() - 100);
            assertTrue(off > 3 && off <= Sighting.ROUGH, "not " + off);
            assertEquals(one.poi(TEAM), one.poi(TEAM), "it must not jump about, or an average would give it away");
        }
    }

    @Test
    void sendsEachThingOnce() {
        log.see(radar(0));
        log.see(radar(20));
        assertEquals(1, log.waiting().size());
        assertEquals(1, log.send(map, TEAM));
        assertTrue(Sighting.isOpen(mark()));
        log.see(radar(40));
        assertEquals(0, log.send(map, TEAM));
        assertEquals(1, log.found());
        assertTrue(log.waiting().isEmpty());
    }

    @Test
    void leavesAloneWhatSomebodyDecided() {
        log.see(radar(0));
        log.send(map, TEAM);
        map.deletePoi(radar(0).mark(TEAM));
        log.see(radar(5000));
        log.send(map, TEAM);
        assertNull(mark(), "deleted stays deleted on this flight");
        log.clear();
        log.see(radar(9000));
        log.send(map, TEAM);
        TacticalPoi there = mark();
        assertNotNull(there, "but not on the next");
        TacticalPoi sure = new TacticalPoi(there.id(), "RADAR", there.x(), there.z(), TacticalPoi.Priority.HIGH_HOSTILE, there.category(), "somebody", there.createdAtTick(), "");
        map.upsertPoi(sure, true);
        log.see(radar(20000));
        log.send(map, TEAM);
        assertEquals("RADAR", mark().title(), "confirmed stays as it is");
    }

    @Test
    void whatMovesGoesStale() {
        TacticalPoi truck = new Sighting("entity/1", Sighting.Kind.VEHICLE, 0, 0, 100).poi(TEAM);
        assertFalse(Sighting.isStale(truck, 100 + Sighting.STALE / 2));
        assertTrue(Sighting.isStale(truck, 101 + Sighting.STALE));
        TacticalPoi gepard = new Sighting("entity/2", Sighting.Kind.MOBILE_AIR_DEFENCE, 0, 0, 100).poi(TEAM);
        assertEquals(TacticalPoi.Category.SAM, gepard.category());
        assertTrue(Sighting.isStale(gepard, 101 + Sighting.STALE));
        assertFalse(Sighting.isStale(radar(100).poi(TEAM), 101 + Sighting.STALE), "a radar stays where it is");
    }
}
