package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.core.BlockCoord;
import com.conasg.modernengineering.core.CableDomain;
import com.conasg.modernengineering.core.CableState;
import com.conasg.modernengineering.core.CircuitGraph;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.HashSet;
import java.util.Set;

/**
 * Wall-mounted industrial room Light &amp; Blast Door Switch.
 * <ul>
 *   <li>Acts as a clean in-line power switch for daisy-chained Electric Lights (0 E/t when OFF).</li>
 *   <li>When wired to an unlocked Blast Door (1x2 or 3x3), authorizes remote open/close control
 *       even after the Blast Door is later sealed with a PIN.</li>
 * </ul>
 */
public final class LightSwitchBlock extends Block {

    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty ON = BlockStateProperties.POWERED;

    private static final VoxelShape NORTH_SHAPE = Block.box(5.0, 4.0, 14.0, 11.0, 12.0, 16.0);
    private static final VoxelShape SOUTH_SHAPE = Block.box(5.0, 4.0, 0.0, 11.0, 12.0, 2.0);
    private static final VoxelShape WEST_SHAPE = Block.box(14.0, 4.0, 5.0, 16.0, 12.0, 11.0);
    private static final VoxelShape EAST_SHAPE = Block.box(0.0, 4.0, 5.0, 2.0, 12.0, 11.0);

    public LightSwitchBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(ON, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, ON);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction clicked = ctx.getClickedFace();
        Direction facing = clicked.getAxis().isHorizontal()
                ? clicked
                : ctx.getHorizontalDirection().getOpposite();
        return defaultBlockState().setValue(FACING, facing).setValue(ON, false);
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
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (!(level instanceof ServerLevel serverLevel)) {
            return InteractionResult.PASS;
        }

