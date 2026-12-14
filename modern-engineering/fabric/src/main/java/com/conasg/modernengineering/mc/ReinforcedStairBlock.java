package com.conasg.modernengineering.mc;

import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Public wrapper around Minecraft's protected {@link StairBlock} constructor for Reinforced Concrete stairs. */
public final class ReinforcedStairBlock extends StairBlock {

    public ReinforcedStairBlock(BlockState baseState, Properties properties) {
        super(baseState, properties);
    }
}
