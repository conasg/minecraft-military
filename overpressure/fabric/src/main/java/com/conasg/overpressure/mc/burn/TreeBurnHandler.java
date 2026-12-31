package com.conasg.overpressure.mc.burn;

import com.conasg.overpressure.mc.world.LandNews;
import com.conasg.overpressure.mc.world.LoadedLand;
import com.conasg.overpressure.core.sim.TreeBurnSolver;
import com.conasg.overpressure.core.sim.TreeBurnSolver.AshRelease;
import com.conasg.overpressure.core.sim.TreeBurnSolver.BurnBlockKind;
import com.conasg.overpressure.core.sim.TreeBurnSolver.BurnWorldView;
import com.conasg.overpressure.core.sim.TreeBurnSolver.BurnoutAction;
import com.conasg.overpressure.core.sim.TreeBurnSolver.BurnoutDecision;
import com.conasg.overpressure.core.sim.TreeBurnSolver.TreeAnalysis;
import com.conasg.overpressure.mc.burn.BurningTreeManager.CachedTree;
import com.conasg.overpressure.mc.radiation.OverpressureItems;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Consumer;
import java.util.function.IntFunction;

/**
 * Fabric bridge between {@link com.conasg.overpressure.mc.mixin.FireBlockMixin},
 * {@link BurningTreeManager}, and the pure-Java {@link TreeBurnSolver}.
 */
public final class TreeBurnHandler {

    private TreeBurnHandler() {}

    /**
     * Called when {@code FireBlock.checkBurnOut} is about to consume the block at {@code pos}.
     *
     * @return {@code true} if handled here (vanilla replacement skipped), {@code false} for vanilla.
     */
    public static boolean handleBlockBurnOut(
            Level level, BlockPos pos, RandomSource random, int fireAge, IntFunction<BlockState> fireStateForAge) {

        if (!(level instanceof ServerLevel serverLevel)) {
            return false;
        }
        BlockState oldState = serverLevel.getBlockState(pos);
        if (oldState.is(OverpressureItems.CHARRED_LOG)) {
            return true; // fireproof
        }
        Consumer<BlockPos> vanillaBurn = p -> applyVanillaBurnReplacement(serverLevel, p, random, fireAge, fireStateForAge);

        // Every burning leaf drops a fine layer of ash that falls to the ground
        if (oldState.is(BlockTags.LEAVES)) {
            vanillaBurn.accept(pos);
            AshSettling.dropBurnAsh(serverLevel, pos, 1, AshSettling.LEAF_CHANCE, false);
            return true;
        }

        boolean isLog = oldState.is(BlockTags.LOGS);
        if (!isLog) {
            if (!isBurnableWoodStructure(oldState)) {
                return false; // wool, hay, TNT, ... -> vanilla
            }
            vanillaBurn.accept(pos);
            AshSettling.dropBurnAsh(serverLevel, pos, 1, AshSettling.STRUCTURE_CHANCE, false);
            return true;
        }

        BurnWorldView view = new ServerLevelBurnView(serverLevel);
        CachedTree tree = BurningTreeManager.getOrAnalyze(serverLevel, view, pos, classifyState(oldState), random);
        int node = tree.localIndex.get(pos.asLong());

        // Player-built wood, or a log outside the cached tree: vanilla burnout + ash
        if (!tree.analysis.isNaturalTree() || node < 0) {
            vanillaBurn.accept(pos);
            AshSettling.dropBurnAsh(serverLevel, pos, 1, AshSettling.STRUCTURE_CHANCE, false);
            return true;
        }

        BlockPos.MutableBlockPos scratch = new BlockPos.MutableBlockPos();
        BurnoutDecision decision = TreeBurnSolver.decideBurnout(tree.analysis, node, tree.query(serverLevel, scratch));

        if (decision.action() == BurnoutAction.BLOCKED) {
            // This log has been burned through but is still holding wood up. Remember that, so it
            // finishes burning the moment the wood above it is gone; meanwhile the flame climbs.
            tree.burnedThrough.set(node);
            if (random.nextInt(2) == 0) {
                BurningTreeManager.climbFireToward(serverLevel, BlockPos.of(tree.nodeKeys[decision.blockingNode()]));
            }
            return true;
        }
        execute(serverLevel, tree, node, decision, random, vanillaBurn);
        return true;
    }

