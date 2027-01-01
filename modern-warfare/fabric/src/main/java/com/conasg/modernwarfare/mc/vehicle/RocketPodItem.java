package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.vehicle.PodKind;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;

import java.util.function.Consumer;

/** A launch pod to be put down on the ground, where a vehicle's crane can fetch it. */
public final class RocketPodItem extends Item {

    private final PodKind kind;
    private final int full;

    /** @param full which tubes have something in them when new, one bit for each */
    public RocketPodItem(Properties properties, PodKind kind, int full) {
        super(properties);
        this.kind = kind;
        this.full = full;
    }

    /** What flies out of one. */
    static Item round(PodKind kind) {
        return switch (kind) {
            case ROCKETS -> ModernWarfareRegistries.GUIDED_ROCKET;
            case MISSILE -> ModernWarfareRegistries.TACTICAL_MISSILE;
            case TUNGSTEN -> ModernWarfareRegistries.TUNGSTEN_ROCKET;
        };
    }

    /** What someone holds after picking up a pod with these tubes full. */
    static ItemStack of(PodKind kind, int full) {
        if (full == 0) {
            return new ItemStack(ModernWarfareRegistries.EMPTY_POD);
        }
        ItemStack stack = new ItemStack(switch (kind) {
            case ROCKETS -> ModernWarfareRegistries.ROCKET_POD;
            case MISSILE -> ModernWarfareRegistries.MISSILE_POD;
            case TUNGSTEN -> ModernWarfareRegistries.TUNGSTEN_POD;
        });
        if (full != kind.full()) {
            stack.set(ModernWarfareRegistries.POD_TUBES, full);
        }
        return stack;
    }

    private int full(ItemStack stack) {
        return stack.getOrDefault(ModernWarfareRegistries.POD_TUBES, full) & kind.full();
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (!(context.getLevel() instanceof ServerLevel level)) {
            return InteractionResult.SUCCESS;
        }
        Player player = context.getPlayer();
        RocketPodEntity pod = new RocketPodEntity(ModernWarfareRegistries.ROCKET_POD_ENTITY, level);
        pod.fill(kind, full(context.getItemInHand()));
        pod.layAt(context.getClickLocation().add(0, 0.01, 0), context.getRotation());
        if (!level.noCollision(pod, pod.getBoundingBox())) {
            if (player != null) {
                player.sendOverlayMessage(Component.translatable("message.modern_warfare.pod.no_room"));
            }
            return InteractionResult.FAIL;
        }
        level.addFreshEntity(pod);
        pod.thud(level);
        context.getItemInHand().consume(1, player);
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        int rockets = Integer.bitCount(full(stack));
        if (rockets > 0 && rockets < kind.tubes().size()) {
            tooltip.accept(Component.translatable("tooltip.modern_warfare.pod.left", rockets, kind.tubes().size()));
        }
        tooltip.accept(Component.translatable(full == 0 ? "tooltip.modern_warfare.pod.empty" : "tooltip.modern_warfare.pod"));
    }
}
