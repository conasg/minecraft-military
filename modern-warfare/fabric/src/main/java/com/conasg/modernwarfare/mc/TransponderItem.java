package com.conasg.modernwarfare.mc;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

import java.util.function.Consumer;

/**
 * An IFF transponder card — the mod's "crypto key fill device" (how Mode 4/5 IFF really works:
 * the same secret key is loaded into every friendly unit, and only a correct challenge-response
 * reads as friendly). The card's code is simply its <b>anvil name</b>: name two cards the same
 * and they answer each other's installations.
 *
 * <ul>
 *   <li><b>Carry it</b> (anywhere in your inventory): radars with the same code read you as
 *       friendly — gliding past your own SAM site stops being suicide.</li>
 *   <li><b>Click it on a radar or its panel</b>: programmes that installation's interrogator.</li>
 *   <li><b>Click it on a launch tube</b>: outbound missiles from that tube squawk the code (so
 *       your own air defence ignores your own strikes). Clicking a fire-control console
 *       programmes every tube wired to it at once.</li>
 * </ul>
 *
 * <p>No reply (no card / wrong code) = unknown = engageable. The code is a secret you can lose:
 * if the enemy captures a named card, they can squawk your code — rotate it like a real one.
 */
public class TransponderItem extends Item {

    public TransponderItem(Properties properties) {
        super(properties);
    }

    /** The IFF code this card carries: its anvil name, or {@code ""} if unprogrammed. */
    public static String codeOf(ItemStack stack) {
        return stack.has(DataComponents.CUSTOM_NAME) ? stack.getHoverName().getString().trim() : "";
    }

    /**
     * Programme a code-bearing block from a card click: applies the card's code, or tells the
     * player the card is blank. Shared by the radar/panel/tube/console click handlers.
     */
    public static InteractionResult program(ItemStack stack, Player player, Level level,
                                                Component what, Consumer<String> apply) {
        if (!level.isClientSide()) {
            String code = codeOf(stack);
            if (code.isEmpty()) {
                player.sendOverlayMessage(
                        Component.translatable("message.modern_warfare.transponder.blank"));
            } else {
                apply.accept(code);
                player.sendOverlayMessage(Component.translatable(
                        "message.modern_warfare.transponder.programmed", what, code));
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        String code = codeOf(stack);
        if (code.isEmpty()) {
            tooltip.accept(Component.translatable("tooltip.modern_warfare.transponder.unprogrammed"));
        } else {
            tooltip.accept(Component.translatable("tooltip.modern_warfare.transponder.squawking", code));
            tooltip.accept(Component.translatable("tooltip.modern_warfare.transponder.instructions"));
        }
    }
}
