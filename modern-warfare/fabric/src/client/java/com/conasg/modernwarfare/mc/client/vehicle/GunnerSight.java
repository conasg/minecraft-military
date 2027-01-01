package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.mc.vehicle.VehiclePayloads;
import com.conasg.modernwarfare.mc.client.gun.GunHands;
import com.conasg.modernwarfare.mc.client.mortar.MortarSight;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.FlakControl;
import com.conasg.modernwarfare.core.vehicle.LauncherSpec;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vision.VisionProfile;
import com.conasg.modernwarfare.mc.comms.TacticalRadioItem;
import com.conasg.modernwarfare.mc.map.TacticalTabletItem;
import com.conasg.modernwarfare.mc.vehicle.ShellBoxItem;
import com.conasg.modernwarfare.mc.vehicle.ShellPayloads;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernwarfare.mc.vehicle.VehicleTurret;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * The gunner's eye at the sight of a turret. While it is there the player looks in a direction in the world, whatever
 * the vehicle does below, and the turret follows as fast as its motors allow. The commander shares the sight: whoever does
 * not have the gun sees what the other one looks at.
 */
public final class GunnerSight {

    private static final double[] ZOOMS = {2, 4, 12};
    /** The eye can run this far ahead of the gun, in degrees. Beyond that it waits for the turret. */
    private static final float LEASH = 20.0f;

    @Nullable
    private static VehicleTurret turret;
    @Nullable
    private static VehicleEntity vehicle;
    private static int zoom;
    private static boolean thermal;
    private static ShellKind kind = ShellKind.EXPLOSIVE;
    private static int ticks;
    private static boolean watching;
    /** The use button is still down from last time. The game repeats a button that is held. */
    private static boolean pressed;
    /** The fire button went down since the last tick. It may be up again already. */
    private static boolean tapped;
    /** When the gun last came into this player's hands from the other's, on the clock of {@link #ticks}. */
    private static int given;
    private static boolean wasFlakLocked;

    private GunnerSight() {
    }

