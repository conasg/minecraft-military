package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.jetbrains.annotations.Nullable;

/**
 * Where the pilot of a plane at this computer looks. In the air the plane flies there, so their eyes stay on the place in
 * the world while the plane turns beneath them. A key held down lets them look round without steering, and so does looking through the
 * camera ({@link AirSight}). With a tablet, the chat or any other screen open the plane keeps its heading and stops sinking.
 */
public final class PilotLook {

    /** How much of the plane's lean the pilot's head goes along with, and the most it does, in radians. */
    private static final double LEANS = 0.35;
    private static final double MOST_LEAN = 0.5;

    private static boolean looking;
    private static float keptYaw;
    private static float keptPitch;
    /** A screen is open, so nobody is looking where they are going. */
    private static boolean autopilot;

    private PilotLook() {
    }

    /** The plane this player flies, or null. */
    @Nullable
    private static VehicleEntity mine(@Nullable LocalPlayer player) {
        return player != null && player.getVehicle() instanceof VehicleEntity vehicle && vehicle.spec().wing().isPresent()
                && vehicle.driverSeat() == player ? vehicle : null;
    }

    /** From now on their eyes do not steer. Call it before turning them to something else. */
    static void keep(LocalPlayer player) {
        VehicleEntity plane = mine(player);
        if (plane != null && plane.isFlying() && !looking) {
            keptYaw = player.getYRot();
            keptPitch = player.getXRot();
            looking = true;
        }
    }

    static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        VehicleEntity plane = mine(player);
        boolean wanted = plane != null && plane.isFlying() && (VehicleKeys.LOOK_AROUND.isDown() || AirSight.isOn() || mc.gui.screen() != null);
        if (player != null && wanted) {
            keep(player);
        } else if (player != null && looking && plane != null && plane.isFlying()) {
            // Back to where they were flying, or the plane would swerve to wherever they looked last
            player.setYRot(keptYaw);
            player.setXRot(keptPitch);
            player.yRotO = keptYaw;
            player.xRotO = keptPitch;
            player.yHeadRot = keptYaw;
        }
        looking = wanted;
        autopilot = wanted && mc.gui.screen() != null;
        if (autopilot) {
            keptPitch = Math.min(keptPitch, 0);
        }
    }

    static boolean isAutopilot() {
        return autopilot;
    }

    static boolean isLookingAround() {
        return looking;
    }

    /** Whether their eyes stay on the world instead of turning with the plane. */
    public static boolean isSteady(VehicleEntity vehicle) {
        return vehicle.isFlying() && mine(Minecraft.getInstance().player) == vehicle;
    }

    /** Which way in the world they want to go. */
    static Vec3 aim(LocalPlayer player) {
        if (!looking) {
            return GunnerSight.look(player);
        }
        double yaw = Math.toRadians(keptYaw);
        double pitch = Math.toRadians(keptPitch);
        return new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
    }

    /** How far their head tips to the left, in radians. */
    public static double lean(VehicleState now) {
        return Math.clamp(Math.toRadians(FlightHud.bank(now)) * LEANS, -MOST_LEAN, MOST_LEAN);
    }
}
