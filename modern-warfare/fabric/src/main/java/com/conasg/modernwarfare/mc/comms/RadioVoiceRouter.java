package com.conasg.modernwarfare.mc.comms;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.core.PacketRateLimiter;
import com.conasg.modernwarfare.core.comms.CommsMesh;
import com.conasg.modernwarfare.core.comms.RadioChannel;
import com.conasg.modernwarfare.core.comms.RadioDsp;
import com.conasg.modernwarfare.core.comms.RfAttenuation;
import com.conasg.modernwarfare.mc.medic.Wounds;
import com.conasg.modernwarfare.mc.map.ReconServerManager;
import com.conasg.modernwarfare.mc.network.ModernWarfareNetwork;
import com.conasg.modernwarfare.mc.team.PlayerCommsAccess;
import com.conasg.modernwarfare.mc.team.TeamManager;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Authoritative server-side multi-channel VHF radio router (voice via SVC + SMS via radio GUI &amp; {@code /r}).
 */
public final class RadioVoiceRouter {

    private static final Set<UUID> PTT_ACTIVE = ConcurrentHashMap.newKeySet();
    private static final Map<String, RadioDsp.Session> DSP_SESSIONS = new ConcurrentHashMap<>();
    private static final PacketRateLimiter<UUID> SMS_LIMITER = new PacketRateLimiter<>(3, 40L);

    public record RecipientLink(
            ServerPlayer listener,
            double snr,
            boolean jamDominated,
            int channel,
            double volumeGain
    ) {
    }

    private RadioVoiceRouter() {
    }

