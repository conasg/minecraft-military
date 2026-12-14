package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.api.CablePortProvider;
import com.conasg.modernengineering.core.Vec3d;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/** Low-profile rooftop/field Solar Panel block. */
public final class SolarPanelBlock extends Block implements EntityBlock, CablePortProvider {

    private static final VoxelShape SHAPE = Block.box(0.0, 0.0, 0.0, 16.0, 2.5, 16.0);
    private static final java.util.List<CablePort> PORTS = java.util.List.of(
            new CablePort(new Vec3d(0.5, 1.25 / 16.0, 0.0), Direction.NORTH, null),
            new CablePort(new Vec3d(0.5, 1.25 / 16.0, 1.0), Direction.SOUTH, null),
            new CablePort(new Vec3d(0.0, 1.25 / 16.0, 0.5), Direction.WEST, null),
            new CablePort(new Vec3d(1.0, 1.25 / 16.0, 0.5), Direction.EAST, null),
            new CablePort(new Vec3d(0.5, 0.0, 0.5), Direction.DOWN, null)
    );

    @Override
    public java.util.List<CablePort> cablePorts(BlockState state) {
        return PORTS;
    }

    @Override
    public boolean blocksFace(BlockState state, Direction clickedFace) {
        return clickedFace == Direction.UP;
    }

    public SolarPanelBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SolarPanelBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide() || type != ModernEngineeringRegistries.SOLAR_PANEL_BE) {
            return null;
        }
        return (lvl, pos, st, be) -> SolarPanelBlockEntity.serverTick(lvl, pos, st, (SolarPanelBlockEntity) be);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hitResult) {
        if (ModernEngineeringTools.isHoldingWiringTool(player)) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof SolarPanelBlockEntity solar) {
            player.sendOverlayMessage(Component.translatable("message.modern_engineering.solar_status",
                    solar.currentGeneration(), solar.storedEnergy(), SolarPanelBlockEntity.CAPACITY));
        }
        return InteractionResult.SUCCESS;
    }
}
