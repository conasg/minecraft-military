package com.conasg.modernwarfare.mc.survey;

import com.conasg.modernengineering.api.CablePortProvider;
import com.conasg.modernengineering.core.Vec3d;
import com.conasg.modernengineering.mc.ModernEngineeringRegistries;
import com.conasg.modernengineering.mc.ModernEngineeringTools;
import com.conasg.modernwarfare.mc.BlockEntityTickers;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.wiring.WiredDirectionalEntityBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Where a drone stands, fills its tank and comes back to. Cable it to a Recon Drone Monitor. It is two blocks square, and
 * each of the four is one of these. The one furthest north and west does all the work. Laid in a hole of its own size it
 * lies level with the ground, and otherwise on top of it as a thin plate.
 */
public class LandingPadBlock extends WiredDirectionalEntityBlock implements CablePortProvider {

    public static final BooleanProperty EAST = BlockStateProperties.EAST;
    public static final BooleanProperty SOUTH = BlockStateProperties.SOUTH;
    /** Whether its top is level with the ground around it. */
    public static final BooleanProperty SUNK = BooleanProperty.create("sunk");

    private static final double THIN = 2.0 / 16;
    private static final VoxelShape PLATE = box(0, 0, 0, 16, 2, 16);
    /** Of the eight blocks around it, so many have to be as high as it is. A corner or a doorway may be open. */
    private static final int WALLED_IN = 6;

    public LandingPadBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(EAST, false).setValue(SOUTH, false).setValue(SUNK, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(EAST, SOUTH, SUNK);
    }

    // --- Four blocks as one --------------------------------------------------------------------

    static BlockPos master(BlockPos pos, BlockState state) {
        return pos.offset(state.getValue(EAST) ? -1 : 0, 0, state.getValue(SOUTH) ? -1 : 0);
    }

    private static List<BlockPos> parts(BlockPos master) {
        return List.of(master, master.east(), master.south(), master.south().east());
    }

    /** The middle of the whole pad, where a drone stands. */
    public static Vec3 middle(BlockPos master, BlockState state) {
        return new Vec3(master.getX() + 1, master.getY() + (state.getValue(SUNK) ? 1 : THIN), master.getZ() + 1);
    }

    /** It spreads toward the side of the block that was clicked, or whichever way there is room. */
    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos at = context.getClickedPos();
        Level level = context.getLevel();
        Vec3 click = context.getClickLocation();
        int x = click.x - at.getX() < 0.5 ? 1 : 0;
        int z = click.z - at.getZ() < 0.5 ? 1 : 0;
        BlockState state = super.getStateForPlacement(context);
        for (int i = 0; i < 4 && state != null; i++) {
            state = state.setValue(EAST, (x ^ (i & 1)) == 1).setValue(SOUTH, (z ^ (i >> 1)) == 1);
            BlockPos master = master(at, state);
            if (parts(master).stream().allMatch(p -> level.getBlockState(p).canBeReplaced(context) && level.getWorldBorder().isWithinBounds(p))) {
                return state.setValue(SUNK, isWalledIn(level, master));
            }
        }
        return null;
    }

    private static boolean isWalledIn(Level level, BlockPos master) {
        int walls = 0;
        for (int i = 0; i < 2; i++) {
            for (BlockPos p : List.of(master.offset(i, 0, -1), master.offset(i, 0, 2), master.offset(-1, 0, i), master.offset(2, 0, i))) {
                walls += level.getBlockState(p).isFaceSturdy(level, p, Direction.UP) ? 1 : 0;
            }
        }
        return walls >= WALLED_IN;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        BlockPos master = master(pos, state);
        if (!level.isClientSide()) {
            for (BlockPos p : parts(master)) {
                if (!p.equals(pos)) {
                    level.setBlockAndUpdate(p, state.setValue(EAST, p.getX() > master.getX()).setValue(SOUTH, p.getZ() > master.getZ()));
                }
            }
        }
        super.setPlacedBy(level, master, level.getBlockState(master), placer, stack);
    }

    /** With one part gone the others go too. Only the one that was broken leaves anything behind. */
    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
        BlockPos master = master(pos, state);
        for (BlockPos p : parts(master)) {
            BlockState other = level.getBlockState(p);
            if (!p.equals(pos) && other.is(this) && master(p, other).equals(master)) {
                level.removeBlock(p, false);
            }
        }
    }

    @Nullable
    private static LandingPadBlockEntity pad(Level level, BlockPos pos, BlockState state) {
        return level.getBlockEntity(master(pos, state)) instanceof LandingPadBlockEntity pad ? pad : null;
    }

    // --- The rest ------------------------------------------------------------------------------

    @Override
    public List<CablePort> cablePorts(BlockState state) {
        List<CablePort> ports = new ArrayList<>();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (side == (state.getValue(EAST) ? Direction.WEST : Direction.EAST) || side == (state.getValue(SOUTH) ? Direction.NORTH : Direction.SOUTH)) {
                continue; // the rest of the pad is there
            }
            // Level with the ground, a cable comes in over the edge
            ports.add(state.getValue(SUNK) ? new CablePort(new Vec3d(0.5 + side.getStepX() * 0.44, 1, 0.5 + side.getStepZ() * 0.44), Direction.UP, null)
                    : new CablePort(new Vec3d(0.5 + side.getStepX() * 0.5, 0.06, 0.5 + side.getStepZ() * 0.5), side, null));
        }
        return ports;
    }

    @Override
    public boolean blocksFace(BlockState state, Direction clickedFace) {
        return clickedFace == Direction.UP && !state.getValue(SUNK);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(SUNK) ? Shapes.block() : PLATE;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LandingPadBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return state.getValue(EAST) || state.getValue(SOUTH) ? null : BlockEntityTickers.createServer(level, type, ModernWarfareRegistries.LANDING_PAD_BE,
                (l, pos, s, pad) -> pad.tick((ServerLevel) l));
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                          InteractionHand hand, BlockHitResult hit) {
        if (ModernEngineeringTools.isHoldingWiringTool(player)) {
            return InteractionResult.PASS;
        }
        if (stack.is(ModernEngineeringRegistries.JERRYCAN)) {
            if (level instanceof ServerLevel server) {
                LandingPadBlockEntity pad = pad(level, pos, state);
                if (pad != null) {
                    pad.pour(server, player, stack);
                }
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        LandingPadBlockEntity pad = level.isClientSide() ? null : pad(level, pos, state);
        if (pad != null) {
            pad.tell(player);
        }
        return InteractionResult.SUCCESS;
    }
}
