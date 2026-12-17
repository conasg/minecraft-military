package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.core.CableState;
import com.conasg.modernengineering.core.CableType;
import com.conasg.modernengineering.core.Vec3d;
import net.minecraft.ChatFormatting;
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
import net.minecraft.world.level.block.state.BlockState;

import java.util.Optional;
import java.util.function.Consumer;

/**
 * Short-range Internal Wiring Tool ({@value #MAX_SPAN} blocks per hop, daisy-chainable) for clean
 * concealed indoor wiring of rooms, bunkers, monitors, machines, switches, and lighting.
 * <ul>
 *   <li>Right-click any device/block to anchor, then click subsequent blocks within 16m to chain
 *       invisible Power+Data links ({@code A -> B -> C -> D}).</li>
 *   <li>Clicking an already-linked pair toggles that concealed wire OFF cleanly.</li>
 *   <li>Sneak + right-click a block finishes the chain at that stop; sneak + right-click air clears anchor.</li>
 *   <li>All concealed links stay 100% hidden until you hold the Wiring Tool, Cable Tester, or Cutters.</li>
 * </ul>
 */
public final class ConcealedWiringToolItem extends Item {

    public static final double MAX_SPAN = CableType.CONCEALED.spec().maxSpan();

    public ConcealedWiringToolItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        ItemStack stack = context.getItemInHand();
        BlockPos clickedPos = context.getClickedPos();
        BlockState state = level.getBlockState(clickedPos);
        if (state.getCollisionShape(level, clickedPos).isEmpty()) {
            return InteractionResult.PASS;
        }

        CableAnchorData existing = stack.get(ModernEngineeringRegistries.CABLE_ANCHOR);
        CableAnchorData clickedAnchor = new CableAnchorData(
                clickedPos.immutable(),
                clickedPos.getX() + 0.5, clickedPos.getY() + 0.5, clickedPos.getZ() + 0.5,
                0.0, 1.0, 0.0,
                Optional.empty()
        );

        if (existing == null) {
            if (!level.isClientSide()) {
                stack.set(ModernEngineeringRegistries.CABLE_ANCHOR, clickedAnchor);
                player.sendOverlayMessage(Component.translatable("message.modern_engineering.wiring_anchor", clickedPos.toShortString()));
                level.playSound(null, clickedPos, SoundEvents.COPPER_PLACE, SoundSource.PLAYERS, 0.55f, 1.45f);
            }
            return InteractionResult.SUCCESS;
        }

        BlockPos fromPos = existing.blockPos();
        if (fromPos.equals(clickedPos)) {
            if (!level.isClientSide()) {
                stack.remove(ModernEngineeringRegistries.CABLE_ANCHOR);
                player.sendOverlayMessage(Component.translatable("message.modern_engineering.anchor_cleared"));
                level.playSound(null, clickedPos, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.4f, 0.9f);
            }
            return InteractionResult.SUCCESS;
        }

        double dist = new Vec3d(fromPos.getX() + 0.5, fromPos.getY() + 0.5, fromPos.getZ() + 0.5)
                .distanceTo(new Vec3d(clickedPos.getX() + 0.5, clickedPos.getY() + 0.5, clickedPos.getZ() + 0.5));
        if (dist > MAX_SPAN) {
            if (!level.isClientSide()) {
                player.sendOverlayMessage(Component.translatable("message.modern_engineering.wiring_too_far",
                        String.format("%.1f", dist), (int) MAX_SPAN));
                level.playSound(null, clickedPos, SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.PLAYERS, 0.5f, 0.65f);
            }
            return InteractionResult.FAIL;
        }

        if (!level.isClientSide() && level instanceof ServerLevel serverLevel) {
            if (!LightSwitchBlock.validateAndAuthorizeDoorLink(serverLevel, fromPos, clickedPos, player)) {
                stack.remove(ModernEngineeringRegistries.CABLE_ANCHOR);
                return InteractionResult.FAIL;
            }
            CableWorldManager manager = CableWorldManager.get(serverLevel);
            CableState created = manager.toggleConcealedLink(serverLevel, fromPos, clickedPos);
            if (created == null) {
                // Toggled off existing concealed link
                stack.remove(ModernEngineeringRegistries.CABLE_ANCHOR);
                player.sendOverlayMessage(Component.translatable("message.modern_engineering.wiring_disconnected"));
                level.playSound(null, clickedPos, SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 0.55f, 1.3f);
            } else if (player.isShiftKeyDown()) {
                // Opt-in Sneak-chain: keep destination anchored for rapid A -> B -> C room wiring
                stack.set(ModernEngineeringRegistries.CABLE_ANCHOR, clickedAnchor);
                player.sendOverlayMessage(Component.translatable("message.modern_engineering.wiring_chained",
                        String.format("%.1f", dist)));
                level.playSound(null, clickedPos, SoundEvents.COPPER_PLACE, SoundSource.PLAYERS, 0.6f, 1.65f);
            } else {
                // Default: place single wire cleanly and clear anchor (no lingering stuck anchor!)
                stack.remove(ModernEngineeringRegistries.CABLE_ANCHOR);
                player.sendOverlayMessage(Component.translatable("message.modern_engineering.wiring_linked",
                        String.format("%.1f", dist)));
                level.playSound(null, clickedPos, SoundEvents.COPPER_PLACE, SoundSource.PLAYERS, 0.6f, 1.65f);
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown() && stack.has(ModernEngineeringRegistries.CABLE_ANCHOR)) {
            if (!level.isClientSide()) {
                stack.remove(ModernEngineeringRegistries.CABLE_ANCHOR);
                player.sendOverlayMessage(Component.translatable("message.modern_engineering.anchor_cleared"));
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("tooltip.modern_engineering.wiring_tool.line1").withStyle(ChatFormatting.GRAY));
        tooltip.accept(Component.translatable("tooltip.modern_engineering.wiring_tool.line2").withStyle(ChatFormatting.DARK_AQUA));
        CableAnchorData anchor = stack.get(ModernEngineeringRegistries.CABLE_ANCHOR);
        if (anchor != null) {
            tooltip.accept(Component.translatable("tooltip.modern_engineering.spool.anchored", anchor.blockPos().toShortString())
                    .withStyle(ChatFormatting.AQUA));
        }
    }
}
