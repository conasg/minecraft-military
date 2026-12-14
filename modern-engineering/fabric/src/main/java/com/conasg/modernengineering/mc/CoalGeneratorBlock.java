package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.api.CablePortProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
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
import org.jetbrains.annotations.Nullable;

/**
 * Coal-fired field generator owned by Modern Engineering: burns furnace fuel (+40 E/t) and
 * supplies Team Reborn Energy across Power &amp; Combined cables while reporting live Power &amp;
 * Data telemetry to monitors.
 */
public final class CoalGeneratorBlock extends Block implements EntityBlock, CablePortProvider {

    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    @Override
    public java.util.List<CablePort> cablePorts(BlockState state) {
        return CablePortProvider.dualMachinePorts(state.getValue(FACING));
    }

    @Override
    public boolean blocksFace(BlockState state, Direction clickedFace) {
        return clickedFace == state.getValue(FACING);
    }

    public CoalGeneratorBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(LIT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CoalGeneratorBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        if (level.isClientSide() || type != ModernEngineeringRegistries.COAL_GENERATOR_BE) {
            return null;
        }
        return (lvl, p, st, be) -> CoalGeneratorBlockEntity.serverTick(lvl, p, st, (CoalGeneratorBlockEntity) be);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if (ModernEngineeringTools.isHoldingWiringTool(player)) {
            return InteractionResult.PASS;
        }
        if (stack.has(DataComponents.COOKING_FUEL)
                && level.getBlockEntity(pos) instanceof CoalGeneratorBlockEntity gen) {
            if (!level.isClientSide()) {
                int taken = insertFuel(gen, stack);
                if (taken > 0) {
                    if (!player.getAbilities().instabuild) {
                        stack.shrink(taken);
                    }
                    player.sendOverlayMessage(Component.translatable(
                            "message.modern_engineering.generator.fuel_loaded", taken));
                } else {
                    player.sendOverlayMessage(Component.translatable(
                            "message.modern_engineering.generator.firebox_full"));
                }
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    private static int insertFuel(CoalGeneratorBlockEntity gen, ItemStack stack) {
        ItemStack existing = gen.fuelContainer().getItem(0);
        if (existing.isEmpty()) {
            int moved = Math.min(stack.getCount(), stack.getMaxStackSize());
            gen.fuelContainer().setItem(0, stack.copyWithCount(moved));
            return moved;
        }
        if (ItemStack.isSameItemSameComponents(existing, stack)) {
            int space = existing.getMaxStackSize() - existing.getCount();
            int moved = Math.min(stack.getCount(), space);
            if (moved > 0) {
                existing.grow(moved);
                gen.fuelContainer().setChanged();
            }
            return moved;
        }
        return 0;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (ModernEngineeringTools.isHoldingWiringTool(player)) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof CoalGeneratorBlockEntity gen) {
            if (player.isShiftKeyDown()) {
                Component stateText = Component.translatable(gen.isEmpDisabled()
                        ? "status.modern_engineering.generator.emp"
                        : (!gen.isEnabled() ? "status.modern_engineering.generator.off"
                        : (gen.isBurning() ? "status.modern_engineering.generator.burning" : "status.modern_engineering.generator.idle")));
                player.sendOverlayMessage(Component.translatable("message.modern_engineering.generator.status",
                        stateText, gen.energyStored(), gen.burnTicksLeft() / 20));
            } else if (player instanceof ServerPlayer serverPlayer) {
                serverPlayer.openMenu(gen);
            }
        }
        return InteractionResult.SUCCESS;
    }
}
