package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.core.CableRaycast;
import com.conasg.modernengineering.core.CableState;
import com.conasg.modernengineering.core.Vec3d;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
 * Heavy-duty cable cutters:
 * <ul>
 *   <li>Right-click while aiming at any cable mid-span to snip it cleanly — both halves fall!</li>
 *   <li>Sneak-right-click while aiming at any cable to remove/retrieve the whole piece.</li>
 * </ul>
 */
public final class CableCuttersItem extends Item {

    public static final double CUT_REACH = 6.5;

    public CableCuttersItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        return tryCutFromLook(level, player);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        return tryCutFromLook(context.getLevel(), player);
    }

    private static InteractionResult tryCutFromLook(Level level, Player player) {
        if (level.isClientSide()) {
            // Client also sends a precise packet or lets server raycast confirm; returning PASS on miss
            return InteractionResult.SUCCESS;
        }
        if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.PASS;
        }
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        CableWorldManager manager = CableWorldManager.get(serverLevel);
        CableRaycast.Hit hit = manager.raycast(
                new Vec3d(eye.x, eye.y, eye.z),
                new Vec3d(look.x, look.y, look.z),
                CUT_REACH
        );
        if (hit == null) {
            return InteractionResult.PASS;
        }
        boolean success;
        CableState target = manager.getCable(hit.cableId());
        if (player.isShiftKeyDown() || (target != null && (target.isCompletelyLoose() || target.type().isConcealed()))) {
            success = manager.removeCable(serverLevel, serverPlayer, hit.cableId());
            if (success) {
                player.sendOverlayMessage(Component.translatable("message.modern_engineering.removed"));
            }
        } else {
            success = manager.cutCable(serverLevel, serverPlayer, hit.cableId(), hit.segmentIndex());
            if (success) {
                player.sendOverlayMessage(Component.translatable("message.modern_engineering.cut"));
            }
        }
        return success ? InteractionResult.SUCCESS : InteractionResult.PASS;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("tooltip.modern_engineering.cutters"));
    }
}
