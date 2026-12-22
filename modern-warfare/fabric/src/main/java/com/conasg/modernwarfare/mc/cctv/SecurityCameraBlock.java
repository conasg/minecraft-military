package com.conasg.modernwarfare.mc.cctv;

import com.conasg.modernengineering.api.CablePortProvider;
import com.conasg.modernengineering.core.Vec3d;
import com.conasg.modernengineering.mc.ModernEngineeringTools;
import com.conasg.modernwarfare.mc.BlockEntityTickers;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.team.TeamManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * A camera on a bracket, fixed to any side of anything solid. {@code FACING} points away from what it is
 * fixed to; which way the lens looks belongs to the block entity.
 */
public class SecurityCameraBlock extends Block implements EntityBlock, CablePortProvider {

    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;

    private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);

    static {
        VoxelShape head = box(4, 5, 4, 12, 11, 12);
        SHAPES.put(Direction.UP, Shapes.or(head, box(5, 0, 5, 11, 5, 11)));
        SHAPES.put(Direction.DOWN, Shapes.or(head, box(5, 11, 5, 11, 16, 11)));
        SHAPES.put(Direction.NORTH, Shapes.or(head, box(5, 5, 12, 11, 11, 16)));
        SHAPES.put(Direction.SOUTH, Shapes.or(head, box(5, 5, 0, 11, 11, 4)));
        SHAPES.put(Direction.WEST, Shapes.or(head, box(12, 5, 5, 16, 11, 11)));
        SHAPES.put(Direction.EAST, Shapes.or(head, box(0, 5, 5, 4, 11, 11)));
    }

    public SecurityCameraBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.UP));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getClickedFace());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockPos support = pos.relative(state.getValue(FACING).getOpposite());
        return !level.getBlockState(support).getCollisionShape(level, support).isEmpty();
    }

    /** One socket on each side of the bracket's foot, so a cable never hangs in front of the lens. */
    @Override
    public List<CablePort> cablePorts(BlockState state) {
        Direction out = state.getValue(FACING);
        return Direction.stream().filter(side -> side.getAxis() != out.getAxis()).map(side -> new CablePort(
                new Vec3d(0.5 - out.getStepX() * 0.45 + side.getStepX() * 0.19,
                        0.5 - out.getStepY() * 0.45 + side.getStepY() * 0.19,
                        0.5 - out.getStepZ() * 0.45 + side.getStepZ() * 0.19), side, null)).toList();
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SecurityCameraBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        return BlockEntityTickers.createServer(level, type, ModernWarfareRegistries.SECURITY_CAMERA_BE,
                SecurityCameraBlockEntity::serverTick);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer,
                            ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide() || !(level.getBlockEntity(pos) instanceof SecurityCameraBlockEntity camera)) {
            return;
        }
        Direction out = state.getValue(FACING);
        if (out.getAxis().isHorizontal()) {
            camera.aim(out.toYRot(), 15f);
        } else {
            camera.aim(placer != null ? placer.getYRot() : 0f, out == Direction.DOWN ? 25f : 5f);
        }
        Component named = stack.get(DataComponents.CUSTOM_NAME);
        if (placer instanceof ServerPlayer player) {
            camera.setTeamId(TeamManager.teamIdOf(player));
        }
        camera.nameNew(named != null ? named.getString() : "");
        if (named == null && placer instanceof ServerPlayer player) {
            CctvNetwork.openNaming(player, camera);
        }
    }

    @Override
    protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player,
                                          InteractionHand hand, BlockHitResult hit) {
        if (!held.is(ModernWarfareRegistries.MOD_THERMAL_OPTICS)) {
            return super.useItemOn(held, state, level, pos, player, hand, hit);
        }
        if (level.getBlockEntity(pos) instanceof SecurityCameraBlockEntity camera && !level.isClientSide()) {
            boolean fitted = camera.fitThermal();
            if (fitted) {
                held.consume(1, player);
            }
            player.sendOverlayMessage(Component.translatable(fitted
                    ? "message.modern_warfare.camera.thermal_installed"
                    : "message.modern_warfare.camera.thermal_already_installed"));
        }
        return InteractionResult.SUCCESS;
    }

    /** Opens the naming box, or with the sneak key held takes the thermal module back out. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (ModernEngineeringTools.isHoldingWiringTool(player)) {
            return InteractionResult.PASS;
        }
        if (player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof SecurityCameraBlockEntity camera) {
            ItemStack module = player.isSecondaryUseActive() ? camera.removeThermal() : ItemStack.EMPTY;
            if (module.isEmpty()) {
                CctvNetwork.openNaming(serverPlayer, camera);
            } else {
                if (!player.getInventory().add(module)) {
                    popResource(level, pos, module);
                }
            }
        }
        return InteractionResult.SUCCESS;
    }
}
