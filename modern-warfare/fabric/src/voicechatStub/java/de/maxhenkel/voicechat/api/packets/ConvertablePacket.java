package de.maxhenkel.voicechat.api.packets;

public interface ConvertablePacket {
    StaticSoundPacket.Builder<?> staticSoundPacketBuilder();
}
