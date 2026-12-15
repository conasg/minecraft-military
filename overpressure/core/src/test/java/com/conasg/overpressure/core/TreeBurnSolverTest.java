package com.conasg.overpressure.core;

import com.conasg.overpressure.core.math.BlockCoord;
import com.conasg.overpressure.core.sim.TreeBurnSolver;
import com.conasg.overpressure.core.sim.TreeBurnSolver.BurnBlockKind;
import com.conasg.overpressure.core.sim.TreeBurnSolver.BurnClassification;
import com.conasg.overpressure.core.sim.TreeBurnSolver.BurnWorldView;
import com.conasg.overpressure.core.sim.TreeBurnSolver.BurnoutAction;
import com.conasg.overpressure.core.sim.TreeBurnSolver.BurnoutDecision;
import com.conasg.overpressure.core.sim.TreeBurnSolver.NodeRole;
import com.conasg.overpressure.core.sim.TreeBurnSolver.TreeAnalysis;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

final class TreeBurnSolverTest {

    private static final class MapBurnWorld implements BurnWorldView {
        final Map<BlockCoord, BurnBlockKind> blocks = new HashMap<>();

        void set(int x, int y, int z, BurnBlockKind kind) {
            blocks.put(new BlockCoord(x, y, z), kind);
        }

        void fillGround(int y, int r) {
            for (int x = -r; x <= r; x++) {
                for (int z = -r; z <= r; z++) {
                    set(x, y, z, BurnBlockKind.NATURAL_GROUND);
                }
            }
        }

        MapBurnWorld copy() {
            MapBurnWorld w = new MapBurnWorld();
            w.blocks.putAll(blocks);
            return w;
        }

        BurnBlockKind at(BlockCoord c) {
            return classify(c.x(), c.y(), c.z());
        }

        @Override public int minY() { return -64; }
        @Override public int maxY() { return 320; }
        @Override public boolean isLoaded(int x, int y, int z) { return true; }

        @Override
        public BurnBlockKind classify(int x, int y, int z) {
            return blocks.getOrDefault(new BlockCoord(x, y, z), BurnBlockKind.PASSABLE);
        }
    }

    // ---------------------------------------------------------------- tree builders

