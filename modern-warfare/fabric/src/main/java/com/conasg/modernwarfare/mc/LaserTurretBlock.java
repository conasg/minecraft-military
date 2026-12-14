package com.conasg.modernwarfare.mc;

import com.conasg.modernwarfare.mc.wiring.WiredEntityBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * High-Energy Laser (HEL) point-defence turret block. Rendered by {@code LaserTurretRenderer}
 * as a military cylindrical dome turret with a recessed black optical aperture that tracks incoming
 * threats with a transparent glowing red beam.
 */
public class LaserTurretBlock extends WiredEntityBlock {

    private static final VoxelShape SHAPE = Shapes.or(
            box(1, 0, 1, 15, 4, 15),
            box(3, 4, 3, 13, 16, 13));

    public LaserTurretBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LaserTurretBlockEntity(pos, state);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        return BlockEntityTickers.createServer(level, type, ModernWarfareRegistries.LASER_TURRET_BE,
                LaserTurretBlockEntity::serverTick);
    }
}
