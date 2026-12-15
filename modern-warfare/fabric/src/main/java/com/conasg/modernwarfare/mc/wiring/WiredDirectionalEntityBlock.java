package com.conasg.modernwarfare.mc.wiring;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import org.jetbrains.annotations.Nullable;

/** Shared facing for directional networked ModernWarfare block-entity endpoints. */
public abstract class WiredDirectionalEntityBlock extends HorizontalDirectionalBlock implements EntityBlock {

    protected WiredDirectionalEntityBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected final void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof WireTerminalBlockEntity terminal) {
            Component custom = stack.get(DataComponents.CUSTOM_NAME);
            if (custom != null) {
                terminal.setCallsign(custom.getString());
            }
            if (placer instanceof net.minecraft.server.level.ServerPlayer sp) {
                terminal.setTeamId(com.conasg.modernwarfare.mc.team.TeamManager.teamIdOf(sp));
            }
        }
    }
}
