package com.conasg.modernwarfare.mc.airfield;

import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Only there so that its glow is drawn. */
public class RunwayLightBlockEntity extends BlockEntity {

    public RunwayLightBlockEntity(BlockPos pos, BlockState state) {
        super(ModernWarfareRegistries.RUNWAY_LIGHT_BE, pos, state);
    }
}
