package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.api.display.AbstractWallDisplayBlock;
import com.conasg.modernengineering.api.display.WallDisplayTile;
import com.conasg.modernengineering.mc.network.OpenFocusMonitorPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * Thin wall-mounted tactical monitor slice for Data Network and Power Grid monitoring.
 * Inherits facing, 3px wall shapes, rear/bezel cable ports, and {@code 6×4} auto-merging from
 * {@link AbstractWallDisplayBlock}.
 */
public final class EngineeringMonitorBlock extends AbstractWallDisplayBlock {

    private final MonitorKind kind;

    public EngineeringMonitorBlock(Properties properties, MonitorKind kind) {
        super(properties);
        this.kind = kind;
    }

    public MonitorKind kind() {
        return kind;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new EngineeringMonitorBlockEntity(pos, state);
    }

    @Override
    protected void onDisplayPlaced(Level level, BlockPos pos, BlockState state,
                                   @Nullable LivingEntity placer, ItemStack stack, WallDisplayTile tile) {
        if (tile instanceof EngineeringMonitorBlockEntity be && level instanceof ServerLevel serverLevel) {
            EngineeringMonitorBlockEntity master = be.master();
            if (master != null) {
                if (kind == MonitorKind.POWER) {
                    master.scanPowerNow(serverLevel);
                } else {
                    master.scanDataNow(serverLevel);
                }
            }
        }
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide() || type != ModernEngineeringRegistries.FLEX_MONITOR_BE) {
            return null;
        }
        return (lvl, pos, st, be) -> EngineeringMonitorBlockEntity.serverTick(lvl, pos, st, (EngineeringMonitorBlockEntity) be);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hitResult) {
        if (ModernEngineeringTools.isHoldingWiringTool(player)) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide()
                && level instanceof ServerLevel serverLevel
                && player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof EngineeringMonitorBlockEntity tile) {
            EngineeringMonitorBlockEntity master = tile.master();
            if (master != null) {
                if (kind == MonitorKind.POWER) {
                    master.scanPowerNow(serverLevel);
                } else {
                    master.scanDataNow(serverLevel);
                }
                ServerPlayNetworking.send(serverPlayer, new OpenFocusMonitorPayload(master.getBlockPos()));
            }
        }
        return InteractionResult.SUCCESS;
    }
}
