package com.conasg.modernwarfare.core.comms;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

/**
 * Unified pure-Java tactical comms &amp; relay mesh solver powering voice radios, drone datalinks,
 * live transponder tracking, map survey uploads, and handheld tablets from a single graph engine.
 */
public final class CommsMesh {

    /** Default handheld VHF/UHF radio direct peer-to-peer range (blocks). */
    public static final double HANDHELD_DIRECT_RANGE = 280.0;
    /** Slight signal tax per extra relay hop for realism. */
    private static final double HOP_EFFICIENCY = 0.96;

    private CommsMesh() {
    }

    /** Endpoint attempting to talk or stream telemetry (player handheld, tablet, console, or drone). */
    public record Endpoint(
            Vec3 pos,
            double directRange,
            double overburden,
            double localJamming,
            double jamResistance
    ) {
    }

    /** Resolved link quality and routing summary. */
    public record MeshLink(
            RfAttenuation.RfSignal signal,
            boolean relayed,
            int hops,
            String viaRelayId
    ) {
        public static final MeshLink OFFLINE = new MeshLink(RfAttenuation.RfSignal.DEAD, false, 0, "");

        public boolean connected() {
            return signal.connected();
        }

        public double snr() {
            return signal.snr();
        }
    }

    /**
     * Evaluates whether an endpoint (scout tablet, transponder, drone) has live datalink connectivity
     * to ANY operational relay node on its team's mesh.
     */
    public static MeshLink connectToMesh(Endpoint endpoint, List<CommsNode> teamRelays) {
        if (endpoint == null || teamRelays == null || teamRelays.isEmpty()) {
            return MeshLink.OFFLINE;
        }
        MeshLink best = MeshLink.OFFLINE;
        for (CommsNode relay : teamRelays) {
            if (!relay.operational()) {
                continue;
            }
            RfAttenuation.RfSignal sig = linkToRelay(endpoint, relay);
            if (sig.snr() > best.snr()) {
                best = new MeshLink(sig, true, 1, relay.id());
            }
        }
        return best;
    }

    /**
     * Evaluates the best connection between two endpoints (e.g. Player A &harr; Player B voice radio,
     * or Operator &harr; Drone FPV link), taking the stronger of:
     * <ol>
     *   <li>Direct peer-to-peer RF link</li>
     *   <li>Multi-hop routed path through the team's connected relay mesh</li>
     * </ol>
     */
    public static MeshLink connectEndpoints(Endpoint a, Endpoint b, List<CommsNode> teamRelays) {
        if (a == null || b == null) {
            return MeshLink.OFFLINE;
        }
        double directRange = Math.max(a.directRange(), b.directRange());
        double directJam = Math.max(a.localJamming(), b.localJamming());
        double directJamRes = Math.min(a.jamResistance(), b.jamResistance());
        RfAttenuation.RfSignal directSig = RfAttenuation.evaluate(
                a.pos(), b.pos(), directRange, a.overburden() + b.overburden(), directJam, directJamRes);
        MeshLink best = new MeshLink(directSig, false, 0, "");

        if (teamRelays == null || teamRelays.isEmpty()) {
            return best;
        }

        List<CommsNode> active = new ArrayList<>();
        for (CommsNode n : teamRelays) {
            if (n.operational()) {
                active.add(n);
            }
        }
        if (active.isEmpty()) {
            return best;
        }

        // Compute connected components & hop distances across active relays.
        Map<String, Integer> idToIndex = new HashMap<>();
        for (int i = 0; i < active.size(); i++) {
            idToIndex.put(active.get(i).id(), i);
        }
        List<List<Integer>> adj = buildAdjacency(active, idToIndex);

        // Evaluate endpoint A -> every relay and endpoint B -> every relay.
        RfAttenuation.RfSignal[] sigA = new RfAttenuation.RfSignal[active.size()];
        RfAttenuation.RfSignal[] sigB = new RfAttenuation.RfSignal[active.size()];
        for (int i = 0; i < active.size(); i++) {
            sigA[i] = linkToRelay(a, active.get(i));
            sigB[i] = linkToRelay(b, active.get(i));
        }

        // BFS from every reachable A-relay to every reachable B-relay.
        for (int start = 0; start < active.size(); start++) {
            if (!sigA[start].connected()) {
                continue;
            }
            int[] dist = bfsHops(start, adj);
            for (int end = 0; end < active.size(); end++) {
                if (dist[end] < 0 || !sigB[end].connected()) {
                    continue;
                }
                int hops = dist[end] + 1; // 1 = shared single relay, 2+ = multi-hop
                double hopScale = Math.pow(HOP_EFFICIENCY, Math.max(0, hops - 1));
                double combinedSnr = Math.min(sigA[start].snr(), sigB[end].snr()) * hopScale;
                if (combinedSnr > best.snr()) {
                    RfAttenuation.RfSignal worse = sigA[start].snr() <= sigB[end].snr() ? sigA[start] : sigB[end];
                    RfAttenuation.RfSignal merged = new RfAttenuation.RfSignal(
                            combinedSnr,
                            Math.min(sigA[start].distanceQuality(), sigB[end].distanceQuality()),
                            Math.min(sigA[start].overburdenFactor(), sigB[end].overburdenFactor()),
                            Math.max(sigA[start].jammingNoise(), sigB[end].jammingNoise()),
                            worse.jamDominated());
                    best = new MeshLink(merged, true, hops, active.get(start).id());
                }
            }
        }
        return best;
    }

