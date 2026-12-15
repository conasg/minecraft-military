package de.maxhenkel.voicechat.api.packets;

public interface StaticSoundPacket {
    interface Builder {
        Builder opusEncodedData(byte[] data);
        StaticSoundPacket build();
    }
}
