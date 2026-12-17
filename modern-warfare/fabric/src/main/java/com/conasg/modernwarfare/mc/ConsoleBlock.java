package com.conasg.modernwarfare.mc;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.mc.network.ControlSessions;
import com.conasg.modernwarfare.mc.network.OpenConsolePayload;
import com.conasg.modernwarfare.mc.wiring.CableNetwork;
import com.conasg.modernwarfare.mc.wiring.WiredDirectionalEntityBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import com.conasg.modernwarfare.mc.network.ModernWarfareNetwork;
import org.jetbrains.annotations.Nullable;

/**
 * The cruise-missile fire-control console. Right-click opens its UI (coordinate entry + launch); it
 * salvo-fires every launch tube wired to it. The {@link HorizontalDirectionalBlock#FACING} is the
 * direction the readout face points (its renderer draws the target + status there).
 */
public class ConsoleBlock extends WiredDirectionalEntityBlock implements com.conasg.modernengineering.api.CablePortProvider {

    @Override
    public java.util.List<CablePort> cablePorts(BlockState state) {
        return com.conasg.modernengineering.api.CablePortProvider.dualMachinePorts(state.getValue(FACING));
    }

    @Override
    public boolean blocksFace(BlockState state, net.minecraft.core.Direction clickedFace) {
        return clickedFace == state.getValue(FACING);
    }

    public ConsoleBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ConsoleBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        return BlockEntityTickers.createServer(
                level, type, ModernWarfareRegistries.CONSOLE_BE, ConsoleBlockEntity::serverTick);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (com.conasg.modernengineering.mc.ModernEngineeringTools.isHoldingWiringTool(player)) {
            return InteractionResult.PASS;
        }
        // Key-fill at the command post: programme every wired launch tube's IFF code at once.
        if (stack.getItem() instanceof TransponderItem) {
            return TransponderItem.program(stack, player, level,
                    Component.translatable("control.modern_warfare.wired_tubes"), code -> {
                for (BlockPos tubePos : CableNetwork.findLaunchers(level, pos)) {
                    if (level.getBlockEntity(tubePos) instanceof LauncherBlockEntity tube) {
                        tube.setIffCode(code);
                    }
                }
            });
        }
        // Upload a designated target straight into the console.
        if (stack.getItem() instanceof DesignatorItem) {
            if (DimensionInterference.isScrambled(level)) {
                if (!level.isClientSide()) {
                    player.sendOverlayMessage(DimensionInterference.scrambledMessage(level, "FIRE CONTROL"));
                }
                return InteractionResult.FAIL;
            }
            BlockPos target = stack.get(ModernWarfareRegistries.DESIGNATED_TARGET);
            if (target != null && level.getBlockEntity(pos) instanceof ConsoleBlockEntity console) {
                if (!level.isClientSide()) {
                    console.setTarget(target);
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
            if (ControlSessions.authorize(serverPlayer, pos, ControlSessions.ScreenKind.CONSOLE)) {
                ModernWarfareNetwork.sendToPlayer(serverPlayer, new OpenConsolePayload(pos));
            }
        }
        return InteractionResult.SUCCESS;
    }
}
