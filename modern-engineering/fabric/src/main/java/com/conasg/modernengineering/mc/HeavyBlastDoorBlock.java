package com.conasg.modernengineering.mc;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringRepresentable;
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
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Massive 3x3 Heavy Vault / Hangar Blast Door. Placed at bottom-center (BC) and automatically
 * claims the 3-wide x 3-tall opening with synchronized armored bulkhead leaves, dual-side built-in
 * PIN keypad security, outage-proof mechanical backup, and tamper-proof remote switch pairing.
 */
public final class HeavyBlastDoorBlock extends Block implements EntityBlock {

    public enum Part implements StringRepresentable {
        BL("bl", -1, 0),
        BC("bc", 0, 0),
        BR("br", 1, 0),
        ML("ml", -1, 1),
        MC("mc", 0, 1),
        MR("mr", 1, 1),
        TL("tl", -1, 2),
        TC("tc", 0, 2),
        TR("tr", 1, 2);

        private final String id;
        public final int dx;
        public final int dy;

        Part(String id, int dx, int dy) {
            this.id = id;
            this.dx = dx;
            this.dy = dy;
        }

        @Override
        public String getSerializedName() {
            return id;
        }
    }

    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    public static final BooleanProperty LOCKED = BlockStateProperties.LOCKED;

    private static final VoxelShape CLOSED_NS = Block.box(0.0, 0.0, 4.0, 16.0, 16.0, 12.0);
    private static final VoxelShape CLOSED_EW = Block.box(4.0, 0.0, 0.0, 12.0, 16.0, 16.0);
    private static final VoxelShape OPEN_LINTEL_NS = Block.box(0.0, 12.0, 3.0, 16.0, 16.0, 13.0);
    private static final VoxelShape OPEN_LINTEL_EW = Block.box(3.0, 12.0, 0.0, 13.0, 16.0, 16.0);
    private static final VoxelShape OPEN_THRESHOLD_NS = Block.box(0.0, 0.0, 4.0, 16.0, 1.0, 12.0);
    private static final VoxelShape OPEN_THRESHOLD_EW = Block.box(4.0, 0.0, 0.0, 12.0, 1.0, 16.0);
    private static final VoxelShape OPEN_JAMB_W = Block.box(0.0, 0.0, 3.0, 3.0, 16.0, 13.0);
    private static final VoxelShape OPEN_JAMB_E = Block.box(13.0, 0.0, 3.0, 16.0, 16.0, 13.0);
    private static final VoxelShape OPEN_JAMB_N = Block.box(3.0, 0.0, 0.0, 13.0, 16.0, 3.0);
    private static final VoxelShape OPEN_JAMB_S = Block.box(3.0, 0.0, 13.0, 13.0, 16.0, 16.0);

    public HeavyBlastDoorBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(PART, Part.BC)
                .setValue(OPEN, false)
                .setValue(LOCKED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PART, OPEN, LOCKED);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockPos origin = ctx.getClickedPos();
        Level level = ctx.getLevel();
        Direction facing = ctx.getHorizontalDirection().getOpposite();
        Direction right = facing.getClockWise();

        for (Part p : Part.values()) {
            BlockPos check = origin.relative(right, p.dx).above(p.dy);
            if (check.getY() >= level.getMaxY() || !level.getBlockState(check).canBeReplaced(ctx)) {
                if (ctx.getPlayer() != null && !level.isClientSide()) {
                    ctx.getPlayer().sendOverlayMessage(
                            Component.translatable("message.modern_engineering.heavy_blast_door.no_space")
                                    .withStyle(ChatFormatting.RED));
                }
                return null;
            }
        }
        return defaultBlockState()
                .setValue(FACING, facing)
                .setValue(PART, Part.BC)
                .setValue(OPEN, false)
                .setValue(LOCKED, false);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (level.isClientSide()) {
            return;
        }
        Direction facing = state.getValue(FACING);
        Direction right = facing.getClockWise();
        for (Part p : Part.values()) {
            if (p == Part.BC) {
                continue;
            }
            BlockPos target = pos.relative(right, p.dx).above(p.dy);
            level.setBlock(target, state.setValue(PART, p), Block.UPDATE_ALL);
        }
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide()) {
            BlockPos master = masterPos(pos, state);
            PartDrops.dropForOtherPart(level, master, pos, state, player);
            Direction right = state.getValue(FACING).getClockWise();
            for (Part p : Part.values()) {
                BlockPos tile = master.relative(right, p.dx).above(p.dy);
                if (!tile.equals(pos) && level.getBlockState(tile).getBlock() == this) {
                    level.setBlock(tile, Blocks.AIR.defaultBlockState(), Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_ALL);
                }
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(PART) == Part.BC ? new BlastDoorBlockEntity(pos, state) : null;
    }

    public static BlockPos masterPos(BlockPos pos, BlockState state) {
        Part p = state.getValue(PART);
        Direction right = state.getValue(FACING).getClockWise();
        return pos.relative(right, -p.dx).below(p.dy);
    }

    public static void syncDoorStates(ServerLevel level, BlockPos masterPos, BlockState masterState,
                                      boolean open, boolean locked) {
        Direction right = masterState.getValue(FACING).getClockWise();
        for (Part p : Part.values()) {
            BlockPos tilePos = masterPos.relative(right, p.dx).above(p.dy);
            BlockState tileState = level.getBlockState(tilePos);
            if (tileState.getBlock() instanceof HeavyBlastDoorBlock) {
                level.setBlock(tilePos, tileState.setValue(OPEN, open).setValue(LOCKED, locked), Block.UPDATE_ALL);
            }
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
        return BlastDoorBlock.handleDoorInteract(level, pos, player);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction f = state.getValue(FACING);
        boolean ew = (f == Direction.EAST || f == Direction.WEST);
        if (!state.getValue(OPEN)) {
            return ew ? CLOSED_EW : CLOSED_NS;
        }
        Part p = state.getValue(PART);
        if (p == Part.MC) {
            return Shapes.empty();
        }
        if (p == Part.BC) {
            return ew ? OPEN_THRESHOLD_EW : OPEN_THRESHOLD_NS;
        }
        if (p == Part.TC) {
            return ew ? OPEN_LINTEL_EW : OPEN_LINTEL_NS;
        }
        boolean isLeftCol = (p.dx < 0);
        // Resolve which outer edge of the 3x3 opening this side jamb hugs
        Direction outward = isLeftCol ? f.getCounterClockWise() : f.getClockWise();
        VoxelShape jamb = switch (outward) {
            case WEST -> OPEN_JAMB_W;
            case EAST -> OPEN_JAMB_E;
            case NORTH -> OPEN_JAMB_N;
            default -> OPEN_JAMB_S;
        };
        if (p.dy == 2) {
            return Shapes.or(jamb, ew ? OPEN_LINTEL_EW : OPEN_LINTEL_NS);
        }
        return jamb;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (state.getValue(OPEN)) {
            Part p = state.getValue(PART);
            if (p == Part.BC || p == Part.MC) {
                return Shapes.empty();
            }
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
