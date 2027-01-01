package com.conasg.modernwarfare.mc.medic;

import com.conasg.modernengineering.mc.BatteryBankBlockEntity;
import com.conasg.modernwarfare.core.medic.Defibrillator;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.ragdoll.Ragdolls;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/** Held onto somebody who lies there wounded until it has charged. Its shocks are counted as the rounds in a gun are. */
public final class DefibrillatorItem extends Item {

    /** What one shock takes out of a Battery Bank, which holds 100,000. */
    private static final int ENERGY = 200;
    private static final int PAUSE = 40;
    private static final int BAR = 13;
    private static final int GREEN = 0x8FE07A;
    private static final int RED = 0xFF5A46;

    public DefibrillatorItem(Properties properties) {
        super(properties.stacksTo(1).component(ModernWarfareRegistries.GUN_ROUNDS, Defibrillator.SHOCKS));
    }

    public static int shocks(ItemStack stack) {
        return stack.getOrDefault(ModernWarfareRegistries.GUN_ROUNDS, 0);
    }

    /** Using it on a Battery Bank fills it up from there. */
    public static void register() {
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            ItemStack stack = player.getItemInHand(hand);
            if (!(stack.getItem() instanceof DefibrillatorItem) || player.isSpectator() || shocks(stack) >= Defibrillator.SHOCKS
                    || !(level.getBlockEntity(hit.getBlockPos()) instanceof BatteryBankBlockEntity bank)) {
                return InteractionResult.PASS;
            }
            if (!level.isClientSide()) {
                int gets = (int) (bank.draw((long) (Defibrillator.SHOCKS - shocks(stack)) * ENERGY) / ENERGY);
                if (gets > 0) {
                    stack.set(ModernWarfareRegistries.GUN_ROUNDS, shocks(stack) + gets);
                    level.playSound(null, hit.getBlockPos(), ModernWarfareSounds.JAMMER_START, SoundSource.PLAYERS, 0.6f, 1.2f);
                }
                player.sendOverlayMessage(gets > 0 ? Component.translatable("message.modern_warfare.defibrillator.charged", shocks(stack))
                        : Component.translatable("message.modern_warfare.jammer.bank_empty"));
            }
            return InteractionResult.SUCCESS;
        });
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (hand != InteractionHand.MAIN_HAND || player.isPassenger()) {
            return InteractionResult.PASS;
        }
        String trouble = shocks(stack) <= 0 && !player.hasInfiniteMaterials() ? "empty" : Wounds.aimedAt(player) == null ? "nobody" : null;
        if (trouble != null) {
            if (level.isClientSide()) {
                player.sendOverlayMessage(Component.translatable("message.modern_warfare.defibrillator." + trouble));
            }
            return InteractionResult.FAIL;
        }
        player.startUsingItem(hand);
        level.playSound(player, player.blockPosition(), ModernWarfareSounds.DEFIBRILLATOR_CHARGE, SoundSource.PLAYERS, 0.7f, 1.0f);
        return InteractionResult.CONSUME;
    }

    /** One shock less is no reason to put them away and take them out again. */
    @Override
    public boolean allowComponentsUpdateAnimation(Player player, InteractionHand hand, ItemStack before, ItemStack now) {
        return false;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity user) {
        return Defibrillator.CHARGES;
    }

    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int left) {
        if (user instanceof Player player && (Wounds.aimedAt(player) == null || Ragdolls.is(player))) {
            player.stopUsingItem();
        }
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
        if (level instanceof ServerLevel server && user instanceof ServerPlayer player && Wounds.aimedAt(player) instanceof ServerPlayer wounded) {
            if (!player.hasInfiniteMaterials()) {
                stack.set(ModernWarfareRegistries.GUN_ROUNDS, Math.max(0, shocks(stack) - 1));
            }
            server.playSound(null, wounded.blockPosition(), ModernWarfareSounds.DEFIBRILLATOR_SHOCK, SoundSource.PLAYERS, 1.0f, 1.0f);
            server.sendParticles(ParticleTypes.ELECTRIC_SPARK, wounded.getX(), wounded.getY() + 0.3, wounded.getZ(), 10, 0.2, 0.05, 0.2, 0.3);
            Wounds.revive(wounded);
            player.awardStat(Stats.ITEM_USED.get(this));
            player.getCooldowns().addCooldown(stack, PAUSE);
            wounded.sendOverlayMessage(Component.translatable("message.modern_warfare.defibrillator.revived_by", player.getDisplayName()));
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.defibrillator.revived", wounded.getDisplayName()));
        }
        return stack;
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return shocks(stack) < Defibrillator.SHOCKS;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Math.ceilDiv(BAR * shocks(stack), Defibrillator.SHOCKS);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return shocks(stack) <= 2 ? RED : GREEN;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("tooltip.modern_warfare.defibrillator.shocks", shocks(stack)).withStyle(ChatFormatting.GRAY));
        tooltip.accept(Component.translatable("tooltip.modern_warfare.defibrillator.use", Component.keybind("key.use")).withStyle(ChatFormatting.GRAY));
        tooltip.accept(Component.translatable("tooltip.modern_warfare.jammer.charge", Component.keybind("key.use")).withStyle(ChatFormatting.GRAY));
    }
}
