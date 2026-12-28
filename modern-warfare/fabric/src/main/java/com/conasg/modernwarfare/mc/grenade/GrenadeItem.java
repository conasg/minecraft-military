package com.conasg.modernwarfare.mc.grenade;

import com.conasg.modernwarfare.core.grenade.GrenadeKind;
import com.conasg.modernwarfare.core.grenade.Throw;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.function.Consumer;

/** Held back to throw it, and let go: the longer it is held, the farther it goes. */
public final class GrenadeItem extends Item {

    private static final int HOLDS = 72000;
    private static final int PAUSE = 12;

    private final GrenadeKind kind;

    public GrenadeItem(Properties properties, GrenadeKind kind) {
        super(properties);
        this.kind = kind;
    }

    public GrenadeKind kind() {
        return kind;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player.getVehicle() instanceof VehicleEntity) {
            return InteractionResult.PASS;
        }
        player.startUsingItem(hand);
        level.playSound(player, player.blockPosition(), ModernWarfareSounds.GRENADE_PIN, SoundSource.PLAYERS, 0.5f, 1.0f);
        return InteractionResult.CONSUME;
    }

    @Override
    public ItemUseAnimation getUseAnimation(ItemStack stack) {
        return ItemUseAnimation.TRIDENT;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity user) {
        return HOLDS;
    }

    @Override
    public boolean releaseUsing(ItemStack stack, Level level, LivingEntity user, int left) {
        int held = getUseDuration(stack, user) - left;
        if (!Throw.isReady(held)) {
            return false;
        }
        level.playSound(user instanceof Player player ? player : null, user.blockPosition(), SoundEvents.SNOWBALL_THROW,
                SoundSource.PLAYERS, 0.6f, 0.7f);
        if (level instanceof ServerLevel server) {
            Vec3 way = user.getLookAngle();
            Vec3 from = user.getEyePosition().add(way.scale(0.35)).add(0, -0.1, 0);
            Vec3 moving = user.getKnownMovement();
            GrenadeEntity.launch(server, kind, from, way.scale(Throw.speed(held)).add(moving.x, user.onGround() ? 0 : moving.y, moving.z), user);
        }
        if (user instanceof Player player) {
            player.awardStat(Stats.ITEM_USED.get(this));
            player.getCooldowns().addCooldown(stack, PAUSE);
        }
        stack.consume(1, user);
        return true;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("tooltip.modern_warfare.grenade." + kind.id()).withStyle(ChatFormatting.GRAY));
        tooltip.accept(Component.translatable("tooltip.modern_warfare.grenade.throw", Component.keybind("key.use")).withStyle(ChatFormatting.GRAY));
    }
}
