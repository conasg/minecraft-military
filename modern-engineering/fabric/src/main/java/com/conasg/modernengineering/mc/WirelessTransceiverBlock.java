package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.api.CablePortProvider;
import com.conasg.modernengineering.core.CableDomain;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Indoor rack-mount Radio Base Unit (Part 1 of the two-part wireless DATA transceiver).
 * Connect via Data/Combined cable to an outdoor Short-Range or Long-Range Antenna.
 */
public final class WirelessTransceiverBlock extends Block implements EntityBlock, CablePortProvider {

    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty LINKED = BooleanProperty.create("linked");
    public static final BooleanProperty JAMMED = BooleanProperty.create("jammed");

    private static final VoxelShape SHAPE = Block.box(1.0, 0.0, 1.0, 15.0, 10.0, 15.0);

    @Override
    public java.util.List<CablePort> cablePorts(BlockState state) {
        Direction f = state.getValue(FACING);
        return java.util.List.of(
                CablePortProvider.oriented(f, 5.0 / 16.0, 4.0 / 16.0, 15.0 / 16.0, Direction.SOUTH, CableDomain.POWER),
                CablePortProvider.oriented(f, 11.0 / 16.0, 4.0 / 16.0, 15.0 / 16.0, Direction.SOUTH, CableDomain.DATA),
                CablePortProvider.oriented(f, 0.5, 10.0 / 16.0, 12.0 / 16.0, Direction.UP, CableDomain.DATA),
                CablePortProvider.oriented(f, 1.0 / 16.0, 4.0 / 16.0, 11.0 / 16.0, Direction.WEST, CableDomain.POWER),
                CablePortProvider.oriented(f, 15.0 / 16.0, 4.0 / 16.0, 11.0 / 16.0, Direction.EAST, CableDomain.DATA)
        );
    }

    @Override
    public boolean blocksFace(BlockState state, Direction clickedFace) {
        return clickedFace == state.getValue(FACING);
    }

    public WirelessTransceiverBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(LINKED, false)
                .setValue(JAMMED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LINKED, JAMMED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WirelessTransceiverBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide() || type != ModernEngineeringRegistries.WIRELESS_TRANSCEIVER_BE) {
            return null;
        }
        return (lvl, pos, st, be) -> WirelessTransceiverBlockEntity.serverTick(lvl, pos, st, (WirelessTransceiverBlockEntity) be);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hitResult) {
        if (ModernEngineeringTools.isHoldingWiringTool(player)) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide()
                && level instanceof ServerLevel serverLevel
                && player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof WirelessTransceiverBlockEntity radio) {
            ServerPlayNetworking.send(serverPlayer, radio.toOpenPayload(serverLevel));
        }
        return InteractionResult.SUCCESS;
    }
}