    /** Applies a non-blocked decision. Shared by fire burnouts and scheduled follow-ups. */
    static void execute(
            ServerLevel level, CachedTree tree, int node, BurnoutDecision decision,
            RandomSource random, Consumer<BlockPos> burnAway) {
        TreeAnalysis t = tree.analysis;
        switch (decision.action()) {
            case CONSUME, CONSUME_FALLEN -> {
                BlockPos p = BlockPos.of(tree.nodeKeys[node]);
                AshRelease ash = TreeBurnSolver.ashForBurnedLog(t, node, random.nextLong());
                if (decision.action() == BurnoutAction.CONSUME_FALLEN) {
                    LandNews.note(level, p);
                    LoadedLand.clear(level, p);
                } else {
                    burnAway.accept(p);
                }
                clearTreeAttachments(level, p);
                level.sendParticles(ParticleTypes.SMOKE, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5,
                        2, 0.25, 0.25, 0.25, 0.015);
                double chance = decision.action() == BurnoutAction.CONSUME_FALLEN
                        ? AshSettling.FALLEN_CHANCE
                        : AshSettling.LOG_CHANCE;
                AshSettling.dropBurnAsh(level, p, ash.layers(), chance, ash.sideways());
                BurningTreeManager.onConsumed(level, tree, node, random);
            }
            case CHAR -> {
                // The whole stump/snag unit chars at once
                for (int i : decision.nodesToChar()) {
                    BlockPos p = BlockPos.of(tree.nodeKeys[i]);
                    placeCharredLog(level, p, level.getBlockState(p));
                    if (t.dist[i] == 0) {
                        AshSettling.dropBurnAsh(level, p, 1, AshSettling.STUMP_CHANCE, true);
                    }
                }
                BurningTreeManager.onCharred(level, tree, random);
            }
            default -> {}
        }
    }

    private static void placeCharredLog(ServerLevel level, BlockPos pos, BlockState oldState) {
        BlockState charred = OverpressureItems.CHARRED_LOG.defaultBlockState()
                .setValue(CharredLogBlock.SMOLDERING, true);
        if (oldState.hasProperty(RotatedPillarBlock.AXIS)) {
            charred = charred.setValue(RotatedPillarBlock.AXIS, oldState.getValue(RotatedPillarBlock.AXIS));
        }
        LandNews.note(level, pos);
        level.setBlock(pos, charred, LoadedLand.updateFlags(level, pos));
        clearTreeAttachments(level, pos);
        level.sendParticles(ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 0.7, pos.getZ() + 0.5,
                4, 0.28, 0.28, 0.28, 0.02);
    }

    private static void clearTreeAttachments(ServerLevel level, BlockPos logPos) {
        for (Direction dir : Direction.values()) {
            BlockPos adj = logPos.relative(dir);
            if (!LoadedLand.hasAround(level, adj)) {
                continue;
            }
            BlockState s = level.getBlockState(adj);
            if (s.isAir() || !s.getFluidState().isEmpty()
                    || s.is(Blocks.FIRE) || s.is(Blocks.SOUL_FIRE)
                    || s.is(OverpressureItems.ASH)) {
                continue;
            }
            if (!s.canSurvive(level, adj)
                    || s.is(BlockTags.REPLACEABLE_BY_TREES)
                    || s.is(Blocks.COCOA)
                    || s.is(Blocks.VINE)
                    || s.is(Blocks.GLOW_LICHEN)
                    || s.is(Blocks.RESIN_CLUMP)
                    || s.is(Blocks.PALE_HANGING_MOSS)
                    || s.is(Blocks.BROWN_MUSHROOM)
                    || s.is(Blocks.RED_MUSHROOM)
                    || (dir.getAxis().isHorizontal() && s.getCollisionShape(level, adj).isEmpty()
                            && !s.is(BlockTags.LOGS) && !s.is(BlockTags.LEAVES))) {
                LoadedLand.clear(level, adj);
            }
        }
    }

    private static void applyVanillaBurnReplacement(
            ServerLevel level, BlockPos pos, RandomSource random, int fireAge, IntFunction<BlockState> fireStateForAge) {
        if (random.nextInt(fireAge + 10) < 5 && !level.isRainingAt(pos)) {
            int newAge = Math.min(fireAge + random.nextInt(5) / 4, 15);
            level.setBlock(pos, fireStateForAge.apply(newAge), LoadedLand.updateFlags(level, pos));
        } else {
            LoadedLand.clear(level, pos);
        }
    }

    private static boolean isBurnableWoodStructure(BlockState state) {
        return state.is(BlockTags.PLANKS)
                || state.is(BlockTags.WOODEN_STAIRS)
                || state.is(BlockTags.WOODEN_SLABS)
                || state.is(BlockTags.WOODEN_FENCES)
                || state.is(BlockTags.FENCE_GATES)
                || state.is(BlockTags.WOODEN_DOORS)
                || state.is(BlockTags.WOODEN_TRAPDOORS)
                || state.is(Blocks.BOOKSHELF)
                || state.is(Blocks.COMPOSTER)
                || state.is(Blocks.BEEHIVE)
                || state.is(Blocks.BEE_NEST)
                || state.is(Blocks.LECTERN)
                || state.is(Blocks.SCAFFOLDING);
    }

