package de.maxhenkel.voicechat.api.packets;

public interface StaticSoundPacket extends SoundPacket {
    interface Builder<T extends Builder<T>> extends SoundPacket.Builder<T, StaticSoundPacket> {}
}
