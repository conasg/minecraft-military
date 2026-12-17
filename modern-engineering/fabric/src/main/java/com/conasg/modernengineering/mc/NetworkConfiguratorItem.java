package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.api.EngineeringNetworkApi;
import com.conasg.modernengineering.api.NetworkDevice;
import com.conasg.modernengineering.core.NetworkIdentity;
import com.conasg.modernengineering.mc.network.OpenConfiguratorPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.function.Consumer;

/**
 * Handheld military Network Configurator:
 * <ul>
 *   <li>Right-click any {@link NetworkDevice} (Radars, Monitors, Batteries, Generators, Launchers,
 *       Turrets, Transceivers, etc.) to open the retro CRT Device &amp; Preset Configurator GUI.</li>
 *   <li>Sneak + Right-click any {@link NetworkDevice} to instantly stamp the currently armed
 *       user preset (VLAN + Encryption Key) onto it without retyping keys.</li>
 *   <li>Right-click air to open the Preset Manager and create/arm your personal saved presets.</li>
 * </ul>
 */
public final class NetworkConfiguratorItem extends Item {

    public NetworkConfiguratorItem(Properties properties) {
        super(properties);
    }

    public static ConfiguratorProfile profileOf(ItemStack stack) {
        ConfiguratorProfile p = stack.get(ModernEngineeringRegistries.CONFIGURATOR_PROFILE);
        return p != null ? p : ConfiguratorProfile.DEFAULT;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        BlockPos clicked = context.getClickedPos();
        BlockEntity be = level.getBlockEntity(clicked);
        if (!(be instanceof NetworkDevice device)) {
            if (!level.isClientSide() && player instanceof ServerPlayer sp) {
                if (!player.isShiftKeyDown()) {
                    openAirScreen(sp, context.getItemInHand());
                } else {
                    sp.sendOverlayMessage(Component.translatable("message.modern_engineering.configurator.not_device"));
                }
            }
            return InteractionResult.SUCCESS;
        }

        if (!level.isClientSide() && level instanceof ServerLevel serverLevel && player instanceof ServerPlayer sp) {
            BlockPos canonical = device.networkCanonicalPos(clicked).immutable();
            if (level.getBlockEntity(canonical) instanceof NetworkDevice masterDev) {
                device = masterDev;
            }
            ItemStack stack = context.getItemInHand();

            if (player.isShiftKeyDown()) {
                if (DimensionInterference.isScrambled(serverLevel)) {
                    sp.sendOverlayMessage(DimensionInterference.scrambledMessage(serverLevel, "CONFIGURATOR"));
                    return InteractionResult.FAIL;
                }
                // Instant-stamp armed preset onto target device!
                ConfiguratorProfile profile = profileOf(stack);
                EngineeringNetworkApi.setDeviceIdentity(serverLevel, canonical, profile.toIdentity());
                // Also configure Wireless Transceiver's radio key if stamping a Radio Base Unit
                if (serverLevel.getBlockEntity(canonical) instanceof WirelessTransceiverBlockEntity radio && profile.hasKey()) {
                    radio.configure(radio.label(), profile.key(), true);
                }
                String custom = EngineeringNetworkApi.customLabel(serverLevel, canonical);
                String name = (custom != null && !custom.isBlank()) ? custom : device.networkDisplayName();
                sp.sendOverlayMessage(Component.translatable(
                        "message.modern_engineering.configurator.stamped",
                        profile.presetName(), name, profile.vlan(),
                        profile.hasKey() ? "KEY SET" : "OPEN"));
                serverLevel.playSound(null, canonical, SoundEvents.UI_BUTTON_CLICK.value(),
                        SoundSource.PLAYERS, 0.7f, 1.55f);
            } else {
                openDeviceScreen(serverLevel, sp, canonical, device, stack);
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!level.isClientSide() && player instanceof ServerPlayer sp) {
            openAirScreen(sp, player.getItemInHand(hand));
        }
        return InteractionResult.SUCCESS;
    }

    public static void openDeviceScreen(ServerLevel level, ServerPlayer player, BlockPos canonical,
                                        NetworkDevice device, ItemStack stack) {
        String custom = EngineeringNetworkApi.customLabel(level, canonical);
        String name = (custom != null && !custom.isBlank()) ? custom : device.networkDisplayName();
        NetworkIdentity id = EngineeringNetworkApi.effectiveIdentity(level, canonical);
        ConfiguratorProfile armed = profileOf(stack);
        ServerPlayNetworking.send(player, new OpenConfiguratorPayload(
                true,
                canonical,
                device.networkDeviceType(),
                name,
                id.vlan(),
                id.isEncrypted(),
                armed.presetName(),
                armed.vlan(),
                armed.hasKey()
        ));
    }

    private static void openAirScreen(ServerPlayer player, ItemStack stack) {
        ConfiguratorProfile armed = profileOf(stack);
        ServerPlayNetworking.send(player, new OpenConfiguratorPayload(
                false,
                BlockPos.ZERO,
                "",
                "",
                armed.vlan(),
                armed.hasKey(),
                armed.presetName(),
                armed.vlan(),
                armed.hasKey()
        ));
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        ConfiguratorProfile p = profileOf(stack);
        tooltip.accept(Component.translatable("tooltip.modern_engineering.configurator.armed",
                p.presetName(), p.vlan(), p.hasKey() ? "KEY SET" : "NO KEY"));
        tooltip.accept(Component.translatable("tooltip.modern_engineering.configurator.help"));
    }
}