    static BurnBlockKind classifyState(BlockState state) {
        if (state.isAir()) {
            return BurnBlockKind.PASSABLE;
        }
        if (!state.getFluidState().isEmpty()) {
            return BurnBlockKind.FLUID;
        }
        if (state.is(OverpressureItems.CHARRED_LOG)) {
            return BurnBlockKind.CHARRED_LOG;
        }
        if (state.is(BlockTags.LOGS)) {
            if (state.hasProperty(RotatedPillarBlock.AXIS)
                    && state.getValue(RotatedPillarBlock.AXIS) != Direction.Axis.Y) {
                return BurnBlockKind.LOG_HORIZONTAL;
            }
            return BurnBlockKind.LOG_VERTICAL;
        }
        if (state.is(BlockTags.LEAVES)) {
            boolean persistent = state.hasProperty(LeavesBlock.PERSISTENT)
                    && state.getValue(LeavesBlock.PERSISTENT);
            return persistent ? BurnBlockKind.STRUCTURAL_MANMADE : BurnBlockKind.NATURAL_LEAVES;
        }
        if (state.is(Blocks.FIRE)
                || state.is(Blocks.SOUL_FIRE)
                || state.is(OverpressureItems.ASH)
                || state.is(OverpressureItems.FALLOUT_ASH)
                || state.is(Blocks.SNOW)) {
            return BurnBlockKind.PASSABLE;
        }
        if (state.is(BlockTags.DIRT)
                || state.is(BlockTags.SAND)
                || state.is(Blocks.GRASS_BLOCK)
                || state.is(Blocks.PODZOL)
                || state.is(Blocks.MYCELIUM)
                || state.is(Blocks.COARSE_DIRT)
                || state.is(Blocks.ROOTED_DIRT)
                || state.is(Blocks.MUD)
                || state.is(Blocks.MOSS_BLOCK)
                || state.is(Blocks.GRAVEL)
                || state.is(Blocks.SNOW_BLOCK)
                || state.is(Blocks.CLAY)) {
            return BurnBlockKind.NATURAL_GROUND;
        }
        if (isManmadeStructural(state)) {
            return BurnBlockKind.STRUCTURAL_MANMADE;
        }
        if (!state.isSolid()) {
            return BurnBlockKind.PASSABLE;
        }
        if (state.is(BlockTags.BASE_STONE_OVERWORLD)
                || state.is(BlockTags.BASE_STONE_NETHER)
                || state.is(Blocks.SANDSTONE)
                || state.is(Blocks.RED_SANDSTONE)) {
            return BurnBlockKind.SOLID_GROUND;
        }
        return BurnBlockKind.OTHER_SOLID;
    }

    private static boolean isManmadeStructural(BlockState state) {
        return state.is(BlockTags.PLANKS)
                || state.is(BlockTags.WOODEN_STAIRS)
                || state.is(BlockTags.WOODEN_SLABS)
                || state.is(BlockTags.WOODEN_DOORS)
                || state.is(BlockTags.WOODEN_TRAPDOORS)
                || state.is(BlockTags.WOODEN_FENCES)
                || state.is(BlockTags.FENCE_GATES)
                || state.is(BlockTags.STAIRS)
                || state.is(BlockTags.SLABS)
                || state.is(BlockTags.WALLS)
                || state.is(BlockTags.DOORS)
                || state.is(BlockTags.TRAPDOORS)
                || state.is(BlockTags.BEDS)
                || state.is(BlockTags.WOOL)
                || state.is(BlockTags.WOOL_CARPETS)
                || state.is(BlockTags.STONE_BRICKS)
                || state.is(ConventionalBlockTags.GLASS_BLOCKS)
                || state.is(ConventionalBlockTags.GLASS_PANES)
                || state.is(Blocks.BRICKS)
                || state.is(Blocks.COBBLESTONE)
                || state.is(Blocks.CRAFTING_TABLE)
                || state.is(Blocks.FURNACE)
                || state.is(Blocks.BLAST_FURNACE)
                || state.is(Blocks.SMOKER)
                || state.is(Blocks.CHEST)
                || state.is(Blocks.TRAPPED_CHEST)
                || state.is(Blocks.BARREL)
                || state.is(Blocks.BOOKSHELF)
                || state.is(Blocks.LANTERN)
                || state.is(Blocks.SOUL_LANTERN)
                || state.is(Blocks.TORCH)
                || state.is(Blocks.WALL_TORCH);
    }

    private static final class ServerLevelBurnView implements BurnWorldView {
        private final ServerLevel level;
        private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        ServerLevelBurnView(ServerLevel level) {
            this.level = level;
        }

        @Override
        public int minY() {
            return level.getMinY();
        }

        @Override
        public int maxY() {
            return level.getMaxY();
        }

        @Override
        public boolean isLoaded(int x, int y, int z) {
            return LoadedLand.has(level, x >> 4, z >> 4);
        }

        @Override
        public BurnBlockKind classify(int x, int y, int z) {
            cursor.set(x, y, z);
            return classifyState(level.getBlockState(cursor));
        }
    }
}