    /** Vanilla-ish oak: 6-tall trunk, horizontal branches, leafy crown. */
    private static MapBurnWorld oak() {
        MapBurnWorld w = new MapBurnWorld();
        w.fillGround(63, 8);
        for (int y = 64; y <= 69; y++) {
            w.set(0, y, 0, BurnBlockKind.LOG_VERTICAL);
        }
        w.set(1, 68, 0, BurnBlockKind.LOG_HORIZONTAL);
        w.set(2, 68, 0, BurnBlockKind.LOG_HORIZONTAL);
        w.set(-1, 69, 0, BurnBlockKind.LOG_HORIZONTAL);
        w.set(0, 68, 1, BurnBlockKind.LOG_HORIZONTAL);
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                for (int y = 67; y <= 71; y++) {
                    if (w.at(new BlockCoord(x, y, z)) == BurnBlockKind.PASSABLE) {
                        w.set(x, y, z, BurnBlockKind.NATURAL_LEAVES);
                    }
                }
            }
        }
        return w;
    }

    /** 2x2 dark-oak/spruce style mega trunk with diagonal branches. */
    private static MapBurnWorld megaTree() {
        MapBurnWorld w = new MapBurnWorld();
        w.fillGround(63, 8);
        for (int y = 64; y <= 73; y++) {
            w.set(0, y, 0, BurnBlockKind.LOG_VERTICAL);
            w.set(1, y, 0, BurnBlockKind.LOG_VERTICAL);
            w.set(0, y, 1, BurnBlockKind.LOG_VERTICAL);
            w.set(1, y, 1, BurnBlockKind.LOG_VERTICAL);
        }
        w.set(2, 70, 2, BurnBlockKind.LOG_HORIZONTAL);
        w.set(3, 71, 3, BurnBlockKind.LOG_HORIZONTAL);
        w.set(-1, 72, -1, BurnBlockKind.LOG_HORIZONTAL);
        w.set(-2, 73, -2, BurnBlockKind.LOG_HORIZONTAL);
        w.set(0, 74, 0, BurnBlockKind.NATURAL_LEAVES);
        w.set(1, 74, 1, BurnBlockKind.NATURAL_LEAVES);
        w.set(2, 72, 0, BurnBlockKind.NATURAL_LEAVES);
        return w;
    }

    /** Acacia-style leaning trunk that zig-zags diagonally. */
    private static MapBurnWorld leaningTree() {
        MapBurnWorld w = new MapBurnWorld();
        w.fillGround(63, 8);
        w.set(0, 64, 0, BurnBlockKind.LOG_VERTICAL);
        w.set(0, 65, 0, BurnBlockKind.LOG_VERTICAL);
        w.set(1, 66, 0, BurnBlockKind.LOG_VERTICAL);
        w.set(2, 67, 1, BurnBlockKind.LOG_VERTICAL);
        w.set(2, 68, 1, BurnBlockKind.LOG_VERTICAL);
        w.set(-1, 66, 0, BurnBlockKind.LOG_VERTICAL);
        w.set(-2, 67, -1, BurnBlockKind.LOG_VERTICAL);
        w.set(2, 69, 1, BurnBlockKind.NATURAL_LEAVES);
        w.set(-2, 68, -1, BurnBlockKind.NATURAL_LEAVES);
        w.set(3, 68, 1, BurnBlockKind.NATURAL_LEAVES);
        return w;
    }

    // ---------------------------------------------------------------- simulation harness

    private static TreeBurnSolver.LiveQuery query(MapBurnWorld w, TreeAnalysis t) {
        return i -> {
            BurnBlockKind k = w.at(t.nodes[i]);
            if (k == BurnBlockKind.CHARRED_LOG) {
                return TreeBurnSolver.LiveQuery.CHARRED;
            }
            return k.isLivingLog() ? TreeBurnSolver.LiveQuery.LIVING : TreeBurnSolver.LiveQuery.GONE;
        };
    }

    /** Applies one fire burnout at {@code node}; returns true if the world changed. */
    private static boolean applyFire(MapBurnWorld w, TreeAnalysis t, int node) {
        BurnoutDecision d = TreeBurnSolver.decideBurnout(t, node, query(w, t));
        switch (d.action()) {
            case CONSUME, CONSUME_FALLEN -> {
                BlockCoord c = t.nodes[node];
                w.set(c.x(), c.y(), c.z(), BurnBlockKind.PASSABLE);
                return true;
            }
            case CHAR -> {
                for (int i : d.nodesToChar()) {
                    BlockCoord c = t.nodes[i];
                    w.set(c.x(), c.y(), c.z(), BurnBlockKind.CHARRED_LOG);
                }
                return true;
            }
            case BLOCKED -> {
                assertTrue(w.at(t.nodes[d.blockingNode()]).isLivingLog());
                return false;
            }
            default -> fail("living log of a natural tree must never be ignored");
        }
        return false;
    }

    /**
     * Fire hits random living logs in random order; we apply each decision and check the
     * invariants after every single step. {@code stopAfter < 0} runs to completion.
     */
    private static void simulate(MapBurnWorld w, TreeAnalysis t, Random rng, int stopAfter) {
        int applied = 0;
        int guard = 0;
        while (stopAfter < 0 || applied < stopAfter) {
            List<Integer> living = new ArrayList<>();
            for (int i = 0; i < t.size(); i++) {
                if (w.at(t.nodes[i]).isLivingLog()) {
                    living.add(i);
                }
            }
            if (living.isEmpty()) {
                break;
            }
            assertTrue(++guard < 200_000, "simulation failed to make progress");
            int node = living.get(rng.nextInt(living.size()));
            if (applyFire(w, t, node)) {
                applied++;
            }
            assertInvariants(w, t, true);
        }
    }

    private static void assertInvariants(MapBurnWorld w, TreeAnalysis t, boolean unitsAtomic) {
        // 1. Nothing floats: every remaining (living or charred) grounded node reaches the ground
        Set<BlockCoord> present = new HashSet<>();
        for (int i = 0; i < t.size(); i++) {
            if (t.dist[i] >= 0 && w.at(t.nodes[i]).isAnyLog()) {
                present.add(t.nodes[i]);
            }
        }
        Set<BlockCoord> reached = new HashSet<>();
        ArrayDeque<BlockCoord> q = new ArrayDeque<>();
        for (BlockCoord c : present) {
            if (w.classify(c.x(), c.y() - 1, c.z()).isGroundSupport()) {
                reached.add(c);
                q.add(c);
            }
        }
        while (!q.isEmpty()) {
            BlockCoord c = q.poll();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        BlockCoord nb = new BlockCoord(c.x() + dx, c.y() + dy, c.z() + dz);
                        if (present.contains(nb) && reached.add(nb)) {
                            q.add(nb);
                        }
                    }
                }
            }
        }
        assertEquals(present.size(), reached.size(), "floating log detected");

        // 2. Never healthy wood on top of charred wood
        for (int i = 0; i < t.size(); i++) {
            BlockCoord c = t.nodes[i];
            if (!w.at(c).isLivingLog()) {
                continue;
            }
            assertNotEquals(BurnBlockKind.CHARRED_LOG, w.classify(c.x(), c.y() - 1, c.z()),
                    "healthy log directly above charred log at " + c);
            if (t.parent[i] >= 0) {
                assertNotEquals(BurnBlockKind.CHARRED_LOG, w.at(t.nodes[t.parent[i]]),
                        "healthy log supported by a charred log at " + c);
            }
        }

        // 3. Char units are atomic: never part-charred, part-healthy (a snag burning top-down is exempt)
        for (int[] unit : unitsAtomic ? t.units : new int[0][]) {
            int charred = 0;
            int living = 0;
            for (int m : unit) {
                BurnBlockKind k = w.at(t.nodes[m]);
                if (k == BurnBlockKind.CHARRED_LOG) {
                    charred++;
                } else if (k.isLivingLog()) {
                    living++;
                }
            }
            assertFalse(charred > 0 && living > 0, "stump unit is half charred, half healthy");
        }
    }

    private static void forManyRuns(MapBurnWorld template, int runs) {
        Random rng = new Random(0xC0FFEEL);
        BlockCoord seed = template.blocks.entrySet().stream()
                .filter(e -> e.getValue().isLivingLog())
                .map(Map.Entry::getKey)
                .min((a, b) -> a.y() != b.y() ? Integer.compare(a.y(), b.y()) : Integer.compare(a.x(), b.x()))
                .orElseThrow();
        for (int run = 0; run < runs; run++) {
            MapBurnWorld w = template.copy();
            TreeAnalysis t = TreeBurnSolver.analyzeTree(w, seed, w.at(seed), rng.nextLong());
            assertEquals(BurnClassification.NATURAL_TREE, t.classification);
            // Half the runs are "rained out" at a random point, half burn to completion
            int stopAfter = run % 2 == 0 ? -1 : rng.nextInt(t.size() + 1);
            simulate(w, t, rng, stopAfter);
            if (stopAfter < 0) {
                for (int i = 0; i < t.size(); i++) {
                    assertFalse(w.at(t.nodes[i]).isLivingLog(), "fully burned tree should have no healthy wood left");
                    if (t.roles[i] == NodeRole.CHAR) {
                        assertEquals(BurnBlockKind.CHARRED_LOG, w.at(t.nodes[i]));
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- tests

    @Test
    void randomBurnOrdersAndRainOutsNeverLeaveFloatingOrHealthyOverCharred() {
        forManyRuns(oak(), 400);
        forManyRuns(megaTree(), 300);
        forManyRuns(leaningTree(), 300);
    }

    @Test
    void baseIsBlockedWhileTrunkStandsAndCrownTipIsFreeToBurn() {
        MapBurnWorld w = oak();
        BlockCoord base = new BlockCoord(0, 64, 0);
        TreeAnalysis t = TreeBurnSolver.analyzeTree(w, base, BurnBlockKind.LOG_VERTICAL, 7L);
        TreeBurnSolver.LiveQuery live = query(w, t);

        BurnoutDecision atBase = TreeBurnSolver.decideBurnout(t, t.indexOf(base), live);
        assertEquals(BurnoutAction.BLOCKED, atBase.action());
        assertEquals(new BlockCoord(0, 65, 0), t.nodes[atBase.blockingNode()],
                "fire should be told to climb the trunk directly above");

        BurnoutDecision atTip = TreeBurnSolver.decideBurnout(t, t.indexOf(new BlockCoord(2, 68, 0)), live);
        assertEquals(BurnoutAction.CONSUME, atTip.action());
    }

    @Test
    void stumpsAreGroundedVerticalColumnsWithMostlyShortStumpsAndSomeTallSnags() {
        int shortStumps = 0;
        int tallSnags = 0;
        for (long seed = 0; seed < 200; seed++) {
            MapBurnWorld w = oak();
            TreeAnalysis t = TreeBurnSolver.analyzeTree(w, new BlockCoord(0, 64, 0), BurnBlockKind.LOG_VERTICAL, seed * 7919L);
            int charCount = 0;
            for (int i = 0; i < t.size(); i++) {
                if (t.roles[i] != NodeRole.CHAR) {
                    continue;
                }
                charCount++;
                BlockCoord c = t.nodes[i];
                assertEquals(0, c.x(), "only the trunk column may become a snag");
                assertEquals(0, c.z());
            }
            assertEquals(NodeRole.CHAR, t.roles[t.indexOf(new BlockCoord(0, 64, 0))], "base always becomes a stump");
            if (charCount <= 2) {
                shortStumps++;
            } else if (charCount >= 4) {
                tallSnags++;
            }
        }
        assertTrue(shortStumps > 100, "most trees should leave 1-2 block stumps (got " + shortStumps + ")");
        assertTrue(tallSnags > 10, "some trees should leave tall dead snags (got " + tallSnags + ")");
    }

    @Test
    void megaTreeStumpCharsAsOneUnit() {
        MapBurnWorld w = megaTree();
        TreeAnalysis t = TreeBurnSolver.analyzeTree(w, new BlockCoord(0, 64, 0), BurnBlockKind.LOG_VERTICAL, 3L);
        int unit = t.charUnit[t.indexOf(new BlockCoord(0, 64, 0))];
        assertTrue(unit >= 0);
        assertEquals(unit, t.charUnit[t.indexOf(new BlockCoord(1, 64, 1))]);
        assertEquals(unit, t.charUnit[t.indexOf(new BlockCoord(1, 64, 0))]);
        assertEquals(unit, t.charUnit[t.indexOf(new BlockCoord(0, 64, 1))]);
    }

    @Test
    void blastFelledTreeCharsStumpAndBurnsFallenTrunkIntoAsh() {
        MapBurnWorld w = new MapBurnWorld();
        w.fillGround(63, 10);
        w.set(0, 64, 0, BurnBlockKind.LOG_VERTICAL); // blast stump
        for (int x = 1; x <= 7; x++) {
            w.set(x, 64, 0, BurnBlockKind.LOG_HORIZONTAL); // felled trunk lying on the ground
        }

        int ash = 0;
        int charred = 0;
        for (long seed = 0; seed < 60; seed++) {
            // Whichever log catches first, the whole component is still treated as a tree
            BlockCoord first = seed % 2 == 0 ? new BlockCoord(0, 64, 0) : new BlockCoord(4, 64, 0);
            TreeAnalysis t = TreeBurnSolver.analyzeTree(w, first, w.at(first), seed * 31L);
            assertEquals(BurnClassification.NATURAL_TREE, t.classification);
            assertEquals(NodeRole.CHAR, t.roles[t.indexOf(new BlockCoord(0, 64, 0))]);
            for (int x = 1; x <= 7; x++) {
                NodeRole r = t.roles[t.indexOf(new BlockCoord(x, 64, 0))];
                if (r == NodeRole.FALLEN_ASH) {
                    ash++;
                } else if (r == NodeRole.FALLEN_CHAR) {
                    charred++;
                } else {
                    fail("fallen trunk log must be FALLEN_ASH or FALLEN_CHAR, got " + r);
                }
            }
        }
        assertTrue(ash > charred * 2, "fallen trunks should mostly burn to ash (ash=" + ash + ", charred=" + charred + ")");
        assertTrue(charred > 0, "fallen trunks should sometimes leave a charred chunk");

        TreeAnalysis t = TreeBurnSolver.analyzeTree(w, new BlockCoord(3, 64, 0), BurnBlockKind.LOG_HORIZONTAL, 5L);
        TreeBurnSolver.AshRelease pile = TreeBurnSolver.ashForBurnedLog(t, t.indexOf(new BlockCoord(3, 64, 0)), 5L);
        assertFalse(pile.sideways(), "fallen logs leave their pile where they lay");
        assertTrue(pile.layers() >= 1 && pile.layers() <= 3);
    }

    @Test
    void canopyOwnershipExcludesLeavesTouchingNeighbouringHealthyTree() {
        MapBurnWorld w = new MapBurnWorld();
        w.fillGround(63, 8);
        for (int y = 64; y <= 67; y++) {
            w.set(0, y, 0, BurnBlockKind.LOG_VERTICAL);
            w.set(4, y, 0, BurnBlockKind.LOG_VERTICAL);
        }
        w.set(1, 67, 0, BurnBlockKind.NATURAL_LEAVES);
        w.set(2, 67, 0, BurnBlockKind.NATURAL_LEAVES);
        w.set(3, 67, 0, BurnBlockKind.NATURAL_LEAVES);
        w.set(5, 67, 0, BurnBlockKind.NATURAL_LEAVES);

        TreeAnalysis t = TreeBurnSolver.analyzeTree(w, new BlockCoord(0, 64, 0), BurnBlockKind.LOG_VERTICAL, 1234L);
        assertTrue(t.ownedCanopyLeaves.contains(new BlockCoord(1, 67, 0)));
        assertTrue(t.ownedCanopyLeaves.contains(new BlockCoord(2, 67, 0)));
        assertFalse(t.ownedCanopyLeaves.contains(new BlockCoord(3, 67, 0)));
        assertFalse(t.ownedCanopyLeaves.contains(new BlockCoord(5, 67, 0)));
    }

    @Test
    void playerBuiltLogCabinIsLeftToVanillaButStillDropsAsh() {
        MapBurnWorld w = new MapBurnWorld();
        w.fillGround(63, 8);
        for (int y = 64; y <= 67; y++) {
            w.set(0, y, 0, BurnBlockKind.LOG_VERTICAL);
        }
        w.set(1, 64, 0, BurnBlockKind.STRUCTURAL_MANMADE);
        w.set(1, 65, 0, BurnBlockKind.STRUCTURAL_MANMADE);
        w.set(0, 65, 1, BurnBlockKind.STRUCTURAL_MANMADE);

        TreeAnalysis t = TreeBurnSolver.analyzeTree(w, new BlockCoord(0, 64, 0), BurnBlockKind.LOG_VERTICAL, 99L);
        assertEquals(BurnClassification.PLAYER_STRUCTURE, t.classification);
        assertEquals(BurnoutAction.IGNORE,
                TreeBurnSolver.decideBurnout(t, 0, i -> TreeBurnSolver.LiveQuery.LIVING).action());
    }

    /** Strips an oak's crown: all branch logs gone, all but {@code leavesKept} leaves gone. */
    private static int burnCrown(MapBurnWorld w, TreeAnalysis t, int leavesKept) {
        for (int i = 0; i < t.size(); i++) {
            if (!t.trunk[i]) {
                BlockCoord c = t.nodes[i];
                w.set(c.x(), c.y(), c.z(), BurnBlockKind.PASSABLE);
            }
        }
        int kept = 0;
        for (BlockCoord leaf : t.ownedCanopyLeaves) {
            if (kept < leavesKept) {
                kept++;
            } else {
                w.set(leaf.x(), leaf.y(), leaf.z(), BurnBlockKind.PASSABLE);
            }
        }
        return kept;
    }

    @Test
    void snagOnlyWhenTheWholeCrownBurnedOff() {
        BlockCoord base = new BlockCoord(0, 64, 0);

        // Untouched tree: no snag
        MapBurnWorld fresh = oak();
        TreeAnalysis t0 = TreeBurnSolver.analyzeTree(fresh, base, BurnBlockKind.LOG_VERTICAL, 1L);
        assertEquals(0, TreeBurnSolver.planBurnedOutSnag(t0, query(fresh, t0), t0.ownedCanopyLeaves.size()).length);

        // One branch survives: no snag
        MapBurnWorld oneBranch = oak();
        TreeAnalysis t1 = TreeBurnSolver.analyzeTree(oneBranch, base, BurnBlockKind.LOG_VERTICAL, 1L);
        burnCrown(oneBranch, t1, 0);
        oneBranch.set(1, 68, 0, BurnBlockKind.LOG_HORIZONTAL);
        assertEquals(0, TreeBurnSolver.planBurnedOutSnag(t1, query(oneBranch, t1), 0).length);

        // Half the leaves survive: no snag
        MapBurnWorld halfLeaves = oak();
        TreeAnalysis t2 = TreeBurnSolver.analyzeTree(halfLeaves, base, BurnBlockKind.LOG_VERTICAL, 1L);
        int kept = burnCrown(halfLeaves, t2, t2.ownedCanopyLeaves.size() / 2);
        assertEquals(0, TreeBurnSolver.planBurnedOutSnag(t2, query(halfLeaves, t2), kept).length);

        // Whole crown gone: the trunk becomes a snag, burned top-down
        MapBurnWorld burned = oak();
        TreeAnalysis t3 = TreeBurnSolver.analyzeTree(burned, base, BurnBlockKind.LOG_VERTICAL, 1L);
        int kept3 = burnCrown(burned, t3, 1);
        int[] order = TreeBurnSolver.planBurnedOutSnag(t3, query(burned, t3), kept3);
        assertEquals(6, order.length, "whole 6-log trunk");
        for (int k = 1; k < order.length; k++) {
            assertTrue(t3.nodes[order[k - 1]].y() > t3.nodes[order[k]].y(), "snag must burn top-down");
        }

        // Leafless blast-stripped trunk: no crown, so no evidence it all burned
        MapBurnWorld bare = new MapBurnWorld();
        bare.fillGround(63, 6);
        for (int y = 64; y <= 68; y++) {
            bare.set(0, y, 0, BurnBlockKind.LOG_VERTICAL);
        }
        TreeAnalysis t4 = TreeBurnSolver.analyzeTree(bare, base, BurnBlockKind.LOG_VERTICAL, 1L);
        assertEquals(0, TreeBurnSolver.planBurnedOutSnag(t4, query(bare, t4), 0).length);
    }

    @Test
    void snagBurningDownWhileFireStillHitsTheTrunkNeverFloatsOrLeavesHealthyOverCharred() {
        Random rng = new Random(0x5A9L);
        for (int run = 0; run < 400; run++) {
            MapBurnWorld w = oak();
            TreeAnalysis t = TreeBurnSolver.analyzeTree(w, new BlockCoord(0, 64, 0), BurnBlockKind.LOG_VERTICAL, rng.nextLong());
            int kept = burnCrown(w, t, 0);
            int[] order = TreeBurnSolver.planBurnedOutSnag(t, query(w, t), kept);
            assertTrue(order.length > 0);
            int stopAt = run % 3 == 0 ? rng.nextInt(order.length) : order.length; // some runs get rained out
            int cursor = 0;
            while (cursor < stopAt) {
                if (rng.nextInt(3) == 0) {
                    // Ordinary fire also keeps hitting random trunk logs meanwhile
                    int node = order[rng.nextInt(order.length)];
                    if (w.at(t.nodes[node]).isLivingLog()) {
                        applyFire(w, t, node);
                    }
                } else {
                    int node = order[cursor++];
                    if (!w.at(t.nodes[node]).isLivingLog()) {
                        continue;
                    }
                    assertFalse(TreeBurnSolver.hasLivingDependents(t, node, query(w, t)));
                    boolean charredAbove = false;
                    for (int d : t.dependents[node]) {
                        charredAbove |= w.at(t.nodes[d]) == BurnBlockKind.CHARRED_LOG;
                    }
                    BlockCoord c = t.nodes[node];
                    boolean burnAway = !charredAbove && t.roles[node] == NodeRole.CONSUME && rng.nextDouble() < 0.4;
                    w.set(c.x(), c.y(), c.z(), burnAway ? BurnBlockKind.PASSABLE : BurnBlockKind.CHARRED_LOG);
                }
                assertInvariants(w, t, false);
            }
            if (stopAt == order.length) {
                for (int node : order) {
                    assertFalse(w.at(t.nodes[node]).isLivingLog(), "finished snag has no healthy wood left");
                }
            }
        }
    }

    @Test
    void trunkAshSpillsSidewaysAndBranchAshDropsStraightDown() {
        MapBurnWorld w = oak();
        TreeAnalysis t = TreeBurnSolver.analyzeTree(w, new BlockCoord(0, 64, 0), BurnBlockKind.LOG_VERTICAL, 11L);
        TreeBurnSolver.AshRelease trunk = TreeBurnSolver.ashForBurnedLog(t, t.indexOf(new BlockCoord(0, 67, 0)), 1L);
        TreeBurnSolver.AshRelease branch = TreeBurnSolver.ashForBurnedLog(t, t.indexOf(new BlockCoord(2, 68, 0)), 1L);
        assertTrue(trunk.sideways());
        assertEquals(1, trunk.layers());
        assertFalse(branch.sideways());
        assertEquals(1, branch.layers());
    }

    @Test
    void supportersAreExactReverseOfDependentsSoFreedStumpsCanBeFound() {
        for (MapBurnWorld w : List.of(oak(), megaTree(), leaningTree())) {
            BlockCoord seed = w.blocks.entrySet().stream().filter(e -> e.getValue().isLivingLog())
                    .map(Map.Entry::getKey).min((a, b) -> Integer.compare(a.y(), b.y())).orElseThrow();
            TreeAnalysis t = TreeBurnSolver.analyzeTree(w, seed, w.at(seed), 9L);
            for (int i = 0; i < t.size(); i++) {
                for (int d : t.dependents[i]) {
                    int found = 0;
                    for (int s : t.supporters[d]) {
                        if (s == i) {
                            found++;
                        }
                    }
                    assertEquals(1, found);
                }
            }
        }
        // The trunk log right above the oak's stump must list the stump as a supporter
        MapBurnWorld w = oak();
        TreeAnalysis t = TreeBurnSolver.analyzeTree(w, new BlockCoord(0, 64, 0), BurnBlockKind.LOG_VERTICAL, 2L);
        int stump = t.indexOf(new BlockCoord(0, 64, 0));
        int above = t.indexOf(new BlockCoord(0, 65, 0));
        boolean listed = false;
        for (int s : t.supporters[above]) {
            listed |= s == stump;
        }
        assertTrue(listed);
    }

    @Test
    void blastStrippedLeaflessTrunkIsStillATree() {
        MapBurnWorld w = new MapBurnWorld();
        w.fillGround(63, 6);
        for (int y = 64; y <= 68; y++) {
            w.set(0, y, 0, BurnBlockKind.LOG_VERTICAL);
        }
        TreeAnalysis t = TreeBurnSolver.analyzeTree(w, new BlockCoord(0, 66, 0), BurnBlockKind.LOG_VERTICAL, 42L);
        assertEquals(BurnClassification.NATURAL_TREE, t.classification);
        assertEquals(NodeRole.CHAR, t.roles[t.indexOf(new BlockCoord(0, 64, 0))]);
    }

    @Test
    void conditionalCharProbabilityTapersWithHeight() {
        assertEquals(1.0, TreeBurnSolver.computeConditionalCharChance(0, false, false), 1e-9);
        double h1 = TreeBurnSolver.computeConditionalCharChance(1, false, false);
        double h2 = TreeBurnSolver.computeConditionalCharChance(2, false, false);
        double h4 = TreeBurnSolver.computeConditionalCharChance(4, false, false);
        assertTrue(1.0 > h1 && h1 > h2 && h2 > h4);
        assertTrue(TreeBurnSolver.computeConditionalCharChance(3, false, true)
                > TreeBurnSolver.computeConditionalCharChance(3, false, false));
        assertEquals(0.0, TreeBurnSolver.computeConditionalCharChance(2, true, true), 1e-9);
    }
}
