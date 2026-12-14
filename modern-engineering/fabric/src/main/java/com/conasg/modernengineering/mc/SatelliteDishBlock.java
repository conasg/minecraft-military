package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.core.Vec3d;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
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
import org.jetbrains.annotations.Nullable;

/**
 * Sky-pointing parabolic Satellite Uplink Dish (SATCOM — global unlimited range, 56 E/t, ~70% EW
 * jam-resistant). MUST be placed outdoors with 100% unobstructed sky directly overhead.
 * Connect to an indoor {@link WirelessTransceiverBlock} via a Data or Combined cable.
 */
public final class SatelliteDishBlock extends Block {

    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

    private static final VoxelShape SHAPE = Block.box(1.5, 0.0, 1.5, 14.5, 15.5, 14.5);

    public SatelliteDishBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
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
    public void setPlacedBy(Level level, BlockPos pos, BlockState state,
                            @Nullable LivingEntity placer, ItemStack stack) {
        if (!level.isClientSide() && placer instanceof Player player) {
            if (!hasClearSkyAt(level, pos)) {
                player.sendOverlayMessage(Component.translatable("message.modern_engineering.satcom.sky_obstructed")
                        .withStyle(ChatFormatting.RED));
            } else {
                player.sendOverlayMessage(Component.translatable("message.modern_engineering.satcom.sky_clear")
                        .withStyle(ChatFormatting.GREEN));
            }
        }
    }

    /** Returns true when there are ZERO solid blocks directly above the dish up to world build height. */
    public static boolean hasClearSkyAt(Level level, BlockPos pos) {
        int maxY = Math.min(level.getMaxY() - 1, pos.getY() + 128);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos(pos.getX(), pos.getY() + 1, pos.getZ());
        for (int y = pos.getY() + 1; y <= maxY; y++) {
            cursor.setY(y);
            BlockState s = level.getBlockState(cursor);
            if (!s.isAir() && s.isSolidRender()) {
                return false;
            }
        }
        return true;
    }

    /** Coaxial waveguide feed point at the armored pedestal junction box. */
    public static Vec3d coaxFeedPoint(BlockPos pos, double cableRadius) {
        return new Vec3d(pos.getX() + 0.5, pos.getY() + (3.5 / 16.0) + cableRadius, pos.getZ() + 0.5);
    }
}
