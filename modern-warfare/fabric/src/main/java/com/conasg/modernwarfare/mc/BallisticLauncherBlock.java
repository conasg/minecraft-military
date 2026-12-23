package com.conasg.modernwarfare.mc;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The ballistic launch tube block — all interaction (loading GUI, sneak-designate, designator and
 * transponder upload, redstone edge, cable/wire connectivity) is the cruise tube's, inherited; only
 * the block entity differs (solver-gated ballistic fire).
 */
public class BallisticLauncherBlock extends LauncherBlock {

    public BallisticLauncherBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BallisticLauncherBlockEntity(pos, state);
    }
}
