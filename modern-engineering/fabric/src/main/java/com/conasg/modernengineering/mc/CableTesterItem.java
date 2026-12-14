package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.core.BlockCoord;
import com.conasg.modernengineering.core.CableDomain;
import com.conasg.modernengineering.core.CableRaycast;
import com.conasg.modernengineering.core.CableState;
import com.conasg.modernengineering.core.CircuitGraph;
import com.conasg.modernengineering.core.Vec3d;
import net.minecraft.core.BlockPos;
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
 * Handheld Circuit Tracer / Cable Tester:
 * <ul>
 *   <li>Aim at any cable, Insulator, Junction Hub, Cable Rack, or Conduit Gland to see an
 *       x-ray highlight of the entire connected Power or Data circuit right through walls.</li>
 *   <li>Right-click to read out the circuit summary (cables, endpoints, glands).</li>
 *   <li>Sneak-right-click in air to toggle domain filter ({@code AUTO / POWER / DATA}) when
 *       inspecting dual-domain hubs or conduit glands.</li>
 * </ul>
 */
public final class CableTesterItem extends Item {

    public static final double TRACE_REACH = 8.0;

    public CableTesterItem(Properties properties) {
        super(properties);
    }

    public static String modeOf(ItemStack stack) {
        String mode = stack.get(ModernEngineeringRegistries.TESTER_MODE);
        return mode != null ? mode : "auto";
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            if (!level.isClientSide()) {
                String next = switch (modeOf(stack)) {
                    case "auto" -> "power";
                    case "power" -> "data";
                    default -> "auto";
                };
                stack.set(ModernEngineeringRegistries.TESTER_MODE, next);
                player.sendOverlayMessage(Component.translatable("message.modern_engineering.tester_mode." + next));
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.45f, 1.3f);
            }
            return InteractionResult.SUCCESS;
        }
        return reportTrace(level, player, stack, null);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        if (player.isShiftKeyDown()) {
            return use(context.getLevel(), player, context.getHand());
        }
        return reportTrace(context.getLevel(), player, context.getItemInHand(), context.getClickedPos());
    }

    private static InteractionResult reportTrace(Level level, Player player, ItemStack stack, BlockPos clickedBlock) {
        if (level.isClientSide() || !(level instanceof ServerLevel serverLevel)) {
            return InteractionResult.SUCCESS;
        }
        CableWorldManager manager = CableWorldManager.get(serverLevel);
        LevelTopologyContext topo = new LevelTopologyContext(serverLevel);
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();

        CableRaycast.Hit hit = manager.raycast(
                new Vec3d(eye.x, eye.y, eye.z),
                new Vec3d(look.x, look.y, look.z),
                TRACE_REACH
        );
        CircuitGraph.TraceResult trace = null;
        if (hit != null) {
            CableState seed = manager.getCable(hit.cableId());
            if (seed != null) {
                trace = CircuitGraph.traceFromCable(seed, manager.allCables(), topo);
            }
        } else if (clickedBlock != null) {
            BlockCoord coord = new BlockCoord(clickedBlock.getX(), clickedBlock.getY(), clickedBlock.getZ());
            String mode = modeOf(stack);
            if ("data".equals(mode)) {
                trace = CircuitGraph.traceFromBlock(coord, CableDomain.DATA, manager.allCables(), topo);
            } else if ("power".equals(mode)) {
                trace = CircuitGraph.traceFromBlock(coord, CableDomain.POWER, manager.allCables(), topo);
            } else {
                CircuitGraph.TraceResult p = CircuitGraph.traceFromBlock(coord, CableDomain.POWER, manager.allCables(), topo);
                CircuitGraph.TraceResult d = CircuitGraph.traceFromBlock(coord, CableDomain.DATA, manager.allCables(), topo);
                trace = !p.cableIds().isEmpty() ? p : d;
            }
        }

        if (trace == null || trace.cableIds().isEmpty()) {
            player.sendOverlayMessage(Component.translatable("message.modern_engineering.tester_none"));
            return InteractionResult.SUCCESS;
        }
        String domainLabel = trace.domain() == CableDomain.POWER ? "POWER" : "DATA";
        player.sendOverlayMessage(Component.translatable("message.modern_engineering.tester_summary",
                domainLabel, trace.cableIds().size(), trace.anchorBlocks().size(), trace.glandBlocks().size()));
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.35f, 1.6f);
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("tooltip.modern_engineering.tester"));
    }
}
