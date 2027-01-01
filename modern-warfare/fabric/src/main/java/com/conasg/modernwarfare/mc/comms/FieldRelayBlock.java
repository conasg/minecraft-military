package com.conasg.modernwarfare.mc.comms;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.core.comms.SolarBatteryCell;
import com.conasg.modernwarfare.mc.BlockEntityTickers;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.TransponderItem;
import com.conasg.modernwarfare.mc.team.TeamManager;
import com.conasg.modernwarfare.mc.wiring.WiredEntityBlock;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Portable tactical VHF/UHF radio &amp; UAV relay tripod mast with built-in solar-charged battery.
 * Preserves battery charge when broken and picked back up.
 */
public class FieldRelayBlock extends WiredEntityBlock {

    private static final VoxelShape SHAPE = Shapes.or(
            Block.box(3, 0, 3, 13, 6, 13),
            Block.box(6.5, 6, 6.5, 9.5, 16, 9.5));

    public FieldRelayBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new FieldRelayBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        return BlockEntityTickers.createServer(
                level, type, ModernWarfareRegistries.FIELD_RELAY_BE, FieldRelayBlockEntity::serverTick);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof FieldRelayBlockEntity relay) {
            Double saved = stack.get(ModernWarfareRegistries.FIELD_BATTERY_CHARGE);
            if (saved != null) {
                relay.setBatteryCharge(saved);
            }
        }
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) {
        ItemStack drop = new ItemStack(ModernWarfareRegistries.FIELD_RELAY_ITEM);
        BlockEntity be = builder.getOptionalParameter(LootContextParams.BLOCK_ENTITY);
        if (be instanceof FieldRelayBlockEntity relay) {
            drop.set(ModernWarfareRegistries.FIELD_BATTERY_CHARGE, relay.batteryCharge());
        } else {
            drop.set(ModernWarfareRegistries.FIELD_BATTERY_CHARGE, SolarBatteryCell.DEFAULT_CAPACITY);
        }
        return List.of(drop);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if (com.conasg.modernengineering.mc.ModernEngineeringTools.isHoldingWiringTool(player)) {
            return InteractionResult.PASS;
        }
        if (stack.getItem() instanceof TransponderItem
                && level.getBlockEntity(pos) instanceof FieldRelayBlockEntity relay) {
            return TransponderItem.program(stack, player, level,
                    Component.literal("Field Relay"), relay::setTeamId);
        }
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof FieldRelayBlockEntity relay) {
            if (DimensionInterference.isScrambled(server)) {
                player.sendOverlayMessage(DimensionInterference.scrambledMessage(server, "FIELD RELAY"));
                return InteractionResult.SUCCESS;
            }
            String teamLabel = TeamManager.displayCallsign(server, relay.teamId());
            String mode = !relay.isOperational() ? "OFFLINE (DEPLETED)"
                    : relay.isChargingSolar() ? "ONLINE · SOLAR CHG" : "ONLINE · BATTERY";
            ChatFormatting col = !relay.isOperational() ? ChatFormatting.RED
                    : relay.isChargingSolar() ? ChatFormatting.GREEN : ChatFormatting.GOLD;
            player.sendOverlayMessage(Component.literal(
                    "FIELD RELAY [" + (teamLabel.isEmpty() ? "OPEN" : teamLabel) + "] · "
                            + relay.batteryPercent() + "% · " + mode + " · RNG "
                            + (int) FieldRelayBlockEntity.RELAY_RANGE + "m · BASE "
                            + Math.round(Math.max(CommsWorldRegistry.signalToBase(server, relay.teamId(), pos.above()),
                                    CommsWorldRegistry.linkToBase(server, relay.teamId(), net.minecraft.world.phys.Vec3.atCenterOf(pos.above())).link().snr()) * 100.0) + "%").withStyle(col));
        }
        return InteractionResult.SUCCESS;
    }
}
