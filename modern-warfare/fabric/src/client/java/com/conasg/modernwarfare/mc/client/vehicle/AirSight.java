package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.ArmsSpec;
import com.conasg.modernwarfare.core.vehicle.NoseAim;
import com.conasg.modernwarfare.core.vehicle.RotorSpec;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.ShellPayloads;
import com.conasg.modernwarfare.mc.vehicle.Sightline;
import com.conasg.modernwarfare.mc.vehicle.VehicleArms;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The player at this computer in a seat of an aircraft with weapons. They aim by looking, with the picture in their helmet
 * or, after the use button, through the camera in the nose, which zooms. A pilot does this while flying. A plane goes where
 * its pilot looks, so through the camera it goes on the way it was going ({@link PilotLook}).
 */
public final class AirSight {

    private static final double[] ZOOMS = {2, 4, 12};
    /** How far the camera in the nose turns to either side, and up. */
    private static final float SIDEWAYS = 95.0f;
    private static final float HIGHEST = -35.0f;
    /** Nearer than this, the camera and the eye see things from too different places. */
    private static final double NEAREST = 6.0;
    /** How much bigger things look to somebody bent over the sights of a door gun. */
    private static final double LEANT_IN = 1.7;

    @Nullable
    private static VehicleEntity vehicle;
    private static boolean on;
    /** Bent over the sights of a door gun, which has no camera. */
    private static boolean leansIn;
    private static boolean thermal;
    private static int zoom;
    private static ShellKind kind = ShellKind.CHAIN_GUN;
    /** The use button is still down from last time. */
    private static boolean pressed;
    /** The fire button went down since the last tick. It may be up again already. */
    private static boolean tapped;
    private static boolean firing;
    /** The fire button was already down when they sat down or closed a screen. */
    private static boolean stale;
    private static int ticks;
    private static Vec3 aimed = new Vec3(0, 0, 1);

    private AirSight() {
    }

    /** The weapons this player can use now, or null. */
    @Nullable
    private static VehicleArms mine(@Nullable LocalPlayer player) {
        if (player == null || !(player.getVehicle() instanceof VehicleEntity ridden) || ridden.damage().isWreck()) {
            return null;
        }
        VehicleArms arms = ridden.arms();
        int seat = ridden.seatOf(player);
        return arms == null || seat < 0 || arms.choices(seat).isEmpty() ? null : arms;
    }

    /** Whether the fire button belongs to an aircraft's weapons. */
    public static boolean isArmed() {
        return mine(Minecraft.getInstance().player) != null;
    }

    /** Whether the player looks through the camera in the nose. */
    public static boolean isOn() {
        return on;
    }

    static boolean isThermal() {
        return on && thermal;
    }

    static double magnification() {
        return on ? ZOOMS[zoom] : leansIn ? LEANT_IN : 1;
    }

    static ShellKind kind() {
        return kind;
    }

    /** Ticks since they sat down. */
    static int ticks() {
        return ticks;
    }

    /** Whether their eyes stay on something in the world while the machine turns below. */
    static boolean isSteady(VehicleEntity which) {
        return vehicle == which && (on || (firing && kind == ShellKind.ROCKET));
    }

    /** The player has pressed the fire button. */
    public static void pull() {
        tapped = true;
        SeatHints.used(Minecraft.getInstance().options.keyAttack);
    }

    /** The player has pressed the use button. @return whether that was meant for the sight */
    public static boolean toggle() {
        LocalPlayer player = Minecraft.getInstance().player;
        VehicleArms arms = mine(player);
        if (player == null || arms == null) {
            return false;
        }
        if (pressed) {
            return true;
        }
        var held = player.getMainHandItem();
        if (!on && GunnerSight.isForUse(held)) {
            return false;
        }
        pressed = true;
        SeatHints.toggled();
        if (hasDoorGun(arms, player)) {
            leansIn = !leansIn;
        } else if (on) {
            leave(player);
        } else {
            enter(player);
        }
        return true;
    }

    static boolean hasDoorGun(VehicleArms arms, LocalPlayer player) {
        return arms.spec().doorOf(arms.vehicle().seatOf(player)) >= 0;
    }

    /** The camera goes on looking at what the eye looked at. */
    private static void enter(LocalPlayer player) {
        Minecraft.getInstance().options.setCameraType(CameraType.FIRST_PERSON);
        PilotLook.keep(player);
        on = true;
        face(player, aimed);
        player.playSound(SoundEvents.SPYGLASS_USE, 0.6f, 1.0f);
    }

    /** And the eye goes on looking at what the camera looked at. */
    private static void leave(LocalPlayer player) {
        on = false;
        VehicleEntity ridden = vehicle;
        if (ridden != null && player.getVehicle() == ridden) {
            player.playSound(SoundEvents.SPYGLASS_STOP_USING, 0.6f, 1.0f);
            if (PilotLook.isLookingAround()) {
                return; // it turns their eyes back to where they were flying
            }
            VehicleState state = ridden.state();
            Vec3 local = state.rotation().inverse().rotate(aimed);
            player.setYRot((float) (VehicleDriver.heading() - Math.toDegrees(Math.atan2(local.x(), local.z()))));
            player.setXRot((float) -Math.toDegrees(Math.asin(Math.clamp(local.y(), -1, 1))));
            still(player);
        }
    }

