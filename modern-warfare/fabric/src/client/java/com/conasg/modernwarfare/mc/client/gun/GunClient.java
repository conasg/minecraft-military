package com.conasg.modernwarfare.mc.client.gun;

import com.conasg.modernwarfare.mc.client.stance.LyingDown;
import com.conasg.modernwarfare.mc.client.jammer.JammerHud;
import com.conasg.modernwarfare.mc.client.jammer.JammerLampLayer;
import com.conasg.modernwarfare.mc.client.jammer.JammerSound;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

/** Sets up everything about guns on the player's side. */
public final class GunClient {

    private GunClient() {
    }

    public static void register() {
        LyingDown.register();
        com.conasg.modernwarfare.mc.client.ragdoll.RagdollView.register();
        com.conasg.modernwarfare.mc.client.medic.LastView.register();
        com.conasg.modernwarfare.mc.client.medic.Paddles.register();
        com.conasg.modernwarfare.mc.client.body.BodyView.register();
        GunHands.register();
        GunCamera.register();
        GunMeshes.register();
        JammerHud.register();
        JammerLampLayer.register();
        ClientTickEvents.END_CLIENT_TICK.register(JammerSound::tick);
    }
}
