package com.conasg.modernwarfare.mc;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A ramp with rails at 45 degrees that one attack drone sits on. Loading, targeting, redstone, wiring and
 * console salvos are the launch tube's. It launches the way the player was looking when placing it. A
 * comparator reads whether a drone is mounted.
 */
public class DroneRailBlock extends LauncherBlock {

    public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
    private static final int STEPS = 4;
    private static final VoxelShape[] SHAPES = new VoxelShape[4];

    static {
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            VoxelShape shape = Block.box(0, 0, 0, 16, 1.5, 16);
            for (int i = 0; i < STEPS; i++) {
                double from = 12.0 - 12.0 * i / STEPS;
                shape = Shapes.or(shape, ramp(facing, from, 3.0 + 12.0 * (i + 1) / STEPS));
            }
            SHAPES[facing.get2DDataValue()] = shape.optimize();
        }
    }

    /** From the front of the block back to {@code depth} pixels, {@code height} high. */
    private static VoxelShape ramp(Direction facing, double depth, double height) {
        return switch (facing) {
            case SOUTH -> Block.box(2, 0, 16 - depth, 14, height, 16);
            case EAST -> Block.box(16 - depth, 0, 2, 16, height, 14);
            case WEST -> Block.box(0, 0, 2, depth, height, 14);
            default -> Block.box(2, 0, 0, 14, height, depth);
        };
    }

    public DroneRailBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(FACING).get2DDataValue()];
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DroneRailBlockEntity(pos, state);
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return state.getValue(LOADED) ? 15 : 0;
    }

    @Override
    protected Component loadedMessage() {
        return Component.translatable("message.modern_warfare.drone_rail.loaded");
    }

    @Override
    protected Component alreadyLoadedMessage() {
        return Component.translatable("message.modern_warfare.drone_rail.already_loaded");
    }
}