    private static void face(LocalPlayer player, Vec3 way) {
        player.setYRot((float) Math.toDegrees(Math.atan2(-way.x(), way.z())));
        player.setXRot((float) -Math.toDegrees(Math.asin(Math.clamp(way.y(), -1, 1))));
        still(player);
    }

    private static void still(LocalPlayer player) {
        player.yRotO = player.getYRot();
        player.xRotO = player.getXRot();
        player.yHeadRot = player.getYRot();
    }

    /** Called every tick by the gunner's sight, which shares its keys. */
    static void tick(Minecraft mc, boolean change, boolean hot) {
        LocalPlayer player = mc.player;
        pressed &= mc.options.keyUse.isDown();
        VehicleArms arms = mine(player);
        if (player == null || arms == null) {
            if (on && player != null) {
                leave(player);
            }
            on = false;
            leansIn = false;
            firing = false;
            tapped = false;
            vehicle = null;
            return;
        }
        if (vehicle != arms.vehicle()) {
            vehicle = arms.vehicle();
            ticks = 0;
            stale = true;
        }
        ticks++;
        leansIn = leansIn && hasDoorGun(arms, player);
        if (on && !mc.options.getCameraType().isFirstPerson()) {
            leave(player);
        }
        List<ShellKind> choices = arms.choices(arms.vehicle().seatOf(player));
        if (change || !choices.contains(kind)) {
            kind = change ? ArmsSpec.after(kind, choices) : choices.getFirst();
            stale = mc.options.keyAttack.isDown();
            if (change) {
                player.playSound(SoundEvents.LEVER_CLICK, 0.5f, 0.8f);
            }
        }
        if (hot && on) {
            thermal = !thermal;
            player.playSound(SoundEvents.LEVER_CLICK, 0.4f, 1.4f);
        }
        boolean free = mc.gui.screen() == null;
        stale = (stale || !free) && mc.options.keyAttack.isDown();
        firing = free && !stale && (tapped || mc.options.keyAttack.isDown());
        tapped = false;
        aimed = aim(mc, arms);
        ClientPlayNetworking.send(new ShellPayloads.Aim(Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-aimed.x(), aimed.z()))),
                (float) -Math.toDegrees(Math.asin(Math.clamp(aimed.y(), -1, 1))), firing, on, kind));
    }

    /**
     * Which way the camera in the nose has to look to see what is in the middle of the screen. The two are a little apart,
     * and a long way apart when the player sees the machine from behind.
     */
    private static Vec3 aim(Minecraft mc, VehicleArms arms) {
        Camera camera = mc.gameRenderer.mainCamera();
        Vec3 look = on && mc.player != null ? GunnerSight.look(mc.player)
                : new Vec3(camera.forwardVector().x(), camera.forwardVector().y(), camera.forwardVector().z());
        if (on || mc.level == null) {
            return look;
        }
        Vec3 nose = arms.sight(mc.player == null ? -1 : arms.vehicle().seatOf(mc.player), 1.0f);
        Vec3 eye = Conv.core(camera.position());
        // From level with the nose on, or it would find whatever is between the machine and somebody looking from behind
        Vec3 from = eye.add(look.scale(Math.max(0, nose.sub(eye).dot(look))));
        double range = Sightline.measure(mc.level, arms.vehicle(), Conv.mc(from), Conv.mc(look));
        return from.add(look.scale(Math.max(range, NEAREST))).sub(nose).normalize();
    }

    /** With rockets chosen and the fire button held, the pilot's feet bring the nose round. Else what the keys say. */
    static double steer(VehicleEntity ridden, double keys) {
        VehicleArms arms = ridden.arms();
        RotorSpec rotor = ridden.spec().rotor().orElse(null);
        if (arms == null || rotor == null || !firing || kind != ShellKind.ROCKET || keys != 0) {
            return keys;
        }
        return arms.noseAim(aimed).steer(rotor, ridden.state().velocity().horizontalLength());
    }

    static boolean isFiring() {
        return firing;
    }

    /** How far the nose still has to turn, in degrees. */
    static NoseAim noseAim(VehicleArms arms) {
        return arms.noseAim(aimed);
    }

    /** @return whether the wheel was meant for the sight */
    static boolean scroll(double by) {
        if (!on || by == 0) {
            return false;
        }
        zoom = Math.clamp(zoom + (by > 0 ? 1 : -1), 0, ZOOMS.length - 1);
        SeatHints.zoomed();
        return true;
    }

    /** Keeps the camera within what it can turn to. */
    public static void hold(LocalPlayer player, VehicleEntity ridden, float partialTick) {
        float ahead = (float) ridden.state(partialTick).yawDegrees();
        float across = Mth.wrapDegrees(player.getYRot() - ahead);
        if (Math.abs(across) > SIDEWAYS && ridden.spec().wing().isEmpty()) { // a plane's hangs below it and looks all round
            player.setYRot(player.getYRot() - across + Math.clamp(across, -SIDEWAYS, SIDEWAYS));
        }
        player.setXRot(Math.max(player.getXRot(), HIGHEST));
    }

    /** Which way the camera in the nose has to look to see what the player looks at. */
    static Vec3 aimed() {
        return aimed;
    }
}
