package com.conasg.modernwarfare.mc;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.api.EngineeringNetworkApi;
import com.conasg.modernwarfare.mc.network.FpvSessions;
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
import net.minecraft.world.level.Level;

import java.util.UUID;
import java.util.function.Consumer;

/** FPV controller: click a deployed drone to pair, then use to enter FPV. */
public class DroneControllerItem extends Item {

    public DroneControllerItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.SUCCESS;
        }
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        if (DimensionInterference.isScrambled(server)) {
            player.sendOverlayMessage(DimensionInterference.scrambledMessage(server, "FPV"));
            return InteractionResult.FAIL;
        }
        UUID paired = stack.get(ModernWarfareRegistries.PAIRED_DRONE);
        if (paired == null) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.drone.not_paired"));
            return InteractionResult.FAIL;
        }
        if (!(server.getEntity(paired) instanceof DroneEntity drone) || drone.isRemoved()) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.drone.lost"));
            return InteractionResult.FAIL;
        }
        if (player.isShiftKeyDown()) {
            boolean airborne = !drone.onGround();
            drone.powerOff();
            player.sendOverlayMessage(Component.translatable(airborne
                    ? "message.modern_warfare.drone.kill_switch" : "message.modern_warfare.drone.powered_down"));
            return InteractionResult.CONSUME;
        }
        EngineeringNetworkApi.UavLinkStatus link = EngineeringNetworkApi.evaluateUavLink(
                server, player.blockPosition(), drone.blockPosition(), drone.commsLink().antennaTier(), false);
        if (!link.linked()) {
            if ("SKY OBSTRUCTED".equals(link.reason())) {
                player.sendOverlayMessage(Component.literal("SATCOM blocked: ground Satellite Dish needs unobstructed sky!"));
            } else if ("UAV UNDERGROUND".equals(link.reason())) {
                player.sendOverlayMessage(Component.literal("SATCOM blocked: UAV is buried underground!"));
            } else if ("TERRAIN BLOCKED".equals(link.reason())) {
                player.sendOverlayMessage(Component.literal("RF link blocked by terrain — elevate antenna or upgrade to SATCOM!"));
            } else {
                player.sendOverlayMessage(Component.translatable("message.modern_warfare.drone.out_of_range"));
            }
            return InteractionResult.FAIL;
        }
        FpvSessions.start(serverPlayer, drone);
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        UUID paired = stack.get(ModernWarfareRegistries.PAIRED_DRONE);
        tooltip.accept(Component.translatable(paired == null
                ? "tooltip.modern_warfare.controller.unpaired" : "tooltip.modern_warfare.controller.paired"));
        if (paired != null) {
            tooltip.accept(Component.translatable("tooltip.modern_warfare.controller.instructions"));
        }
    }
}
