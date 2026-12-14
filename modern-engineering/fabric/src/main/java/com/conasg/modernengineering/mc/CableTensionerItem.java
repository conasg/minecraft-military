package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.core.CableRaycast;
import com.conasg.modernengineering.core.CableState;
import com.conasg.modernengineering.core.CableTension;
import com.conasg.modernengineering.core.Vec3d;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.function.Consumer;

/**
 * Lineman's Ratchet Cable Tensioner (come-along):
 * <ul>
 *   <li>Right-click any intact cable to pull it tighter ({@code SLACK -> NORMAL -> TAUT}).</li>
 *   <li>Sneak + right-click any intact cable to let out slack ({@code TAUT -> NORMAL -> SLACK}).</li>
 * </ul>
 */
public final class CableTensionerItem extends Item {

    public static final double REACH = 6.5;

    public CableTensionerItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        return tryAdjustFromLook(level, player);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        return tryAdjustFromLook(context.getLevel(), player);
    }

    private static InteractionResult tryAdjustFromLook(Level level, Player player) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (!(level instanceof ServerLevel serverLevel)) {
            return InteractionResult.PASS;
        }
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        CableWorldManager manager = CableWorldManager.get(serverLevel);
        CableRaycast.Hit hit = manager.raycast(
                new Vec3d(eye.x, eye.y, eye.z),
                new Vec3d(look.x, look.y, look.z),
                REACH
        );
        if (hit == null) {
            return InteractionResult.PASS;
        }
        CableState target = manager.getCable(hit.cableId());
        if (target == null || !target.isIntactLink()) {
            return InteractionResult.PASS;
        }

        CableTension current = CableTension.estimate(target);
        boolean loosen = player.isShiftKeyDown();
        CableTension desired = loosen ? current.looser() : current.tighter();
        if (desired == current) {
            player.sendOverlayMessage(Component.translatable(
                    loosen ? "message.modern_engineering.tensioner.already_slack" : "message.modern_engineering.tensioner.already_taut"));
            level.playSound(null, hit.hitPoint().x(), hit.hitPoint().y(), hit.hitPoint().z(),
                    SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.4f, 0.85f);
            return InteractionResult.SUCCESS;
        }

        if (manager.retensionCable(serverLevel, target.id(), desired)) {
            player.sendOverlayMessage(Component.translatable("message.modern_engineering.retensioned." + desired.id()));
            float pitch = switch (desired) {
                case TAUT -> 1.65f;
                case NORMAL -> 1.20f;
                case SLACK -> 0.85f;
            };
            level.playSound(null, hit.hitPoint().x(), hit.hitPoint().y(), hit.hitPoint().z(),
                    SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.7f, pitch);
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("tooltip.modern_engineering.tensioner"));
    }
}
