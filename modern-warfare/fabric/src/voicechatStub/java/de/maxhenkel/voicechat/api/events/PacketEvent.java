package de.maxhenkel.voicechat.api.events;

import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.packets.Packet;

/**
 * These stand-ins must have the same parents and type parameters as the real ones: a call is compiled with the types
 * that the method was declared with, and the game does not find it if those differ.
 */
public interface PacketEvent<T extends Packet> extends ServerEvent {
    T getPacket();

    VoicechatConnection getSenderConnection();
}
