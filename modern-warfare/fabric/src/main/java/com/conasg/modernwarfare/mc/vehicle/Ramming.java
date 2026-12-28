package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.obstacle.Barrier;
import com.conasg.modernwarfare.core.vehicle.Box;
import com.conasg.modernwarfare.core.vehicle.HullShape;
import com.conasg.modernwarfare.core.vehicle.VehicleBody;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.flight.Conv;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * What one heavy vehicle breaks through. The driver's own game finds out first and lets the vehicle pass; the server
 * breaks the blocks when it hears of it, a moment later and slower. So each remembers for a while: the driver's game which
 * blocks it is through, and the server how fast the vehicle came.
 */
final class Ramming {

    /** Wood, glass and other light things. */
    private static final TagKey<Block> CRUSHES = TagKey.create(Registries.BLOCK, ModernWarfare.id("tank_crushes"));
    /** Walls of cobblestone and the like, if they are one block thick. */
    private static final TagKey<Block> SMASHES = TagKey.create(Registries.BLOCK, ModernWarfare.id("tank_smashes"));
    /** Ticks. If a block is still there after this, the server did not allow it. */
    private static final int REMEMBERS = 30;
    private static final int RUN_UP = 6;
    /** Whatever ends lower than this, in the vehicle's space, it drives up on. */
    private static final double STEP = 1.25;
    /** Whatever ends lower than this it stands on, like the floor of a house. */
    private static final double FLOOR = 0.55;
    private static final double HALF = 0.45;

    private final VehicleSpec spec;
    private final Long2IntMap through = new Long2IntOpenHashMap();
    private final double[] speeds = new double[RUN_UP];
    private int now;

    Ramming(VehicleSpec spec) {
        this.spec = spec;
    }

    /** Once a tick, before anything else. */
    void tick(VehicleState state) {
        now++;
        speeds[now % RUN_UP] = state.velocity().horizontalLength();
        through.values().removeIf(since -> now - since > REMEMBERS);
    }

    /** What this block is if it gives way now, or null if it stays. */
    @Nullable
    Barrier gives(Level level, BlockPos pos, BlockState block, VehicleState state) {
        Barrier barrier = !spec.fellsTrees() ? null : block.is(CRUSHES) ? Barrier.LIGHT : block.is(SMASHES) ? Barrier.WALL : null;
        if (barrier == null || through.containsKey(pos.asLong())) {
            return barrier;
        }
        double top = state.toLocal(Conv.core(Vec3.atBottomCenterOf(pos.above()))).y();
        if (top < FLOOR || !VehicleGround.isFelling(spec, state) || (top < STEP && isWalkable(level, pos, block))) {
            return null;
        }
        boolean hangs = level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty();
        return barrier == Barrier.LIGHT || hangs || (barrier.gives(runUp(state)) && !isThick(level, pos)) ? barrier : null;
    }

    private double runUp(VehicleState state) {
        double best = state.velocity().horizontalLength();
        for (double speed : speeds) {
            best = Math.max(best, speed);
        }
        return best;
    }

    /** With nothing on it, it is a step or a ramp if it is low enough to climb. */
    private static boolean isWalkable(Level level, BlockPos pos, BlockState block) {
        boolean walkable = !block.hasBlockEntity() && (block.isCollisionShapeFullBlock(level, pos)
                || block.getBlock() instanceof StairBlock || block.getBlock() instanceof SlabBlock);
        return walkable && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty();
    }

    /** Whether it is one of four in a square. A wall one block thick has none, not even at its corners. */
    private static boolean isThick(Level level, BlockPos pos) {
        for (int x = -1; x <= 1; x += 2) {
            for (int z = -1; z <= 1; z += 2) {
                if (isSolid(level, pos) && isSolid(level, pos.offset(x, 0, 0)) && isSolid(level, pos.offset(0, 0, z))
                        && isSolid(level, pos.offset(x, 0, z))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isSolid(Level level, BlockPos pos) {
        BlockState block = level.getBlockState(pos);
        return block.isCollisionShapeFullBlock(level, pos) && !block.is(CRUSHES) && !block.is(VehicleGround.FLATTENS);
    }

    /** Whether it is breaking something at this moment, which slows it as a crash would. */
    boolean isBusy(Level level, VehicleState state) {
        return find(level, state, false) > 0;
    }

    /** Whoever works out how the vehicle moves lets it feel what it has just gone through. */
    void feel(Level level, VehicleBody body) {
        double energy = find(level, body.state(), true);
        if (energy > 0) {
            body.slow(Barrier.keeps(body.state().velocity().length(), energy));
        }
    }

    /** What the blocks take out of it that it touches. If remembering, only those it has not paid for. */
    private double find(Level level, VehicleState state, boolean remember) {
        if (!spec.fellsTrees() || !VehicleGround.isFelling(spec, state)) {
            return 0;
        }
        Box hull = VehicleBody.worldBounds(state.rotation(), state.position(), spec.bounds());
        double energy = 0;
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(hull.minX(), hull.minY(), hull.minZ()),
                BlockPos.containing(hull.maxX(), hull.maxY(), hull.maxZ()))) {
            BlockState block = level.getBlockState(pos);
            if (block.isAir() || (remember && through.containsKey(pos.asLong()))) {
                continue;
            }
            Barrier barrier = gives(level, pos, block, state);
            if (barrier != null && touches(state, pos)) {
                energy += barrier.energy();
                if (remember) {
                    through.put(pos.asLong(), now);
                }
            }
        }
        return energy;
    }

    boolean touches(VehicleState state, BlockPos pos) {
        return HullShape.touches(spec, state, Conv.core(Vec3.atBottomCenterOf(pos)), HALF, 1.0);
    }
}
