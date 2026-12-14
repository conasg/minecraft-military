package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.api.CablePortProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * Utility-pole / wall / pad-mounted distribution transformer with 4 equal symmetric pass-through
 * ceramic HV/LV bushings on top. Automatically detects placement against a floor/pad ({@link MountMode#FLOOR}),
 * a solid wall ({@link MountMode#WALL}), or a thin fence/wall utility pole ({@link MountMode#POLE})
 * and renders heavy steel mounting straps clamping onto the support!
 */
public final class PoleTransformerBlock extends Block implements CablePortProvider {

    public enum MountMode implements StringRepresentable {
        FLOOR("floor"),
        WALL("wall"),
        POLE("pole");

        private final String id;

        MountMode(String id) {
            this.id = id;
        }

        @Override
        public String getSerializedName() {
            return id;
        }
    }

    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<MountMode> MOUNT = EnumProperty.create("mount", MountMode.class);

    private static final VoxelShape SHAPE = Block.box(3.0, 0.0, 3.0, 13.0, 16.0, 13.0);

    public PoleTransformerBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(MOUNT, MountMode.FLOOR));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, MOUNT);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction clickedFace = ctx.getClickedFace();
        if (clickedFace.getAxis().isHorizontal()) {
            // Mounted on the side of a wall or utility pole (facing outward from support)
            Level level = ctx.getLevel();
            BlockPos supportPos = ctx.getClickedPos().relative(clickedFace.getOpposite());
            BlockState supportState = level.getBlockState(supportPos);
            boolean solidWall = supportState.isFaceSturdy(level, supportPos, clickedFace);
            return defaultBlockState()
                    .setValue(FACING, clickedFace)
                    .setValue(MOUNT, solidWall ? MountMode.WALL : MountMode.POLE);
        }
        return defaultBlockState()
                .setValue(FACING, ctx.getHorizontalDirection().getOpposite())
                .setValue(MOUNT, MountMode.FLOOR);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public List<CablePort> cablePorts(BlockState state) {
        Direction f = state.getValue(FACING);
        // 4 equal symmetric top ceramic pass-through bushings (2 back / 2 front)
        return List.of(
                CablePortProvider.oriented(f, 5.0 / 16.0, 1.0, 5.0 / 16.0, Direction.UP, null),
                CablePortProvider.oriented(f, 11.0 / 16.0, 1.0, 5.0 / 16.0, Direction.UP, null),
                CablePortProvider.oriented(f, 5.0 / 16.0, 1.0, 11.0 / 16.0, Direction.UP, null),
                CablePortProvider.oriented(f, 11.0 / 16.0, 1.0, 11.0 / 16.0, Direction.UP, null)
        );
    }
}
