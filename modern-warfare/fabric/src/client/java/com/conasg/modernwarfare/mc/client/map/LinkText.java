package com.conasg.modernwarfare.mc.client.map;

import com.conasg.modernwarfare.core.comms.BaseLink;
import com.conasg.modernwarfare.mc.map.MapOverlayPayload;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** What a tablet says about its link to base, or what is missing for one. */
public final class LinkText {

    private LinkText() {
    }

    public static String of(@Nullable MapOverlayPayload overlay) {
        return overlay == null ? "" : Component.translatable("gui.modern_warfare.link." + overlay.selfLink().id(), overlay.selfSignalPercent()).getString();
    }

    public static boolean isMissing(@Nullable MapOverlayPayload overlay) {
        return overlay != null && overlay.selfLink() != BaseLink.State.LINKED;
    }
}