    private static RfAttenuation.RfSignal linkToRelay(Endpoint ep, CommsNode relay) {
        double effectiveRange = Math.max(ep.directRange(), relay.range());
        double jam = Math.max(ep.localJamming(), relay.localJamming());
        double jamRes = Math.max(ep.jamResistance(), relay.jamResistance());
        return RfAttenuation.evaluate(
                ep.pos(), relay.pos(), effectiveRange, ep.overburden() + relay.overburden(), jam, jamRes);
    }

    private static List<List<Integer>> buildAdjacency(List<CommsNode> active, Map<String, Integer> idToIndex) {
        int n = active.size();
        List<List<Integer>> adj = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            adj.add(new ArrayList<>());
        }
        for (int i = 0; i < n; i++) {
            CommsNode a = active.get(i);
            for (int j = i + 1; j < n; j++) {
                CommsNode b = active.get(j);
                if (canRelaysBridge(a, b)) {
                    adj.get(i).add(j);
                    adj.get(j).add(i);
                }
            }
            for (String wiredId : a.wiredPeerIds()) {
                Integer idx = idToIndex.get(wiredId);
                if (idx != null && idx != i && !adj.get(i).contains(idx)) {
                    adj.get(i).add(idx);
                    adj.get(idx).add(i);
                }
            }
        }
        return adj;
    }

    private static boolean canRelaysBridge(CommsNode a, CommsNode b) {
        if (a.kind() == CommsNode.NodeKind.SATCOM && b.kind() == CommsNode.NodeKind.SATCOM) {
            return true;
        }
        double bridgeRange = Math.max(a.range(), b.range());
        if (Double.isInfinite(bridgeRange)) {
            return false; // single SATCOM only bridges to another SATCOM or wired peers, not random RF masts globally
        }
        RfAttenuation.RfSignal hop = RfAttenuation.evaluate(
                a.pos(), b.pos(), bridgeRange, a.overburden() + b.overburden(),
                Math.max(a.localJamming(), b.localJamming()),
                Math.max(a.jamResistance(), b.jamResistance()));
        return hop.connected();
    }

    private static int[] bfsHops(int start, List<List<Integer>> adj) {
        int n = adj.size();
        int[] dist = new int[n];
        java.util.Arrays.fill(dist, -1);
        Queue<Integer> q = new ArrayDeque<>();
        Set<Integer> visited = new HashSet<>();
        dist[start] = 0;
        visited.add(start);
        q.add(start);
        while (!q.isEmpty()) {
            int cur = q.poll();
            for (int next : adj.get(cur)) {
                if (visited.add(next)) {
                    dist[next] = dist[cur] + 1;
                    q.add(next);
                }
            }
        }
        return dist;
    }
}