        boolean nextOn = !state.getValue(ON);
        serverLevel.setBlock(pos, state.setValue(ON, nextOn), Block.UPDATE_ALL);
        serverLevel.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.55f, nextOn ? 1.35f : 0.9f);

        // Operate any connected authorized Blast Doors
        triggerConnectedBlastDoors(serverLevel, pos, nextOn, player);
        return InteractionResult.SUCCESS;
    }

    private static void triggerConnectedBlastDoors(ServerLevel level, BlockPos switchPos, boolean nextOn, Player player) {
        CableWorldManager manager = CableWorldManager.get(level);
        var cables = manager.allCables();
        if (cables.isEmpty()) {
            return;
        }
        CircuitGraph.TraceResult trace = CircuitGraph.traceFromBlock(
                new BlockCoord(switchPos.getX(), switchPos.getY(), switchPos.getZ()),
                CableDomain.DATA, cables, new LevelTopologyContext(level, false));

        Set<BlockPos> handledMasters = new HashSet<>();
        boolean deniedAny = false;
        for (BlockCoord c : trace.anchorBlocks()) {
            BlockPos bp = new BlockPos(c.x(), c.y(), c.z());
            BlastDoorBlockEntity door = BlastDoorBlockEntity.findMaster(level, bp);
            if (door == null || !handledMasters.add(door.getBlockPos())) {
                continue;
            }
            if (door.isSwitchAuthorized(level, switchPos)) {
                door.setOpen(level, nextOn);
            } else {
                deniedAny = true;
            }
        }
        if (deniedAny && player != null) {
            level.playSound(null, switchPos, SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.BLOCKS, 0.6f, 0.6f);
            player.sendOverlayMessage(Component.translatable("message.modern_engineering.blast_door.switch_denied")
                    .withStyle(ChatFormatting.RED));
        }
    }

    /**
     * Validates a new wire/cable connection between {@code posA} and {@code posB}:
     * blocks wiring onto a PIN-locked closed Blast Door, and authorizes any connected Wall Switch
     * when wired while the Blast Door is unlocked or open.
     *
     * @return {@code true} if wiring is permitted; {@code false} if rejected due to door lock.
     */
    public static boolean validateAndAuthorizeDoorLink(ServerLevel level, BlockPos posA, BlockPos posB, Player player) {
        BlastDoorBlockEntity doorA = BlastDoorBlockEntity.findMaster(level, posA);
        BlastDoorBlockEntity doorB = BlastDoorBlockEntity.findMaster(level, posB);
        if ((doorA != null && doorA.isLockedForWiring()) || (doorB != null && doorB.isLockedForWiring())) {
            rejectLockedWiring(level, posB, player);
            return false;
        }
        // Also guard against indirectly wiring a new Wall Switch into a circuit already attached to a locked door
        boolean switchA = level.getBlockState(posA).getBlock() instanceof LightSwitchBlock;
        boolean switchB = level.getBlockState(posB).getBlock() instanceof LightSwitchBlock;
        if (switchA && doorB == null && !checkIndirectDoors(level, posB, posA, player)) {
            return false;
        }
        if (switchB && doorA == null && !checkIndirectDoors(level, posA, posB, player)) {
            return false;
        }
        // Door is open or unlocked -> authorize any directly linked or upstream Wall Switch!
        authorizeIfSwitch(level, doorA, posB, player);
        authorizeIfSwitch(level, doorB, posA, player);
        return true;
    }

    private static boolean checkIndirectDoors(ServerLevel level, BlockPos relayPos, BlockPos switchPos, Player player) {
        CableWorldManager manager = CableWorldManager.get(level);
        var cables = manager.allCables();
        if (cables.isEmpty()) {
            return true;
        }
        CircuitGraph.TraceResult trace = CircuitGraph.traceFromBlock(
                new BlockCoord(relayPos.getX(), relayPos.getY(), relayPos.getZ()),
                CableDomain.DATA, cables, new LevelTopologyContext(level, false));
        Set<BlockPos> seen = new HashSet<>();
        boolean authorizedAny = false;
        for (BlockCoord c : trace.anchorBlocks()) {
            BlastDoorBlockEntity door = BlastDoorBlockEntity.findMaster(level, new BlockPos(c.x(), c.y(), c.z()));
            if (door == null || !seen.add(door.getBlockPos())) {
                continue;
            }
            if (door.isLockedForWiring()) {
                rejectLockedWiring(level, switchPos, player);
                return false;
            }
            authorizedAny |= door.authorizeSwitch(switchPos);
        }
        if (authorizedAny && player != null) {
            player.sendOverlayMessage(Component.translatable("message.modern_engineering.blast_door.switch_paired")
                    .withStyle(ChatFormatting.GREEN));
        }
        return true;
    }

    private static void rejectLockedWiring(ServerLevel level, BlockPos soundPos, Player player) {
        if (player != null) {
            level.playSound(null, soundPos, SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.BLOCKS, 0.7f, 0.55f);
            player.sendOverlayMessage(Component.translatable("message.modern_engineering.blast_door.locked_wiring")
                    .withStyle(ChatFormatting.RED));
        }
    }

    private static void authorizeIfSwitch(ServerLevel level, BlastDoorBlockEntity door, BlockPos otherEnd, Player player) {
        if (door == null) {
            return;
        }
        boolean authorizedAny = false;
        if (level.getBlockState(otherEnd).getBlock() instanceof LightSwitchBlock) {
            authorizedAny |= door.authorizeSwitch(otherEnd);
        }
        // Also authorize any Wall Switches already connected to otherEnd along the wire chain
        CableWorldManager manager = CableWorldManager.get(level);
        var cables = manager.allCables();
        if (!cables.isEmpty()) {
            CircuitGraph.TraceResult trace = CircuitGraph.traceFromBlock(
                    new BlockCoord(otherEnd.getX(), otherEnd.getY(), otherEnd.getZ()),
                    CableDomain.DATA, cables, new LevelTopologyContext(level, false));
            for (BlockCoord c : trace.anchorBlocks()) {
                BlockPos bp = new BlockPos(c.x(), c.y(), c.z());
                if (level.getBlockState(bp).getBlock() instanceof LightSwitchBlock) {
                    authorizedAny |= door.authorizeSwitch(bp);
                }
            }
        }
        if (authorizedAny && player != null) {
            player.sendOverlayMessage(Component.translatable("message.modern_engineering.blast_door.switch_paired")
                    .withStyle(ChatFormatting.GREEN));
        }
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACING)) {
            case SOUTH -> SOUTH_SHAPE;
            case WEST -> WEST_SHAPE;
            case EAST -> EAST_SHAPE;
            default -> NORTH_SHAPE;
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
