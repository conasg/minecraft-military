package com.conasg.modernwarfare.mc.client.monitor;

import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Tracks active operators' live cursors on nearby wall monitors so spectators and co-operators
 * in a multiplayer bunker can watch each other move and click controls in real time.
 */
public final class MonitorPresenceTracker {

    private static final long TIMEOUT_MS = 3_000L;

    private static final Map<BlockPos, Map<String, Presence>> PRESENCE = new HashMap<>();

    private MonitorPresenceTracker() {
    }

    public static void update(BlockPos masterPos, float nx, float ny, boolean active, String operatorName) {
        String keyName = operatorName == null ? "" : operatorName;
        if (!active) {
            Map<String, Presence> byOp = PRESENCE.get(masterPos);
            if (byOp != null) {
                byOp.remove(keyName);
                if (byOp.isEmpty()) {
                    PRESENCE.remove(masterPos);
                }
            }
        } else {
            PRESENCE.computeIfAbsent(masterPos.immutable(), ignored -> new HashMap<>())
                    .put(keyName, new Presence(nx, ny, keyName, System.currentTimeMillis() + TIMEOUT_MS));
        }
    }

    public static List<Presence> activeAt(BlockPos masterPos) {
        Map<String, Presence> byOp = PRESENCE.get(masterPos);
        if (byOp == null || byOp.isEmpty()) {
            return List.of();
        }
        long now = System.currentTimeMillis();
        List<Presence> out = new ArrayList<>(byOp.size());
        Iterator<Map.Entry<String, Presence>> it = byOp.entrySet().iterator();
        while (it.hasNext()) {
            Presence p = it.next().getValue();
            if (now > p.expiresAtMs) {
                it.remove();
            } else {
                out.add(p);
            }
        }
        if (byOp.isEmpty()) {
            PRESENCE.remove(masterPos);
        }
        return out;
    }

    public static void clear() {
        PRESENCE.clear();
    }

    public record Presence(float nx, float ny, String operatorName, long expiresAtMs) {
    }
}
