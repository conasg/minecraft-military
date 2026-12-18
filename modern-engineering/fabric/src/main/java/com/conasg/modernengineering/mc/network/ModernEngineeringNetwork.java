package com.conasg.modernengineering.mc.network;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.api.EngineeringNetworkApi;
import com.conasg.modernengineering.api.NetworkDevice;
import com.conasg.modernengineering.core.NetworkIdentity;
import com.conasg.modernengineering.core.PacketRateLimiter;
import com.conasg.modernengineering.mc.BlastDoorBlockEntity;
import com.conasg.modernengineering.mc.CableWorldManager;
import com.conasg.modernengineering.mc.CoalGeneratorBlockEntity;
import com.conasg.modernengineering.mc.ConfiguratorProfile;
import com.conasg.modernengineering.mc.ModernEngineeringRegistries;
import com.conasg.modernengineering.mc.EngineeringMonitorBlockEntity;
import com.conasg.modernengineering.mc.NetworkConfiguratorItem;
import com.conasg.modernengineering.mc.WirelessTransceiverBlockEntity;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

/** Registers S2C and C2S payloads and serverbound handlers for Flexible Cables. */
public final class ModernEngineeringNetwork {

    private static final double INTERACT_REACH_SQ = 12.0 * 12.0;
    private static final double MONITOR_REACH_SQ = 24.0 * 24.0;
    /** Anti-brute-force limit: max 5 failed PIN guesses per 10 seconds per (player, door). */
    private static final PacketRateLimiter<String> PIN_FAIL_LIMITER = new PacketRateLimiter<>(5, 200L);

    private ModernEngineeringNetwork() {
    }

