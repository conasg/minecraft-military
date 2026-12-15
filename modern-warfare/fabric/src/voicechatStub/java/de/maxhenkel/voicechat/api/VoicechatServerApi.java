package de.maxhenkel.voicechat.api;

import de.maxhenkel.voicechat.api.packets.StaticSoundPacket;
import java.util.UUID;

public interface VoicechatServerApi extends VoicechatApi {
    VoicechatConnection getConnectionOf(UUID playerUuid);
    void sendStaticSoundPacketTo(VoicechatConnection connection, StaticSoundPacket packet);
}
