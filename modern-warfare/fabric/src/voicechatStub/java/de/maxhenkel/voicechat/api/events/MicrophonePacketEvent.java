package de.maxhenkel.voicechat.api.events;

import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.packets.MicrophonePacket;

public interface MicrophonePacketEvent extends Event {
    VoicechatConnection getSenderConnection();
    MicrophonePacket getPacket();
}