    public static void register() {
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> PIN_FAIL_LIMITER.clear());
        PayloadTypeRegistry.clientboundPlay().register(CableSyncPayload.TYPE, CableSyncPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(CableUpsertPayload.TYPE, CableUpsertPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(CableRemovePayload.TYPE, CableRemovePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(OpenTransceiverPayload.TYPE, OpenTransceiverPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(OpenFocusMonitorPayload.TYPE, OpenFocusMonitorPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(OpenConfiguratorPayload.TYPE, OpenConfiguratorPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(OpenBlastDoorKeypadPayload.TYPE, OpenBlastDoorKeypadPayload.CODEC);

        PayloadTypeRegistry.serverboundPlay().register(CableCutPayload.TYPE, CableCutPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ConfigureTransceiverPayload.TYPE, ConfigureTransceiverPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(MonitorActionPayload.TYPE, MonitorActionPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ConfigureDevicePayload.TYPE, ConfigureDevicePayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(SetConfiguratorProfilePayload.TYPE, SetConfiguratorProfilePayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ToggleGeneratorPayload.TYPE, ToggleGeneratorPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(BlastDoorActionPayload.TYPE, BlastDoorActionPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(CableCutPayload.TYPE, (payload, ctx) -> {
            ServerPlayer player = ctx.player();
            if (!(player.level() instanceof ServerLevel level)) {
                return;
            }
            CableWorldManager manager = CableWorldManager.get(level);
            if (payload.removeWhole()) {
                manager.removeCable(level, player, payload.cableId());
            } else {
                manager.cutCable(level, player, payload.cableId(), payload.segmentIndex());
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(ConfigureTransceiverPayload.TYPE, (payload, ctx) -> {
            ServerPlayer player = ctx.player();
            if (!(player.level() instanceof ServerLevel level) || DimensionInterference.isScrambled(level)) {
                return;
            }
            if (!canInteractBlock(level, player, payload.pos(), INTERACT_REACH_SQ)) {
                return;
            }
            if (level.getBlockEntity(payload.pos()) instanceof WirelessTransceiverBlockEntity radio) {
                radio.configure(payload.label(), payload.newRawKey(), payload.updateKey());
                ServerPlayNetworking.send(player, radio.toOpenPayload(level));
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(MonitorActionPayload.TYPE, (payload, ctx) -> {
            ServerPlayer player = ctx.player();
            if (!(player.level() instanceof ServerLevel level) || DimensionInterference.isScrambled(level)) {
                return;
            }
            if (!canInteractBlock(level, player, payload.masterPos(), MONITOR_REACH_SQ)) {
                return;
            }
            if (!(level.getBlockEntity(payload.masterPos()) instanceof EngineeringMonitorBlockEntity tile)) {
                return;
            }
            EngineeringMonitorBlockEntity master = tile.master();
            if (master == null) {
                return;
            }
            switch (payload.action()) {
                case MonitorActionPayload.ACTION_SET_MODE ->
                        master.setDisplayMode("1".equals(payload.textA()) ? 1 : 0);
                case MonitorActionPayload.ACTION_TOGGLE_DEVICE ->
                        master.toggleDeviceEnabled(level, payload.targetPos());
                case MonitorActionPayload.ACTION_DELETE_LOST ->
                        master.deleteLostDevice(level, payload.targetPos());
                case MonitorActionPayload.ACTION_CLEAR_ALL_LOST ->
                        master.clearAllLost(level);
                case MonitorActionPayload.ACTION_SET_VLAN ->
                        master.updateVlanAndKey(level, payload.textA(), payload.textB());
                default -> {
                }
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(ConfigureDevicePayload.TYPE, (payload, ctx) -> {
            ServerPlayer player = ctx.player();
            if (!(player.level() instanceof ServerLevel level) || DimensionInterference.isScrambled(level)) {
                return;
            }
            ItemStack held = findHeldConfigurator(player);
            if (held.isEmpty()) {
                return;
            }
            BlockPos pos = payload.pos();
            if (!canInteractBlock(level, player, pos, MONITOR_REACH_SQ)) {
                return;
            }
            BlockPos canonical = EngineeringNetworkApi.canonicalDevicePos(level, pos);
            if (!level.isLoaded(canonical) || !(level.getBlockEntity(canonical) instanceof NetworkDevice device)) {
                return;
            }
            if (payload.label() != null && !payload.label().isBlank()) {
                EngineeringNetworkApi.setCustomLabel(level, canonical, payload.label());
            }
            NetworkIdentity existing = EngineeringNetworkApi.effectiveIdentity(level, canonical);
            String keyToSet = payload.updateKey() ? payload.rawKey() : existing.networkKey();
            NetworkIdentity nextId = new NetworkIdentity(payload.vlan(), keyToSet);
            EngineeringNetworkApi.setDeviceIdentity(level, canonical, nextId);
            if (level.getBlockEntity(canonical) instanceof WirelessTransceiverBlockEntity radio) {
                radio.configure(payload.label(), payload.rawKey(), payload.updateKey());
            }
            NetworkConfiguratorItem.openDeviceScreen(level, player, canonical, device, held);
        });

        ServerPlayNetworking.registerGlobalReceiver(SetConfiguratorProfilePayload.TYPE, (payload, ctx) -> {
            ServerPlayer player = ctx.player();
            if (DimensionInterference.isScrambled(player.level())) {
                return;
            }
            ItemStack held = findHeldConfigurator(player);
            if (!held.isEmpty()) {
                held.set(ModernEngineeringRegistries.CONFIGURATOR_PROFILE,
                        new ConfiguratorProfile(payload.presetName(), payload.vlan(), payload.key()));
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(ToggleGeneratorPayload.TYPE, (payload, ctx) -> {
            ServerPlayer player = ctx.player();
            if (!(player.level() instanceof ServerLevel level)) {
                return;
            }
            BlockPos pos = payload.pos();
            if (!canInteractBlock(level, player, pos, INTERACT_REACH_SQ)) {
                return;
            }
            if (level.getBlockEntity(pos) instanceof CoalGeneratorBlockEntity gen) {
                boolean next = !gen.isEnabled();
                gen.setEnabled(next);
                level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.7f, next ? 1.2f : 0.8f);
                player.containerMenu.broadcastChanges();
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(BlastDoorActionPayload.TYPE, (payload, ctx) -> {
            ServerPlayer player = ctx.player();
            if (!(player.level() instanceof ServerLevel level)) {
                return;
            }
            BlockPos pos = payload.masterPos();
            if (!canInteractBlock(level, player, pos, INTERACT_REACH_SQ)) {
                return;
            }
            if (!(level.getBlockEntity(pos) instanceof BlastDoorBlockEntity door)) {
                return;
            }
            switch (payload.action()) {
                case BlastDoorActionPayload.ACTION_UNLOCK -> {
                    String rateKey = player.getUUID() + ":" + pos.asLong();
                    long tick = level.getGameTime();
                    if (!PIN_FAIL_LIMITER.hasBudget(rateKey, tick)) {
                        level.playSound(null, pos, SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.BLOCKS, 0.8f, 0.45f);
                        player.sendOverlayMessage(Component.translatable("message.modern_engineering.blast_door.pin_locked")
                                .withStyle(ChatFormatting.RED));
                        return;
                    }
                    if (door.verifyPin(payload.pin())) {
                        PIN_FAIL_LIMITER.remove(rateKey);
                        door.setOpen(level, true);
                        player.sendOverlayMessage(Component.translatable("message.modern_engineering.blast_door.unlocked")
                                .withStyle(ChatFormatting.GREEN));
                    } else {
                        PIN_FAIL_LIMITER.tryAcquire(rateKey, tick);
                        level.playSound(null, pos, SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.BLOCKS, 0.8f, 0.55f);
                        player.sendOverlayMessage(Component.translatable("message.modern_engineering.blast_door.wrong_pin")
                                .withStyle(ChatFormatting.RED));
                    }
                }
                case BlastDoorActionPayload.ACTION_SET_PIN -> {
                    if (door.setPin(level, payload.pin())) {
                        level.playSound(null, pos, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.BLOCKS, 0.7f, 1.4f);
                        player.sendOverlayMessage(Component.translatable("message.modern_engineering.blast_door.pin_saved")
                                .withStyle(ChatFormatting.GREEN));
                    } else {
                        level.playSound(null, pos, SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.BLOCKS, 0.8f, 0.55f);
                        player.sendOverlayMessage(Component.translatable("message.modern_engineering.blast_door.pin_invalid")
                                .withStyle(ChatFormatting.RED));
                    }
                }
                case BlastDoorActionPayload.ACTION_CLEAR_PIN -> {
                    if (door.clearPin(level)) {
                        level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.7f, 1.1f);
                        player.sendOverlayMessage(Component.translatable("message.modern_engineering.blast_door.pin_cleared")
                                .withStyle(ChatFormatting.YELLOW));
                    }
                }
                default -> {
                }
            }
        });
    }

    private static boolean canInteractBlock(ServerLevel level, ServerPlayer player, BlockPos pos, double maxReachSq) {
        return level.isLoaded(pos)
                && level.getWorldBorder().isWithinBounds(pos)
                && level.mayInteract(player, pos)
                && player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= maxReachSq;
    }

    private static ItemStack findHeldConfigurator(ServerPlayer player) {
        if (player.getMainHandItem().getItem() instanceof NetworkConfiguratorItem) {
            return player.getMainHandItem();
        }
        if (player.getOffhandItem().getItem() instanceof NetworkConfiguratorItem) {
            return player.getOffhandItem();
        }
        return ItemStack.EMPTY;
    }
}