    static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(GunnerSight::tick);
    }

    /** Whether the player at this computer is looking through a turret's sight. */
    public static boolean isOn() {
        return turret != null;
    }

    static boolean isOn(VehicleEntity which) {
        return turret != null && vehicle == which;
    }

    @Nullable
    static VehicleTurret turret() {
        return turret;
    }

    @Nullable
    static VehicleEntity vehicle() {
        return vehicle;
    }

    static ShellKind kind() {
        return kind;
    }

    static boolean isThermal() {
        return thermal;
    }

    static int ticks() {
        return ticks;
    }

    /** Whether the other one at the sight has the gun. */
    static boolean isWatching() {
        return watching;
    }

    /** Ticks since the other one gave up the gun or had it taken. */
    static int sinceGiven() {
        return ticks - given;
    }

    /** How many times bigger things look, through this, an aircraft's camera or the sight of a gun in the hand. */
    public static double magnification() {
        return isOn() ? ZOOMS[zoom] : Math.max(MortarSight.magnification(), Math.max(AirSight.magnification(), GunHands.magnification()));
    }

    /** The game's field of view, narrowed. */
    public static float narrowed(float fov) {
        double bigger = magnification();
        return bigger > 1 ? (float) Math.toDegrees(2 * Math.atan(Math.tan(Math.toRadians(fov) / 2) / bigger)) : fov;
    }

    @Nullable
    private static VehicleTurret worked(LocalPlayer player) {
        VehicleTurret its = player.getVehicle() instanceof VehicleEntity ridden ? ridden.turret() : null;
        return its != null && its.hasSight(its.vehicle().seatOf(player)) ? its : null;
    }

    /**
     * The player has pressed the use button.
     *
     * @return whether that was meant for the sight
     */
    public static boolean toggle() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return false;
        }
        if (pressed) {
            return true;
        }
        if (isOn()) {
            pressed = true;
            SeatHints.toggled();
            leave(player);
            return true;
        }
        VehicleTurret mine = worked(player);
        var held = player.getMainHandItem();
        if (mine == null || isForUse(held)) {
            return false;
        }
        pressed = true;
        tapped = false;
        if (mine.isBroken()) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.turret.broken"));
            return true;
        }
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        turret = mine;
        vehicle = mine.vehicle();
        kind = mine.gun().chosen();
        ticks = 0;
        given = -1000;
        watching = mine.isWatchedFrom(mine.vehicle().seatOf(player));
        // Not along the barrel, which is beside the sight, or the gun would creep a little every time
        Vec3 aimed = mine.landing(1.0f).sub(mine.sight(1.0f)).normalize();
        face(player, yaw(aimed), pitch(aimed));
        player.playSound(SoundEvents.SPYGLASS_USE, 0.6f, 1.0f);
        SeatHints.toggled();
        return true;
    }

    /** Whether the use button is meant for what they hold: food, shells to load, a tablet or a radio. */
    static boolean isForUse(ItemStack held) {
        return held.getItem() instanceof ShellBoxItem || held.has(DataComponents.CONSUMABLE)
                || held.getItem() instanceof TacticalTabletItem || held.getItem() instanceof TacticalRadioItem;
    }

    /** The player has pressed the fire button. */
    public static void pull() {
        tapped = true;
        SeatHints.used(Minecraft.getInstance().options.keyAttack);
    }

    private static void leave(LocalPlayer player) {
        VehicleEntity was = vehicle;
        turret = null;
        vehicle = null;
        if (was != null && player.getVehicle() == was) {
            face(player, was.getYRot() + (float) was.seatFacing(Math.max(0, was.seatOf(player))), 8.0f);
            player.playSound(SoundEvents.SPYGLASS_STOP_USING, 0.6f, 1.0f);
        }
    }

    private static void face(LocalPlayer player, float yaw, float pitch) {
        player.setYRot(yaw);
        player.yRotO = yaw;
        player.setXRot(pitch);
        player.xRotO = pitch;
        player.yHeadRot = yaw;
    }

    /** Which way the eye looks. The game's own answer follows the player's head, which lags behind. */
    static Vec3 look(LocalPlayer player) {
        return LauncherSpec.direction(-player.getYRot(), -player.getXRot());
    }

    private static float yaw(Vec3 way) {
        return (float) Math.toDegrees(Math.atan2(-way.x(), way.z()));
    }

    private static float pitch(Vec3 way) {
        return (float) -Math.toDegrees(Math.asin(Math.clamp(way.y(), -1.0, 1.0)));
    }

    private static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        pressed &= mc.options.keyUse.isDown();
        boolean change = VehicleKeys.pressed(VehicleKeys.CHANGE_WEAPON);
        boolean hot = VehicleKeys.pressed(VehicleKeys.THERMAL);
        AirSight.tick(mc, change, hot);
        if (change && player != null && player.getVehicle() instanceof VehicleEntity ridden && VehicleKeys.choosesRockets(ridden, player)) {
            ClientPlayNetworking.send(new VehiclePayloads.Work(VehiclePayloads.Control.SHELLS));
        }
        VehicleTurret mine = turret;
        if (mine == null) {
            return;
        }
        if (player == null) {
            turret = null;
            vehicle = null;
            return;
        }
        if (worked(player) != mine || mine.isBroken() || !mc.options.getCameraType().isFirstPerson()) {
            leave(player);
            return;
        }
        ticks++;
        boolean watches = mine.isWatchedFrom(mine.vehicle().seatOf(player));
        if (watches != watching) {
            watching = watches;
            given = watches ? given : ticks;
            player.playSound(SoundEvents.LEVER_CLICK, 0.6f, watches ? 0.7f : 1.1f);
        }
        if (watching || mine.isFlakSlaved()) {
            kind = mine.gun().chosen();
        } else if (change && mine.wire() != VehicleTurret.Wire.WHOLE) {
            kind = mine.spec().after(kind);
            player.playSound(SoundEvents.LEVER_CLICK, 0.5f, 0.8f);
        }
        FlakControl flak = mine.flak();
        boolean lockedNow = flak != null && flak.isLocked();
        if (lockedNow && !wasFlakLocked) {
            player.playSound(SoundEvents.NOTE_BLOCK_BIT.value(), 0.45f, 1.8f);
        }
        wasFlakLocked = lockedNow;
        if (hot) {
            thermal = !thermal;
            player.playSound(SoundEvents.LEVER_CLICK, 0.4f, 1.4f);
        }
        boolean free = mc.gui.screen() == null;
        boolean fire = free && (tapped || mc.options.keyAttack.isDown());
        tapped = false;
        boolean beside = free && VehicleKeys.SECOND_TRIGGER.isDown();
        ClientPlayNetworking.send(new ShellPayloads.Aim(Mth.wrapDegrees(player.getYRot()), player.getXRot(), fire, beside, kind));
    }

    /** @return whether the wheel was meant for the sight */
    public static boolean scroll(double by) {
        if (!isOn() || by == 0) {
            return AirSight.scroll(by);
        }
        zoom = Math.clamp(zoom + (by > 0 ? 1 : -1), 0, ZOOMS.length - 1);
        SeatHints.zoomed();
        return true;
    }

    /** Keeps the eye within reach of the gun, or on what the other one looks at. */
    public static void hold(LocalPlayer player, float partialTick) {
        VehicleTurret mine = turret;
        if (mine == null) {
            return;
        }
        if (watching || mine.isFlakSlaved()) {
            face(player, mine.seenYaw(partialTick), mine.seenPitch(partialTick));
            return;
        }
        Vec3 gun = mine.direction(partialTick);
        float across = Mth.wrapDegrees(player.getYRot() - yaw(gun));
        if (Math.abs(across) > LEASH) {
            player.setYRot(player.getYRot() - across + Math.clamp(across, -LEASH, LEASH));
        }
        player.setXRot(Math.clamp(player.getXRot(), pitch(gun) - LEASH, pitch(gun) + LEASH));
    }

    /** Its thermal camera, as a {@link com.conasg.modernwarfare.mc.client.vision.ClientVision.Source}. */
    @Nullable
    public static VisionProfile vision(Minecraft mc) {
        return (isOn() && thermal) || AirSight.isThermal()
                ? VisionProfile.of(VisionProfile.Sensor.THERMAL_WHITE_HOT, VisionProfile.Display.SCREEN) : null;
    }
}
