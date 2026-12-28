package com.conasg.modernwarfare.mc.charge;

import com.conasg.modernwarfare.core.charge.ChargeKind;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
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

/** Lays a mine or a charge. C4 sticks to any side of a block and to vehicles, the others stand on the ground. */
public final class ChargeItem extends Item {

    private final ChargeKind kind;

    public ChargeItem(Properties properties, ChargeKind kind) {
        super(properties);
        this.kind = kind;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Direction face = context.getClickedFace();
        Player player = context.getPlayer();
        if (player == null || (kind != ChargeKind.C4 && face != Direction.UP)) {
            return InteractionResult.PASS;
        }
        if (!(context.getLevel() instanceof ServerLevel level)) {
            return InteractionResult.SUCCESS;
        }
        Vec3 at = context.getClickLocation();
        AABB room = new AABB(at, at).inflate(kind.radius(), 0.3, kind.radius());
        if (!level.getEntitiesOfClass(ChargeEntity.class, room).isEmpty()) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.charge.block"));
            return InteractionResult.FAIL;
        }
        ChargeEntity.lay(level, kind, at, face.getUnitVec3(), player);
        tell(player);
        context.getItemInHand().consume(1, player);
        return InteractionResult.SUCCESS;
    }

    /** @return whether there was a spot on it to stick to */
    public static boolean stick(ServerLevel level, Player player, ItemStack held, VehicleEntity vehicle) {
        VehicleEntity.Touch touch = vehicle.touch(player.getEyePosition(), player.getLookAngle().scale(player.entityInteractionRange() + 1));
        if (touch == null || !(held.getItem() instanceof ChargeItem item)) {
            return false;
        }
        ChargeEntity.stick(level, item.kind, vehicle, touch, player);
        item.tell(player);
        held.consume(1, player);
        return true;
    }

    private void tell(Player player) {
        if (kind.isFired()) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.charge.linked"));
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        for (int line = 1; line <= 2; line++) {
            tooltip.accept(Component.translatable("tooltip.modern_warfare." + kind.id() + "." + line).withStyle(ChatFormatting.GRAY));
        }
        tooltip.accept(Component.translatable("tooltip.modern_warfare.charge.pick_up").withStyle(ChatFormatting.GRAY));
    }
}
