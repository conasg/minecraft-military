package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.core.CableDomain;
import com.conasg.modernengineering.core.Vec3d;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Low-profile 2-lane galvanized steel cable rack mountable on tunnel ceilings, walls, floors,
 * and vertical shafts.
 * <ul>
 *   <li>On walls: defaults to horizontal hallway runs ({@code rotated=false}); sneak-place or
 *       look sharply up/down in a vertical shaft for vertical runs ({@code rotated=true}).</li>
 *   <li>Right-click with an empty hand at any time to rotate the rack 90° in place.</li>
 * </ul>
 */
public final class CableRackBlock extends Block {

    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    /**
     * Ceiling/floor: false = lanes run along Z, true = lanes run along X.
     * Wall: false = horizontal corridor run (Power top / Data bottom),
     *       true  = vertical shaft run (Power left / Data right).
     */
    public static final BooleanProperty ROTATED = BooleanProperty.create("rotated");

    private static final VoxelShape SHAPE_UP = Block.box(2.0, 0.0, 2.0, 14.0, 2.5, 14.0);
    private static final VoxelShape SHAPE_DOWN = Block.box(2.0, 13.5, 2.0, 14.0, 16.0, 14.0);
    private static final VoxelShape SHAPE_NORTH = Block.box(2.0, 2.0, 13.5, 14.0, 14.0, 16.0);
    private static final VoxelShape SHAPE_SOUTH = Block.box(2.0, 2.0, 0.0, 14.0, 14.0, 2.5);
    private static final VoxelShape SHAPE_EAST = Block.box(0.0, 2.0, 2.0, 2.5, 14.0, 14.0);
    private static final VoxelShape SHAPE_WEST = Block.box(13.5, 2.0, 2.0, 16.0, 14.0, 14.0);

    public CableRackBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.DOWN)
                .setValue(ROTATED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, ROTATED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace();
        boolean rotated;
        if (face.getAxis() == Direction.Axis.Y) {
            // Ceiling / floor: align the 2 parallel lanes along the corridor direction
            rotated = context.getHorizontalDirection().getAxis() == Direction.Axis.X;
        } else {
            // Wall: vertical shaft orientation when sneaking or looking sharply up/down
            Player player = context.getPlayer();
            boolean lookingVertical = player != null && Math.abs(player.getXRot()) > 35.0f;
            rotated = context.isSecondaryUseActive() || lookingVertical;
        }
        return defaultBlockState().setValue(FACING, face).setValue(ROTATED, rotated);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hitResult) {
        if (!player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide()) {
            level.setBlock(pos, state.setValue(ROTATED, !state.getValue(ROTATED)), 3);
            level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.45f, 1.5f);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACING)) {
            case UP -> SHAPE_UP;
            case DOWN -> SHAPE_DOWN;
            case NORTH -> SHAPE_NORTH;
            case SOUTH -> SHAPE_SOUTH;
            case EAST -> SHAPE_EAST;
            case WEST -> SHAPE_WEST;
        };
    }

    /**
     * Auto-snaps to the dedicated Power/Field saddle (Lane 1) or Data saddle (Lane 2).
     */
    public static Vec3d attachmentPoint(BlockPos pos, BlockState state, CableDomain domain, double cableRadius) {
        Direction dir = state.getValue(FACING);
        boolean rotated = state.getValue(ROTATED);
        double distFromBase = (2.5 / 16.0) + cableRadius + 0.015;
        double fromCenter = distFromBase - 0.5;
        double laneOffset = (domain == CableDomain.POWER) ? (-4.0 / 16.0) : (4.0 / 16.0);

        double cx = pos.getX() + 0.5 + dir.getStepX() * fromCenter;
        double cy = pos.getY() + 0.5 + dir.getStepY() * fromCenter;
        double cz = pos.getZ() + 0.5 + dir.getStepZ() * fromCenter;

        switch (dir.getAxis()) {
            case Y -> {
                if (rotated) {
                    cz += laneOffset;
                } else {
                    cx += laneOffset;
                }
            }
            case X, Z -> {
                if (rotated) {
                    // Vertical shaft run: Power & Data sit side-by-side horizontally along the wall
                    Direction side = dir.getClockWise();
                    cx += side.getStepX() * laneOffset;
                    cz += side.getStepZ() * laneOffset;
                } else {
                    // Horizontal hallway run: Power on top (+4/16), Data below (-4/16)
                    cy += (domain == CableDomain.POWER) ? (4.0 / 16.0) : (-4.0 / 16.0);
                }
            }
        }
        return new Vec3d(cx, cy, cz);
    }
}
