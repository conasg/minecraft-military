package com.conasg.modernwarfare.mc;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.api.display.AbstractWallDisplayBlock;
import com.conasg.modernengineering.api.display.WallDisplayTile;
import com.conasg.modernwarfare.mc.monitor.MonitorMode;
import com.conasg.modernwarfare.mc.network.ControlSessions;
import com.conasg.modernwarfare.mc.network.OpenRadarPayload;
import com.conasg.modernwarfare.mc.network.ModernWarfareNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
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
 * Thin wall-mounted tactical monitor slice for Air Defence, Strike Fire Control, and UAV Ops.
 * Inherits facing, 3px wall shapes, rear/bezel cable ports, and {@code 6×4} auto-merging from
 * Modern Engineering's {@link AbstractWallDisplayBlock}.
 */
public class PanelBlock extends AbstractWallDisplayBlock {

    private final MonitorMode fixedMode;

    public PanelBlock(Properties properties) {
        this(properties, MonitorMode.RADAR);
    }

    public PanelBlock(Properties properties, MonitorMode fixedMode) {
        super(properties);
        this.fixedMode = fixedMode;
    }

    public MonitorMode fixedMode() {
        return fixedMode;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PanelBlockEntity(pos, state);
    }

    @Override
    protected void onDisplayPlaced(Level level, BlockPos pos, BlockState state,
                                   @Nullable LivingEntity placer, ItemStack stack, WallDisplayTile tile) {
        if (!(tile instanceof PanelBlockEntity panel)) {
            return;
        }
        Component custom = stack.get(DataComponents.CUSTOM_NAME);
        if (custom != null) {
            panel.setCallsign(custom.getString());
        }
        if (placer instanceof ServerPlayer sp) {
            String tid = com.conasg.modernwarfare.mc.team.TeamManager.teamIdOf(sp);
            panel.setTeamId(tid);
            PanelBlockEntity master = panel.master();
            if (master != null && master.teamId().isEmpty()) {
                master.setTeamId(tid);
            }
        }
        PanelBlockEntity master = panel.master();
        if (master != null) {
            master.relinkRadar();
        }
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        return BlockEntityTickers.createServer(
                level, type, ModernWarfareRegistries.PANEL_BE, PanelBlockEntity::serverTick);
    }

    @Override
    protected InteractionResult useItemOn(
            ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
            InteractionHand hand, BlockHitResult hit) {
        if (com.conasg.modernengineering.mc.ModernEngineeringTools.isHoldingWiringTool(player)) {
            return InteractionResult.PASS;
        }
        PanelBlockEntity master = resolveMaster(level, pos);
        if (master == null) {
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        }

        // Programme the installation's IFF code on every wired radar from any tile of the monitor.
        if (stack.getItem() instanceof TransponderItem) {
            if (master.linkedRadar() != null) {
                return TransponderItem.program(stack, player, level,
                        Component.translatable("control.modern_warfare.installation"), code -> {
                            for (BlockPos radarPos : master.findAllWiredRadars(level)) {
                                if (level.getBlockEntity(radarPos) instanceof RadarBlockEntity radar) {
                                    radar.setIffCode(code);
                                }
                            }
                        });
            }
            if (!level.isClientSide()) {
                player.sendOverlayMessage(Component.translatable("message.modern_warfare.panel.no_radar"));
            }
            return InteractionResult.SUCCESS;
        }

        // Load a designated strike target directly into the monitor's Strike Fire-Control app.
        if (stack.getItem() instanceof DesignatorItem) {
            if (DimensionInterference.isScrambled(level)) {
                if (!level.isClientSide()) {
                    player.sendOverlayMessage(DimensionInterference.scrambledMessage(level, "MONITOR"));
                }
                return InteractionResult.FAIL;
            }
            BlockPos target = stack.get(ModernWarfareRegistries.DESIGNATED_TARGET);
            if (target != null) {
                if (!level.isClientSide()) {
                    master.setStrikeTarget(target);
                    player.sendOverlayMessage(Component.translatable("message.modern_warfare.console.target_uploaded",
                            target.getX(), target.getY(), target.getZ()));
                }
                return InteractionResult.SUCCESS;
            }
        }

        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer) {
            PanelBlockEntity master = resolveMaster(level, pos);
            if (master != null
                    && ControlSessions.authorize(serverPlayer, master.getBlockPos(), ControlSessions.ScreenKind.RADAR)) {
                ModernWarfareNetwork.sendToPlayer(serverPlayer, new OpenRadarPayload(master.getBlockPos()));
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Nullable
    private static PanelBlockEntity resolveMaster(Level level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof PanelBlockEntity tile) {
            return tile.master();
        }
        return null;
    }
}
