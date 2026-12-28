package com.conasg.modernwarfare.mc.mortar;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.function.Consumer;

/** Folded up. Used on the ground it stands there, facing the way the player looks. */
public final class MortarItem extends Item {

    public MortarItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null || context.getClickedFace() != Direction.UP) {
            return InteractionResult.PASS;
        }
        if (!(context.getLevel() instanceof ServerLevel level)) {
            return InteractionResult.SUCCESS;
        }
        Vec3 at = context.getClickLocation();
        AABB room = new AABB(at, at).inflate(0.4, 0, 0.4).expandTowards(0, 1.2, 0).move(0, 0.05, 0);
        if (!level.noCollision(room) || !level.getEntitiesOfClass(MortarEntity.class, room.inflate(0.3)).isEmpty()) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.mortar.no_room"));
            return InteractionResult.FAIL;
        }
        MortarEntity.put(level, at, player);
        player.sendOverlayMessage(Component.translatable("message.modern_warfare.mortar.placed"));
        context.getItemInHand().consume(1, player);
        return InteractionResult.SUCCESS;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        for (int line = 1; line <= 3; line++) {
            tooltip.accept(Component.translatable("tooltip.modern_warfare.mortar." + line).withStyle(ChatFormatting.GRAY));
        }
    }
}
