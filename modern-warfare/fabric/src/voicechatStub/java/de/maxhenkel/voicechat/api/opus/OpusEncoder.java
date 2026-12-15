package de.maxhenkel.voicechat.api.opus;

public interface OpusEncoder {
    byte[] encode(short[] rawAudio);
    void close();
}
