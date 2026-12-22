package com.conasg.modernwarfare.mc.cctv;

import com.conasg.modernengineering.api.display.AbstractWallDisplayBlock;
import com.conasg.modernengineering.api.display.WallDisplayTile;
import com.conasg.modernengineering.mc.ModernEngineeringTools;
import com.conasg.modernwarfare.mc.BlockEntityTickers;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.team.TeamManager;
import net.minecraft.core.BlockPos;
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

/** A wall screen showing one or more live camera feeds. */
public class CctvMonitorBlock extends AbstractWallDisplayBlock {

    public CctvMonitorBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CctvMonitorBlockEntity(pos, state);
    }

    @Override
    protected void onDisplayPlaced(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer,
                                   ItemStack stack, WallDisplayTile tile) {
        if (placer instanceof ServerPlayer player && tile instanceof CctvMonitorBlockEntity screen) {
            screen.setTeamId(TeamManager.teamIdOf(player));
        }
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        return BlockEntityTickers.createServer(level, type, ModernWarfareRegistries.CCTV_MONITOR_BE,
                CctvMonitorBlockEntity::serverTick);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (ModernEngineeringTools.isHoldingWiringTool(player)) {
            return InteractionResult.PASS;
        }
        if (player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof CctvMonitorBlockEntity tile) {
            CctvMonitorBlockEntity screen = tile.master();
            CctvNetwork.openScreen(serverPlayer, screen, screen.cellAt(hit.getLocation()));
        }
        return InteractionResult.SUCCESS;
    }
}
