package de.maxhenkel.voicechat.api.opus;

public interface OpusDecoder {
    short[] decode(byte[] data);
    void close();
}
