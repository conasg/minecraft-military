package com.conasg.overpressure.core.sim;

import com.conasg.overpressure.core.math.BlockCoord;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java tree-burn solver based on a <b>ground-support spanning tree</b>.
 *
 * <h2>Model</h2>
 * When a tree first burns, its connected log component is analysed once. A multi-source BFS from
 * every log resting on solid ground assigns each log a support distance and a single <i>parent</i>
 * (preferring the log directly beneath it). A log's <i>dependents</i> are its spanning-tree children
 * plus the log directly above it (when that log is further from the ground).
 *
 * <p>Vanilla fire still decides <i>where</i> and <i>when</i> wood burns. This solver only decides
 * <i>whether</i> a given burnout is allowed to happen:
 * <ul>
 *   <li>A log may only burn away once it has no living dependents. Wood therefore always burns
 *       crown-first and can never be severed mid-trunk, so no floating logs.</li>
 *   <li>Stump/snag logs ({@link NodeRole#CHAR}) are grouped into connected <i>char units</i>. A unit
 *       chars <b>atomically</b>, and only once nothing living outside the unit depends on any member.
 *       Healthy wood therefore never sits above charred wood.</li>
 *   <li>A burnout that is not yet allowed is {@link BurnoutAction#BLOCKED}. The log survives, and the
 *       caller is told which living dependent is holding it up so fire can be nudged towards it.</li>
 * </ul>
 *
 * <p>These invariants hold after <i>every</i> individual burnout. Whenever fire stops (rain, burnout,
 * players), the tree is always in a physically consistent state.
 *
 * <h2>Cost</h2>
 * The analysis runs once per tree and is bounded by FallingTree-style scan caps. After that, each
 * burnout decision only reads a handful of dependents, so it scales to hundreds of trees burning at
 * once.
 */
public final class TreeBurnSolver {

    /** Categorization of a world block for tree-burn analysis (Minecraft-independent). */
    public enum BurnBlockKind {
        /** Normal or stripped vertical log/stem ({@code AXIS == Y}). */
        LOG_VERTICAL,
        /** Normal or stripped horizontal log/stem ({@code AXIS == X} or {@code AXIS == Z}). */
        LOG_HORIZONTAL,
        /** Already-charred log (fireproof, still structural support). */
        CHARRED_LOG,
        /** Non-persistent natural tree leaves. */
        NATURAL_LEAVES,
        /** Natural soil (dirt, grass, podzol, mud, moss, sand, gravel, ...). */
        NATURAL_GROUND,
        /** Other natural solid terrain (stone, deepslate, tuff, ...). */
        SOLID_GROUND,
        /** Man-made building blocks (planks, stairs, slabs, doors, glass, bricks, persistent leaves, ...). */
        STRUCTURAL_MANMADE,
        /** Air, fire, grass, snow layers, ash layers, vines, and other non-solid blocks. */
        PASSABLE,
        /** Water or lava. */
        FLUID,
        /** Any other solid block. */
        OTHER_SOLID;

        public boolean isAnyLog() {
            return this == LOG_VERTICAL || this == LOG_HORIZONTAL || this == CHARRED_LOG;
        }

        public boolean isLivingLog() {
            return this == LOG_VERTICAL || this == LOG_HORIZONTAL;
        }

        public boolean isGroundSupport() {
            return this == NATURAL_GROUND || this == SOLID_GROUND || this == OTHER_SOLID;
        }
    }

    public enum BurnClassification {
        /** Standing, blast-stripped, or blast-felled natural tree. */
        NATURAL_TREE,
        /** Player-built wooden structure: vanilla burning plus ash only. */
        PLAYER_STRUCTURE,
        /** Not a log at all. */
        NON_TREE_WOOD
    }

    /** Planned fate of each log in a natural tree. */
    public enum NodeRole {
        /** Burns away once nothing living depends on it. */
        CONSUME,
        /** Part of a stump/snag char unit. */
        CHAR,
        /** Horizontal log lying on the ground: burns into a pile of ash. */
        FALLEN_ASH,
        /** Horizontal log lying on the ground: leaves a charred chunk. */
        FALLEN_CHAR,
        /** Was already charred when analysed. */
        ALREADY_CHARRED
    }

    public enum BurnoutAction {
        /** Not a living log of a natural tree; let vanilla behave normally. */
        IGNORE,
        /** Burnout refused: something living still depends on this log. */
        BLOCKED,
        /** Log burns away (vanilla fire/air replacement). */
        CONSUME,
        /** Fallen log burns away into an ash pile. */
        CONSUME_FALLEN,
        /** Convert {@link BurnoutDecision#nodesToChar()} to smoldering charred logs, all at once. */
        CHAR
    }

    /**
     * @param action       what to do with this burnout
     * @param blockingNode for {@link BurnoutAction#BLOCKED}: a living dependent holding this log up, else {@code -1}
     * @param nodesToChar  for {@link BurnoutAction#CHAR}: every node to convert, else empty
     */
    public record BurnoutDecision(BurnoutAction action, int blockingNode, int[] nodesToChar) {
        static final BurnoutDecision IGNORE = new BurnoutDecision(BurnoutAction.IGNORE, -1, EMPTY);
        static final BurnoutDecision CONSUME = new BurnoutDecision(BurnoutAction.CONSUME, -1, EMPTY);
        static final BurnoutDecision CONSUME_FALLEN = new BurnoutDecision(BurnoutAction.CONSUME_FALLEN, -1, EMPTY);

        static BurnoutDecision blocked(int dependent) {
            return new BurnoutDecision(BurnoutAction.BLOCKED, dependent, EMPTY);
        }
    }

    /** Minimal read-only world view for pure-Java simulation and JUnit testing. */
    public interface BurnWorldView {
        int minY();
        int maxY();
        boolean isLoaded(int x, int y, int z);
        BurnBlockKind classify(int x, int y, int z);
    }

    /** Live world query for node {@code i}: {@link #GONE}, {@link #LIVING} (uncharred log) or {@link #CHARRED}. */
    @FunctionalInterface
    public interface LiveQuery {
        int GONE = 0;
        int LIVING = 1;
        int CHARRED = 2;

        int state(int node);

        default boolean isLiving(int node) {
            return state(node) == LIVING;
        }

        default boolean isCharred(int node) {
            return state(node) == CHARRED;
        }
    }

    /** One-time analysis of a connected log component. Cache it for the lifetime of the fire. */
    public static final class TreeAnalysis {
        public final BurnClassification classification;
        public final BlockCoord[] nodes;
        public final NodeRole[] roles;
        /** Support distance from the ground (0 = resting on ground, -1 = not ground-connected). */
        public final int[] dist;
        /** Spanning-tree parent towards the ground, or -1. */
        public final int[] parent;
        /** Living nodes that must be gone before this node may burn or char. */
        public final int[][] dependents;
        /** Reverse of {@link #dependents}: nodes that may become free once this node is gone. */
        public final int[][] supporters;
        /** Char unit id per node, or -1. */
        public final int[] charUnit;
        /** Members of each char unit. */
        public final int[][] units;
        /** Main trunk columns: vertical logs stacked straight up from the ground (no branches). */
        public final boolean[] trunk;
        /** Natural canopy leaves owned exclusively by this tree. */
        public final List<BlockCoord> ownedCanopyLeaves;
        private final Map<BlockCoord, Integer> index;

        TreeAnalysis(
                BurnClassification classification,
                BlockCoord[] nodes,
                NodeRole[] roles,
                int[] dist,
                int[] parent,
                int[][] dependents,
                int[] charUnit,
                int[][] units,
                boolean[] trunk,
                List<BlockCoord> ownedCanopyLeaves,
                Map<BlockCoord, Integer> index) {
            this.classification = classification;
            this.nodes = nodes;
            this.roles = roles;
            this.dist = dist;
            this.parent = parent;
            this.dependents = dependents;
            this.supporters = invert(dependents);
            this.charUnit = charUnit;
            this.units = units;
            this.trunk = trunk;
            this.ownedCanopyLeaves = ownedCanopyLeaves;
            this.index = index;
        }

        public int indexOf(BlockCoord c) {
            Integer i = index.get(c);
            return i == null ? -1 : i;
        }

        public int size() {
            return nodes.length;
        }

        public boolean isNaturalTree() {
            return classification == BurnClassification.NATURAL_TREE;
        }

        private static int[][] invert(int[][] deps) {
            int n = deps.length;
            int[] counts = new int[n];
            for (int[] ds : deps) {
                for (int d : ds) {
                    counts[d]++;
                }
            }
            int[][] out = new int[n][];
            for (int i = 0; i < n; i++) {
                out[i] = counts[i] == 0 ? EMPTY : new int[counts[i]];
            }
            int[] fill = new int[n];
            for (int i = 0; i < n; i++) {
                for (int d : deps[i]) {
                    out[d][fill[d]++] = i;
                }
            }
            return out;
        }

        static TreeAnalysis unplanned(
                BurnClassification classification, BlockCoord[] nodes, Map<BlockCoord, Integer> index) {
            int n = nodes.length;
            NodeRole[] roles = new NodeRole[n];
            Arrays.fill(roles, NodeRole.CONSUME);
            int[] minusOne = new int[n];
            Arrays.fill(minusOne, -1);
            int[][] deps = new int[n][];
            Arrays.fill(deps, EMPTY);
            return new TreeAnalysis(classification, nodes, roles, minusOne, minusOne.clone(), deps,
                    minusOne.clone(), new int[0][], new boolean[n], List.of(), index);
        }
    }

    /** FallingTree-style scan caps so dense forests and giant builds stay bounded. */
    public static final int MAX_SCAN_LOGS = 320;
    public static final int MAX_SEARCH_RADIUS = 16;
    private static final int MAX_LEAF_DISTANCE = 5;
    private static final int MAX_OWNED_LEAVES = 240;
    private static final double FALLEN_CHAR_CHANCE = 0.22;
    private static final double SNAG_PRONE_CHANCE = 0.22;

    private static final int[] EMPTY = new int[0];
    private static final int[] CARD_DX = {1, -1, 0, 0, 0, 0};
    private static final int[] CARD_DY = {0, 0, 1, -1, 0, 0};
    private static final int[] CARD_DZ = {0, 0, 0, 0, 1, -1};

    /** All 26 neighbour offsets. */
    private static final int[][] NEIGHBOR_26;
    /** 26 offsets ordered by parent preference: straight down, then diagonal-down, then sideways, then up. */
    private static final int[][] PARENT_PREFERENCE;

    static {
        List<int[]> offs = new ArrayList<>(26);
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx != 0 || dy != 0 || dz != 0) {
                        offs.add(new int[]{dx, dy, dz});
                    }
                }
            }
        }
        NEIGHBOR_26 = offs.toArray(new int[0][]);
        List<int[]> pref = new ArrayList<>(offs);
        pref.sort(Comparator.<int[]>comparingInt(o -> o[1]).thenComparingInt(o -> Math.abs(o[0]) + Math.abs(o[2])));
        PARENT_PREFERENCE = pref.toArray(new int[0][]);
    }

    private TreeBurnSolver() {}

    // ------------------------------------------------------------------------------------------
    // Analysis
    // ------------------------------------------------------------------------------------------

    /**
     * Analyses the connected log component containing {@code seedLog}. Call once per tree and cache.
     */
    public static TreeAnalysis analyzeTree(
            BurnWorldView world, BlockCoord seedLog, BurnBlockKind seedKind, long treeSeed) {

        if (!seedKind.isLivingLog()) {
            return TreeAnalysis.unplanned(BurnClassification.NON_TREE_WOOD, new BlockCoord[0], Map.of());
        }

        // 1. Bounded 26-connected BFS over the log component (including already-charred logs)
        List<BlockCoord> logs = new ArrayList<>(32);
        List<BurnBlockKind> kindsList = new ArrayList<>(32);
        Map<BlockCoord, Integer> index = new HashMap<>(64);
        ArrayDeque<BlockCoord> queue = new ArrayDeque<>();
        logs.add(seedLog);
        kindsList.add(seedKind);
        index.put(seedLog, 0);
        queue.add(seedLog);

        int minX = seedLog.x(), maxX = seedLog.x();
        int minY = seedLog.y(), maxY = seedLog.y();
        int minZ = seedLog.z(), maxZ = seedLog.z();
        int horizontalLogs = seedKind == BurnBlockKind.LOG_HORIZONTAL ? 1 : 0;
        int verticalLogs = seedKind == BurnBlockKind.LOG_VERTICAL ? 1 : 0;
        boolean hitScanCap = false;

        while (!queue.isEmpty()) {
            BlockCoord cur = queue.poll();
            for (int[] o : NEIGHBOR_26) {
                int nx = cur.x() + o[0];
                int ny = cur.y() + o[1];
                int nz = cur.z() + o[2];
                if (ny < world.minY() || ny > world.maxY() || !world.isLoaded(nx, ny, nz)) {
                    continue;
                }
                if (Math.abs(nx - seedLog.x()) > MAX_SEARCH_RADIUS || Math.abs(nz - seedLog.z()) > MAX_SEARCH_RADIUS) {
                    continue;
                }
                BlockCoord next = new BlockCoord(nx, ny, nz);
                if (index.containsKey(next)) {
                    continue;
                }
                BurnBlockKind kind = world.classify(nx, ny, nz);
                if (!kind.isAnyLog()) {
                    continue;
                }
                if (logs.size() >= MAX_SCAN_LOGS) {
                    hitScanCap = true;
                    continue;
                }
                index.put(next, logs.size());
                logs.add(next);
                kindsList.add(kind);
                queue.add(next);
                if (kind == BurnBlockKind.LOG_HORIZONTAL) {
                    horizontalLogs++;
                } else if (kind == BurnBlockKind.LOG_VERTICAL) {
                    verticalLogs++;
                }
                minX = Math.min(minX, nx);
                maxX = Math.max(maxX, nx);
                minY = Math.min(minY, ny);
                maxY = Math.max(maxY, ny);
                minZ = Math.min(minZ, nz);
                maxZ = Math.max(maxZ, nz);
            }
        }

        BlockCoord[] nodes = logs.toArray(new BlockCoord[0]);
        BurnBlockKind[] kinds = kindsList.toArray(new BurnBlockKind[0]);
        int n = nodes.length;

        // 2. Adjacent-block analysis: man-made rejection, natural leaves, soil rooting
        List<BlockCoord> seedLeaves = new ArrayList<>();
        int manmadeNeighbors = 0;
        int rootedOnNaturalSoil = 0;
        BlockCoord rootAnchor = seedLog;
        for (BlockCoord log : nodes) {
            if (log.y() < rootAnchor.y()
                    || (log.y() == rootAnchor.y() && (log.x() < rootAnchor.x()
                    || (log.x() == rootAnchor.x() && log.z() < rootAnchor.z())))) {
                rootAnchor = log;
            }
            for (int d = 0; d < 6; d++) {
                int nx = log.x() + CARD_DX[d];
                int ny = log.y() + CARD_DY[d];
                int nz = log.z() + CARD_DZ[d];
                if (ny < world.minY() || ny > world.maxY() || !world.isLoaded(nx, ny, nz)) {
                    continue;
                }
                BurnBlockKind nk = world.classify(nx, ny, nz);
                if (nk == BurnBlockKind.NATURAL_LEAVES) {
                    seedLeaves.add(new BlockCoord(nx, ny, nz));
                } else if (nk == BurnBlockKind.STRUCTURAL_MANMADE) {
                    manmadeNeighbors++;
                }
                if (d == 3 && nk == BurnBlockKind.NATURAL_GROUND) {
                    rootedOnNaturalSoil++;
                }
            }
        }

        boolean manmade = manmadeNeighbors >= 2 || (manmadeNeighbors >= 1 && seedLeaves.isEmpty());
        if (manmade || hitScanCap) {
            return TreeAnalysis.unplanned(BurnClassification.PLAYER_STRUCTURE, nodes, index);
        }
        int height = maxY - minY + 1;
        boolean lyingFlat = height <= 2 && horizontalLogs >= verticalLogs;
        boolean compact = (maxX - minX + 1) <= 7 && (maxZ - minZ + 1) <= 7;
        boolean natural = seedLeaves.size() >= 2 || (rootedOnNaturalSoil > 0 && (lyingFlat || compact));
        if (!natural) {
            return TreeAnalysis.unplanned(BurnClassification.PLAYER_STRUCTURE, nodes, index);
        }

        // 3. Multi-source BFS from every log resting on ground -> support distance (BFS order kept)
        int[] dist = new int[n];
        Arrays.fill(dist, -1);
        int[] bfsOrder = new int[n];
        int head = 0;
        int tail = 0;
        for (int i = 0; i < n; i++) {
            if (isDirectlyOnGround(world, nodes[i])) {
                dist[i] = 0;
                bfsOrder[tail++] = i;
            }
        }
        while (head < tail) {
            int cur = bfsOrder[head++];
            BlockCoord c = nodes[cur];
            for (int[] o : NEIGHBOR_26) {
                Integer j = index.get(new BlockCoord(c.x() + o[0], c.y() + o[1], c.z() + o[2]));
                if (j != null && dist[j] < 0) {
                    dist[j] = dist[cur] + 1;
                    bfsOrder[tail++] = j;
                }
            }
        }
        int groundedCount = tail;

        // 4. Spanning-tree parents (prefer the log directly beneath)
        int[] parent = new int[n];
        Arrays.fill(parent, -1);
        int[] childCount = new int[n];
        for (int i = 0; i < n; i++) {
            if (dist[i] <= 0) {
                continue;
            }
            BlockCoord c = nodes[i];
            for (int[] o : PARENT_PREFERENCE) {
                Integer j = index.get(new BlockCoord(c.x() + o[0], c.y() + o[1], c.z() + o[2]));
                if (j != null && dist[j] == dist[i] - 1) {
                    parent[i] = j;
                    childCount[j]++;
                    break;
                }
            }
        }

        // 5. Dependents = spanning children + the log directly above (only if further from ground -> DAG)
        int[][] dependents = new int[n][];
        int[] fill = new int[n];
        for (int i = 0; i < n; i++) {
            int extra = 0;
            if (dist[i] >= 0) {
                Integer above = index.get(new BlockCoord(nodes[i].x(), nodes[i].y() + 1, nodes[i].z()));
                if (above != null && dist[above] > dist[i] && parent[above] != i) {
                    extra = 1;
                }
            }
            dependents[i] = childCount[i] + extra == 0 ? EMPTY : new int[childCount[i] + extra];
        }
        for (int i = 0; i < n; i++) {
            if (parent[i] >= 0) {
                dependents[parent[i]][fill[parent[i]]++] = i;
            }
        }
        for (int i = 0; i < n; i++) {
            if (fill[i] < dependents[i].length) {
                dependents[i][fill[i]] = index.get(new BlockCoord(nodes[i].x(), nodes[i].y() + 1, nodes[i].z()));
            }
        }

        // 6. Roles, assigned in BFS order so parents are always decided before children
        NodeRole[] roles = new NodeRole[n];
        boolean[] trunk = new boolean[n];
        int[] rootY = new int[n];
        long anchorHash = packCoordSeed(rootAnchor) ^ treeSeed;
        boolean snagProne = unitHash(anchorHash ^ 0x7E3E_5AA6L) < SNAG_PRONE_CHANCE;
        for (int k = 0; k < groundedCount; k++) {
            int i = bfsOrder[k];
            BlockCoord c = nodes[i];
            int p = parent[i];
            rootY[i] = dist[i] == 0 ? c.y() : rootY[p];
            double roll = unitHash(anchorHash ^ packCoordSeed(c) ^ 0x51A7_C4A2L);
            boolean uprightLog = kinds[i] != BurnBlockKind.LOG_HORIZONTAL;
            trunk[i] = uprightLog && (dist[i] == 0 || (trunk[p]
                    && nodes[p].x() == c.x() && nodes[p].z() == c.z() && nodes[p].y() == c.y() - 1));
            if (kinds[i] == BurnBlockKind.CHARRED_LOG) {
                roles[i] = NodeRole.ALREADY_CHARRED;
            } else if (dist[i] == 0) {
                if (kinds[i] == BurnBlockKind.LOG_HORIZONTAL) {
                    roles[i] = roll < FALLEN_CHAR_CHANCE ? NodeRole.FALLEN_CHAR : NodeRole.FALLEN_ASH;
                } else {
                    roles[i] = NodeRole.CHAR; // Guaranteed stump where the trunk meets the ground
                }
            } else {
                BlockCoord pc = nodes[p];
                boolean verticalChain = kinds[i] == BurnBlockKind.LOG_VERTICAL
                        && pc.x() == c.x() && pc.z() == c.z() && pc.y() == c.y() - 1;
                boolean parentCharLike = roles[p] == NodeRole.CHAR || roles[p] == NodeRole.ALREADY_CHARRED;
                if (verticalChain && parentCharLike
                        && roll < computeConditionalCharChance(c.y() - rootY[i], false, snagProne)) {
                    roles[i] = NodeRole.CHAR;
                } else {
                    roles[i] = NodeRole.CONSUME;
                }
            }
        }
        for (int i = 0; i < n; i++) {
            if (roles[i] == null) { // not ground-connected: burns freely
                roles[i] = kinds[i] == BurnBlockKind.CHARRED_LOG ? NodeRole.ALREADY_CHARRED : NodeRole.CONSUME;
            }
        }

        // 7. Char units: 26-connected components of CHAR nodes (whole stump of a 2x2 is one unit)
        int[] charUnit = new int[n];
        Arrays.fill(charUnit, -1);
        List<int[]> unitList = new ArrayList<>();
        ArrayDeque<Integer> uq = new ArrayDeque<>();
        List<Integer> members = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (roles[i] != NodeRole.CHAR || charUnit[i] >= 0) {
                continue;
            }
            int unitId = unitList.size();
            members.clear();
            charUnit[i] = unitId;
            uq.add(i);
            while (!uq.isEmpty()) {
                int cur = uq.poll();
                members.add(cur);
                BlockCoord c = nodes[cur];
                for (int[] o : NEIGHBOR_26) {
                    Integer j = index.get(new BlockCoord(c.x() + o[0], c.y() + o[1], c.z() + o[2]));
                    if (j != null && roles[j] == NodeRole.CHAR && charUnit[j] < 0) {
                        charUnit[j] = unitId;
                        uq.add(j);
                    }
                }
            }
            unitList.add(members.stream().mapToInt(Integer::intValue).toArray());
        }

        // 8. Owned canopy leaves (never claims leaves touching a neighbouring tree's living log)
        List<BlockCoord> ownedLeaves = collectOwnedCanopyLeaves(world, index.keySet(), seedLeaves);

        return new TreeAnalysis(BurnClassification.NATURAL_TREE, nodes, roles, dist, parent, dependents,
                charUnit, unitList.toArray(new int[0][]), trunk, ownedLeaves, index);
    }

    // ------------------------------------------------------------------------------------------
    // Per-burnout decision (hot path)
    // ------------------------------------------------------------------------------------------

    /**
     * Decides what happens when vanilla fire tries to burn out {@code node}. Reads only the node's
     * dependents (or its char unit's dependents) through {@code live}.
     */
    public static BurnoutDecision decideBurnout(TreeAnalysis t, int node, LiveQuery live) {
        if (!t.isNaturalTree() || node < 0 || node >= t.nodes.length || !live.isLiving(node)) {
            return BurnoutDecision.IGNORE;
        }
        NodeRole role = t.roles[node];
        if (role == NodeRole.CHAR) {
            int unit = t.charUnit[node];
            int[] members = t.units[unit];
            int livingMembers = 0;
            for (int m : members) {
                if (!live.isLiving(m)) {
                    continue;
                }
                livingMembers++;
                int dep = firstLivingDependent(t, m, live, unit);
                if (dep >= 0) {
                    return BurnoutDecision.blocked(dep);
                }
            }
            int[] out = new int[livingMembers];
            int k = 0;
            for (int m : members) {
                if (live.isLiving(m)) {
                    out[k++] = m;
                }
            }
            return new BurnoutDecision(BurnoutAction.CHAR, -1, out);
        }
        int dep = firstLivingDependent(t, node, live, -1);
        if (dep >= 0) {
            return BurnoutDecision.blocked(dep);
        }
        for (int d : t.dependents[node]) {
            if (live.isCharred(d)) {
                // Charred wood rests on this log (e.g. a snag charred from the top down): burning it
                // away would leave that floating, so it chars in place instead.
                return new BurnoutDecision(BurnoutAction.CHAR, -1, new int[]{node});
            }
        }
        return switch (role) {
            case FALLEN_CHAR -> new BurnoutDecision(BurnoutAction.CHAR, -1, new int[]{node});
            case FALLEN_ASH -> BurnoutDecision.CONSUME_FALLEN;
            default -> BurnoutDecision.CONSUME;
        };
    }

    /** A crown needs at least this many owned leaves before "the crown burned off" means anything. */
    public static final int MIN_CANOPY_FOR_SNAG = 6;
    /** At most this fraction of the crown's leaves may survive for the tree to count as burned out. */
    public static final double MAX_SURVIVING_LEAF_FRACTION = 0.25;

    /**
     * If the whole crown has burned off (every branch gone and at most
     * {@value #MAX_SURVIVING_LEAF_FRACTION} of its leaves left) but the trunk survived, returns the
     * living trunk logs <b>top-down</b>, for the caller to burn progressively down into a dead snag.
     * Otherwise returns an empty array and the tree stays as it is (partially burned, still alive).
     *
     * <p>Trees with no real crown to begin with (e.g. blast-stripped trunks) never convert this way,
     * since a scorch mark on one block is no evidence the whole thing burned.
     *
     * @param leavesRemaining how many of {@link TreeAnalysis#ownedCanopyLeaves} are still leaves
     */
    public static int[] planBurnedOutSnag(TreeAnalysis t, LiveQuery live, int leavesRemaining) {
        if (!t.isNaturalTree()) {
            return EMPTY;
        }
        int canopy = t.ownedCanopyLeaves.size();
        if (canopy < MIN_CANOPY_FOR_SNAG || leavesRemaining > canopy * MAX_SURVIVING_LEAF_FRACTION) {
            return EMPTY;
        }
        int livingTrunk = 0;
        for (int i = 0; i < t.size(); i++) {
            if (!live.isLiving(i)) {
                continue;
            }
            NodeRole r = t.roles[i];
            if (r == NodeRole.FALLEN_ASH || r == NodeRole.FALLEN_CHAR) {
                continue; // logs lying on the ground are not part of the crown
            }
            if (!t.trunk[i] || t.dist[i] < 0) {
                return EMPTY; // a branch survived: the crown did not fully burn
            }
            livingTrunk++;
        }
        if (livingTrunk == 0) {
            return EMPTY;
        }
        int[] out = new int[livingTrunk];
        int k = 0;
        for (int i = 0; i < t.size(); i++) {
            NodeRole r = t.roles[i];
            if (live.isLiving(i) && r != NodeRole.FALLEN_ASH && r != NodeRole.FALLEN_CHAR) {
                out[k++] = i;
            }
        }
        // Safety: nothing living outside the snag may rest on it
        for (int m : out) {
            for (int d : t.dependents[m]) {
                if (!t.trunk[d] && live.isLiving(d)) {
                    return EMPTY;
                }
            }
        }
        // Top-down, so fire creeps down the trunk and nothing healthy is ever left above charred wood
        Integer[] boxed = new Integer[out.length];
        for (int i = 0; i < out.length; i++) {
            boxed[i] = out[i];
        }
        Arrays.sort(boxed, (a, b) -> Integer.compare(t.nodes[b].y(), t.nodes[a].y()));
        for (int i = 0; i < out.length; i++) {
            out[i] = boxed[i];
        }
        return out;
    }

    /** True if any living log still rests on {@code node}. */
    public static boolean hasLivingDependents(TreeAnalysis t, int node, LiveQuery live) {
        return firstLivingDependent(t, node, live, -1) >= 0;
    }

    private static int firstLivingDependent(TreeAnalysis t, int node, LiveQuery live, int ignoreUnit) {
        for (int d : t.dependents[node]) {
            if (ignoreUnit >= 0 && t.charUnit[d] == ignoreUnit) {
                continue;
            }
            if (live.isLiving(d)) {
                return d;
            }
        }
        return -1;
    }

    /**
     * Probability that a vertical trunk log chars, given the log beneath it chars.
     * {@code heightAboveGround == 0} (resting on soil) is guaranteed.
     */
    public static double computeConditionalCharChance(int heightAboveGround, boolean isSideBranch, boolean snagProne) {
        if (heightAboveGround <= 0) {
            return 1.0;
        }
        if (isSideBranch) {
            return 0.0;
        }
        if (snagProne) {
            return switch (heightAboveGround) {
                case 1 -> 0.92;
                case 2 -> 0.85;
                case 3 -> 0.75;
                case 4 -> 0.62;
                default -> 0.45;
            };
        }
        return switch (heightAboveGround) {
            case 1 -> 0.55;
            case 2 -> 0.30;
            case 3 -> 0.20;
            default -> 0.12;
        };
    }

    // ------------------------------------------------------------------------------------------
    // Ash
    // ------------------------------------------------------------------------------------------

    /**
     * Ash released when a log burns away. The world layer lets it fall and stack.
     *
     * @param start    where the ash is released (the burned log's own position)
     * @param layers   ash layers (1 = 2px)
     * @param sideways release from an open side column instead (trunk logs: ash spills beside the
     *                 trunk rather than landing on the wood directly beneath)
     */
    public record AshRelease(BlockCoord start, int layers, boolean sideways) {}

    /**
     * Trunk logs (more tree wood directly beneath) spill one layer to a side; branches drop one
     * layer straight down; fallen logs leave a 1-2 layer pile along their length.
     */
    public static AshRelease ashForBurnedLog(TreeAnalysis t, int node, long seed) {
        BlockCoord c = t.nodes[node];
        NodeRole role = t.roles[node];
        if (role == NodeRole.FALLEN_ASH || role == NodeRole.FALLEN_CHAR) {
            return new AshRelease(c, unitHash(seed ^ 0xA541_F411L) < 0.5 ? 2 : 1, false);
        }
        boolean woodBelow = t.indexOf(new BlockCoord(c.x(), c.y() - 1, c.z())) >= 0;
        return new AshRelease(c, 1, woodBelow);
    }

    // ------------------------------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------------------------------

    private static List<BlockCoord> collectOwnedCanopyLeaves(
            BurnWorldView world, Set<BlockCoord> ownLogs, List<BlockCoord> seedLeaves) {
        if (seedLeaves.isEmpty()) {
            return List.of();
        }
        List<BlockCoord> owned = new ArrayList<>(Math.min(MAX_OWNED_LEAVES, seedLeaves.size() * 6));
        Map<BlockCoord, Integer> dist = new HashMap<>(seedLeaves.size() * 8);
        ArrayDeque<BlockCoord> queue = new ArrayDeque<>();
        for (BlockCoord leaf : seedLeaves) {
            if (!isAdjacentToForeignLivingLog(world, leaf, ownLogs) && dist.putIfAbsent(leaf, 1) == null) {
                owned.add(leaf);
                queue.add(leaf);
            }
        }
        while (!queue.isEmpty() && owned.size() < MAX_OWNED_LEAVES) {
            BlockCoord cur = queue.poll();
            int d = dist.get(cur);
            if (d >= MAX_LEAF_DISTANCE) {
                continue;
            }
            for (int dir = 0; dir < 6 && owned.size() < MAX_OWNED_LEAVES; dir++) {
                int nx = cur.x() + CARD_DX[dir];
                int ny = cur.y() + CARD_DY[dir];
                int nz = cur.z() + CARD_DZ[dir];
                if (ny < world.minY() || ny > world.maxY() || !world.isLoaded(nx, ny, nz)) {
                    continue;
                }
                BlockCoord next = new BlockCoord(nx, ny, nz);
                if (dist.containsKey(next) || world.classify(nx, ny, nz) != BurnBlockKind.NATURAL_LEAVES) {
                    continue;
                }
                if (isAdjacentToForeignLivingLog(world, next, ownLogs)) {
                    continue;
                }
                dist.put(next, d + 1);
                owned.add(next);
                queue.add(next);
            }
        }
        return owned;
    }

    private static boolean isAdjacentToForeignLivingLog(BurnWorldView world, BlockCoord pos, Set<BlockCoord> ownLogs) {
        for (int dir = 0; dir < 6; dir++) {
            int nx = pos.x() + CARD_DX[dir];
            int ny = pos.y() + CARD_DY[dir];
            int nz = pos.z() + CARD_DZ[dir];
            if (ny < world.minY() || ny > world.maxY() || !world.isLoaded(nx, ny, nz)) {
                continue;
            }
            if (world.classify(nx, ny, nz).isLivingLog() && !ownLogs.contains(new BlockCoord(nx, ny, nz))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isDirectlyOnGround(BurnWorldView world, BlockCoord pos) {
        int by = pos.y() - 1;
        if (by < world.minY() || !world.isLoaded(pos.x(), by, pos.z())) {
            return false;
        }
        return world.classify(pos.x(), by, pos.z()).isGroundSupport();
    }

    private static long packCoordSeed(BlockCoord c) {
        return (c.x() * 73856093L) ^ (c.y() * 19349663L) ^ (c.z() * 83492791L);
    }

    private static double unitHash(long seed) {
        long z = seed + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z = z ^ (z >>> 31);
        return (z >>> 11) * 0x1.0p-53;
    }
}
