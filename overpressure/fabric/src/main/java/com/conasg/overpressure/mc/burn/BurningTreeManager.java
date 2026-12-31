package com.conasg.overpressure.mc.burn;

import com.conasg.overpressure.mc.world.LandNews;
import com.conasg.overpressure.mc.world.LoadedLand;
import com.conasg.overpressure.core.math.BlockCoord;
import com.conasg.overpressure.core.sim.TreeBurnSolver;
import com.conasg.overpressure.core.sim.TreeBurnSolver.BurnBlockKind;
import com.conasg.overpressure.core.sim.TreeBurnSolver.BurnoutAction;
import com.conasg.overpressure.core.sim.TreeBurnSolver.BurnoutDecision;
import com.conasg.overpressure.core.sim.TreeBurnSolver.LiveQuery;
import com.conasg.overpressure.core.sim.TreeBurnSolver.NodeRole;
import com.conasg.overpressure.core.sim.TreeBurnSolver.TreeAnalysis;
import com.conasg.overpressure.mc.radiation.OverpressureItems;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Server-side cache of burning-tree analyses plus budgeted post-fire canopy cleanup.
 *
 * <ul>
 *   <li>Each tree is analysed once ({@link TreeBurnSolver#analyzeTree}) and indexed by
 *       {@code BlockPos.asLong()} so every later burnout on it is an O(1) lookup.</li>
 *   <li>Liveness is always read from the world, so the cache stays correct if players or blasts
 *       remove logs mid-fire.</li>
 *   <li>Leftover canopy leaves are removed through one server-wide queue capped at
 *       {@value #MAX_LEAVES_PER_TICK} leaves per tick, however many trees are burning.</li>
 * </ul>
 */
public final class BurningTreeManager {

    private static final int MAX_LEAVES_PER_TICK = 36;
    private static final int LEAVES_PER_TREE_BURST = 3;
    private static final int TREE_BURST_INTERVAL_TICKS = 4;
    private static final long TREE_IDLE_TTL_TICKS = 1200L;     // 60s without burnouts (e.g. rained out)
    private static final long STRUCTURE_IDLE_TTL_TICKS = 200L; // 10s for rejected player buildings
    private static final int EVICT_SWEEP_INTERVAL = 200;

    static final class CachedTree {
        final TreeAnalysis analysis;
        final long[] nodeKeys;
        final Long2IntOpenHashMap localIndex;
        /** Hint counter of living non-stump logs; resynced exactly whenever it matters. */
        int remainingNonCharHint;
        boolean canopyQueued;
        long lastActivityTick;
        /** Logs whose burnout was blocked: fire has burned through them, but wood still rests on them. */
        final BitSet burnedThrough = new BitSet();
        /** Hint counter of living branch logs (non-trunk); when it hits 0 the crown may have burned off. */
        int crownHint;
        /** Trunk logs (top-down) that the fire is working its way down after the crown burned off. */
        int[] snagOrder;
        int snagCursor;
        boolean snagFlameLit;

        CachedTree(TreeAnalysis analysis, long nowTick) {
            this.analysis = analysis;
            this.lastActivityTick = nowTick;
            int n = analysis.size();
            this.nodeKeys = new long[n];
            this.localIndex = new Long2IntOpenHashMap(n * 2);
            this.localIndex.defaultReturnValue(-1);
            int nonChar = 0;
            for (int i = 0; i < n; i++) {
                BlockCoord c = analysis.nodes[i];
                long key = BlockPos.asLong(c.x(), c.y(), c.z());
                nodeKeys[i] = key;
                localIndex.put(key, i);
                NodeRole r = analysis.roles[i];
                if (r != NodeRole.CHAR && r != NodeRole.ALREADY_CHARRED) {
                    nonChar++;
                }
                if (isCrownNode(analysis, i)) {
                    crownHint++;
                }
            }
            this.remainingNonCharHint = nonChar;
        }

        int state(ServerLevel level, int node, BlockPos.MutableBlockPos scratch) {
            scratch.set(nodeKeys[node]);
            if (!LoadedLand.has(level, scratch.getX() >> 4, scratch.getZ() >> 4)) {
                return LiveQuery.GONE;
            }
            BlockState state = level.getBlockState(scratch);
            if (state.is(OverpressureItems.CHARRED_LOG)) {
                return LiveQuery.CHARRED;
            }
            return state.is(BlockTags.LOGS) ? LiveQuery.LIVING : LiveQuery.GONE;
        }

        boolean isLiving(ServerLevel level, int node, BlockPos.MutableBlockPos scratch) {
            return state(level, node, scratch) == LiveQuery.LIVING;
        }

        LiveQuery query(ServerLevel level, BlockPos.MutableBlockPos scratch) {
            return i -> state(level, i, scratch);
        }
    }

    /** Branch wood: grounded, not part of a straight trunk column, not lying on the ground. */
    private static boolean isCrownNode(TreeAnalysis t, int i) {
        NodeRole r = t.roles[i];
        return t.dist[i] > 0 && !t.trunk[i]
                && r != NodeRole.FALLEN_ASH && r != NodeRole.FALLEN_CHAR && r != NodeRole.ALREADY_CHARRED;
    }

    private static final class CanopyCleanupTask {
        final ResourceKey<Level> dimension;
        final long[] leaves;
        int cursor = 0;
        long nextTick;

        CanopyCleanupTask(ResourceKey<Level> dimension, long[] leaves, long startTick, RandomSource random) {
            this.dimension = dimension;
            this.leaves = leaves;
            for (int i = leaves.length - 1; i > 0; i--) { // shuffle once so the crown thins organically
                int j = random.nextInt(i + 1);
                long tmp = leaves[i];
                leaves[i] = leaves[j];
                leaves[j] = tmp;
            }
            this.nextTick = startTick + 4 + random.nextInt(8);
        }
    }

    /**
     * Follow-up burnout of a log that fire has already reached, once the wood it held up is gone,
     * or ({@code snagStep}) the next step of fire creeping down a trunk whose crown burned off.
     */
    private record ScheduledBurn(ResourceKey<Level> dimension, CachedTree tree, int node, long tick, boolean snagStep) {}

    private static final class DimensionState {
        final Long2ObjectOpenHashMap<CachedTree> logIndex = new Long2ObjectOpenHashMap<>();
        final Set<CachedTree> activeTrees = new HashSet<>();
    }

    private static final Map<ResourceKey<Level>, DimensionState> DIMENSIONS = new HashMap<>();
    private static final ArrayDeque<CanopyCleanupTask> CANOPY_QUEUE = new ArrayDeque<>();
    private static final PriorityQueue<ScheduledBurn> SCHEDULED =
            new PriorityQueue<>(Comparator.comparingLong(ScheduledBurn::tick));
    private static final int MAX_SCHEDULED_PER_TICK = 64;
    private static long serverTick = 0L;

    private BurningTreeManager() {}

    /** O(1) cached lookup; analyses and indexes the tree on its first burnout. */
    static CachedTree getOrAnalyze(
            ServerLevel level, TreeBurnSolver.BurnWorldView view, BlockPos pos, BurnBlockKind kind, RandomSource random) {
        DimensionState dim = DIMENSIONS.computeIfAbsent(level.dimension(), k -> new DimensionState());
        long key = pos.asLong();
        CachedTree cached = dim.logIndex.get(key);
        if (cached != null) {
            cached.lastActivityTick = serverTick;
            return cached;
        }
        TreeAnalysis analysis = TreeBurnSolver.analyzeTree(
                view, new BlockCoord(pos.getX(), pos.getY(), pos.getZ()), kind, random.nextLong());
        CachedTree created = new CachedTree(analysis, serverTick);
        if (created.nodeKeys.length > 0) {
            dim.activeTrees.add(created);
            for (long k : created.nodeKeys) {
                dim.logIndex.putIfAbsent(k, created);
            }
        }
        return created;
    }

    /**
     * Call after {@code node} burned away. The fire was right there, so any stump unit it was
     * resting on chars shortly after, and any log already burned through below it finishes burning.
     * This is what guarantees stumps actually char: their own burnout chance usually came and went
     * (blocked) while the trunk was still standing on them.
     */
    static void onConsumed(ServerLevel level, CachedTree tree, int node, RandomSource random) {
        tree.lastActivityTick = serverTick;
        TreeAnalysis t = tree.analysis;
        if (isCrownNode(t, node) && --tree.crownHint <= 0) {
            trySnag(level, tree, random);
        }
        for (int s : t.supporters[node]) {
            if (t.roles[s] == NodeRole.CHAR) {
                schedule(level, tree, s, 20 + random.nextInt(40));
            } else if (tree.burnedThrough.get(s)) {
                schedule(level, tree, s, 30 + random.nextInt(50));
            }
        }
        if (--tree.remainingNonCharHint <= 0) {
            resync(level, tree, random);
        }
    }

    private static void schedule(ServerLevel level, CachedTree tree, int node, int delayTicks) {
        SCHEDULED.add(new ScheduledBurn(level.dimension(), tree, node, serverTick + delayTicks, false));
    }

    private static void runScheduled(MinecraftServer server) {
        int budget = MAX_SCHEDULED_PER_TICK;
        BlockPos.MutableBlockPos scratch = new BlockPos.MutableBlockPos();
        while (budget-- > 0 && !SCHEDULED.isEmpty() && SCHEDULED.peek().tick() <= serverTick) {
            ScheduledBurn sb = SCHEDULED.poll();
            ServerLevel level = server.getLevel(sb.dimension());
            DimensionState dim = DIMENSIONS.get(sb.dimension());
            if (level == null || dim == null || !dim.activeTrees.contains(sb.tree())) {
                continue;
            }
            CachedTree tree = sb.tree();
            if (sb.snagStep()) {
                runSnagStep(level, tree, level.getRandom());
                continue;
            }
            BurnoutDecision d = TreeBurnSolver.decideBurnout(tree.analysis, sb.node(), tree.query(level, scratch));
            BlockPos pos = BlockPos.of(tree.nodeKeys[sb.node()]);
            switch (d.action()) {
                // A burning stump that gets rained on still ends up charred
                case CHAR -> TreeBurnHandler.execute(level, tree, sb.node(), d, level.getRandom(), p -> {});
                case CONSUME, CONSUME_FALLEN -> {
                    if (!level.isRainingAt(pos.above())) {
                        TreeBurnHandler.execute(level, tree, sb.node(), d, level.getRandom(), p -> burnAway(level, p));
                    }
                }
                default -> {} // still blocked (or already gone): it will be rescheduled when freed
            }
        }
    }

    // ---------------------------------------------------------------- burned-out crowns -> snags

    private static final int SNAG_CHECK_INTERVAL = 40;
    /** Only start the trunk fire while this tree has burned recently: never re-ignite a cold tree. */
    private static final long SNAG_RECENT_ACTIVITY_TICKS = 300L;
    /** Chance each trunk log at the very top burns away (ragged tip) rather than charring. */
    private static final double SNAG_TIP_BURN_AWAY_CHANCE = 0.4;

    /**
     * If the whole crown has burned off but the trunk is still standing, start fire creeping down
     * the trunk: a flame settles on the top log, and after a few seconds that log chars (or, near
     * the top, burns away for a ragged tip); then the flame moves to the next log down.
     */
    private static void trySnag(ServerLevel level, CachedTree tree, RandomSource random) {
        if (tree.snagOrder != null || !tree.analysis.isNaturalTree()) {
            return;
        }
        BlockPos.MutableBlockPos scratch = new BlockPos.MutableBlockPos();
        int leaves = 0;
        for (BlockCoord c : tree.analysis.ownedCanopyLeaves) {
            scratch.set(c.x(), c.y(), c.z());
            if (LoadedLand.has(level, c.x() >> 4, c.z() >> 4) && level.getBlockState(scratch).is(BlockTags.LEAVES)) {
                leaves++;
            }
        }
        int[] order = TreeBurnSolver.planBurnedOutSnag(tree.analysis, tree.query(level, scratch), leaves);
        if (order.length == 0) {
            return;
        }
        tree.snagOrder = order;
        tree.snagCursor = 0;
        tree.snagFlameLit = false;
        tree.lastActivityTick = serverTick;
        SCHEDULED.add(new ScheduledBurn(level.dimension(), tree, -1, serverTick + 10 + random.nextInt(20), true));
    }

    private static void runSnagStep(ServerLevel level, CachedTree tree, RandomSource random) {
        TreeAnalysis t = tree.analysis;
        BlockPos.MutableBlockPos scratch = new BlockPos.MutableBlockPos();
        LiveQuery live = tree.query(level, scratch);
        int[] order = tree.snagOrder;
        while (tree.snagCursor < order.length && !live.isLiving(order[tree.snagCursor])) {
            tree.snagCursor++; // already charred or burned away by ordinary fire
            tree.snagFlameLit = false;
        }
        if (tree.snagCursor >= order.length) {
            return;
        }
        int node = order[tree.snagCursor];
        BlockPos pos = BlockPos.of(tree.nodeKeys[node]);
        tree.lastActivityTick = serverTick;
        if (level.isRainingAt(pos.above())) {
            return; // rain puts the trunk fire out: charred top, healthy below
        }
        if (TreeBurnSolver.hasLivingDependents(t, node, live)) {
            scheduleSnagStep(level, tree, 40);
            return;
        }
        if (!tree.snagFlameLit) {
            climbFireToward(level, pos); // flame settles on this log first...
            tree.snagFlameLit = true;
            scheduleSnagStep(level, tree, 30 + random.nextInt(40));
            return;
        }
        // ...and only after it has burned there for a while does the log change
        boolean charredAbove = false;
        for (int d : t.dependents[node]) {
            charredAbove |= live.isCharred(d);
        }
        boolean burnAwayTip = !charredAbove && t.roles[node] == NodeRole.CONSUME
                && random.nextDouble() < SNAG_TIP_BURN_AWAY_CHANCE;
        if (burnAwayTip) {
            TreeBurnHandler.execute(level, tree, node, new BurnoutDecision(BurnoutAction.CONSUME, -1, new int[0]),
                    random, p -> burnAway(level, p));
        } else {
            TreeBurnHandler.execute(level, tree, node, new BurnoutDecision(BurnoutAction.CHAR, -1, new int[]{node}),
                    random, p -> {});
        }
        tree.snagCursor++;
        tree.snagFlameLit = false;
        scheduleSnagStep(level, tree, 10 + random.nextInt(20));
    }

    private static void scheduleSnagStep(ServerLevel level, CachedTree tree, int delayTicks) {
        SCHEDULED.add(new ScheduledBurn(level.dimension(), tree, -1, serverTick + delayTicks, true));
    }

    /** Leaves often finish burning after the last branch: re-check recently burning trees. */
    private static void checkSnagCandidates(MinecraftServer server) {
        for (Map.Entry<ResourceKey<Level>, DimensionState> e : DIMENSIONS.entrySet()) {
            ServerLevel level = server.getLevel(e.getKey());
            if (level == null) {
                continue;
            }
            java.util.List<CachedTree> candidates = new java.util.ArrayList<>();
            for (CachedTree tree : e.getValue().activeTrees) {
                if (tree.snagOrder == null && tree.crownHint <= 0 && tree.analysis.isNaturalTree()
                        && serverTick - tree.lastActivityTick <= SNAG_RECENT_ACTIVITY_TICKS) {
                    candidates.add(tree);
                }
            }
            for (CachedTree tree : candidates) {
                trySnag(level, tree, level.getRandom());
            }
        }
    }

    /** Replace a burned-through log with a flame if one can stand there, otherwise air. */
    private static void burnAway(ServerLevel level, BlockPos pos) {
        LandNews.note(level, pos);
        LoadedLand.clear(level, pos);
        if (level.getRandom().nextInt(2) != 0 || !LoadedLand.hasAround(level, pos)) {
            return;
        }
        BlockState fire = BaseFireBlock.getState(level, pos);
        if (fire.canSurvive(level, pos)) {
            level.setBlock(pos, fire, Block.UPDATE_ALL);
        }
    }

    /** Call after a char unit (or fallen chunk) of {@code tree} charred. */
    static void onCharred(ServerLevel level, CachedTree tree, RandomSource random) {
        tree.lastActivityTick = serverTick;
        resync(level, tree, random);
    }

    /**
     * Exact recount (O(tree size), only on rare events): queues canopy cleanup once all non-stump
     * wood is gone, and evicts the tree once nothing living remains.
     */
    private static void resync(ServerLevel level, CachedTree tree, RandomSource random) {
        BlockPos.MutableBlockPos scratch = new BlockPos.MutableBlockPos();
        int livingNonChar = 0;
        int livingTotal = 0;
        for (int i = 0; i < tree.nodeKeys.length; i++) {
            if (!tree.isLiving(level, i, scratch)) {
                continue;
            }
            livingTotal++;
            if (tree.analysis.roles[i] != NodeRole.CHAR) {
                livingNonChar++;
            }
        }
        tree.remainingNonCharHint = Math.max(1, livingNonChar);
        if (livingNonChar == 0 && !tree.canopyQueued) {
            tree.canopyQueued = true;
            int n = tree.analysis.ownedCanopyLeaves.size();
            if (n > 0) {
                long[] leaves = new long[n];
                for (int i = 0; i < n; i++) {
                    BlockCoord c = tree.analysis.ownedCanopyLeaves.get(i);
                    leaves[i] = BlockPos.asLong(c.x(), c.y(), c.z());
                }
                CANOPY_QUEUE.addLast(new CanopyCleanupTask(level.dimension(), leaves, serverTick, random));
            }
        }
        if (livingTotal == 0) {
            evict(level.dimension(), tree);
        }
    }

    /**
     * A burnout was blocked because {@code dependentPos} still stands above it. Lick a flame onto an
     * open face of that dependent (chimney effect) so the fire climbs towards the crown and the tree
     * keeps burning top-down. Purely local: the dependent is always adjacent to the blocked log.
     */
    static void climbFireToward(ServerLevel level, BlockPos dependentPos) {
        if (!LoadedLand.hasAround(level, dependentPos)
                || level.isRainingAt(dependentPos.above())) {
            return;
        }
        for (Direction dir : Direction.values()) {
            BlockState s = level.getBlockState(dependentPos.relative(dir));
            if (s.is(Blocks.FIRE) || s.is(Blocks.SOUL_FIRE)) {
                return; // already burning there
            }
        }
        for (Direction dir : new Direction[]{Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
            BlockPos adj = dependentPos.relative(dir);
            if (level.isEmptyBlock(adj)) {
                BlockState fire = BaseFireBlock.getState(level, adj);
                if (fire.canSurvive(level, adj)) {
                    level.setBlock(adj, fire, Block.UPDATE_ALL);
                    return;
                }
            }
        }
    }

    public static void tickServer(MinecraftServer server) {
        serverTick++;

        // 0. Follow-up burnouts (stumps charring, burned-through logs finishing, trunk fires)
        if (!SCHEDULED.isEmpty()) {
            runScheduled(server);
        }
        if (serverTick % SNAG_CHECK_INTERVAL == 0 && !DIMENSIONS.isEmpty()) {
            checkSnagCandidates(server);
        }

        // 1. Budgeted, round-robin canopy cleanup
        if (!CANOPY_QUEUE.isEmpty()) {
            int budget = MAX_LEAVES_PER_TICK;
            int passes = CANOPY_QUEUE.size();
            BlockPos.MutableBlockPos scratch = new BlockPos.MutableBlockPos();
            while (budget > 0 && passes-- > 0 && !CANOPY_QUEUE.isEmpty()) {
                CanopyCleanupTask task = CANOPY_QUEUE.pollFirst();
                if (task.nextTick > serverTick) {
                    CANOPY_QUEUE.addLast(task);
                    continue;
                }
                ServerLevel level = server.getLevel(task.dimension);
                if (level == null) {
                    continue;
                }
                RandomSource random = level.getRandom();
                int removed = 0;
                while (task.cursor < task.leaves.length && removed < LEAVES_PER_TREE_BURST && budget > 0) {
                    scratch.set(task.leaves[task.cursor++]);
                    if (!LoadedLand.has(level, scratch.getX() >> 4, scratch.getZ() >> 4)) {
                        continue;
                    }
                    BlockState state = level.getBlockState(scratch);
                    if (!state.is(BlockTags.LEAVES)
                            || (state.hasProperty(LeavesBlock.PERSISTENT) && state.getValue(LeavesBlock.PERSISTENT))) {
                        continue;
                    }
                    witherLeaf(level, scratch.immutable(), random);
                    removed++;
                    budget--;
                }
                if (task.cursor < task.leaves.length) {
                    task.nextTick = serverTick + TREE_BURST_INTERVAL_TICKS;
                    CANOPY_QUEUE.addLast(task);
                }
            }
        }

        // 2. Idle eviction
        if (serverTick % EVICT_SWEEP_INTERVAL == 0 && !DIMENSIONS.isEmpty()) {
            Iterator<Map.Entry<ResourceKey<Level>, DimensionState>> dimIt = DIMENSIONS.entrySet().iterator();
            while (dimIt.hasNext()) {
                DimensionState dim = dimIt.next().getValue();
                Iterator<CachedTree> it = dim.activeTrees.iterator();
                while (it.hasNext()) {
                    CachedTree tree = it.next();
                    long ttl = tree.analysis.isNaturalTree() ? TREE_IDLE_TTL_TICKS : STRUCTURE_IDLE_TTL_TICKS;
                    if (serverTick - tree.lastActivityTick > ttl) {
                        for (long k : tree.nodeKeys) {
                            dim.logIndex.remove(k, tree);
                        }
                        it.remove();
                    }
                }
                if (dim.activeTrees.isEmpty()) {
                    dimIt.remove();
                }
            }
        }
    }

    public static void clear() {
        DIMENSIONS.clear();
        CANOPY_QUEUE.clear();
        SCHEDULED.clear();
        serverTick = 0L;
    }

    private static void evict(ResourceKey<Level> dimension, CachedTree tree) {
        DimensionState dim = DIMENSIONS.get(dimension);
        if (dim == null) {
            return;
        }
        for (long k : tree.nodeKeys) {
            dim.logIndex.remove(k, tree);
        }
        dim.activeTrees.remove(tree);
    }

    private static void witherLeaf(ServerLevel level, BlockPos pos, RandomSource random) {
        if (!LoadedLand.hasAround(level, pos)) {
            LoadedLand.clear(level, pos);
            return;
        }
        if (random.nextInt(7) == 0 && !level.isRainingAt(pos)) {
            BlockState fire = BaseFireBlock.getState(level, pos);
            if (fire.canSurvive(level, pos)) {
                level.setBlock(pos, fire, LoadedLand.updateFlags(level, pos));
            } else {
                LoadedLand.clear(level, pos);
            }
        } else {
            LoadedLand.clear(level, pos);
        }
        if (random.nextInt(2) == 0) {
            level.sendParticles(ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                    1, 0.28, 0.28, 0.28, 0.015);
        }
        if (random.nextInt(4) == 0) {
            level.sendParticles(ParticleTypes.ASH, pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5,
                    3, 0.3, 0.25, 0.3, 0.02);
        }
        AshSettling.dropBurnAsh(level, pos, 1, AshSettling.LEAF_CHANCE, false);
    }
}
