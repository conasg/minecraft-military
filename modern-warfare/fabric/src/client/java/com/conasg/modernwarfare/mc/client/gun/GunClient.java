package com.conasg.modernwarfare.mc.client.gun;

/** Sets up everything about guns on the player's side. */
public final class GunClient {

    private GunClient() {
    }

    public static void register() {
        GunHands.register();
        GunCamera.register();
        GunMeshes.register();
    }
}
