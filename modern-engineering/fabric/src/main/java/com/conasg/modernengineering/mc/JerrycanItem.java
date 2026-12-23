package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.core.Diesel;
import com.conasg.modernengineering.core.LitreTank;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

import java.util.function.Consumer;

/** Carries diesel by hand. The bar on its icon shows how full it is. */
public final class JerrycanItem extends Item {

    private static final int BAR_WIDTH = 13;
    private static final int BAR_COLOUR = 0xE0A030;

    public JerrycanItem(Properties properties) {
        super(properties);
    }

    public static ItemStack holding(int litres) {
        ItemStack can = new ItemStack(ModernEngineeringRegistries.JERRYCAN);
        setLitres(can, litres);
        return can;
    }

    /** How much diesel is in it. 0 for anything that is not a jerrycan. */
    public static int litres(ItemStack stack) {
        return stack.getItem() instanceof JerrycanItem
                ? Math.clamp(stack.getOrDefault(ModernEngineeringRegistries.DIESEL_LITRES, 0), 0, Diesel.JERRYCAN_LITRES) : 0;
    }

    public static int space(ItemStack stack) {
        return stack.getItem() instanceof JerrycanItem ? Diesel.JERRYCAN_LITRES - litres(stack) : 0;
    }

    public static void setLitres(ItemStack can, int litres) {
        if (litres <= 0) {
            can.remove(ModernEngineeringRegistries.DIESEL_LITRES); // like a new one
        } else {
            can.set(ModernEngineeringRegistries.DIESEL_LITRES, Math.min(litres, Diesel.JERRYCAN_LITRES));
        }
    }

    /** Empties a can into a tank as far as it goes, and says how much went in. */
    static int pour(ItemStack can, LitreTank tank) {
        int moved = tank.fill(litres(can));
        setLitres(can, litres(can) - moved);
        return moved;
    }

    /** Fills a can from a tank with up to this much, and says how much came out. */
    public static int fill(ItemStack can, LitreTank tank, int most) {
        int moved = tank.draw(Math.min(most, space(can)));
        setLitres(can, litres(can) + moved);
        return moved;
    }

    public static void gurgle(Level level, BlockPos pos) {
        level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.6f, 0.75f);
    }

    /** "Diesel Generator: 40 / 200 L" */
    public static Component level(Component what, int litres, int capacity) {
        return Component.translatable("message.modern_engineering.diesel_level", what, litres, capacity);
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return litres(stack) > 0;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Math.max(1, Math.round((float) BAR_WIDTH * litres(stack) / Diesel.JERRYCAN_LITRES));
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return BAR_COLOUR;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("tooltip.modern_engineering.jerrycan", litres(stack), Diesel.JERRYCAN_LITRES)
                .withStyle(ChatFormatting.GRAY));
        tooltip.accept(Component.translatable("tooltip.modern_engineering.jerrycan.use").withStyle(ChatFormatting.DARK_AQUA));
    }
}
