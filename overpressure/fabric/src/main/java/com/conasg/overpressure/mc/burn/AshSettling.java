package com.conasg.overpressure.mc.burn;

import com.conasg.overpressure.mc.world.LoadedLand;
import com.conasg.overpressure.mc.radiation.OverpressureItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Drops ash layers straight down like sand, without entities:
 * <ul>
 *   <li>falls through air, flames, leaves, and replaceable plants;</li>
 *   <li>slides off logs and stumps onto a neighbouring column instead of perching on wood;</li>
 *   <li>burn ash only <i>sometimes</i> drops ({@link #LEAF_CHANCE} etc.), and every extra layer on an
 *       existing pile is increasingly unlikely to stick ({@link #stickChance}). Rejected ash spills to
 *       a neighbouring column or blows away, so piles stay between one sliver and one block.</li>
 * </ul>
 * Each drop is one short downward column scan, so it stays cheap during large wildfires.
 */
public final class AshSettling {

    /** Chance a burning leaf drops a sliver of ash. */
    public static final double LEAF_CHANCE = 0.25;
    /** Chance a burned-away tree log drops ash. */
    public static final double LOG_CHANCE = 0.75;
    /** Chance a fallen log lying on the ground leaves ash (its pile size comes from the solver). */
    public static final double FALLEN_CHANCE = 1.0;
    /** Chance burning player-built wood (planks, fences, ...) drops ash. */
    public static final double STRUCTURE_CHANCE = 0.5;
    /** Chance a stump log touching the ground dusts ash beside itself when it chars. */
    public static final double STUMP_CHANCE = 0.5;

    /** Max ash height anywhere: one full block. */
    private static final int MAX_LAYERS = 8;
    /** How many times rejected ash may spill sideways before it is considered blown away. */
    private static final int MAX_SPILLS = 2;
    private static final int MAX_FALL = 48;
    private static final Direction[] HORIZONTAL = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};

    private AshSettling() {}

    /**
     * Probability that one more layer sticks to a pile already {@code height} layers tall:
     * 1 → 62%, 2 → 38%, 3 → 24%, 4 → 15%, 5 → 9%, 6 → 6%, 7 → 3.5%, 8 → never.
     */
    static double stickChance(int height) {
        if (height <= 0) {
            return 1.0;
        }
        if (height >= MAX_LAYERS) {
            return 0.0;
        }
        return Math.pow(0.62, height);
    }

    /**
     * Ash from something that just burned at {@code start}. Drops with probability {@code chance};
     * {@code sideways} spills it down an open side (trunk logs) instead of straight down.
     */
    public static void dropBurnAsh(ServerLevel level, BlockPos start, int layers, double chance, boolean sideways) {
        RandomSource random = level.getRandom();
        if (layers <= 0 || random.nextDouble() >= chance) {
            return;
        }
        BlockPos from = start;
        if (sideways) {
            int offset = random.nextInt(4);
            for (int k = 0; k < 4; k++) {
                BlockPos side = start.relative(HORIZONTAL[(offset + k) & 3]);
                if (LoadedLand.has(level, side.getX() >> 4, side.getZ() >> 4) && fallsThrough(level.getBlockState(side))) {
                    from = side;
                    break;
                }
            }
        }
        fall(level, from, OverpressureItems.ASH, layers, random, MAX_SPILLS, true);
    }

    /**
     * Existing ash whose support vanished falls and merges into whatever is below, keeping all of
     * its layers up to the one-block cap. Returns where it landed, or {@code null} if lost.
     */
    public static BlockPos settle(ServerLevel level, BlockPos start, Block ashBlock, int layers, RandomSource random) {
        return fall(level, start, ashBlock, layers, random, 1, false);
    }

    private static BlockPos fall(
            ServerLevel level, BlockPos start, Block ashBlock, int layers,
            RandomSource random, int spillsLeft, boolean probabilistic) {
        if (layers <= 0 || !LoadedLand.has(level, start.getX() >> 4, start.getZ() >> 4)) {
            return null;
        }
        BlockPos.MutableBlockPos cur = start.mutable();
        int minY = Math.max(level.getMinY(), start.getY() - MAX_FALL);
        for (int y = start.getY(); y >= minY; y--) {
            cur.setY(y);
            BlockState s = level.getBlockState(cur);
            if (!s.getFluidState().isEmpty()) {
                return null;
            }
            if (isAsh(s)) {
                return stackOnto(level, cur.immutable(), s, layers, random, spillsLeft, probabilistic);
            }
            if (fallsThrough(s)) {
                continue;
            }
            BlockPos target = cur.above();
            if (target.getY() > start.getY()) {
                return null; // released inside a solid block
            }
            if (s.is(BlockTags.LOGS)) {
                // Slide off the stump/trunk onto a neighbouring column
                return spillsLeft > 0
                        ? fall(level, target.relative(HORIZONTAL[random.nextInt(4)]), ashBlock, layers, random, spillsLeft - 1, probabilistic)
                        : null;
            }
            return placeOnGround(level, target, ashBlock, layers, random, spillsLeft, probabilistic);
        }
        return null;
    }

    private static BlockPos stackOnto(
            ServerLevel level, BlockPos pos, BlockState existing, int layers,
            RandomSource random, int spillsLeft, boolean probabilistic) {
        int height = existing.getValue(AshLayerBlock.LAYERS);
        int added = 0;
        int rejected = 0;
        for (int k = 0; k < layers; k++) {
            int h = height + added;
            boolean sticks = probabilistic ? random.nextDouble() < stickChance(h) : h < MAX_LAYERS;
            if (sticks) {
                added++;
            } else {
                rejected++;
            }
        }
        if (added > 0) {
            level.setBlock(pos, existing.setValue(AshLayerBlock.LAYERS, height + added), LoadedLand.updateFlags(level, pos));
        }
        if (rejected > 0 && probabilistic) {
            spill(level, pos, existing.getBlock(), rejected, random, spillsLeft);
        }
        return pos;
    }

    private static BlockPos placeOnGround(
            ServerLevel level, BlockPos pos, Block ashBlock, int layers,
            RandomSource random, int spillsLeft, boolean probabilistic) {
        BlockState existing = level.getBlockState(pos);
        if (existing.is(Blocks.FIRE) || existing.is(Blocks.SOUL_FIRE) || existing.is(BlockTags.LEAVES)
                || !existing.getFluidState().isEmpty()) {
            return null; // burns up in the flames / caught in a leaf on the ground
        }
        if (!existing.isAir() && !(existing.canBeReplaced() && !existing.isSolid()) && !existing.is(Blocks.SNOW)) {
            return null;
        }
        // First layer always lands on bare ground; any extra layers must each stick
        int height = 1;
        int rejected = 0;
        for (int k = 1; k < layers; k++) {
            boolean sticks = probabilistic ? random.nextDouble() < stickChance(height) : height < MAX_LAYERS;
            if (sticks) {
                height++;
            } else {
                rejected++;
            }
        }
        BlockState ash = ashBlock.defaultBlockState().setValue(AshLayerBlock.LAYERS, height);
        if (!ash.canSurvive(level, pos)) {
            return null;
        }
        level.setBlock(pos, ash, LoadedLand.updateFlags(level, pos));
        if (rejected > 0 && probabilistic) {
            spill(level, pos, ashBlock, rejected, random, spillsLeft);
        }
        return pos;
    }

    /** Ash that didn't stick rolls off the pile onto a neighbouring column, or blows away. */
    private static void spill(ServerLevel level, BlockPos pile, Block ashBlock, int layers, RandomSource random, int spillsLeft) {
        if (spillsLeft <= 0) {
            return;
        }
        fall(level, pile.relative(HORIZONTAL[random.nextInt(4)]), ashBlock, layers, random, spillsLeft - 1, true);
    }

    static boolean isAsh(BlockState s) {
        return s.is(OverpressureItems.ASH) || s.is(OverpressureItems.FALLOUT_ASH);
    }

    private static boolean fallsThrough(BlockState s) {
        return s.isAir()
                || s.is(Blocks.FIRE)
                || s.is(Blocks.SOUL_FIRE)
                || s.is(BlockTags.LEAVES)
                || s.is(Blocks.SNOW)
                || (s.canBeReplaced() && !s.isSolid() && s.getFluidState().isEmpty());
    }
}
