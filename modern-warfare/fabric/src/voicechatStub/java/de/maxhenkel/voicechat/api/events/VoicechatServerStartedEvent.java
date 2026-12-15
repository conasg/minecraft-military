package de.maxhenkel.voicechat.api.events;

import de.maxhenkel.voicechat.api.VoicechatServerApi;

public interface VoicechatServerStartedEvent extends Event {
    VoicechatServerApi getVoicechat();
}
