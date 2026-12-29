package com.conasg.modernwarfare.mc.jammer;

import com.conasg.modernwarfare.core.gun.GunKind;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.gun.GunItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.function.Consumer;

/** A drone jammer's battery. Its charge is counted as the rounds in a gun are, and it can be charged again. */
public final class JammerBatteryItem extends Item {

    private static final int BAR = 13;
    private static final int GREEN = 0x8FE07A;
    private static final int RED = 0xFF5A46;

    public JammerBatteryItem(Properties properties) {
        super(properties.stacksTo(1).component(ModernWarfareRegistries.GUN_ROUNDS, GunKind.DRONE_JAMMER.magazine()));
    }

    /** What is left in it, or in the jammer that it is in, in percent. A nearly empty one never says 0. */
    public static int percent(ItemStack stack) {
        return Math.ceilDiv(100 * GunItem.rounds(stack), GunKind.DRONE_JAMMER.magazine());
    }

    /** The slot of the fullest battery somebody carries, or -1 if none has more in it than the one in the jammer. */
    public static int fullest(Player player, ItemStack jammer) {
        int best = -1;
        int most = GunItem.rounds(jammer);
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.getItem() instanceof JammerBatteryItem && GunItem.rounds(stack) > most) {
                most = GunItem.rounds(stack);
                best = i;
            }
        }
        return best;
    }

    /** The old battery goes where the new one was. */
    public static void swap(Player player, ItemStack jammer) {
        int charge = GunItem.rounds(jammer);
        int slot = fullest(player, jammer);
        if (slot >= 0) {
            ItemStack battery = player.getInventory().getItem(slot);
            jammer.set(ModernWarfareRegistries.GUN_ROUNDS, GunItem.rounds(battery));
            battery.set(ModernWarfareRegistries.GUN_ROUNDS, charge);
        } else if (player.hasInfiniteMaterials()) {
            jammer.set(ModernWarfareRegistries.GUN_ROUNDS, GunKind.DRONE_JAMMER.magazine());
        }
    }

    public static int barWidth(ItemStack stack) {
        return Math.ceilDiv(BAR * GunItem.rounds(stack), GunKind.DRONE_JAMMER.magazine());
    }

    public static int barColor(ItemStack stack) {
        return percent(stack) <= 15 ? RED : GREEN;
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return GunItem.rounds(stack) < GunKind.DRONE_JAMMER.magazine();
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return barWidth(stack);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return barColor(stack);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("tooltip.modern_warfare.jammer.battery", percent(stack)).withStyle(ChatFormatting.GRAY));
        tooltip.accept(Component.translatable("tooltip.modern_warfare.jammer.charge", Component.keybind("key.use")).withStyle(ChatFormatting.GRAY));
    }
}
