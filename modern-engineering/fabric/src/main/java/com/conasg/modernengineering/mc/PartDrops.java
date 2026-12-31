package com.conasg.modernengineering.mc;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Drops of a block made of several parts. Its loot table lets only the main part drop the item, or
 * it would drop one for every part that is destroyed on its own.
 */
final class PartDrops {

    private PartDrops() {}

    /** Call from {@code playerWillDestroy} before the other parts go: the main part drops for the broken one. */
    static void dropForOtherPart(Level level, BlockPos main, BlockPos broken, BlockState brokenState, Player player) {
        BlockState mainState = level.getBlockState(main);
        if (!main.equals(broken) && mainState.is(brokenState.getBlock())
                && !player.preventsBlockDrops() && player.hasCorrectToolForDrops(brokenState)) {
            Block.dropResources(mainState, level, main, level.getBlockEntity(main), player, player.getMainHandItem());
        }
    }
}
