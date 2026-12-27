package com.conasg.modernwarfare.core.survey;

import com.conasg.modernwarfare.core.map.TacticalPoi;
import com.conasg.modernwarfare.core.map.TeamMapIndex;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** What a drone has seen on this flight, and what of it has reached the map. */
public final class SightingLog {

    /** Nothing is put on the map again before so many ticks, unless it has moved. */
    private static final long AGAIN = 600;
    private static final int MOST = 64;

    private final Map<String, Sighting> waiting = new LinkedHashMap<>();
    private final Set<UUID> sent = new HashSet<>();

    public void see(Sighting one) {
        if (waiting.containsKey(one.key()) || waiting.size() < MOST) {
            waiting.put(one.key(), one);
        }
    }

    public List<Sighting> waiting() {
        return List.copyOf(waiting.values());
    }

    /** How many different things have reached the map on this flight. */
    public int found() {
        return sent.size();
    }

    /** Puts them on the team's map. A mark that somebody has deleted or taken over as their own stays as they left it. */
    public int send(TeamMapIndex map, String team) {
        int fresh = 0;
        for (Sighting one : waiting.values()) {
            UUID id = one.mark(team);
            TacticalPoi there = map.getPoi(id);
            if (there == null ? sent.contains(id) : !Sighting.isOpen(there)) {
                continue;
            }
            TacticalPoi now = one.poi(team);
            if (there != null && there.x() == now.x() && there.z() == now.z() && now.createdAtTick() - there.createdAtTick() < AGAIN) {
                sent.add(id);
                continue;
            }
            if (map.upsertPoi(now, true)) {
                fresh += sent.add(id) && there == null ? 1 : 0;
            }
        }
        waiting.clear();
        return fresh;
    }

    /** Ready for another flight. */
    public void clear() {
        waiting.clear();
        sent.clear();
    }
}
