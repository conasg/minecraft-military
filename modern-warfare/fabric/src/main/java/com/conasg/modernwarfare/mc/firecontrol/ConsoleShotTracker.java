package com.conasg.modernwarfare.mc.firecontrol;

import com.conasg.modernwarfare.mc.ShotStatus;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.IntPredicate;

/** Owns a fire-control console's bounded, persistent history of outbound missiles. */
public final class ConsoleShotTracker {

    private static final int SHOT_KEEP_TICKS = 200;
    private static final int MAX_SHOTS = 16;

    private final List<ConsoleShot> shots = new ArrayList<>();
    private final List<ConsoleShot> view = Collections.unmodifiableList(shots);

    public List<ConsoleShot> shots() {
        return view;
    }

    public int inFlightCount() {
        int count = 0;
        for (ConsoleShot shot : shots) {
            if (shot.status() == ShotStatus.IN_FLIGHT) {
                count++;
            }
        }
        return count;
    }

    public void track(int missileId, BlockPos target) {
        shots.add(new ConsoleShot(missileId, ShotStatus.IN_FLIGHT, target));
        while (shots.size() > MAX_SHOTS) {
            shots.removeFirst();
        }
    }

    public boolean report(int missileId, ShotStatus result) {
        for (ConsoleShot shot : shots) {
            if (shot.missileId() == missileId) {
                return shot.complete(result);
            }
        }
        return false;
    }

    /** Advance lifecycle state, using the supplied predicate as the world-facing liveness check. */
    public boolean tick(IntPredicate isLive) {
        boolean changed = false;
        for (ConsoleShot shot : shots) {
            if (shot.status() == ShotStatus.IN_FLIGHT) {
                if (!isLive.test(shot.missileId())) {
                    shot.complete(ShotStatus.LOST);
                    changed = true;
                }
            } else {
                shot.age();
            }
        }
        if (shots.removeIf(shot -> shot.status() != ShotStatus.IN_FLIGHT
                && shot.sinceComplete() > SHOT_KEEP_TICKS)) {
            changed = true;
        }
        return changed;
    }

    public void save(ValueOutput out) {
        ValueOutput.ValueOutputList list = out.childrenList("Shots");
        for (ConsoleShot shot : shots) {
            ValueOutput entry = list.addChild();
            entry.putInt("id", shot.missileId());
            entry.putByte("st", (byte) shot.status().ordinal());
            entry.putLong("tg", shot.target().asLong());
        }
    }

    public void load(ValueInput in) {
        shots.clear();
        for (ValueInput entry : in.childrenListOrEmpty("Shots")) {
            shots.add(new ConsoleShot(
                    entry.getIntOr("id", 0),
                    ShotStatus.byId(entry.getByteOr("st", (byte) 0)),
                    BlockPos.of(entry.getLongOr("tg", 0L))));
        }
    }
}
