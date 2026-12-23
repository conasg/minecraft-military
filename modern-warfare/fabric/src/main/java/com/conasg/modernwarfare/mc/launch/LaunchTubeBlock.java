package com.conasg.modernwarfare.mc.launch;

import com.conasg.modernwarfare.mc.inventory.WarfareMagazine;
import com.conasg.modernwarfare.mc.wiring.WiredEntityBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A block with rounds visible in its bores. A comparator beside it gives a signal from the moment it wants
 * to launch until the round is away, for driving a cover by redstone.
 */
public abstract class LaunchTubeBlock extends WiredEntityBlock {

    protected LaunchTubeBlock(Properties properties) {
        super(properties);
    }

    /** The state that shows what is loaded. */
    protected abstract BlockState showing(BlockState state, WarfareMagazine magazine);

    /** Call every tick: brings the model up to date with the magazine. */
    public static void refresh(ServerLevel level, BlockPos pos, WarfareMagazine magazine) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof LaunchTubeBlock tube) {
            BlockState shown = tube.showing(state, magazine);
            if (shown != state) {
                level.setBlock(pos, shown, Block.UPDATE_CLIENTS);
            }
        }
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        boolean placingDoor = hit.getDirection() == Direction.UP
                && stack.getItem() instanceof BlockItem item && item.getBlock() instanceof TrapDoorBlock;
        return placingDoor ? InteractionResult.PASS : super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return level.getBlockEntity(pos) instanceof LaunchTube tube && tube.doors().areWantedOpen() ? 15 : 0;
    }
}
