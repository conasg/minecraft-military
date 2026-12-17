package com.conasg.modernwarfare.mc;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.mc.team.TeamManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

import java.util.function.Consumer;

/**
 * Hardware IFF transponder shared by players, drones, and missiles:
 *
 * <ul>
 *   <li><b>Equip in your Comms slot</b>: automatically squawks your current team — answers friendly
 *       SAMs/radars, broadcasts your live marker on team maps/tablets, and surveys surface chunks.</li>
 *   <li><b>Install in a missile or drone at the Assembly Bench</b>: squawks your team's IFF so
 *       friendly air defenses hold fire. Bare missiles without a transponder do not squawk friendly
 *       (requiring {@code WPN HOLD} / {@code EMCON} deconfliction).</li>
 *   <li><b>Click on a radar, monitor, launcher, or console</b>: re-binds that installation to your
 *       current team (no anvil naming required).</li>
 * </ul>
 */
public class TransponderItem extends Item {

    /** Marker stored in {@code MunitionConfig.iffCode} when installed without a player context. */
    public static final String TEAM_IFF_MARKER = "TEAM_IFF";

    public TransponderItem(Properties properties) {
        super(properties);
    }

    /** Optional legacy custom anvil code if explicitly renamed, otherwise {@code ""}. */
    public static String codeOf(ItemStack stack) {
        return stack.has(DataComponents.CUSTOM_NAME) ? stack.getHoverName().getString().trim() : "";
    }

    /**
     * Re-binds a team-affiliated installation to the player's current team (or legacy custom code
     * if explicitly anvil-named).
     */
    public static InteractionResult program(ItemStack stack, Player player, Level level,
                                            Component what, Consumer<String> apply) {
        if (DimensionInterference.isScrambled(level)) {
            if (!level.isClientSide()) {
                player.sendOverlayMessage(DimensionInterference.scrambledMessage(level, "IFF"));
            }
            return InteractionResult.FAIL;
        }
        if (!level.isClientSide() && player instanceof ServerPlayer sp) {
            String custom = codeOf(stack);
            String targetCode = !custom.isEmpty() ? custom : TeamManager.teamIdOf(sp);
            apply.accept(targetCode);
            String label = !custom.isEmpty()
                    ? custom
                    : TeamManager.displayCallsign(sp.level(), targetCode);
            player.sendOverlayMessage(Component.translatable(
                    "message.modern_warfare.transponder.programmed", what, label));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.literal("Team IFF Transponder (auto-synced to your team)")
                .withStyle(ChatFormatting.GREEN));
        tooltip.accept(Component.literal("Equip in Comms slot or install in Assembly Bench IFF bay")
                .withStyle(ChatFormatting.GRAY));
    }
}
