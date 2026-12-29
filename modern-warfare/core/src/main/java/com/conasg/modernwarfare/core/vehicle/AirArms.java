package com.conasg.modernwarfare.core.vehicle;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** What an aircraft has left to fire, and how soon it can fire again. The weapons do not wait for one another. */
public final class AirArms {

    private static final int TICKS_PER_DECOY = 12;

    private final ArmsSpec spec;
    private final Map<ShellKind, Integer> rounds = new EnumMap<>(ShellKind.class);
    private final Map<ShellKind, Integer> waits = new EnumMap<>(ShellKind.class);
    private int decoys;
    private int decoyWait;

    public AirArms(ArmsSpec spec) {
        this.spec = spec;
    }

    /** How many whole numbers {@link #packed} makes. */
    public int size() {
        return spec.kinds().size() + 1;
    }

    public int rounds(ShellKind kind) {
        return rounds.getOrDefault(kind, 0);
    }

    public void setRounds(ShellKind kind, int count) {
        rounds.put(kind, Math.clamp(count, 0, spec.room(kind)));
    }

    public int decoys() {
        return decoys;
    }

    public void setDecoys(int count) {
        decoys = Math.clamp(count, 0, spec.decoys());
    }

    public void tick() {
        waits.replaceAll((kind, wait) -> Math.max(0, wait - 1));
        decoyWait = Math.max(0, decoyWait - 1);
    }

    /** Fires one, if there is one and the last has had time to go. @return whether it did */
    public boolean fire(ShellKind kind) {
        if (rounds(kind) == 0 || waits.getOrDefault(kind, 0) > 0) {
            return false;
        }
        rounds.put(kind, rounds(kind) - 1);
        waits.put(kind, spec.ticksBetween(kind));
        return true;
    }

    /** Takes one from the belts, for a gun that keeps its own time. @return whether there was one */
    public boolean take(ShellKind kind) {
        int left = rounds(kind);
        setRounds(kind, left - 1);
        return left > 0;
    }

    public boolean throwDecoys() {
        if (decoys == 0 || decoyWait > 0) {
            return false;
        }
        decoys--;
        decoyWait = TICKS_PER_DECOY;
        return true;
    }

    /** Which pod the next rocket comes from: they take turns, so that the load stays balanced. */
    public int nextPod() {
        return Math.floorMod(rounds(ShellKind.ROCKET), spec.pods().orElseThrow().pivots().size());
    }

    public List<Integer> packed() {
        List<Integer> out = new ArrayList<>();
        spec.kinds().forEach(kind -> out.add(rounds(kind)));
        out.add(decoys);
        return List.copyOf(out);
    }

    public void unpack(List<Integer> in) {
        List<ShellKind> kinds = spec.kinds();
        for (int i = 0; i < kinds.size(); i++) {
            setRounds(kinds.get(i), in.get(i));
        }
        setDecoys(in.get(kinds.size()));
    }
}
