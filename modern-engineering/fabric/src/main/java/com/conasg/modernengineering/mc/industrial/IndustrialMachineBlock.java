package com.conasg.modernengineering.mc.industrial;

import com.conasg.modernengineering.api.CablePortProvider;
import com.conasg.modernengineering.mc.JerrycanItem;
import com.conasg.modernengineering.mc.ModernEngineeringTools;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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

import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Supplier;

/**
 * Shared directional + {@code LIT} block for all FE-powered industrial processing machines across
 * Modern Engineering (Ore Crusher, Chemical Mixer, Induction Smelter, Fuel Refinery) and downstream mods
 * (e.g. Modern Warfare's Gas Centrifuge).
 */
public final class IndustrialMachineBlock extends Block implements EntityBlock, CablePortProvider {

    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    private final Supplier<BlockEntityType<? extends AbstractProcessorBlockEntity>> beType;
    private final BiFunction<BlockPos, BlockState, AbstractProcessorBlockEntity> factory;

    public IndustrialMachineBlock(
            Properties properties,
            Supplier<BlockEntityType<? extends AbstractProcessorBlockEntity>> beType,
            BiFunction<BlockPos, BlockState, AbstractProcessorBlockEntity> factory) {
        super(properties);
        this.beType = beType;
        this.factory = factory;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(LIT, false));
    }

    @Override
    public List<CablePort> cablePorts(BlockState state) {
        return CablePortProvider.dualMachinePorts(state.getValue(FACING));
    }

    @Override
    public boolean blocksFace(BlockState state, Direction clickedFace) {
        return clickedFace == state.getValue(FACING);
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
        return factory.apply(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide() || type != beType.get()) {
            return null;
        }
        return (lvl, p, st, be) -> {
            if (lvl instanceof ServerLevel sl && be instanceof AbstractProcessorBlockEntity proc) {
                proc.tickServer(sl, st);
            }
        };
    }

    @Override
    protected InteractionResult useItemOn(
            ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (ModernEngineeringTools.isHoldingWiringTool(player)) {
            return InteractionResult.PASS;
        }
        if (!(level.getBlockEntity(pos) instanceof AbstractProcessorBlockEntity machine)) {
            return InteractionResult.PASS;
        }
        // Quick-fill: Water Bucket fills Chemical Mixer's water tank directly without opening GUI
        if (machine instanceof MixerBlockEntity mixer && stack.is(Items.WATER_BUCKET)) {
            if (!level.isClientSide()) {
                if (mixer.addWater(1_000)) {
                    if (!player.getAbilities().instabuild) {
                        player.setItemInHand(hand, new ItemStack(Items.BUCKET));
                    }
                    level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.75f, 1.0f);
                    player.sendOverlayMessage(mixer.statusLine());
                } else {
                    player.sendOverlayMessage(Component.literal("[Mixer] Water tank full (4000/4000 mB)."));
                }
            }
            return InteractionResult.SUCCESS;
        }
        if (machine instanceof RefineryBlockEntity refinery && JerrycanItem.space(stack) > 0) {
            if (!level.isClientSide()) {
                player.sendOverlayMessage(refinery.fillByHand(stack));
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (ModernEngineeringTools.isHoldingWiringTool(player)) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof AbstractProcessorBlockEntity machine) {
            if (player.isShiftKeyDown()) {
                player.sendOverlayMessage(machine.statusLine());
            } else if (player instanceof ServerPlayer serverPlayer) {
                serverPlayer.openMenu(machine);
            }
        }
        return InteractionResult.SUCCESS;
    }
}
