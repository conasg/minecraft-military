package com.conasg.modernwarfare.mc.flag;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/** A banner with the size and shape of Minecraft's, whose own ones can only show its patterns. */
public abstract sealed class TeamBannerBlock extends BaseEntityBlock {

    /** On a pole of its own. */
    public static final class Standing extends TeamBannerBlock {
        public static final IntegerProperty ROTATION = BlockStateProperties.ROTATION_16;
        private static final VoxelShape SHAPE = box(4, 0, 4, 12, 16, 12);

        public Standing(Properties properties) {
            super(properties);
            registerDefaultState(stateDefinition.any().setValue(ROTATION, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(ROTATION);
        }

        /** It looks at whoever puts it up. */
        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(ROTATION, Mth.floor((180 + context.getRotation()) * 16 / 360 + 0.5) & 15);
        }

        @Override
        public float yaw(BlockState state) {
            return state.getValue(ROTATION) * 22.5f;
        }

        @Override
        protected Direction support(BlockState state) {
            return Direction.DOWN;
        }

        @Override
        protected BlockState rotate(BlockState state, Rotation rotation) {
            return state.setValue(ROTATION, rotation.rotate(state.getValue(ROTATION), 16));
        }

        @Override
        protected BlockState mirror(BlockState state, Mirror mirror) {
            return state.setValue(ROTATION, mirror.mirror(state.getValue(ROTATION), 16));
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return SHAPE;
        }
    }

    /** Hung on a wall, and reaching down over the block below. */
    public static final class Wall extends TeamBannerBlock {
        public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;

        public Wall(Properties properties) {
            super(properties);
            registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FACING);
        }

        @Override
        @Nullable
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            for (Direction way : context.getNearestLookingDirections()) {
                BlockState state = way.getAxis().isHorizontal() ? defaultBlockState().setValue(FACING, way.getOpposite()) : null;
                if (state != null && state.canSurvive(context.getLevel(), context.getClickedPos())) {
                    return state;
                }
            }
            return null;
        }

        @Override
        public float yaw(BlockState state) {
            return state.getValue(FACING).toYRot();
        }

        @Override
        protected Direction support(BlockState state) {
            return state.getValue(FACING).getOpposite();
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
            return switch (state.getValue(FACING)) {
                case SOUTH -> box(0, 0, 0, 16, 12.5, 2);
                case EAST -> box(0, 0, 0, 2, 12.5, 16);
                case WEST -> box(14, 0, 0, 16, 12.5, 16);
                default -> box(0, 0, 14, 16, 12.5, 16);
            };
        }
    }

    private TeamBannerBlock(Properties properties) {
        super(properties);
    }

    /** Which way its front looks, in the game's degrees. */
    public abstract float yaw(BlockState state);

    /** Where the block is that holds it. */
    protected abstract Direction support(BlockState state);

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.relative(support(state))).isSolid();
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction side,
                                     BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
        return side == support(state) && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState()
                : super.updateShape(state, level, ticks, pos, side, neighbourPos, neighbour, random);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        FlagRaising.placed(level, pos, placer);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return FlagRaising.used(level, pos, player);
    }

    /** All of it moves or turns to any side, so none of it is a block model. */
    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new FlagBlockEntity(pos, state);
    }
}
