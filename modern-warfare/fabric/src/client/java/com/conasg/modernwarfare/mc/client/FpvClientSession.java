package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.network.DroneInputPayload;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Input;
import org.jetbrains.annotations.Nullable;

/** Mutable input and view state belonging to one client-side FPV session. */
final class FpvClientSession {
    private final int droneId;
    private int ticks;
    private float stickPitch;
    private float stickRoll;
    private float stickClimb;
    private float bodyYaw;
    private float bodyPitch;
    private float fpvYaw;
    private float fpvPitch;
    private boolean viewInitialized;
    private boolean bellyCam;
    private boolean triggerQueued;
    private boolean landQueued;

    FpvClientSession(int droneId, @Nullable LocalPlayer player) {
        this.droneId = droneId;
        if (player != null) {
            initializeView(player);
        }
    }

    int droneId() {
        return droneId;
    }

    int ticks() {
        return ticks;
    }

    void advanceTick() {
        ticks++;
    }

    boolean bellyCam() {
        return bellyCam;
    }

    void toggleCamera() {
        bellyCam = !bellyCam;
    }

    void queueLand() {
        landQueued = true;
    }

    void queueTrigger() {
        triggerQueued = true;
    }

    void captureMovement(ClientInput input) {
        Input keys = input.keyPresses;
        stickPitch = (keys.forward() ? 1 : 0) - (keys.backward() ? 1 : 0);
        stickRoll = (keys.right() ? 1 : 0) - (keys.left() ? 1 : 0);
        stickClimb = (keys.jump() ? 1 : 0) - (keys.shift() ? 1 : 0);
        // The body stands still while the pilot is in the goggles.
        input.keyPresses = Input.EMPTY;
    }

    void foldViewAndPinBody(LocalPlayer player) {
        if (!viewInitialized) {
            initializeView(player);
        }
        fpvYaw += player.getYRot() - bodyYaw;
        fpvPitch = clampPitch(fpvPitch + player.getXRot() - bodyPitch);
        player.setYRot(bodyYaw);
        player.setXRot(bodyPitch);
        player.yRotO = bodyYaw;
        player.xRotO = bodyPitch;
        player.setYHeadRot(bodyYaw);
        player.yBodyRot = bodyYaw;
    }

    DroneInputPayload nextInput(boolean exit) {
        DroneInputPayload payload = new DroneInputPayload(
                droneId, stickPitch, stickRoll, stickClimb, fpvYaw, exit, triggerQueued, landQueued);
        triggerQueued = false;
        landQueued = false;
        return payload;
    }

    float cameraYaw(LocalPlayer player) {
        if (!viewInitialized) {
            return player.getYRot();
        }
        return fpvYaw + player.getYRot() - bodyYaw;
    }

    float cameraPitch(LocalPlayer player) {
        if (!viewInitialized) {
            return bellyCam ? 90f : player.getXRot();
        }
        return bellyCam ? 90f : clampPitch(fpvPitch + player.getXRot() - bodyPitch);
    }

    private void initializeView(LocalPlayer player) {
        bodyYaw = player.getYRot();
        bodyPitch = player.getXRot();
        fpvYaw = bodyYaw;
        fpvPitch = bodyPitch;
        viewInitialized = true;
    }

    private static float clampPitch(float pitch) {
        return Math.max(-85f, Math.min(85f, pitch));
    }
}
