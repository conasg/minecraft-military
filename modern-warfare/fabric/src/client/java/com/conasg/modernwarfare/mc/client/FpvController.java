package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.core.vision.VisionProfile;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.network.FpvSessions;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.ClientInput;
import org.jetbrains.annotations.Nullable;

/**
 * Client lifecycle and input adapter for an active FPV drone session.
 *
 * <p>Controls: W/S pitch, A/D strafe, SPACE/SHIFT climb/descend, mouse steers, C toggles belly cam,
 * left-click releases a bomber's payload or fires a strike drone's charge, R lands and then switches the
 * motors off or on, and X exits FPV.
 */
public final class FpvController {

    public static final KeyMapping.Category KEY_CATEGORY = KeyMapping.Category.register(ModernWarfare.id("modern_warfare"));

    /** Whether it is only of use while flying. */
    public static boolean isKey(KeyMapping key) {
        return key == EXIT_KEY || key == CAMERA_KEY || key == LAND_KEY;
    }

    public static final KeyMapping EXIT_KEY = new KeyMapping(
            "key.modern_warfare.fpv_exit", InputConstants.Type.KEYBOARD, InputConstants.KEY_X, KEY_CATEGORY);
    public static final KeyMapping CAMERA_KEY = new KeyMapping(
            "key.modern_warfare.fpv_camera", InputConstants.Type.KEYBOARD, InputConstants.KEY_C, KEY_CATEGORY);

    public static final KeyMapping LAND_KEY = new KeyMapping(
            "key.modern_warfare.fpv_land", InputConstants.Type.KEYBOARD, InputConstants.KEY_R, KEY_CATEGORY);

    @Nullable
    private static FpvClientSession session;

    private FpvController() {
    }

    public static void register() {
        KeyMappingHelper.registerKeyMapping(EXIT_KEY);
        KeyMappingHelper.registerKeyMapping(CAMERA_KEY);
        KeyMappingHelper.registerKeyMapping(LAND_KEY);
        ClientTickEvents.START_CLIENT_TICK.register(FpvController::onClientTickPre);
        ClientTickEvents.END_CLIENT_TICK.register(FpvController::onClientTickPost);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> {
            session = null;
            FpvCameraEffects.disconnect(mc);
        });
    }

    public static boolean active() {
        return session != null;
    }

    public static int sessionTicks() {
        return session != null ? session.ticks() : 0;
    }

    public static boolean bellyCam() {
        return session != null && session.bellyCam();
    }

    @Nullable
    public static DroneEntity drone() {
        Minecraft mc = Minecraft.getInstance();
        if (session == null || mc.level == null) {
            return null;
        }
        return mc.level.getEntity(session.droneId()) instanceof DroneEntity drone ? drone : null;
    }

    /** The drone's thermal camera as a {@link com.conasg.modernwarfare.mc.client.vision.ClientVision.Source}. */
    @Nullable
    public static VisionProfile vision(Minecraft mc) {
        DroneEntity drone = drone();
        return drone != null && drone.isThermalEnabled()
                ? VisionProfile.of(VisionProfile.Sensor.THERMAL_WHITE_HOT, VisionProfile.Display.ANALOG_LINK)
                        .withLinkSignal(drone.signal())
                        .withSpotMeter()
                : null;
    }

    public static void begin(int id) {
        Minecraft mc = Minecraft.getInstance();
        for (KeyMapping key : new KeyMapping[] {EXIT_KEY, CAMERA_KEY, LAND_KEY}) {
            while (key.consumeClick()) {
                // pressed for something else before the flight
            }
        }
        session = new FpvClientSession(id, mc.player);
        DroneEntity drone = drone();
        if (drone != null) {
            FpvCameraEffects.enter(mc, drone);
        }
    }

    public static void end(String reasonKey) {
        Minecraft mc = Minecraft.getInstance();
        session = null;
        FpvCameraEffects.exit(mc);
        if (mc.player != null && !reasonKey.isEmpty()) {
            FpvHud.flashReason(reasonKey);
        }
    }

    public static void captureMovement(ClientInput input) {
        if (session != null) {
            session.captureMovement(input);
        }
    }

    public static void pullTrigger() {
        if (session != null) {
            session.queueTrigger();
        }
    }

    public static float cameraYaw() {
        Minecraft mc = Minecraft.getInstance();
        if (session == null || mc.player == null) {
            return 0f;
        }
        return session.cameraYaw(mc.player);
    }

    public static float cameraPitch() {
        Minecraft mc = Minecraft.getInstance();
        if (session == null || mc.player == null) {
            return 0f;
        }
        return session.cameraPitch(mc.player);
    }

    private static void onClientTickPre(Minecraft mc) {
        if (session == null || mc.player == null || mc.gui.screen() != null) {
            return;
        }
        while (mc.options.keyInventory.consumeClick()
                || mc.options.keyDrop.consumeClick()
                || mc.options.keySwapOffhand.consumeClick()) {
            // drain accidental inventory/drop inputs while flying
        }
    }

    private static void onClientTickPost(Minecraft mc) {
        FpvClientSession current = session;
        if (current == null || mc.player == null || mc.level == null) {
            return;
        }
        DroneEntity drone = drone();
        if (drone == null || drone.isRemoved()) {
            end(FpvSessions.REASON_SIGNAL_LOST);
            return;
        }
        if (mc.getCameraEntity() != drone) {
            FpvCameraEffects.enter(mc, drone);
        }
        current.advanceTick();

        boolean exit = false;
        while (EXIT_KEY.consumeClick()) {
            exit = true;
        }
        while (CAMERA_KEY.consumeClick()) {
            current.toggleCamera();
        }

        while (LAND_KEY.consumeClick()) {
            current.queueLand();
        }

        current.foldViewAndPinBody(mc.player);
        ClientPlayNetworking.send(current.nextInput(exit));

        if (drone.signal() < 0.35f && current.ticks() % 30 == 0) {
            FpvCameraEffects.beep(mc, 0.6f);
        }
        if (drone.batteryCharge() <= 0.15f && current.ticks() % 16 == 0) {
            FpvCameraEffects.beep(mc, 1.9f);
        }
    }
}