    public static void register() {
        PlayerCommsAccess.setProvider(CommsSlotContainer::getCommsItem);

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                CommsSlotContainer.syncToClient(handler.getPlayer()));

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID pid = handler.getPlayer().getUUID();
            PTT_ACTIVE.remove(pid);
            SMS_LIMITER.remove(pid);
            DSP_SESSIONS.keySet().removeIf(k -> k.startsWith(pid.toString()) || k.endsWith(pid.toString()));
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            PTT_ACTIVE.clear();
            SMS_LIMITER.clear();
            DSP_SESSIONS.clear();
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(Commands.literal("r")
                        .then(Commands.argument("message", StringArgumentType.greedyString())
                                .executes(ctx -> {
                                    ServerPlayer sender = ctx.getSource().getPlayerOrException();
                                    return sendRadioText(sender, StringArgumentType.getString(ctx, "message"));
                                }))));
    }

    public static boolean isPttActive(UUID playerId) {
        return PTT_ACTIVE.contains(playerId);
    }

    public static void handleControl(ServerPlayer player, RadioControlPayload payload) {
        if (Wounds.is(player)) {
            PTT_ACTIVE.remove(player.getUUID());
            return;
        }
        if (DimensionInterference.isScrambled(player.level())
                && payload.action() != RadioControlPayload.ACTION_TOGGLE_POWER) {
            PTT_ACTIVE.remove(player.getUUID());
            if (payload.action() == RadioControlPayload.ACTION_PTT_START
                    || payload.action() == RadioControlPayload.ACTION_SEND_TEXT) {
                player.sendOverlayMessage(DimensionInterference.scrambledMessage(player.level(), "RADIO"));
            }
            return;
        }
        ItemStack radio = TacticalRadioItem.findAccessibleRadio(player);
        boolean inCommsSlot = radio == CommsSlotContainer.getCommsItem(player) && !radio.isEmpty();
        boolean hasRadio = !radio.isEmpty();

        switch (payload.action()) {
            case RadioControlPayload.ACTION_SET_CHANNEL -> {
                if (!hasRadio) return;
                RadioChannel updated = TacticalRadioItem.channelOf(radio).withChannel(payload.value());
                applyRadioUpdate(player, radio, updated, inCommsSlot);
            }
            case RadioControlPayload.ACTION_NEXT_CHANNEL -> {
                if (!hasRadio) return;
                RadioChannel updated = TacticalRadioItem.channelOf(radio).nextChannel();
                applyRadioUpdate(player, radio, updated, inCommsSlot);
            }
            case RadioControlPayload.ACTION_PREV_CHANNEL -> {
                if (!hasRadio) return;
                RadioChannel updated = TacticalRadioItem.channelOf(radio).prevChannel();
                applyRadioUpdate(player, radio, updated, inCommsSlot);
            }
            case RadioControlPayload.ACTION_TOGGLE_GUARD -> {
                if (!hasRadio) return;
                RadioChannel updated = TacticalRadioItem.channelOf(radio).toggleGuard();
                applyRadioUpdate(player, radio, updated, inCommsSlot);
            }
            case RadioControlPayload.ACTION_TOGGLE_POWER -> {
                if (!hasRadio) return;
                RadioChannel updated = TacticalRadioItem.channelOf(radio).togglePower();
                if (!updated.poweredOn()) {
                    PTT_ACTIVE.remove(player.getUUID());
                }
                applyRadioUpdate(player, radio, updated, inCommsSlot);
            }
            case RadioControlPayload.ACTION_ADJUST_VOLUME -> {
                if (!hasRadio) return;
                RadioChannel updated = TacticalRadioItem.channelOf(radio).adjustVolume(payload.value());
                applyRadioUpdate(player, radio, updated, inCommsSlot);
            }
            case RadioControlPayload.ACTION_PTT_START -> {
                if (hasRadio && TacticalRadioItem.channelOf(radio).poweredOn()) {
                    PTT_ACTIVE.add(player.getUUID());
                    long tick = player.level().getServer().overworld().getGameTime();
                    ReconServerManager.markRadioTransmitting(player.getUUID(), tick + 20L);
                }
            }
            case RadioControlPayload.ACTION_PTT_STOP -> PTT_ACTIVE.remove(player.getUUID());
            case RadioControlPayload.ACTION_SEND_TEXT -> sendRadioText(player, payload.text());
            default -> {
            }
        }
    }

    private static void applyRadioUpdate(ServerPlayer player, ItemStack radio, RadioChannel updated, boolean inCommsSlot) {
        TacticalRadioItem.setChannel(radio, updated);
        if (inCommsSlot) {
            CommsSlotContainer.syncToClient(player);
        } else {
            player.getInventory().setChanged();
            player.inventoryMenu.broadcastFullState();
        }
    }

    /**
     * Resolves teammates currently powered ON &amp; tuned to the speaker's active channel (or Guard),
     * with live {@link CommsMesh} SNR, jamming state, and receiver volume gain.
     */
    public static List<RecipientLink> resolveListeners(ServerPlayer speaker) {
        if (DimensionInterference.isScrambled(speaker.level())) {
            PTT_ACTIVE.remove(speaker.getUUID());
            return List.of();
        }
        ItemStack speakerItem = TacticalRadioItem.findAccessibleRadio(speaker);
        if (!(speakerItem.getItem() instanceof TacticalRadioItem)) {
            return List.of();
        }
        RadioChannel txCfg = TacticalRadioItem.channelOf(speakerItem);
        if (!txCfg.poweredOn()) {
            return List.of();
        }
        ServerLevel level = speaker.level();
        MinecraftServer server = level.getServer();
        String teamId = TeamManager.teamIdOf(speaker);
        if (teamId.isEmpty()) {
            return List.of();
        }
        int txChannel = txCfg.activeChannel();
        long gameTick = server.overworld().getGameTime();
        ReconServerManager.markRadioTransmitting(speaker.getUUID(), gameTick + 16L);

        List<RecipientLink> out = new ArrayList<>();
        for (ServerPlayer listener : server.getPlayerList().getPlayers()) {
            if (listener == speaker || !listener.isAlive() || listener.level() != level) {
                continue;
            }
            if (!teamId.equals(TeamManager.teamIdOf(listener))) {
                continue;
            }
            // Receiving is always-on whenever a powered radio is in the Comms slot (or held in hand)
            ItemStack rxItem = TacticalRadioItem.findAccessibleRadio(listener);
            if (!(rxItem.getItem() instanceof TacticalRadioItem)) {
                continue;
            }
            RadioChannel rxCh = TacticalRadioItem.channelOf(rxItem);
            if (!rxCh.receives(txChannel)) {
                continue;
            }
            CommsMesh.MeshLink link = CommsWorldRegistry.evaluatePointToPoint(
                    level, teamId,
                    speaker.position(), CommsMesh.HANDHELD_DIRECT_RANGE, 0.0,
                    listener.position(), CommsMesh.HANDHELD_DIRECT_RANGE, 0.0);
            out.add(new RecipientLink(listener, link.snr(), link.signal().jamDominated(), txChannel, rxCh.volumeGain()));
        }
        return out;
    }

    /** Runs stateful military radio DSP and applies receiver volume scaling for one audio leg. */
    public static short[] processAudioLeg(UUID speakerId, UUID listenerId, short[] rawPcm,
                                          double snr, boolean jamDominated, double volumeGain) {
        String key = speakerId + "->" + listenerId;
        RadioDsp.Session session = DSP_SESSIONS.computeIfAbsent(
                key, k -> new RadioDsp.Session(RadioDsp.DEFAULT_SAMPLE_RATE, k.hashCode() * 0x9E3779B97F4A7C15L));
        short[] copy = java.util.Arrays.copyOf(rawPcm, rawPcm.length);
        session.processFrame(copy, snr, jamDominated);
        if (volumeGain < 0.999) {
            double g = Math.max(0.0, Math.min(1.0, volumeGain));
            for (int i = 0; i < copy.length; i++) {
                copy[i] = (short) Math.round(copy[i] * g);
            }
        }
        return copy;
    }

    public static int sendRadioText(ServerPlayer sender, String rawMessage) {
        if (Wounds.is(sender)) {
            return 0;
        }
        if (DimensionInterference.isScrambled(sender.level())) {
            sender.sendOverlayMessage(DimensionInterference.scrambledMessage(sender.level(), "RADIO"));
            return 0;
        }
        String message = rawMessage == null ? "" : rawMessage.trim();
        if (message.isEmpty()) {
            return 0;
        }
        if (message.length() > 140) {
            message = message.substring(0, 140);
        }
        if (!SMS_LIMITER.tryAcquire(sender.getUUID(), sender.level().getGameTime())) {
            sender.sendOverlayMessage(Component.literal("[RADIO] Transmit cooldown — wait a moment.")
                    .withStyle(ChatFormatting.YELLOW));
            return 0;
        }
        ItemStack radio = TacticalRadioItem.findAccessibleRadio(sender);
        if (!(radio.getItem() instanceof TacticalRadioItem)) {
            sender.sendOverlayMessage(Component.literal("[RADIO] Equip a Tactical Radio in your Comms slot first.")
                    .withStyle(ChatFormatting.RED));
            return 0;
        }
        RadioChannel txCfg = TacticalRadioItem.channelOf(radio);
        if (!txCfg.poweredOn()) {
            sender.sendOverlayMessage(Component.literal("[RADIO] Radio is powered OFF.")
                    .withStyle(ChatFormatting.RED));
            return 0;
        }

        int txCh = txCfg.activeChannel();
        String senderName = sender.getName().getString();
        String prefix = "[" + RadioChannel.nameOf(txCh) + "] " + senderName + ": ";
        sender.sendSystemMessage(Component.literal(prefix + message).withStyle(ChatFormatting.AQUA));
        ModernWarfareNetwork.sendToPlayer(sender,
                new RadioMessagePayload(txCh, senderName, message, 100, false, true));

        List<RecipientLink> listeners = resolveListeners(sender);
        int delivered = 0;
        for (RecipientLink rec : listeners) {
            if (rec.snr() < RfAttenuation.SQUELCH_CUTOFF) {
                continue;
            }
            String degraded = garbleText(message, rec.snr(), rec.jamDominated());
            int sigPct = (int) Math.round(rec.snr() * 100.0);
            ChatFormatting col = rec.jamDominated() ? ChatFormatting.RED
                    : rec.snr() >= 0.65 ? ChatFormatting.AQUA : ChatFormatting.YELLOW;
            String tag = rec.jamDominated() ? " [JAM]" : rec.snr() < 0.55 ? " [WEAK]" : "";
            rec.listener().sendSystemMessage(Component.literal(prefix + degraded + tag).withStyle(col));
            ModernWarfareNetwork.sendToPlayer(rec.listener(),
                    new RadioMessagePayload(txCh, senderName, degraded, sigPct, rec.jamDominated(), false));
            delivered++;
        }
        return delivered + 1;
    }

    private static String garbleText(String text, double snr, boolean jammed) {
        if (snr >= 0.72 && !jammed) {
            return text;
        }
        double dropChance = Math.min(0.75, (1.0 - snr) * (jammed ? 0.85 : 0.60));
        Random rng = new Random(text.hashCode() ^ System.nanoTime());
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch != ' ' && rng.nextDouble() < dropChance) {
                sb.append(jammed ? '#' : (rng.nextBoolean() ? '*' : '-'));
            } else {
                sb.append(ch);
            }
        }
        return sb.toString();
    }
}
