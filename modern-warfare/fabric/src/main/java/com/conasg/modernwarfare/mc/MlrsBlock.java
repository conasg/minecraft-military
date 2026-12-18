package com.conasg.modernwarfare.mc;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * The rocket-artillery rack block. Targeting (sneak-look designate, designator/transponder
 * upload), the redstone edge, console salvo and cable/wire connectivity are the launch tube's,
 * inherited. Loading is by hand (right-click with rockets — fills as many tubes as you're
 * holding) or hopper/Create; right-click empty-handed for a rack status line. No GUI.
 */
public class MlrsBlock extends LauncherBlock {

    public MlrsBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MlrsBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (com.conasg.modernengineering.mc.ModernEngineeringTools.isHoldingWiringTool(player)) {
            return InteractionResult.PASS;
        }
        // Hand-load the rack: pour the held stack into empty tubes.
        if (stack.is(ModernWarfareRegistries.ARTILLERY_ROCKET_ITEM)
                && level.getBlockEntity(pos) instanceof MlrsBlockEntity rack) {
            if (!level.isClientSide()) {
                int before = stack.getCount();
                ItemStack remaining = stack.copy();
                for (int slot = 0; slot < MlrsBlockEntity.RACK_SIZE && !remaining.isEmpty(); slot++) {
                    remaining = rack.getItemHandler().insertItem(slot, remaining, false);
                }
                int loaded = before - remaining.getCount();
                if (!player.getAbilities().instabuild) {
                    stack.shrink(loaded);
                }
                player.sendOverlayMessage(loaded > 0
                        ? Component.translatable("message.modern_warfare.mlrs.loaded",
                                rack.rocketsLoaded(), MlrsBlockEntity.RACK_SIZE)
                        : Component.translatable("message.modern_warfare.mlrs.full"));
            }
            return InteractionResult.SUCCESS;
        }
        // Designator / transponder uploads come from the launch tube's handling.
        return super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (player.isShiftKeyDown()) {
            return super.useWithoutItem(state, level, pos, player, hit); // sneak-look designate
        }
        // No GUI: an empty hand reads the rack status instead.
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof MlrsBlockEntity rack) {
            BlockPos rackTarget = rack.getTarget();
            Object target = rackTarget != null
                    ? rackTarget.toShortString()
                    : Component.translatable("status.modern_warfare.no_target");
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.mlrs.status",
                    rack.rocketsLoaded(), MlrsBlockEntity.RACK_SIZE, target));
        }
        return InteractionResult.SUCCESS;
    }
}
