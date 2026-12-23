package com.conasg.modernwarfare.mc;

import com.conasg.modernwarfare.mc.inventory.WarfareMagazine;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.StateDefinition;
import com.conasg.modernwarfare.mc.launch.LaunchTubeBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * An auto-engaging interceptor (SAM) battery. Always-on once placed: it links the nearest radar and
 * its block entity runs fire control every tick, launching interceptors at inbound cruise missiles
 * with no manual input. Right-click reports its link/engagement status.
 */
public class BatteryBlock extends LaunchTubeBlock {

    public static final IntegerProperty ROUNDS = IntegerProperty.create("rounds", 0, BatteryBlockEntity.CAPACITY);

    public BatteryBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(ROUNDS);
    }

    @Override
    protected BlockState showing(BlockState state, WarfareMagazine magazine) {
        return state.setValue(ROUNDS, magazine.loadedCount());
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BatteryBlockEntity(pos, state);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof BatteryBlockEntity battery) {
            battery.relinkRadar();
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (com.conasg.modernengineering.mc.ModernEngineeringTools.isHoldingWiringTool(player)) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof BatteryBlockEntity battery) {
            if (player.isShiftKeyDown()) {
                // Sneak: a quick status readout (link + ammo + launches).
                BlockPos radar = battery.linkedRadar();
                Component status = radar != null
                        ? Component.translatable("message.modern_warfare.battery.status", radar.getX(), radar.getY(),
                                radar.getZ(), battery.loadedCount(), BatteryBlockEntity.CAPACITY,
                                battery.launchCount())
                        : Component.translatable("message.modern_warfare.battery.no_radar");
                player.sendSystemMessage(status);
            } else {
                // Open the ammo GUI (furnace-style tubes).
                serverPlayer.openMenu(battery);
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        return BlockEntityTickers.createServer(
                level, type, ModernWarfareRegistries.BATTERY_BE, BatteryBlockEntity::serverTick);
    }
}
