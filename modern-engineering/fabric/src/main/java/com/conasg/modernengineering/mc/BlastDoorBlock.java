package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.mc.network.OpenBlastDoorKeypadPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Armored 1x2 Personnel Blast Door with dual-side built-in PIN keypad, Obsidian-grade blast
 * resistance, outage-proof mechanical backup, and tamper-proof remote switch authorization.
 */
public final class BlastDoorBlock extends Block implements EntityBlock {

    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    public static final BooleanProperty LOCKED = BlockStateProperties.LOCKED;

    private static final VoxelShape CLOSED_NS = Block.box(0.0, 0.0, 5.0, 16.0, 16.0, 11.0);
    private static final VoxelShape CLOSED_EW = Block.box(5.0, 0.0, 0.0, 11.0, 16.0, 16.0);
    private static final VoxelShape OPEN_NORTH = Block.box(0.0, 0.0, 4.0, 2.5, 16.0, 12.0);
    private static final VoxelShape OPEN_SOUTH = Block.box(13.5, 0.0, 4.0, 16.0, 16.0, 12.0);
    private static final VoxelShape OPEN_EAST = Block.box(4.0, 0.0, 0.0, 12.0, 16.0, 2.5);
    private static final VoxelShape OPEN_WEST = Block.box(4.0, 0.0, 13.5, 12.0, 16.0, 16.0);

    public BlastDoorBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(HALF, DoubleBlockHalf.LOWER)
                .setValue(OPEN, false)
                .setValue(LOCKED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HALF, OPEN, LOCKED);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockPos pos = ctx.getClickedPos();
        Level level = ctx.getLevel();
        if (pos.getY() >= level.getMaxY() - 1 || !level.getBlockState(pos.above()).canBeReplaced(ctx)) {
            return null;
        }
        return defaultBlockState()
                .setValue(FACING, ctx.getHorizontalDirection().getOpposite())
                .setValue(HALF, DoubleBlockHalf.LOWER)
                .setValue(OPEN, false)
                .setValue(LOCKED, false);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (!level.isClientSide()) {
            level.setBlock(pos.above(), state.setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
        }
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide()) {
            PartDrops.dropForOtherPart(level, masterPos(pos, state), pos, state, player);
            BlockPos other = state.getValue(HALF) == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
            BlockState otherState = level.getBlockState(other);
            if (otherState.getBlock() == this) {
                // Remove partner without dropping a second item
                level.setBlock(other, Blocks.AIR.defaultBlockState(), Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_ALL);
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(HALF) == DoubleBlockHalf.LOWER ? new BlastDoorBlockEntity(pos, state) : null;
    }

    public static BlockPos masterPos(BlockPos pos, BlockState state) {
        return state.getValue(HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
    }

    public static void syncDoorStates(ServerLevel level, BlockPos lowerPos, boolean open, boolean locked) {
        BlockState lower = level.getBlockState(lowerPos);
        if (lower.getBlock() instanceof BlastDoorBlock) {
            level.setBlock(lowerPos, lower.setValue(OPEN, open).setValue(LOCKED, locked), Block.UPDATE_ALL);
        }
        BlockPos upperPos = lowerPos.above();
        BlockState upper = level.getBlockState(upperPos);
        if (upper.getBlock() instanceof BlastDoorBlock) {
            level.setBlock(upperPos, upper.setValue(OPEN, open).setValue(LOCKED, locked), Block.UPDATE_ALL);
        }
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if (ModernEngineeringTools.isHoldingWiringTool(player)) {
            return InteractionResult.PASS;
        }
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (ModernEngineeringTools.isHoldingWiringTool(player)) {
            return InteractionResult.PASS;
        }
        return handleDoorInteract(level, pos, player);
    }

    static InteractionResult handleDoorInteract(Level level, BlockPos pos, Player player) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.PASS;
        }
        BlastDoorBlockEntity master = BlastDoorBlockEntity.findMaster(serverLevel, pos);
        if (master == null) {
            return InteractionResult.PASS;
        }
        master.pruneMissingSwitches(serverLevel);

        if (!master.hasPin()) {
            if (player.isShiftKeyDown()) {
                ServerPlayNetworking.send(serverPlayer, new OpenBlastDoorKeypadPayload(
                        master.getBlockPos(), false, master.isOpen(), master.isHeavy(), master.authorizedSwitchCount()));
            } else {
                master.setOpen(serverLevel, !master.isOpen());
            }
            return InteractionResult.SUCCESS;
        }

        // Door has a PIN set
        if (!master.isOpen()) {
            // Sealed & locked -> always prompt for PIN
            ServerPlayNetworking.send(serverPlayer, new OpenBlastDoorKeypadPayload(
                    master.getBlockPos(), true, false, master.isHeavy(), master.authorizedSwitchCount()));
        } else if (player.isShiftKeyDown()) {
            // Open + Sneak -> manage / clear / change PIN
            ServerPlayNetworking.send(serverPlayer, new OpenBlastDoorKeypadPayload(
                    master.getBlockPos(), true, true, master.isHeavy(), master.authorizedSwitchCount()));
        } else {
            // Open + normal click -> close & re-lock
            master.setOpen(serverLevel, false);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction f = state.getValue(FACING);
        if (!state.getValue(OPEN)) {
            return (f == Direction.EAST || f == Direction.WEST) ? CLOSED_EW : CLOSED_NS;
        }
        return switch (f) {
            case SOUTH -> OPEN_SOUTH;
            case EAST -> OPEN_EAST;
            case WEST -> OPEN_WEST;
            default -> OPEN_NORTH;
        };
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (state.getValue(OPEN)) {
            return Shapes.empty();
        }
        return getShape(state, level, pos, context);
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
