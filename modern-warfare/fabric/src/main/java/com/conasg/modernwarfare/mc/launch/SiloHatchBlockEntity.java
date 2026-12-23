package com.conasg.modernwarfare.mc.launch;

import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Only there to swing the lid on the client. The block state says whether the hatch is open. */
public class SiloHatchBlockEntity extends BlockEntity {

    /** Quick enough to finish before the round leaves: see {@code LaunchGate.SETTLE_TICKS}. */
    private static final float OPENING_STEP = 0.1f;
    private static final float SHUTTING_STEP = 0.06f;

    private float swing;
    private float lastSwing;

    public SiloHatchBlockEntity(BlockPos pos, BlockState state) {
        super(ModernWarfareRegistries.SILO_HATCH_BE, pos, state);
        swing = state.getValue(TrapDoorBlock.OPEN) ? 1.0f : 0.0f;
        lastSwing = swing;
    }

    static void clientTick(Level level, BlockPos pos, BlockState state, SiloHatchBlockEntity hatch) {
        hatch.lastSwing = hatch.swing;
        hatch.swing = state.getValue(TrapDoorBlock.OPEN)
                ? Math.min(1.0f, hatch.swing + OPENING_STEP) : Math.max(0.0f, hatch.swing - SHUTTING_STEP);
    }

    /** 0 shut, 1 fully open. */
    public float swing(float partialTick) {
        return Mth.lerp(partialTick, lastSwing, swing);
    }
}
