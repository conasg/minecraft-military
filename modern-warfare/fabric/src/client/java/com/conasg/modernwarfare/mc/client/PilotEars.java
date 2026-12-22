package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.client.mixin.CameraAccessor;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.jetbrains.annotations.Nullable;

/**
 * The goggles carry pictures, not sound. While flying a drone the player goes on hearing from where they
 * stand: the drone buzzing away into the distance, and whatever is creeping up behind them.
 */
public final class PilotEars {

    private static boolean soundIsAsking;

    private PilotEars() {
    }

    /** Around anything the sound engine does on the main thread. */
    public static void soundIsAsking(boolean asking) {
        soundIsAsking = asking;
    }

    /** Where the player hears from, for sound code asking for the camera; null for everyone else. */
    @Nullable
    public static Camera forCaller() {
        return FpvController.active() && (soundIsAsking || !RenderSystem.isOnRenderThread()) ? camera() : null;
    }

    /** A camera at the player's own head, or null when they are not flying. */
    @Nullable
    public static Camera camera() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (!FpvController.active() || player == null) {
            return null;
        }
        Camera ears = new Camera();
        ears.setEntity(player);
        CameraAccessor aim = (CameraAccessor) ears;
        aim.modernWarfare$setPosition(player.getEyePosition());
        aim.modernWarfare$setRotation(player.getYRot(), player.getXRot());
        aim.modernWarfare$setInitialized(true);
        return ears;
    }
}
