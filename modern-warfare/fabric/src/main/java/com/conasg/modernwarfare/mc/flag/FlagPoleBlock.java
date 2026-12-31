package com.conasg.modernwarfare.mc.flag;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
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
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/** A flag on a pole that is several blocks high. It comes down whole, wherever it is broken. The lowest block knows the team. */
public abstract sealed class FlagPoleBlock extends BaseEntityBlock {

    /** On a tent, a gate or a roof. */
    public static final class Small extends FlagPoleBlock {
        public static final int HEIGHT = 3;
        public static final IntegerProperty PART = IntegerProperty.create("part", 0, HEIGHT - 1);

        public Small(Properties properties) {
            super(properties, HEIGHT, box(7, 0, 7, 9, 16, 9));
        }

        @Override
        public IntegerProperty part() {
            return PART;
        }
    }

    /** Over a base, to be seen from far away. */
    public static final class Large extends FlagPoleBlock {
        public static final int HEIGHT = 8;
        public static final IntegerProperty PART = IntegerProperty.create("part", 0, HEIGHT - 1);

        public Large(Properties properties) {
            super(properties, HEIGHT, box(6, 0, 6, 10, 16, 10));
        }

        @Override
        public IntegerProperty part() {
            return PART;
        }
    }

    private final int height;
    private final VoxelShape shape;

    private FlagPoleBlock(Properties properties, int height, VoxelShape shape) {
        super(properties);
        this.height = height;
        this.shape = shape;
        registerDefaultState(stateDefinition.any().setValue(part(), 0));
    }

    /** Which block of the pole it is, counted from the ground. */
    public abstract IntegerProperty part();

    public int height() {
        return height;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(part());
    }

    @Override
    @Nullable
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        for (int i = 1; i < height; i++) {
            BlockPos above = pos.above(i);
            if (level.isOutsideBuildHeight(above) || !level.getBlockState(above).canBeReplaced(context)) {
                if (context.getPlayer() != null && !level.isClientSide()) {
                    context.getPlayer().sendOverlayMessage(Component.translatable("message.modern_warfare.flag.no_room", height));
                }
                return null;
            }
        }
        return defaultBlockState();
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        for (int i = 1; i < height; i++) {
            level.setBlock(pos.above(i), state.setValue(part(), i), UPDATE_ALL);
        }
        FlagRaising.placed(level, pos, placer);
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        int part = state.getValue(part());
        BlockState below = level.getBlockState(pos.below());
        return part == 0 ? canSupportCenter(level, pos.below(), Direction.UP) : below.is(this) && below.getValue(part()) == part - 1;
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction side,
                                     BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
        int part = state.getValue(part());
        boolean topGone = side == Direction.UP && part < height - 1 && !(neighbour.is(this) && neighbour.getValue(part()) == part + 1);
        boolean footGone = side == Direction.DOWN && !state.canSurvive(level, pos);
        return topGone || footGone ? Blocks.AIR.defaultBlockState()
                : super.updateShape(state, level, ticks, pos, side, neighbourPos, neighbour, random);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        BlockPos foot = pos.below(state.getValue(part()));
        if (!level.isClientSide() && player.preventsBlockDrops() && !foot.equals(pos) && level.getBlockState(foot).is(this)) {
            // The lowest block is the one that drops the flag
            level.setBlock(foot, Blocks.AIR.defaultBlockState(), UPDATE_ALL | UPDATE_SUPPRESS_DROPS);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return FlagRaising.used(level, pos.below(state.getValue(part())), player);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shape;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    @Nullable
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(part()) == 0 ? new FlagBlockEntity(pos, state) : null;
    }
}
