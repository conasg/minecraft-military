package com.conasg.modernwarfare.mc;

import com.conasg.modernwarfare.mc.inventory.WarfareMagazine;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.StateDefinition;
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

    public static final BooleanProperty LOADED = BooleanProperty.create("loaded");

    public BallisticLauncherBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(LOADED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LOADED);
    }

    @Override
    protected BlockState showing(BlockState state, WarfareMagazine magazine) {
        return state.setValue(LOADED, !magazine.isEmpty());
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BallisticLauncherBlockEntity(pos, state);
    }
}
