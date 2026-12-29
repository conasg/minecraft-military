package com.conasg.modernwarfare.mc.jammer;

import com.conasg.modernengineering.mc.BatteryBankBlockEntity;
import com.conasg.modernwarfare.core.gun.GunKind;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.gun.GunItem;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Using a jammer or its battery on a Battery Bank fills it up from there. */
final class JammerCharging {

    /** What one part of the charge takes out of the bank. A full battery is 2,400 E of its 100,000. */
    private static final int ENERGY = 20;

    private JammerCharging() {
    }

    static void register() {
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            ItemStack stack = player.getItemInHand(hand);
            if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || !hasBattery(stack) || GunItem.rounds(stack) >= GunKind.DRONE_JAMMER.magazine()
                    || !(level.getBlockEntity(hit.getBlockPos()) instanceof BatteryBankBlockEntity bank)) {
                return InteractionResult.PASS;
            }
            if (!level.isClientSide()) {
                charge(player, stack, bank);
            }
            return InteractionResult.SUCCESS;
        });
    }

    private static boolean hasBattery(ItemStack stack) {
        return stack.getItem() instanceof JammerBatteryItem || (stack.getItem() instanceof GunItem gun && gun.kind().jams());
    }

    private static void charge(Player player, ItemStack stack, BatteryBankBlockEntity bank) {
        int missing = GunKind.DRONE_JAMMER.magazine() - GunItem.rounds(stack);
        int gets = (int) (bank.draw((long) missing * ENERGY) / ENERGY);
        if (gets == 0) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.jammer.bank_empty"));
            return;
        }
        stack.set(ModernWarfareRegistries.GUN_ROUNDS, GunItem.rounds(stack) + gets);
        player.sendOverlayMessage(Component.translatable("message.modern_warfare.jammer.charged", JammerBatteryItem.percent(stack)));
        player.level().playSound(null, bank.getBlockPos(), ModernWarfareSounds.JAMMER_START, SoundSource.PLAYERS, 0.6f, 1.0f);
    }
}
