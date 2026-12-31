package com.conasg.modernwarfare.mc.launch;

import com.conasg.modernwarfare.core.launch.LaunchGate;
import com.conasg.modernwarfare.mc.Broadcasts;
import com.conasg.modernwarfare.mc.flight.LevelTerrainSampler;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * Whatever covers a launch tube. Trapdoors and silo hatches in the column above are opened for each launch
 * and shut afterwards. Anything else has to be moved by the player's redstone, which the tube's comparator
 * signal can drive.
 */
public final class TubeDoors {

    /** The deepest shaft whose doors the tube works by itself. */
    private static final int REACH = 48;

    private final BlockEntity tube;
    private final LaunchGate gate = new LaunchGate();
    /** Heights of the doors this tube opened, and so must shut. */
    private final Set<Integer> opened = new TreeSet<>();
    private boolean signalling;

    public TubeDoors(BlockEntity tube) {
        this.tube = tube;
    }

    /** Asks to launch now. Keep asking every tick until it answers something other than WAIT. */
    public LaunchGate.Answer ask(ServerLevel level) {
        return gate.ask(isClear(level));
    }

    /** Keeps the doors open for a round that is still on its way out. */
    public void keepOpen() {
        gate.keepOpen();
    }

    public boolean areWantedOpen() {
        return gate.wantsOpen();
    }

    public boolean areStuck() {
        return gate.isStuck();
    }

    public void tick(ServerLevel level) {
        boolean wasStuck = gate.isStuck();
        if (gate.isActive()) {
            gate.tick(isClear(level));
        }
        if (gate.isStuck() && !wasStuck) {
            reportBlocked(level);
        }
        if (gate.wantsOpen()) {
            openAbove(level);
        } else {
            shut(level);
        }
        if (signalling != gate.wantsOpen()) {
            signalling = gate.wantsOpen();
            level.updateNeighbourForOutputSignal(tube.getBlockPos(), tube.getBlockState().getBlock());
        }
    }

    public void reportBlocked(ServerLevel level) {
        BlockPos pos = tube.getBlockPos();
        Broadcasts.nearby(level, Component.translatable("message.modern_warfare.broadcast.tube_covered",
                pos.toShortString()), Vec3.atCenterOf(pos));
    }

    private boolean isClear(ServerLevel level) {
        BlockPos pos = tube.getBlockPos();
        return new LevelTerrainSampler(level).groundHeight(pos) <= pos.getY() + 1 && shutAbove(level).isEmpty();
    }

    /** How likely a round gets out if this tube is chosen now. */
    public LaunchGate.Outlook outlook(ServerLevel level) {
        return gate.outlook(isCovered(level));
    }

    /** Whether anything is above that this tube cannot open. */
    private boolean isCovered(ServerLevel level) {
        BlockPos pos = tube.getBlockPos();
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ());
        BlockPos.MutableBlockPos at = pos.mutable();
        for (int y = pos.getY() + 1; y < top; y++) {
            BlockState state = level.getBlockState(at.setY(y));
            if (state.getBlock() instanceof TrapDoorBlock) {
                if (y > pos.getY() + REACH && !state.getValue(TrapDoorBlock.OPEN)) {
                    return true;
                }
            } else if (Heightmap.Types.MOTION_BLOCKING_NO_LEAVES.isOpaque().test(state)) {
                return true;
            }
        }
        return false;
    }

    /** The shut doors in the column above. */
    private List<BlockPos> shutAbove(ServerLevel level) {
        List<BlockPos> shut = new ArrayList<>();
        BlockPos.MutableBlockPos at = tube.getBlockPos().mutable();
        for (int i = 0; i < REACH; i++) {
            BlockState state = level.getBlockState(at.move(0, 1, 0));
            if (state.getBlock() instanceof TrapDoorBlock && !state.getValue(TrapDoorBlock.OPEN)) {
                shut.add(at.immutable());
            }
        }
        return shut;
    }

    private void openAbove(ServerLevel level) {
        for (BlockPos door : shutAbove(level)) {
            opened.add(door.getY());
            setOpen(level, door, level.getBlockState(door), true);
        }
    }

    /** Shuts every door this tube opened, except those held open by redstone. */
    public void shut(ServerLevel level) {
        for (int y : opened) {
            BlockPos at = tube.getBlockPos().atY(y);
            BlockState state = level.getBlockState(at);
            if (state.getBlock() instanceof TrapDoorBlock && state.getValue(TrapDoorBlock.OPEN)
                    && !state.getValue(TrapDoorBlock.POWERED)) {
                setOpen(level, at, state, false);
            }
        }
        opened.clear();
    }

    private static void setOpen(ServerLevel level, BlockPos pos, BlockState state, boolean open) {
        level.setBlock(pos, state.setValue(TrapDoorBlock.OPEN, open), Block.UPDATE_CLIENTS);
        if (state.getBlock() instanceof SiloHatchBlock) {
            SiloHatchBlock.playMotor(level, null, pos, open);
        } else {
            level.playSound(null, pos, open ? SoundEvents.IRON_TRAPDOOR_OPEN : SoundEvents.IRON_TRAPDOOR_CLOSE,
                    SoundSource.BLOCKS, 1.0f, 0.9f);
        }
    }

    public void save(ValueOutput out) {
        out.putIntArray("OpenedDoors", opened.stream().mapToInt(Integer::intValue).toArray());
        out.putBoolean("LaunchSignal", signalling);
    }

    public void load(ValueInput in) {
        opened.clear();
        in.getIntArray("OpenedDoors").ifPresent(heights -> {
            for (int y : heights) {
                opened.add(y);
            }
        });
        signalling = in.getBooleanOr("LaunchSignal", false);
    }
}
