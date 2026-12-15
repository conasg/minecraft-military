package de.maxhenkel.voicechat.api.packets;

public interface MicrophonePacket {
    byte[] getOpusEncodedData();
    StaticSoundPacket.Builder staticSoundPacketBuilder();
}
