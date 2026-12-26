package com.conasg.modernwarfare.core.vehicle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.conasg.modernwarfare.core.vehicle.Alarms.Sound;
import com.conasg.modernwarfare.core.vehicle.Alarms.State;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class AlarmsTest {

    private static final double NEVER = Double.POSITIVE_INFINITY;
    private static final State FINE = new State(GroundAhead.CLEAR, false, false, false, false, false, 1, false, false, 0, NEVER, 8);

    private Alarms alarms = new Alarms(Alarms.PLANE);

    private List<Sound> run(State state, int ticks) {
        List<Sound> heard = new ArrayList<>();
        for (int i = 0; i < ticks; i++) {
            List<Sound> now = alarms.tick(state);
            assertTrue(now.stream().filter(Sound::isWord).count() <= 1);
            heard.addAll(now);
        }
        return heard;
    }

    private static State all(GroundAhead ground, int missiles, double arrives) {
        return new State(ground, true, true, true, true, true, 0.1, true, true, missiles, arrives, 8);
    }

    private static State missiles(int missiles, double arrives) {
        return new State(GroundAhead.CLEAR, false, false, false, false, false, 1, false, false, missiles, arrives, 8);
    }

    private static State decoys(int left) {
        return new State(GroundAhead.CLEAR, false, false, false, false, false, 1, false, false, 0, NEVER, left);
    }

    private static State low(double fuel) {
        return new State(GroundAhead.CLEAR, false, false, false, false, false, fuel, false, false, 0, NEVER, 8);
    }

    @Test
    void allIsQuietWhenAllIsWell() {
        assertEquals(List.of(), run(FINE, 400));
    }

    @Test
    void pullUpSilencesEverythingElse() {
        List<Sound> before = run(all(GroundAhead.CLEAR, 1, 8), 3);
        assertTrue(before.contains(Sound.MISSILE) && before.contains(Sound.LAUNCH), before::toString);
        // At once, in the middle of a word, and nothing beside it
        assertEquals(List.of(Sound.PULL_UP), alarms.tick(all(GroundAhead.PULL_UP, 2, 8)));
        assertTrue(alarms.isPullingUp());
        List<Sound> during = run(all(GroundAhead.PULL_UP, 2, 2), 60);
        assertTrue(during.size() >= 4 && during.stream().allMatch(s -> s == Sound.PULL_UP), during::toString);
        // The missile fired meanwhile is told of as soon as it is over
        assertTrue(run(all(GroundAhead.CLEAR, 2, 8), 16).containsAll(List.of(Sound.LAUNCH, Sound.MISSILE)));
        assertFalse(alarms.isPullingUp());
    }

    @Test
    void pullUpDoesNotStutter() {
        List<Sound> heard = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            heard.addAll(run(i % 3 == 0 ? FINE : all(GroundAhead.PULL_UP, 0, NEVER), 1));
        }
        assertTrue(heard.stream().filter(s -> s == Sound.PULL_UP).count() <= 2, heard::toString);
    }

    @Test
    void wordsComeInOrder() {
        List<Sound> words = run(all(GroundAhead.LOW, 0, NEVER), 300).stream().filter(Sound::isWord).toList();
        assertEquals(List.of(Sound.ENGINE_FIRE, Sound.ENGINE_FIRE, Sound.ENGINE_OUT, Sound.ENGINE_OUT, Sound.WARNING, Sound.WARNING,
                Sound.ALTITUDE, Sound.LOCK, Sound.CAUTION, Sound.BINGO, Sound.BINGO), words);
    }

    @Test
    void newsIsToldOnceAndAFlickerIsNotNews() {
        assertEquals(2, run(low(0.1), 300).size());
        run(FINE, 10);
        assertEquals(0, run(low(0.1), 300).size());
        run(FINE, 50);
        assertEquals(2, run(low(0.1), 300).size());
    }

    @Test
    void whatIsOverIsNotAnnounced() {
        run(all(GroundAhead.PULL_UP, 1, 8), 5);
        List<Sound> heard = run(FINE, 300);
        assertFalse(heard.contains(Sound.LOCK) || heard.contains(Sound.MISSILE), heard::toString);
    }

    @Test
    void aMissileIsCalledThenCountedDown() {
        List<Sound> heard = run(missiles(1, 8), 80);
        assertEquals(1, heard.stream().filter(s -> s == Sound.LAUNCH).count());
        assertEquals(1, heard.stream().filter(s -> s == Sound.MISSILE).count());
        assertTrue(heard.contains(Sound.NEARING));
        assertFalse(heard.contains(Sound.COUNTER));
        // Early enough to hear the word and still throw decoys at the best moment
        assertFalse(Threat.isTimeForDecoys(2.5));
        assertTrue(run(missiles(1, 2.5), 2).contains(Sound.COUNTER));
        assertTrue(run(missiles(2, 8), 20).containsAll(List.of(Sound.LAUNCH, Sound.MISSILE)));
    }

    @Test
    void decoysAreCounted() {
        run(FINE, 5);
        assertEquals(List.of(Sound.CHAFF, Sound.FLARE), run(decoys(7), 100));
        assertEquals(List.of(Sound.CHAFF, Sound.FLARE, Sound.LOW), run(decoys(2), 100));
        assertEquals(List.of(Sound.CHAFF, Sound.FLARE, Sound.OUT), run(decoys(0), 100));
        assertEquals(List.of(), run(decoys(8), 100)); // loaded again
    }

    @Test
    void thrownDecoysAreGivenTime() {
        run(missiles(1, 2.5), 40);
        State thrown = new State(GroundAhead.CLEAR, false, false, false, false, false, 1, false, false, 1, 2, 7);
        List<Sound> heard = run(thrown, 40);
        assertTrue(heard.containsAll(List.of(Sound.CHAFF, Sound.FLARE)) && !heard.contains(Sound.COUNTER), heard::toString);
        assertTrue(run(thrown, 60).contains(Sound.COUNTER));
    }

    @Test
    void aHelicopterSaysLess() {
        alarms = new Alarms(Alarms.HELICOPTER);
        assertFalse(run(all(GroundAhead.TERRAIN, 1, 2.5), 400).stream()
                .anyMatch(s -> s == Sound.TERRAIN || s == Sound.CHAFF || s == Sound.LAUNCH));
        alarms = new Alarms(Alarms.HELICOPTER);
        List<Sound> heard = run(missiles(1, 8), 20);
        assertTrue(heard.contains(Sound.MISSILE) && heard.contains(Sound.NEARING), heard::toString);
    }
}
