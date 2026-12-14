package com.conasg.modernengineering.mc.client;

import com.conasg.modernengineering.core.CableState;
import com.conasg.modernengineering.core.Vec3d;
import com.conasg.modernengineering.mc.CableSnapshot;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Client-side cache of synchronized cables with previous-tick node snapshots for smooth
 * 60+ FPS interpolation while a cable is actively falling or settling.
 */
public final class ClientCableStore {

    public static final class Entry {
        private CableState state;
        private Vec3d[] prevNodes;
        private long updateTick;

        Entry(CableState state, long gameTime) {
            this.state = state;
            this.prevNodes = Arrays.copyOf(state.nodes(), state.nodeCount());
            this.updateTick = gameTime;
        }

        void update(CableState next, long gameTime) {
            if (this.state.nodeCount() == next.nodeCount()) {
                this.prevNodes = Arrays.copyOf(this.state.nodes(), this.state.nodeCount());
            } else {
                this.prevNodes = Arrays.copyOf(next.nodes(), next.nodeCount());
            }
            this.state = next;
            this.updateTick = gameTime;
        }

        public CableState state() {
            return state;
        }

        /** Returns interpolated node positions for smooth sub-tick rendering while active. */
        public Vec3d[] interpolatedNodes(long currentGameTime, float partialTick) {
            Vec3d[] cur = state.nodes();
            if (state.isSleeping() || prevNodes.length != cur.length) {
                return cur;
            }
            // Interpolate within the latest received tick interval
            double alpha = (currentGameTime == updateTick) ? partialTick : 1.0;
            if (alpha >= 0.995) {
                return cur;
            }
            Vec3d[] out = new Vec3d[cur.length];
            for (int i = 0; i < cur.length; i++) {
                out[i] = prevNodes[i].lerp(cur[i], alpha);
            }
            return out;
        }
    }

    private static final Map<UUID, Entry> ENTRIES = new HashMap<>();
    private static final Map<UUID, CableState> STATES = new HashMap<>();

    private ClientCableStore() {
    }

    public static void replaceAll(List<CableSnapshot> snapshots, long gameTime) {
        ENTRIES.clear();
        STATES.clear();
        for (CableSnapshot snap : snapshots) {
            if (snap.nodes().size() >= 2) {
                CableState state = snap.toState();
                ENTRIES.put(state.id(), new Entry(state, gameTime));
                STATES.put(state.id(), state);
            }
        }
    }

    public static void upsert(CableSnapshot snap, long gameTime) {
        if (snap.nodes().size() < 2) {
            return;
        }
        CableState state = snap.toState();
        Entry existing = ENTRIES.get(state.id());
        if (existing != null) {
            existing.update(state, gameTime);
        } else {
            ENTRIES.put(state.id(), new Entry(state, gameTime));
        }
        STATES.put(state.id(), state);
    }

    public static void remove(UUID id) {
        ENTRIES.remove(id);
        STATES.remove(id);
    }

    public static void clear() {
        ENTRIES.clear();
        STATES.clear();
    }

    public static Collection<Entry> entries() {
        return ENTRIES.values();
    }

    public static Collection<CableState> states() {
        return STATES.values();
    }
}
