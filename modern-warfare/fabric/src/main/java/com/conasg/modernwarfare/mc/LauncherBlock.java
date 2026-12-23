package com.conasg.modernwarfare.mc;

import com.conasg.modernwarfare.mc.inventory.WarfareMagazine;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.util.StringRepresentable;
import com.conasg.modernwarfare.mc.launch.LaunchTubeBlock;
import com.conasg.modernengineering.api.DimensionInterference;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public class LauncherBlock extends LaunchTubeBlock {

    /** What shows in the bore. */
    public enum Round implements StringRepresentable {
        EMPTY("empty"), CRUISE("cruise"), DRONE("drone");

        private final String id;

        Round(String id) {
            this.id = id;
        }

        @Override
        public String getSerializedName() {
            return id;
        }
    }

    public static final EnumProperty<Round> ROUND = EnumProperty.create("round", Round.class);

    public LauncherBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(ROUND);
    }

    @Override
    protected BlockState showing(BlockState state, WarfareMagazine magazine) {
        ItemStack round = magazine.getItem(0);
        return state.setValue(ROUND, round.isEmpty() ? Round.EMPTY
                : round.getItem() instanceof OwaDroneItem ? Round.DRONE : Round.CRUISE);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        return level.isClientSide() ? null : (at, pos, now, entity) -> {
            if (entity instanceof LauncherBlockEntity tube) {
                LauncherBlockEntity.serverTick(at, pos, now, tube);
            }
        };
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LauncherBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (com.conasg.modernengineering.mc.ModernEngineeringTools.isHoldingWiringTool(player)) {
            return InteractionResult.PASS;
        }
        // Programme this tube's IFF code: its missiles squawk it, so friendly radars hold fire.
        if (stack.getItem() instanceof TransponderItem
                && level.getBlockEntity(pos) instanceof LauncherBlockEntity tube) {
            return TransponderItem.program(stack, player, level,
                    Component.translatable("control.modern_warfare.launch_tube"), tube::setIffCode);
        }
        // Upload a designated target to this tube (for standalone redstone firing without a console).
        if (stack.getItem() instanceof DesignatorItem
                && level.getBlockEntity(pos) instanceof LauncherBlockEntity tube) {
            if (DimensionInterference.isScrambled(level)) {
                if (!level.isClientSide()) {
                    player.sendOverlayMessage(DimensionInterference.scrambledMessage(level, "LAUNCHER"));
                }
                return InteractionResult.FAIL;
            }
            BlockPos target = stack.get(ModernWarfareRegistries.DESIGNATED_TARGET);
            if (target != null) {
                if (!level.isClientSide()) {
                    tube.setTarget(target);
                    player.sendOverlayMessage(Component.translatable(
                            "message.modern_warfare.launcher.locked", target.toShortString()));
                }
                return InteractionResult.SUCCESS;
            }
        }
        if (stack.getItem() instanceof CruiseMissileItem
                && level.getBlockEntity(pos) instanceof LauncherBlockEntity be) {
            if (!level.isClientSide()) {
                if (!be.acceptsRound(stack)) {
                    player.sendOverlayMessage(Component.translatable("message.modern_warfare.launcher.wrong_round"));
                } else {
                    ItemStack leftover = be.getItemHandler().insertItem(0, stack.copyWithCount(1), false);
                    if (leftover.isEmpty()) {
                        if (!player.getAbilities().instabuild) {
                            stack.shrink(1);
                        }
                        player.sendOverlayMessage(Component.translatable("message.modern_warfare.launcher.loaded"));
                    } else {
                        player.sendOverlayMessage(Component.translatable(
                                "message.modern_warfare.launcher.already_loaded"));
                    }
                }
            }
            return InteractionResult.SUCCESS;
        }
        return super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof LauncherBlockEntity be) {
            if (player.isShiftKeyDown()) {
                if (DimensionInterference.isScrambled(level)) {
                    player.sendOverlayMessage(DimensionInterference.scrambledMessage(level, "LAUNCHER"));
                    return InteractionResult.FAIL;
                }
                // Sneak: standalone designate-by-looking (for redstone firing without a console).
                BlockHitResult look = raytraceFromEyes(level, player, 256.0);
                if (look.getType() == HitResult.Type.BLOCK) {
                    BlockPos target = look.getBlockPos();
                    be.setTarget(target);
                    player.sendOverlayMessage(Component.translatable(
                            "message.modern_warfare.launcher.locked", target.toShortString()));
                } else {
                    player.sendOverlayMessage(Component.translatable("message.modern_warfare.target.no_los"));
                }
            } else {
                serverPlayer.openMenu(be);
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor,
                                   @Nullable Orientation orientation, boolean movedByPiston) {
        if (level.isClientSide() || !(level.getBlockEntity(pos) instanceof LauncherBlockEntity be)) {
            return;
        }
        boolean powered = level.hasNeighborSignal(pos);
        if (powered && !be.wasPowered()) {
            be.fireAt(be.getTarget());
        }
        be.setWasPowered(powered);
    }

    private static BlockHitResult raytraceFromEyes(Level level, Player player, double distance) {
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getLookAngle().scale(distance));
        return level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
    }
}
