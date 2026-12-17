package com.conasg.modernwarfare.mc.client.ui;

import java.util.function.Supplier;

/**
 * Lightweight client bridge allowing the EUD Tablet and HUD Minimap to display the equipped
 * Tactical Radio's active channel / TX / scrambled status without circular class dependencies.
 */
public final class RadioChannelBridge {

    private static volatile Supplier<String> labelSupplier = () -> "NO COMMS";

    private RadioChannelBridge() {
    }

    public static void setLabelSupplier(Supplier<String> supplier) {
        labelSupplier = supplier != null ? supplier : () -> "NO COMMS";
    }

    public static String activeChannelLabel() {
        String s = labelSupplier.get();
        return (s == null || s.isBlank()) ? "NO COMMS" : s;
    }
}
