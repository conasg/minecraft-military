package com.conasg.modernwarfare.mc.strike;

import com.conasg.modernengineering.mc.ModernEngineeringTools;
import com.conasg.modernwarfare.mc.BlockEntityTickers;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernengineering.api.display.AbstractWallDisplayBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/** The wall screen that combat drones are flown from. It needs no cable to them, only power and a radio link. */
public class StrikeMonitorBlock extends AbstractWallDisplayBlock {

    public StrikeMonitorBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new StrikeMonitorBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return BlockEntityTickers.createServer(level, type, ModernWarfareRegistries.COMBAT_DRONE_MONITOR_BE, StrikeMonitorBlockEntity::serverTick);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (ModernEngineeringTools.isHoldingWiringTool(player)) {
            return InteractionResult.PASS;
        }
        if (player instanceof ServerPlayer one && level.getBlockEntity(pos) instanceof StrikeMonitorBlockEntity monitor) {
            monitor.master().open(one);
        }
        return InteractionResult.SUCCESS;
    }
}
