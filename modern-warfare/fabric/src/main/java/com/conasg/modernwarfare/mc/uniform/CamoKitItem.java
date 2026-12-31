package com.conasg.modernwarfare.mc.uniform;

import com.conasg.modernwarfare.core.uniform.CamoPattern;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

import java.util.function.Consumer;

/** Camouflage of one pattern. Used in the hand, it changes everything of a uniform that is being worn. */
public final class CamoKitItem extends Item {
    private static final EquipmentSlot[] WORN = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private final CamoPattern pattern;

    public CamoKitItem(Properties properties, CamoPattern pattern) {
        super(properties.durability(16));
        this.pattern = pattern;
    }

    public CamoPattern pattern() {
        return pattern;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!(level instanceof ServerLevel)) {
            return InteractionResult.SUCCESS;
        }
        boolean worn = false;
        boolean changed = false;
        for (EquipmentSlot slot : WORN) {
            ItemStack stack = player.getItemBySlot(slot);
            if (UniformItem.isUniform(stack)) {
                worn = true;
                if (UniformItem.camoOf(stack) != pattern) {
                    stack.set(ModernWarfareRegistries.CAMO, pattern);
                    changed = true;
                }
            }
        }
        Component name = Component.translatable("camo.modern_warfare." + pattern.id());
        if (!changed) {
            player.sendOverlayMessage(worn ? Component.translatable("message.modern_warfare.camo.same", name)
                    : Component.translatable("message.modern_warfare.camo.no_uniform"));
            return InteractionResult.FAIL;
        }
        player.getItemInHand(hand).hurtAndBreak(1, player, hand.asEquipmentSlot());
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 1.0f, 0.9f);
        player.sendOverlayMessage(Component.translatable("message.modern_warfare.camo.applied", name));
        return InteractionResult.SUCCESS_SERVER;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("tooltip.modern_warfare.camo_kit").withStyle(ChatFormatting.GRAY));
    }
}
