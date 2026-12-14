package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.core.Vec3d;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Wall-mounted industrial Power Breaker Panel with separate LINE (top) and LOAD (bottom)
 * terminals on its front face. Right-click to toggle power ON (closed) or OFF (open).
 */
public final class BreakerPanelBlock extends Block {

    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    /** {@code true} = breaker ON (power flows LINE <-> LOAD), {@code false} = breaker OFF (isolated). */
    public static final BooleanProperty CLOSED = BooleanProperty.create("closed");

    private static final VoxelShape SHAPE_NORTH = Block.box(2.0, 1.0, 11.0, 14.0, 15.0, 16.0);
    private static final VoxelShape SHAPE_SOUTH = Block.box(2.0, 1.0, 0.0, 14.0, 15.0, 5.0);
    private static final VoxelShape SHAPE_EAST = Block.box(0.0, 1.0, 2.0, 5.0, 15.0, 14.0);
    private static final VoxelShape SHAPE_WEST = Block.box(11.0, 1.0, 2.0, 16.0, 15.0, 14.0);

    public BreakerPanelBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(CLOSED, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, CLOSED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace();
        Direction facing = face.getAxis().isHorizontal() ? face : context.getHorizontalDirection().getOpposite();
        return defaultBlockState().setValue(FACING, facing).setValue(CLOSED, true);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hitResult) {
        if (ModernEngineeringTools.isHoldingWiringTool(player)) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide()) {
            boolean nextClosed = !state.getValue(CLOSED);
            level.setBlock(pos, state.setValue(CLOSED, nextClosed), 3);
            level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.65f,
                    nextClosed ? 0.75f : 0.55f);
            player.sendOverlayMessage(Component.translatable(
                    nextClosed ? "message.modern_engineering.breaker.on" : "message.modern_engineering.breaker.off"));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACING)) {
            case SOUTH -> SHAPE_SOUTH;
            case EAST -> SHAPE_EAST;
            case WEST -> SHAPE_WEST;
            default -> SHAPE_NORTH;
        };
    }

    /**
     * Snaps cleanly to the LINE (upper, y=13/16) or LOAD (lower, y=3/16) terminal on the front face
     * depending on where on the panel the player clicked.
     */
    public static Vec3d attachmentPoint(BlockPos pos, BlockState state, Vec3 clickLoc, double cableRadius) {
        Direction facing = state.getValue(FACING);
        boolean upper = (clickLoc.y - pos.getY()) >= 0.5;
        double y = pos.getY() + (upper ? (13.0 / 16.0) : (3.0 / 16.0));
        double frontDist = (5.0 / 16.0) + cableRadius + 0.015;
        double fromCenter = frontDist - 0.5;
        double x = pos.getX() + 0.5 + facing.getStepX() * fromCenter;
        double z = pos.getZ() + 0.5 + facing.getStepZ() * fromCenter;
        return new Vec3d(x, y, z);
    }
}
