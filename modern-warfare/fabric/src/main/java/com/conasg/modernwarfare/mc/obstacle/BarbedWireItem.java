package com.conasg.modernwarfare.mc.obstacle;

import com.conasg.modernwarfare.core.obstacle.BarbedWire;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/** Unrolls several blocks of wire at once, away from whoever lays it. Sneaking lays only one. */
public final class BarbedWireItem extends BlockItem {

    public BarbedWireItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        BlockPos at = context.getClickedPos();
        InteractionResult result = super.place(context);
        Player player = context.getPlayer();
        Level level = context.getLevel();
        if (!result.consumesAction() || player == null || player.isSecondaryUseActive() || level.isClientSide()) {
            return result;
        }
        Direction ahead = context.getHorizontalDirection();
        BlockState wire = getBlock().defaultBlockState().setValue(BarbedWireBlock.AXIS, ahead.getAxis());
        ItemStack stack = context.getItemInHand();
        for (int i = 1; i < BarbedWire.STRETCH && !stack.isEmpty(); i++) {
            at = next(level, player, at.relative(ahead), wire);
            if (at == null) {
                break;
            }
            level.setBlock(at, wire, Block.UPDATE_ALL);
            stack.consume(1, player);
        }
        return result;
    }

    /** It follows the ground up and down by a block. */
    @Nullable
    private static BlockPos next(Level level, Player player, BlockPos beside, BlockState wire) {
        for (BlockPos at : new BlockPos[] {beside, beside.above(), beside.below()}) {
            BlockState there = level.getBlockState(at);
            if (there.canBeReplaced() && there.getFluidState().isEmpty() && wire.canSurvive(level, at) && level.mayInteract(player, at)) {
                return at;
            }
        }
        return null;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        for (int line = 1; line <= 2; line++) {
            tooltip.accept(Component.translatable("tooltip.modern_warfare.barbed_wire." + line).withStyle(ChatFormatting.GRAY));
        }
    }
}
