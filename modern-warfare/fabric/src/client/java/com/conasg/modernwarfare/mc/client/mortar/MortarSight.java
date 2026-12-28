package com.conasg.modernwarfare.mc.client.mortar;

import com.conasg.modernwarfare.core.mortar.MortarArc;
import com.conasg.modernwarfare.mc.client.ShellEffects;
import com.conasg.modernwarfare.mc.mortar.MortarEntity;
import com.conasg.modernwarfare.mc.mortar.MortarPayloads;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The player at a mortar's sight. The server says who that is; here the movement keys become the two wheels. The view turns
 * with the tube, and the mouse only tips it up and down.
 */
public final class MortarSight {

    private static final double[] ZOOMS = {1.5, 3, 6};
    private static final double LOOKS_FOR = 5;
    private static final float STEEPEST = 40;
    /** The eyepiece, from the collar: to the left, up and ahead. */
    private static final double LEFT = 0.1475;
    private static final double UP = 0.118;
    private static final double AHEAD = 0.10;
    /** Ticks for which the keys are shown, and how many times. */
    private static final int HINTS = 240;
    private static final int TIMES = 3;

    @Nullable
    private static MortarEntity mortar;
    private static int zoom = 1;
    private static int left;
    private static int further;
    private static boolean leaving;
    /** The press that opened or closed the sight does nothing else until the button is up again. */
    private static boolean spent;
    private static int since;
    private static int visits;

    private MortarSight() {
    }

    public static void register() {
        ClientTickEvents.START_CLIENT_TICK.register(MortarSight::tick);
        ClientPlayNetworking.registerGlobalReceiver(MortarPayloads.Shot.TYPE, (shot, ctx) -> ShellEffects.mortar(shot.muzzle(), shot.way()));
    }

    public static boolean isOn() {
        return mortar != null;
    }

    @Nullable
    static MortarEntity mortar() {
        return mortar;
    }

    static boolean showsKeys() {
        return visits <= TIMES && since < HINTS;
    }

    public static double magnification() {
        return isOn() && Minecraft.getInstance().options.getCameraType().isFirstPerson() ? ZOOMS[zoom] : 1;
    }

    /** @return whether the wheel is ours */
    public static boolean scroll(double by) {
        if (!isOn() || by == 0) {
            return false;
        }
        zoom = Math.clamp(zoom + (by > 0 ? 1 : -1), 0, ZOOMS.length - 1);
        return true;
    }

    private static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        MortarEntity now = player == null || mc.level == null ? null : worked(player);
        if (now != mortar) {
            if (now != null) {
                player.setXRot(0);
                since = 0;
                for (KeyMapping key : List.of(mc.options.keyLeft, mc.options.keyRight, mc.options.keyUp, mc.options.keyDown, mc.options.keyShift)) {
                    taps(key); // from before
                }
                visits++;
            }
            left = 0;
            further = 0;
            leaving = false;
            spent = true;
        }
        spent &= mc.options.keyUse.isDown();
        mortar = now;
        if (now == null) {
            return;
        }
        since++;
        // A quick tap can be over before anybody looks at the keys
        var keys = mc.options;
        int tappedLeft = taps(keys.keyLeft) - taps(keys.keyRight);
        int tappedFurther = taps(keys.keyUp) - taps(keys.keyDown);
        leaving |= taps(keys.keyShift) > 0;
        left = left == 0 ? tappedLeft : left;
        further = further == 0 ? tappedFurther : further;
        ClientPlayNetworking.send(new MortarPayloads.Crank(now.getId(), left, further, leaving));
    }

    private static int taps(KeyMapping key) {
        int count = 0;
        while (key.consumeClick()) {
            count++;
        }
        return count;
    }

    /** The use button. @return whether it is ours, and so must not use anything in the world */
    public static boolean press() {
        if (isOn() && !spent) {
            leaving = true;
            spent = true;
        }
        return isOn() || spent;
    }

    @Nullable
    private static MortarEntity worked(LocalPlayer player) {
        MortarEntity known = mortar;
        if (known != null && !known.isRemoved() && known.isGunner(player) && known.level() == player.level()) {
            return known;
        }
        for (MortarEntity one : player.level().getEntitiesOfClass(MortarEntity.class, player.getBoundingBox().inflate(LOOKS_FOR))) {
            if (one.isGunner(player)) {
                return one;
            }
        }
        return null;
    }

    /** The movement keys turn the wheels, and sneaking lets go. */
    public static void capture(Input keys) {
        left = (keys.left() ? 1 : 0) - (keys.right() ? 1 : 0);
        further = (keys.forward() ? 1 : 0) - (keys.backward() ? 1 : 0);
        leaving |= keys.shift();
    }

    /** Keeps the player's eyes where the tube points. */
    public static void hold(LocalPlayer player, float partialTick) {
        MortarEntity it = mortar;
        if (it == null) {
            return;
        }
        float yaw = (float) -Math.toDegrees(it.heading(partialTick));
        player.setYRot(yaw);
        player.yRotO = yaw;
        player.setYHeadRot(yaw);
        player.setXRot(Math.clamp(player.getXRot(), -STEEPEST, STEEPEST));
        player.xRotO = player.getXRot();
    }

    public static Vec3 eye(float partialTick) {
        MortarEntity it = mortar;
        if (it == null) {
            return Vec3.ZERO;
        }
        double loft = MortarArc.loft(it.distance(partialTick));
        double heading = it.heading(partialTick);
        double ahead = MortarRenderer.COLLAR * Math.cos(loft) + AHEAD;
        return it.getPosition(partialTick).add(Math.sin(heading) * ahead + Math.cos(heading) * LEFT,
                MortarArc.PIVOT + MortarRenderer.COLLAR * Math.sin(loft) + UP, Math.cos(heading) * ahead - Math.sin(heading) * LEFT);
    }
}
