package com.conasg.modernwarfare.mc.comms;

import com.conasg.modernwarfare.core.comms.RadioDsp;
import com.conasg.modernwarfare.core.comms.RfAttenuation;
import com.conasg.modernwarfare.mc.ModernWarfare;
import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import de.maxhenkel.voicechat.api.opus.OpusDecoder;
import de.maxhenkel.voicechat.api.opus.OpusEncoder;
import de.maxhenkel.voicechat.api.packets.StaticSoundPacket;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Optional Simple Voice Chat plugin (loaded automatically by Fabric ONLY when Simple Voice Chat
 * is installed). Intercepts microphone audio while a player holds Radio PTT with a
 * {@link TacticalRadioItem} equipped in their Comms slot, applies real-time military
 * {@link RadioDsp} driven by {@link com.conasg.modernwarfare.core.comms.CommsMesh} SNR
 * (distance, underground overburden, and enemy EW jamming), and routes it to teammates tuned to
 * the active or Guard channel.
 */
public final class SvcRadioPlugin implements VoicechatPlugin {

    private final Map<UUID, OpusDecoder> decoders = new ConcurrentHashMap<>();
    private final Map<String, OpusEncoder> encoders = new ConcurrentHashMap<>();
    private volatile VoicechatServerApi serverApi;

    @Override
    public String getPluginId() {
        return ModernWarfare.MOD_ID;
    }

    @Override
    public void initialize(VoicechatApi api) {
        // Server API becomes available in VoicechatServerStartedEvent.
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(VoicechatServerStartedEvent.class, this::onServerStarted);
        registration.registerEvent(MicrophonePacketEvent.class, this::onMicrophonePacket);
    }

    private void onServerStarted(VoicechatServerStartedEvent event) {
        this.serverApi = event.getVoicechat();
        decoders.clear();
        encoders.clear();
    }

    private void onMicrophonePacket(MicrophonePacketEvent event) {
        VoicechatServerApi api = this.serverApi;
        if (api == null) {
            return;
        }
        VoicechatConnection senderConn = event.getSenderConnection();
        if (senderConn == null || senderConn.getPlayer() == null) {
            return;
        }
        Object rawPlayer = senderConn.getPlayer().getPlayer();
        if (!(rawPlayer instanceof ServerPlayer speaker)) {
            return;
        }
        // Only intercept when holding Radio PTT with an equipped Tactical Radio in the Comms slot.
        if (!RadioVoiceRouter.isPttActive(speaker.getUUID())) {
            return;
        }
        byte[] opusIn = event.getPacket().getOpusEncodedData();
        if (opusIn == null || opusIn.length == 0) {
            return;
        }

        List<RadioVoiceRouter.RecipientLink> listeners = RadioVoiceRouter.resolveListeners(speaker);
        if (listeners.isEmpty()) {
            return;
        }

        OpusDecoder decoder = decoders.computeIfAbsent(speaker.getUUID(), k -> api.createDecoder());
        short[] rawPcm = decoder.decode(opusIn);
        if (rawPcm == null || rawPcm.length == 0) {
            return;
        }

        for (RadioVoiceRouter.RecipientLink rec : listeners) {
            if (rec.snr() < RfAttenuation.SQUELCH_CUTOFF) {
                continue;
            }
            VoicechatConnection targetConn = api.getConnectionOf(rec.listener().getUUID());
            if (targetConn == null) {
                continue;
            }
            short[] modulated = RadioVoiceRouter.processAudioLeg(
                    speaker.getUUID(), rec.listener().getUUID(), rawPcm, rec.snr(), rec.jamDominated(), rec.volumeGain());
            String encKey = speaker.getUUID() + "->" + rec.listener().getUUID();
            OpusEncoder encoder = encoders.computeIfAbsent(encKey, k -> api.createEncoder());
            byte[] opusOut = encoder.encode(modulated);
            if (opusOut != null && opusOut.length > 0) {
                StaticSoundPacket outPacket = event.getPacket().staticSoundPacketBuilder()
                        .opusEncodedData(opusOut)
                        .build();
                api.sendStaticSoundPacketTo(targetConn, outPacket);
            }
        }
    }
}
