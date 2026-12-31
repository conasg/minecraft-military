package com.conasg.modernwarfare.mc.airfield;

import com.conasg.modernwarfare.core.sensing.GroundLight;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * A lamp along a runway, seen from far away. Right-click changes its colour, and a redstone signal puts it out. Wheels roll
 * straight over it.
 */
public class RunwayLightBlock extends Block implements EntityBlock {

    /** White along the sides, green where the runway begins, red where it ends, blue for the way to it. */
    public enum Colour implements StringRepresentable {
        WHITE(GroundLight.RUNWAY_WHITE), GREEN(GroundLight.RUNWAY_GREEN), RED(GroundLight.RUNWAY_RED), BLUE(GroundLight.RUNWAY_BLUE);

        private final GroundLight light;

        Colour(GroundLight light) {
            this.light = light;
        }

        /** How it looks, also from far away. */
        public GroundLight light() {
            return light;
        }

        Colour next() {
            return values()[(ordinal() + 1) % values().length];
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final EnumProperty<Colour> COLOUR = EnumProperty.create("colour", Colour.class);
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    public static final int BRIGHTNESS = 9;
    private static final VoxelShape SHAPE = box(4, 0, 4, 12, 6, 12);

    public RunwayLightBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(COLOUR, Colour.WHITE).setValue(LIT, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(COLOUR, LIT);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(LIT, !context.getLevel().hasNeighborSignal(context.getClickedPos()));
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return canSupportCenter(level, pos.below(), Direction.UP);
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction side,
                                     BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
        return side == Direction.DOWN && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState()
                : super.updateShape(state, level, ticks, pos, side, neighbourPos, neighbour, random);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, @Nullable Orientation orientation, boolean moved) {
        boolean lit = !level.hasNeighborSignal(pos);
        if (!level.isClientSide() && lit != state.getValue(LIT)) {
            level.setBlock(pos, state.setValue(LIT, lit), UPDATE_CLIENTS);
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide()) {
            level.setBlock(pos, state.setValue(COLOUR, state.getValue(COLOUR).next()), UPDATE_CLIENTS);
            level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.4f, 1.3f);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RunwayLightBlockEntity(pos, state);
    }
}
