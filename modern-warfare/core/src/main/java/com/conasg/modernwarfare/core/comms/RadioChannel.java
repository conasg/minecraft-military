package com.conasg.modernwarfare.core.comms;

/**
 * Multi-channel military handheld VHF radio state (channels {@code 1..8}, Dual-Watch Guard,
 * power switch, and receiver volume {@code 0..100%}, modeled on AN/PRC-152 / digital VHF sets).
 */
public record RadioChannel(int activeChannel, int guardChannel, boolean poweredOn, int volumePercent) {

    public static final int MIN_CHANNEL = 1;
    public static final int MAX_CHANNEL = 8;
    public static final int DEFAULT_VOLUME = 80;
    public static final RadioChannel DEFAULT = new RadioChannel(1, 0, true, DEFAULT_VOLUME);

    private static final String[] CHANNEL_NAMES = {
            "", "CMD", "AIR", "SQD1", "SQD2", "LOGI", "RCN", "ARTY", "TAC8"
    };

    private static final String[] VHF_FREQS_MHZ = {
            "", "148.125", "148.625", "149.125", "149.625", "150.125", "150.625", "151.125", "151.625"
    };

    public RadioChannel(int activeChannel, int guardChannel) {
        this(activeChannel, guardChannel, true, DEFAULT_VOLUME);
    }

    public RadioChannel {
        activeChannel = clampChannel(activeChannel);
        guardChannel = (guardChannel <= 0) ? 0 : clampChannel(guardChannel);
        if (guardChannel == activeChannel) {
            guardChannel = 0;
        }
        volumePercent = Math.max(0, Math.min(100, volumePercent));
    }

    public boolean receives(int txChannel) {
        if (!poweredOn || volumePercent <= 0) {
            return false;
        }
        return txChannel == activeChannel || (guardChannel > 0 && txChannel == guardChannel);
    }

    public double volumeGain() {
        return poweredOn ? (volumePercent / 100.0) : 0.0;
    }

    public RadioChannel withChannel(int ch) {
        return new RadioChannel(ch, guardChannel, poweredOn, volumePercent);
    }

    public RadioChannel nextChannel() {
        int next = activeChannel >= MAX_CHANNEL ? MIN_CHANNEL : activeChannel + 1;
        return new RadioChannel(next, guardChannel, poweredOn, volumePercent);
    }

    public RadioChannel prevChannel() {
        int prev = activeChannel <= MIN_CHANNEL ? MAX_CHANNEL : activeChannel - 1;
        return new RadioChannel(prev, guardChannel, poweredOn, volumePercent);
    }

    /** Toggles Dual-Watch Guard monitoring on Channel 1 (CMD) when operating on another net. */
    public RadioChannel toggleGuard() {
        if (guardChannel > 0) {
            return new RadioChannel(activeChannel, 0, poweredOn, volumePercent);
        }
        int guard = activeChannel == 1 ? 2 : 1;
        return new RadioChannel(activeChannel, guard, poweredOn, volumePercent);
    }

    public RadioChannel togglePower() {
        return new RadioChannel(activeChannel, guardChannel, !poweredOn, volumePercent);
    }

    public RadioChannel adjustVolume(int deltaPercent) {
        return new RadioChannel(activeChannel, guardChannel, poweredOn, volumePercent + deltaPercent);
    }

    public String frequencyMhz() {
        return VHF_FREQS_MHZ[activeChannel];
    }

    public String channelTag() {
        return CHANNEL_NAMES[activeChannel];
    }

    public String shortLabel() {
        if (!poweredOn) {
            return "RADIO OFF";
        }
        String base = String.format("CH%02d %s", activeChannel, CHANNEL_NAMES[activeChannel]);
        return guardChannel > 0 ? (base + "+G" + guardChannel) : base;
    }

    public static String nameOf(int channel) {
        int c = clampChannel(channel);
        return String.format("CH%02d %s", c, CHANNEL_NAMES[c]);
    }

    public static int clampChannel(int ch) {
        return Math.max(MIN_CHANNEL, Math.min(MAX_CHANNEL, ch));
    }
}
