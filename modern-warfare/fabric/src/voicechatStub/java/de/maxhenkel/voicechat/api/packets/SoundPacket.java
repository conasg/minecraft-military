package de.maxhenkel.voicechat.api.packets;

public interface SoundPacket extends Packet, ConvertablePacket {
    interface Builder<T extends Builder<T, P>, P extends SoundPacket> {
        T opusEncodedData(byte[] data);

        P build();
    }
}
