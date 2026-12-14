package com.conasg.modernwarfare.mc;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * The ABM battery block — interaction (loading GUI, sneak status, cables/wires) is the SAM
 * battery's, inherited; only the block entity differs (mission-track engagement, faster round).
 */
public class AbmBatteryBlock extends BatteryBlock {

    public AbmBatteryBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new AbmBatteryBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        return BlockEntityTickers.createServer(level, type, ModernWarfareRegistries.ABM_BATTERY_BE,
                AbmBatteryBlockEntity::serverTickAbm);
    }
}
