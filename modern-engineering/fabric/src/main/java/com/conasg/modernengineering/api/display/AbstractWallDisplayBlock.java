package com.conasg.modernengineering.api.display;

import com.conasg.modernengineering.api.CablePortProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Shared base class for all 3-pixel-thick wall-mounted multi-block CRT displays across Modern
 * Engineering and Modern Warfare. Handles horizontal facing, flush wall voxel shapes, rear/bezel
 * {@link CablePortProvider} sockets, sneak-to-isolate placement, and automatic merge/split via
 * {@link WallDisplayMultiblock}.
 */
public abstract class AbstractWallDisplayBlock extends Block
        implements EntityBlock, CablePortProvider {

    public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;

    private static final VoxelShape SHAPE_NORTH = Block.box(0, 0, 13, 16, 16, 16);
    private static final VoxelShape SHAPE_SOUTH = Block.box(0, 0, 0, 16, 16, 3);
    private static final VoxelShape SHAPE_EAST = Block.box(0, 0, 0, 3, 16, 16);
    private static final VoxelShape SHAPE_WEST = Block.box(13, 0, 0, 16, 16, 16);

    protected AbstractWallDisplayBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction clicked = context.getClickedFace();
        Direction facing = clicked.getAxis().isHorizontal() ? clicked : context.getHorizontalDirection().getOpposite();
        return defaultBlockState().setValue(FACING, facing);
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

    @Override
    public List<CablePort> cablePorts(BlockState state) {
        return CablePortProvider.wallMonitorPorts(state.getValue(FACING));
    }

    @Override
    public boolean blocksFace(BlockState state, Direction clickedFace) {
        return clickedFace == state.getValue(FACING);
    }

    @Override
    public String blockedFaceMessageKey() {
        return "message.modern_engineering.port_screen_front";
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state,
                            @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide() || !(level.getBlockEntity(pos) instanceof WallDisplayTile tile)) {
            return;
        }
        if (placer != null && placer.isShiftKeyDown()) {
            tile.setIsolated(true);
        } else {
            WallDisplayMultiblock.reconfigureAround(level, pos, state.getValue(FACING), null);
        }
        onDisplayPlaced(level, pos, state, placer, stack, tile);
    }

    /** Optional hook invoked server-side after multiblock merge/isolate completes on placement. */
    protected void onDisplayPlaced(Level level, BlockPos pos, BlockState state,
                                   @Nullable LivingEntity placer, ItemStack stack, WallDisplayTile tile) {
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state,
                                        net.minecraft.world.entity.player.Player player) {
        if (!level.isClientSide()) {
            boolean isolated = level.getBlockEntity(pos) instanceof WallDisplayTile tile && tile.isIsolated();
            if (!isolated) {
                WallDisplayMultiblock.reconfigureAround(level, pos, state.getValue(FACING), pos);
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
        WallDisplayMultiblock.reconfigureAround(level, pos, state.getValue(FACING), pos);
    }
}
