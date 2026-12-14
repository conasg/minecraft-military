package com.conasg.modernengineering.mc;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * 6-way mountable electric lighting fixture supporting:
 * <ul>
 *   <li>{@link Kind#PANEL}: Bright ceiling/wall LED panel (light 15, 1 E/t when lit).</li>
 *   <li>{@link Kind#BULB}: Caged industrial bunker lamp (light 14, 1 E/t when lit).</li>
 *   <li>{@link Kind#EMERGENCY}: Auto-on dim red emergency light (light 7 when grid power fails or EMP hits).</li>
 * </ul>
 */
public final class LightFixtureBlock extends Block implements EntityBlock {

    public enum Kind {
        PANEL(15),
        BULB(14),
        EMERGENCY(7);

        public final int lightLevel;

        Kind(int lightLevel) {
            this.lightLevel = lightLevel;
        }
    }

    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    // Panel shapes (sleek 2.5px ceiling/wall/floor fixture)
    private static final VoxelShape PANEL_DOWN = Block.box(2.0, 13.5, 2.0, 14.0, 16.0, 14.0);
    private static final VoxelShape PANEL_UP = Block.box(2.0, 0.0, 2.0, 14.0, 2.5, 14.0);
    private static final VoxelShape PANEL_NORTH = Block.box(2.0, 2.0, 13.5, 14.0, 14.0, 16.0);
    private static final VoxelShape PANEL_SOUTH = Block.box(2.0, 2.0, 0.0, 14.0, 14.0, 2.5);
    private static final VoxelShape PANEL_WEST = Block.box(13.5, 2.0, 2.0, 16.0, 14.0, 14.0);
    private static final VoxelShape PANEL_EAST = Block.box(0.0, 2.0, 2.0, 2.5, 14.0, 14.0);

    // Bulb shapes (compact caged fixture)
    private static final VoxelShape BULB_DOWN = Block.box(5.0, 9.0, 5.0, 11.0, 16.0, 11.0);
    private static final VoxelShape BULB_UP = Block.box(5.0, 0.0, 5.0, 11.0, 7.0, 11.0);
    private static final VoxelShape BULB_NORTH = Block.box(5.0, 5.0, 9.0, 11.0, 11.0, 16.0);
    private static final VoxelShape BULB_SOUTH = Block.box(5.0, 5.0, 0.0, 11.0, 11.0, 7.0);
    private static final VoxelShape BULB_WEST = Block.box(9.0, 5.0, 5.0, 16.0, 11.0, 11.0);
    private static final VoxelShape BULB_EAST = Block.box(0.0, 5.0, 5.0, 7.0, 11.0, 11.0);

    // Emergency bulkhead shapes
    private static final VoxelShape EMERG_DOWN = Block.box(2.0, 12.0, 5.0, 14.0, 16.0, 11.0);
    private static final VoxelShape EMERG_UP = Block.box(2.0, 0.0, 5.0, 14.0, 4.0, 11.0);
    private static final VoxelShape EMERG_NORTH = Block.box(2.0, 5.0, 12.0, 14.0, 11.0, 16.0);
    private static final VoxelShape EMERG_SOUTH = Block.box(2.0, 5.0, 0.0, 14.0, 11.0, 4.0);
    private static final VoxelShape EMERG_WEST = Block.box(12.0, 5.0, 2.0, 16.0, 11.0, 14.0);
    private static final VoxelShape EMERG_EAST = Block.box(0.0, 5.0, 2.0, 4.0, 11.0, 14.0);

    private final Kind kind;

    public LightFixtureBlock(Kind kind, Properties properties) {
        super(properties.lightLevel(state -> state.getValue(LIT) ? kind.lightLevel : 0));
        this.kind = kind;
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.DOWN)
                .setValue(LIT, kind == Kind.EMERGENCY));
    }

    public Kind kind() {
        return kind;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState()
                .setValue(FACING, ctx.getClickedFace())
                .setValue(LIT, kind == Kind.EMERGENCY);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LightFixtureBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        if (level.isClientSide() || type != ModernEngineeringRegistries.LIGHT_FIXTURE_BE) {
            return null;
        }
        return (lvl, p, st, be) -> LightFixtureBlockEntity.serverTick(lvl, p, st, (LightFixtureBlockEntity) be);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction f = state.getValue(FACING);
        return switch (kind) {
            case PANEL -> switch (f) {
                case UP -> PANEL_UP;
                case NORTH -> PANEL_NORTH;
                case SOUTH -> PANEL_SOUTH;
                case WEST -> PANEL_WEST;
                case EAST -> PANEL_EAST;
                default -> PANEL_DOWN;
            };
            case BULB -> switch (f) {
                case UP -> BULB_UP;
                case NORTH -> BULB_NORTH;
                case SOUTH -> BULB_SOUTH;
                case WEST -> BULB_WEST;
                case EAST -> BULB_EAST;
                default -> BULB_DOWN;
            };
            case EMERGENCY -> switch (f) {
                case UP -> EMERG_UP;
                case NORTH -> EMERG_NORTH;
                case SOUTH -> EMERG_SOUTH;
                case WEST -> EMERG_WEST;
                case EAST -> EMERG_EAST;
                default -> EMERG_DOWN;
            };
        };
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }
}
