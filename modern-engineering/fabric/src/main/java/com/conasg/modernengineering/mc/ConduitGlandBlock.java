package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.core.BlockCoord;
import com.conasg.modernengineering.core.CableType;
import com.conasg.modernengineering.core.Vec3d;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Straight-through bunker wall / floor pass-through bulkhead with dedicated Power and Data ports
 * on both opposing faces, 4-way in-plane port rotation ({@link #ROTATION} = 0..3), and live
 * Red/Green indicator LEDs showing whether the <em>far side</em> of the gland (or thick-wall stack)
 * has an intact connected cable.
 */
public final class ConduitGlandBlock extends Block {

    public static final int MAX_STACK_DEPTH = 16;

    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.AXIS;
    /** 4-way 90° spin of the Power & Data ports on the gland's port faces (0, 1, 2, 3). */
    public static final IntegerProperty ROTATION = IntegerProperty.create("rotation", 0, 3);
    public static final BooleanProperty POS_POWER_LED = BooleanProperty.create("pos_power_led");
    public static final BooleanProperty POS_DATA_LED = BooleanProperty.create("pos_data_led");
    public static final BooleanProperty NEG_POWER_LED = BooleanProperty.create("neg_power_led");
    public static final BooleanProperty NEG_DATA_LED = BooleanProperty.create("neg_data_led");

    public ConduitGlandBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(AXIS, Direction.Axis.Z)
                .setValue(ROTATION, 0)
                .setValue(POS_POWER_LED, false)
                .setValue(POS_DATA_LED, false)
                .setValue(NEG_POWER_LED, false)
                .setValue(NEG_DATA_LED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AXIS, ROTATION, POS_POWER_LED, POS_DATA_LED, NEG_POWER_LED, NEG_DATA_LED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction.Axis axis = context.isSecondaryUseActive()
                ? context.getClickedFace().getAxis()
                : context.getNearestLookingDirection().getAxis();
        int rot = 0;
        if (axis == Direction.Axis.Y) {
            // Orient Power/Data side-by-side in front of the player when placing in a floor/shaft
            rot = switch (context.getHorizontalDirection()) {
                case NORTH -> 0;
                case EAST -> 1;
                case SOUTH -> 2;
                case WEST -> 3;
                default -> 0;
            };
        }
        return defaultBlockState().setValue(AXIS, axis).setValue(ROTATION, rot);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hitResult) {
        if (!player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide()) {
            int nextRot = (state.getValue(ROTATION) + 1) & 3;
            level.setBlock(pos, state.setValue(ROTATION, nextRot), 3);
            level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.45f, 1.45f);
        }
        return InteractionResult.SUCCESS;
    }

    public static Direction positiveDirection(Direction.Axis axis) {
        return switch (axis) {
            case X -> Direction.EAST;
            case Y -> Direction.UP;
            case Z -> Direction.SOUTH;
        };
    }

    public static Direction negativeDirection(Direction.Axis axis) {
        return positiveDirection(axis).getOpposite();
    }

    /**
     * Returns the exact world-space attachment point for Power, Data, or Combined cables on an
     * axial face of this gland, respecting {@link #ROTATION} (0..3).
     */
    @Nullable
    public static Vec3d attachmentPoint(BlockPos pos, BlockState state, Direction face, CableType cableType) {
        Direction.Axis axis = state.getValue(AXIS);
        if (face.getAxis() != axis) {
            return null;
        }
        int rot = state.getValue(ROTATION);
        double cableRadius = cableType.spec().radius();
        double depth = (face.getAxisDirection() == Direction.AxisDirection.POSITIVE)
                ? (1.0 + cableRadius + 0.015)
                : -(cableRadius + 0.015);

        // Compute in-plane (u, v) in [0..1]^2 matching the exact multipart model elements
        double u;
        double v;
        if (cableType == CableType.COMBINED) {
            u = 0.5;
            v = 0.5;
        } else {
            boolean isPower = (cableType == CableType.POWER);
            double a = isPower ? (4.0 / 16.0) : (12.0 / 16.0);
            double b = isPower ? (12.0 / 16.0) : (4.0 / 16.0);
            if (axis == Direction.Axis.Y) {
                // In-plane (x, z)
                switch (rot) {
                    case 0 -> { u = a; v = 0.5; }
                    case 1 -> { u = 0.5; v = a; }
                    case 2 -> { u = b; v = 0.5; }
                    default -> { u = 0.5; v = b; }
                }
            } else {
                // In-plane (horiz, y)
                switch (rot) {
                    case 0 -> { u = a; v = 0.5; }
                    case 1 -> { u = 0.5; v = b; } // Power top (12/16), Data bottom (4/16)
                    case 2 -> { u = b; v = 0.5; }
                    default -> { u = 0.5; v = a; } // Power bottom (4/16), Data top (12/16)
                }
            }
        }

        return switch (axis) {
            case Z -> new Vec3d(pos.getX() + u, pos.getY() + v, pos.getZ() + depth);
            case X -> new Vec3d(pos.getX() + depth, pos.getY() + v, pos.getZ() + u);
            case Y -> new Vec3d(pos.getX() + u, pos.getY() + depth, pos.getZ() + v);
        };
    }

    /**
     * Walks contiguous {@link ConduitGlandBlock}s sharing the same {@link #AXIS} to support
     * thick multi-block concrete walls. Element 0 is the {@code -axis} end, last element is {@code +axis}.
     */
    public static List<BlockPos> findChain(Level level, BlockPos origin) {
        BlockState startState = level.getBlockState(origin);
        if (!(startState.getBlock() instanceof ConduitGlandBlock)) {
            return List.of();
        }
        Direction.Axis axis = startState.getValue(AXIS);
        Direction neg = negativeDirection(axis);
        Direction pos = positiveDirection(axis);

        BlockPos negEnd = origin;
        for (int i = 0; i < MAX_STACK_DEPTH; i++) {
            BlockPos next = negEnd.relative(neg);
            if (!level.hasChunkAt(next)) {
                break;
            }
            BlockState s = level.getBlockState(next);
            if (s.getBlock() instanceof ConduitGlandBlock && s.getValue(AXIS) == axis) {
                negEnd = next;
            } else {
                break;
            }
        }

        List<BlockPos> chain = new ArrayList<>();
        BlockPos cur = negEnd;
        for (int i = 0; i < MAX_STACK_DEPTH * 2; i++) {
            if (!level.hasChunkAt(cur)) {
                break;
            }
            BlockState s = level.getBlockState(cur);
            if (s.getBlock() instanceof ConduitGlandBlock && s.getValue(AXIS) == axis) {
                chain.add(cur);
                cur = cur.relative(pos);
            } else {
                break;
            }
        }
        return chain;
    }

    public static List<BlockCoord> findChainCoords(Level level, BlockPos origin) {
        List<BlockPos> positions = findChain(level, origin);
        if (positions.isEmpty()) {
            return List.of();
        }
        List<BlockCoord> coords = new ArrayList<>(positions.size());
        for (BlockPos p : positions) {
            coords.add(new BlockCoord(p.getX(), p.getY(), p.getZ()));
        }
        return coords;
    }
}
