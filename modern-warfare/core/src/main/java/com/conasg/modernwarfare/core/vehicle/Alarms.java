package com.conasg.modernwarfare.core.vehicle;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What an aircraft's crew hear in their headphones, and in which order. A voice says one word at a time, the most urgent
 * first. Tones tell what is after the aircraft and may sound along with the voice. Only {@link Sound#PULL_UP} silences
 * everything else, even a word that has begun.
 */
public final class Alarms {

    /** What can be heard. The words come first, from the most urgent to the least. */
    public enum Sound {
        PULL_UP(15), TERRAIN(20), MISSILE(16), COUNTER(16), ENGINE_FIRE(24), ENGINE_OUT(23), WARNING(16), ALTITUDE(18),
        CHAFF(12), FLARE(14), LOW(14), OUT(14), LOCK(13), CAUTION(16), BINGO(14),
        /** A missile has been fired at the aircraft. */
        LAUNCH(40),
        /** That missile comes nearer. */
        NEARING(0),
        /** Somebody aims a missile at it. */
        AIMED_AT(0),
        /** Too slow for the wings, or the rotor turns too slowly. */
        SLOW(0);

        /** How long it takes, with a breath after a word, in ticks. */
        public final int ticks;

        Sound(int ticks) {
            this.ticks = ticks;
        }

        public boolean isWord() {
            return compareTo(LAUNCH) < 0;
        }
    }

    /** All of them: what a plane has. */
    public static final Set<Sound> PLANE = Set.copyOf(EnumSet.allOf(Sound.class));
    /** A helicopter flies between hills all day, so it says nothing about those, and its decoys are flares. */
    public static final Set<Sound> HELICOPTER = Set.copyOf(EnumSet.complementOf(EnumSet.of(Sound.TERRAIN, Sound.CHAFF, Sound.LAUNCH)));

    /**
     * How things stand.
     *
     * @param ground   what the ground ahead means
     * @param slow     it is about to stall, or its rotor is
     * @param fire     it burns
     * @param engine   an engine is dead
     * @param broken   it can hardly fly on: a wing or a rotor is gone, or nearly everything
     * @param fault    something else needs a look
     * @param fuel     share of a full tank
     * @param locked   its own weapon has its target
     * @param aimedAt  somebody aims a missile at it
     * @param missiles how many are on their way
     * @param arrives  seconds until the first of them does
     * @param decoys   how many are left
     */
    public record State(GroundAhead ground, boolean slow, boolean fire, boolean engine, boolean broken, boolean fault, double fuel,
                        boolean locked, boolean aimedAt, int missiles, double arrives, int decoys) {
    }

    /** The word takes a moment to say and to act on, so it comes this long before decoys work best. */
    private static final double HEAD_START = 1.0;
    /** Something has to be over for this long before it is announced again, in ticks. */
    private static final int OVER = 40;
    private static final int COUNTER_AGAIN = 30;
    /** Once decoys are out they are given this long to work, in ticks. */
    private static final int COUNTER_THROWN = 50;
    private static final int AIMED_EVERY = 9;
    private static final int SLOW_EVERY = 8;
    /** With this many decoys left or fewer they are called low. */
    private static final int FEW = 2;

    private final Set<Sound> has;
    /** Words still to be said, and how many times. The map keeps them in order. */
    private final Map<Sound, Integer> waiting = new EnumMap<>(Sound.class);
    /** Ticks since each thing was last so. */
    private final Map<Sound, Integer> since = new EnumMap<>(Sound.class);
    private int speaking;
    private Sound word = Sound.BINGO;
    private boolean pulling;
    private int launching;
    private int sinceBeep = OVER;
    private int sinceSlow = OVER;
    private int sinceCounter = OVER;
    private int missiles;
    private int decoys = -1;

    /** @param has what this aircraft can sound */
    public Alarms(Set<Sound> has) {
        this.has = has;
    }

    /** Whether nothing else may be heard now. */
    public boolean isPullingUp() {
        return pulling;
    }

    /** Goes on by a tick. @return what starts now. A word takes the place of one that is still being said */
    public List<Sound> tick(State now) {
        sinceCounter++;
        announce(Sound.ENGINE_FIRE, now.fire(), 2);
        announce(Sound.ENGINE_OUT, now.engine(), 2);
        announce(Sound.WARNING, now.broken(), 2);
        announce(Sound.ALTITUDE, now.ground() == GroundAhead.LOW, 1);
        announce(Sound.LOCK, now.locked(), 1);
        announce(Sound.CAUTION, now.fault(), 1);
        announce(Sound.BINGO, now.fuel() < FuelTank.LOW, 2);
        countDecoys(now.decoys());
        if (now.missiles() > missiles) {
            put(Sound.MISSILE, 1);
        }
        forget(Sound.LOCK, !now.locked());
        forget(Sound.ALTITUDE, now.ground() == GroundAhead.CLEAR);
        forget(Sound.MISSILE, now.missiles() == 0);

        List<Sound> out = new ArrayList<>();
        speaking = Math.max(0, speaking - 1);
        boolean pullUp = now.ground() == GroundAhead.PULL_UP;
        if (pullUp && !pulling) {
            speaking = word == Sound.PULL_UP ? speaking : 0;
            launching = 0;
        }
        pulling = pullUp;
        if (speaking == 0) {
            Sound next = next(now);
            if (next != null) {
                out.add(next);
                speaking = next.ticks;
                word = next;
                waiting.computeIfPresent(next, (word, times) -> times > 1 ? times - 1 : null);
                sinceCounter = next == Sound.COUNTER ? 0 : sinceCounter;
            }
        }
        if (!pulling) {
            tones(now, out);
            missiles = now.missiles(); // one fired meanwhile is still news afterwards
        } else {
            missiles = Math.min(missiles, now.missiles());
        }
        return out;
    }

    /** The most urgent word there is to say, or null. */
    private Sound next(State now) {
        if (now.ground() == GroundAhead.PULL_UP) {
            return Sound.PULL_UP;
        }
        if (now.ground() == GroundAhead.TERRAIN && has.contains(Sound.TERRAIN)) {
            return Sound.TERRAIN;
        }
        Sound first = waiting.keySet().stream().findFirst().orElse(null);
        boolean counter = now.missiles() > 0 && Threat.isTimeForDecoys(now.arrives() - HEAD_START) && sinceCounter >= COUNTER_AGAIN;
        return counter && (first == null || first.compareTo(Sound.COUNTER) > 0) ? Sound.COUNTER : first;
    }

    /** Says what was thrown, and when there are few left or none. */
    private void countDecoys(int left) {
        if (left < decoys) {
            sinceCounter = COUNTER_AGAIN - COUNTER_THROWN;
            put(Sound.CHAFF, 1);
            put(Sound.FLARE, 1);
            waiting.remove(Sound.LOW);
            if (left <= FEW) {
                put(left == 0 ? Sound.OUT : Sound.LOW, 1);
            }
        }
        decoys = left;
    }

    private void tones(State now, List<Sound> out) {
        launching = Math.max(0, launching - 1);
        sinceBeep++;
        sinceSlow++;
        if (now.missiles() > missiles && launching == 0 && has.contains(Sound.LAUNCH)) {
            out.add(Sound.LAUNCH);
            launching = Sound.LAUNCH.ticks;
        } else if (now.missiles() > 0 && launching == 0 && sinceBeep >= Threat.beepTicks(now.arrives())) {
            out.add(Sound.NEARING);
            sinceBeep = 0;
        } else if (now.missiles() == 0 && now.aimedAt() && launching == 0 && sinceBeep >= AIMED_EVERY) {
            out.add(Sound.AIMED_AT);
            sinceBeep = 0;
        }
        if (now.slow() && sinceSlow >= SLOW_EVERY) {
            out.add(Sound.SLOW);
            sinceSlow = 0;
        }
    }

    private void announce(Sound word, boolean so, int times) {
        int quiet = since.getOrDefault(word, OVER);
        if (so && quiet >= OVER) {
            put(word, times);
        }
        since.put(word, so ? 0 : Math.min(OVER, quiet + 1));
    }

    private void put(Sound word, int times) {
        if (has.contains(word)) {
            waiting.put(word, times);
        }
    }

    private void forget(Sound word, boolean over) {
        if (over) {
            waiting.remove(word);
        }
    }
}
