package com.conasg.modernwarfare.mc;

import com.conasg.modernengineering.api.DimensionInterference;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.function.Consumer;

/** Laser target designator: point and right-click to lock coordinates onto the item. */
public class DesignatorItem extends Item {

    private static final double RANGE = 256.0;

    public DesignatorItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (DimensionInterference.isScrambled(level)) {
            if (!level.isClientSide()) {
                player.sendOverlayMessage(DimensionInterference.scrambledMessage(level, "DESIGNATOR"));
            }
            return InteractionResult.FAIL;
        }
        ItemStack stack = player.getItemInHand(hand);
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getLookAngle().scale(RANGE));
        HitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (hit.getType() == HitResult.Type.BLOCK) {
            designate(level, player, stack, ((BlockHitResult) hit).getBlockPos());
            return InteractionResult.SUCCESS;
        }
        if (!level.isClientSide()) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.target.no_los"));
        }
        return InteractionResult.PASS;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (DimensionInterference.isScrambled(context.getLevel())) {
            if (!context.getLevel().isClientSide() && context.getPlayer() != null) {
                context.getPlayer().sendOverlayMessage(
                        DimensionInterference.scrambledMessage(context.getLevel(), "DESIGNATOR"));
            }
            return InteractionResult.FAIL;
        }
        if (context.getPlayer() != null) {
            designate(context.getLevel(), context.getPlayer(), context.getItemInHand(), context.getClickedPos());
        }
        return InteractionResult.SUCCESS;
    }

    private void designate(Level level, Player player, ItemStack stack, BlockPos pos) {
        BlockPos target = pos.immutable();
        stack.set(ModernWarfareRegistries.DESIGNATED_TARGET, target);
        if (level instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.END_ROD,
                    target.getX() + 0.5, target.getY() + 1.0, target.getZ() + 0.5, 16, 0.1, 0.6, 0.1, 0.01);
            server.playSound(null, player.blockPosition(), SoundEvents.ARROW_HIT_PLAYER, SoundSource.PLAYERS, 0.7f, 2.0f);
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.designator.designated",
                    target.getX(), target.getY(), target.getZ()));
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        BlockPos target = stack.get(ModernWarfareRegistries.DESIGNATED_TARGET);
        tooltip.accept(target != null
                ? Component.translatable("tooltip.modern_warfare.designator.target",
                        target.getX(), target.getY(), target.getZ())
                : Component.translatable("tooltip.modern_warfare.designator.no_target"));
    }
}
