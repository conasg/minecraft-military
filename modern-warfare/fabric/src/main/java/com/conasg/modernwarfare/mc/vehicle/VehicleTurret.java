package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.Cannon;
import com.conasg.modernwarfare.core.vehicle.LauncherSpec;
import com.conasg.modernwarfare.core.vehicle.PartSpec;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.SightControl;
import com.conasg.modernwarfare.core.vehicle.Turret;
import com.conasg.modernwarfare.core.vehicle.TurretSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.flight.Conv;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * A vehicle's turret: what its gunner or commander tells it to do, and where it points.
 *
 * <p>The server works out which way in the world the gun should point and shares that. Every game then turns the
 * turret by itself on top of its own copy of the vehicle, so the gun looks steady however the vehicle moves.
 */
public final class VehicleTurret {

    /** How far the range finder reaches. */
    public static final double FURTHEST = 400.0;
    /** Below this it is more likely the edge of something close by than a target. */
    private static final double NEAREST = 8.0;
    private static final double STRETCH = 32.0;
    /** A gunner's hands are off if nothing is heard for this long. */
    private static final int HAND_TICKS = 5;
    /** Shells spread a little: one part in this many. */
    private static final double SPREAD = 0.0008;
    private static final double BULLET_SPREAD = 0.0018;
    /** How long after its last bullet the gun still counts as firing them. */
    private static final int RATTLE_TICKS = 4;
    /** A game's own idea of the turret is pulled back to the server's if it strays this far, in degrees. */
    private static final double ASTRAY = 2.0;
    private static final double FINE = 1000.0;
    /** How fast the picture of somebody who only watches follows, each tick. */
    private static final double SMOOTH = 0.6;

    private final VehicleEntity vehicle;
    private final TurretSpec spec;
    private final Turret turret;
    private final Cannon gun;
    private final Random random = new Random();

    // Server
    private final SightControl control = new SightControl();
    private final Eye gunner;
    private final Eye commander;

    // Both
    private SightControl.Hands hands = SightControl.Hands.NOBODY;
    private double yaw;
    private double pitch;
    private Vec3 wanted = new Vec3(0, 0, 1);
    private double range = FURTHEST;

    // Client
    private double turnBefore;
    private double raiseBefore;
    private double effort;
    private double seenYaw;
    private double seenPitch;
    private double seenYawBefore;
    private double seenPitchBefore;
    private int sinceShot = 100;
    private int sinceBullet = 100;

    VehicleTurret(VehicleEntity vehicle, TurretSpec spec) {
        this.vehicle = vehicle;
        this.spec = spec;
        this.turret = new Turret(spec);
        this.gun = new Cannon(spec);
        this.gunner = new Eye(spec.gunner());
        this.commander = new Eye(spec.commander());
    }

    /** Somebody at the sight, as their game last told us. */
    private static final class Eye {
        private final int seat;
        @Nullable
        private ServerPlayer player;
        private double yaw;
        private double pitch;
        private boolean trigger;
        private boolean beside;
        private ShellKind kind = ShellKind.EXPLOSIVE;
        private int ticks;

        private Eye(int seat) {
            this.seat = seat;
        }

        private boolean isThere(VehicleEntity vehicle) {
            ServerPlayer who = player;
            return ticks > 0 && who != null && vehicle.seatOf(who) == seat;
        }
    }

    public VehicleEntity vehicle() {
        return vehicle;
    }

    public TurretSpec spec() {
        return spec;
    }

    public Cannon gun() {
        return gun;
    }

    /** Whether somebody in this seat can use the sight. */
    public boolean hasSight(int seat) {
        return seat >= 0 && (seat == spec.gunner() || seat == spec.commander());
    }

    public SightControl.Hands hands() {
        return hands;
    }

    /** Whether the other of the two at the sight has the gun, so that this one only watches. */
    public boolean isWatchedFrom(int seat) {
        return (hands == SightControl.Hands.GUNNER && seat == spec.commander())
                || (hands == SightControl.Hands.COMMANDER && seat == spec.gunner());
    }

    /** Which way whoever has the gun looks, in the game's degrees, on this computer. */
    public float seenYaw(float partialTick) {
        return (float) (seenYawBefore + Turret.wrap(seenYaw - seenYawBefore) * partialTick);
    }

    public float seenPitch(float partialTick) {
        return (float) (seenPitchBefore + (seenPitch - seenPitchBefore) * partialTick);
    }

    /** How far away the thing in the sight is. */
    public double range() {
        return range;
    }

    public double turn() {
        return turret.turn();
    }

    public double turn(float partialTick) {
        return turnBefore + Turret.wrap(turret.turn() - turnBefore) * partialTick;
    }

    public double raise(float partialTick) {
        return raiseBefore + (turret.raise() - raiseBefore) * partialTick;
    }

    /** How far it has turned in the last tick. */
    double turnedNow() {
        return Turret.wrap(turret.turn() - turnBefore);
    }

    /** How hard its motors are working, from 0 to 1. */
    public double effort() {
        return effort;
    }

    /** Ticks since the gun last fired, on this computer. */
    public int sinceShot() {
        return sinceShot;
    }

    /** The gun has fired, on this computer. */
    public void kick() {
        sinceShot = 0;
    }

    /** So has the machine gun. */
    public void rattle() {
        sinceBullet = 0;
    }

    public boolean isBroken() {
        List<PartSpec> parts = vehicle.spec().parts();
        for (int i = 0; i < parts.size(); i++) {
            if (parts.get(i).kind() == PartSpec.Kind.TURRET && vehicle.damage().isBroken(i)) {
                return true;
            }
        }
        return vehicle.damage().isWreck();
    }

    /** Which way the gun points in the world, part of the way through a tick. */
    public Vec3 direction(float partialTick) {
        return vehicle.state(partialTick).rotation().rotate(LauncherSpec.direction(turn(partialTick), raise(partialTick)));
    }

    /** The end of the barrel in the world, part of the way through a tick. */
    public Vec3 muzzle(float partialTick) {
        return vehicle.state(partialTick).toWorld(spec.muzzleAt(turn(partialTick), raise(partialTick)));
    }

    /** The end of the machine gun in the world, part of the way through a tick. */
    public Vec3 port(float partialTick) {
        return vehicle.state(partialTick).toWorld(spec.portAt(turn(partialTick), raise(partialTick)));
    }

    /** Where the gunner's sight looks out in the world, part of the way through a tick. */
    public Vec3 sight(float partialTick) {
        return vehicle.state(partialTick).toWorld(spec.sightAt(turn(partialTick)));
    }

    /** Where a shell fired now would pass at the range that was measured. */
    public Vec3 landing(float partialTick) {
        return muzzle(partialTick).add(direction(partialTick).scale(range)).add(0, -(sinceBullet < RATTLE_TICKS ? ShellKind.BULLET : gun.chosen()).drop(range), 0);
    }

    // --- The server ----------------------------------------------------------------------------

    /** What somebody at the sight is doing: which way they look through the sight, in the game's degrees, and the triggers. */
    public void hold(ServerPlayer player, double newYaw, double newPitch, boolean fire, boolean beside, ShellKind kind) {
        int seat = vehicle.seatOf(player);
        if (!hasSight(seat)) {
            return;
        }
        Eye eye = seat == spec.gunner() ? gunner : commander;
        eye.player = player;
        eye.yaw = newYaw;
        eye.pitch = Vec3.clamp(newPitch, -90, 90);
        eye.trigger = fire;
        eye.beside = beside;
        eye.kind = kind;
        eye.ticks = HAND_TICKS;
    }

    void tick(ServerLevel level) {
        turnBefore = turret.turn();
        raiseBefore = turret.raise();
        vehicle.damage().setTurretTurn(turret.turn());
        gunner.ticks = Math.max(0, gunner.ticks - 1);
        commander.ticks = Math.max(0, commander.ticks - 1);
        boolean works = !isBroken();
        control.tick(works && gunner.isThere(vehicle), works && commander.isThere(vehicle), commander.trigger,
                gunner.trigger || gunner.beside, commander.trigger || commander.beside);
        hands = control.hands();
        Eye eye = hands == SightControl.Hands.COMMANDER ? commander : gunner;
        ServerPlayer player = eye.player;
        if (hands == SightControl.Hands.NOBODY || player == null) {
            gun.tick(false);
            gun.tickBeside(false);
            return;
        }
        boolean trigger = eye.trigger && control.mayFire();
        boolean beside = eye.beside && control.mayFire();
        gun.choose(eye.kind);
        yaw = eye.yaw;
        pitch = eye.pitch;
        VehicleState state = vehicle.state();
        aim(level, state, beside && !trigger ? ShellKind.BULLET : gun.chosen());
        turret.step(state.rotation(), wanted);
        if (gun.tick(trigger)) {
            shoot(level, state, player, gun.chosen(), turret.muzzle(), SPREAD);
        }
        if (gun.tickBeside(beside)) {
            shoot(level, state, player, ShellKind.BULLET, spec.portAt(turret.turn(), turret.raise()), BULLET_SPREAD);
        }
    }

    private void shoot(ServerLevel level, VehicleState state, ServerPlayer player, ShellKind kind, Vec3 from, double spread) {
        Vec3 stray = new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).scale(spread);
        Shells.fire(level, vehicle, player, kind, Conv.mc(state.toWorld(from)),
                Conv.mc(state.rotation().rotate(turret.direction()).add(stray).normalize()));
    }

    /** Points the gun so that its shell meets what the sight looks at. The two are half a block apart. */
    private void aim(ServerLevel level, VehicleState state, ShellKind kind) {
        Vec3 eye = state.toWorld(spec.sightAt(turret.turn()));
        double up = Math.toRadians(-pitch);
        double round = Math.toRadians(yaw);
        Vec3 look = new Vec3(-Math.sin(round) * Math.cos(up), Math.sin(up), Math.cos(round) * Math.cos(up));
        range = measure(level, Conv.mc(eye), Conv.mc(look));
        Vec3 pivot = state.toWorld(spec.ring().add(TurretSpec.turned(spec.trunnion(), turret.turn())));
        Vec3 to = eye.add(look.scale(Math.max(range, NEAREST))).sub(pivot);
        double raise = kind.raiseFor(to.horizontalLength(), to.y());
        Vec3 over = to.horizontalLength() > 1e-3 ? to.horizontalUnit() : look.horizontalUnit();
        wanted = over.scale(Math.cos(raise)).add(0, Math.sin(raise), 0);
    }

    /** How far it is to the first block or creature along a line. */
    private double measure(ServerLevel level, net.minecraft.world.phys.Vec3 eye, net.minecraft.world.phys.Vec3 look) {
        net.minecraft.world.phys.Vec3 end = eye;
        for (int i = 0; i * STRETCH < FURTHEST; i++) {
            double at = i * STRETCH;
            net.minecraft.world.phys.Vec3 start = end;
            end = eye.add(look.scale(at + STRETCH));
            if (!level.isLoaded(net.minecraft.core.BlockPos.containing(end))) {
                return FURTHEST;
            }
            double nearest = Double.POSITIVE_INFINITY;
            var block = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, vehicle));
            if (block.getType() != net.minecraft.world.phys.HitResult.Type.MISS) {
                nearest = block.getLocation().distanceTo(eye);
            }
            for (Entity other : level.getEntities(vehicle, new AABB(start, end).inflate(1), e -> Shells.canHit(vehicle, e))) {
                double entered = Shells.strikes(other, start, end);
                if (entered <= 1) {
                    nearest = Math.min(nearest, at + entered * STRETCH);
                }
            }
            if (nearest < Double.POSITIVE_INFINITY) {
                return nearest;
            }
        }
        return FURTHEST;
    }

    // --- Saving and sending --------------------------------------------------------------------

    List<Integer> packed() {
        List<Integer> loaded = gun.packed();
        List<Integer> out = new ArrayList<>(loaded.subList(0, 3));
        out.add((int) Math.round(turret.turn() * FINE));
        out.add((int) Math.round(turret.raise() * FINE));
        out.add(hands.ordinal());
        out.add((int) Math.round(Math.toDegrees(Math.atan2(wanted.x(), wanted.z())) * FINE));
        out.add((int) Math.round(Math.toDegrees(Math.asin(Vec3.clamp(wanted.y(), -1, 1))) * FINE));
        out.add((int) Math.round(range * 10));
        // From here on, what vehicles saved by older versions do not have
        out.add(loaded.get(3));
        out.add((int) Math.round(yaw * FINE));
        out.add((int) Math.round(pitch * FINE));
        return List.copyOf(out);
    }

    void unpack(List<Integer> in) {
        if (in.size() >= 9) {
            load(in);
            turret.set(in.get(3) / FINE, in.get(4) / FINE);
            turnBefore = turret.turn();
            raiseBefore = turret.raise();
        }
    }

    private void load(List<Integer> in) {
        gun.unpack(List.of(in.get(0), in.get(1), in.get(2), in.size() > 9 ? in.get(9) : 0));
    }

    /** A tick on a player's own computer. */
    void follow(List<Integer> in) {
        turnBefore = turret.turn();
        raiseBefore = turret.raise();
        sinceShot++;
        sinceBullet++;
        if (in.size() < 9) {
            return;
        }
        load(in);
        double turn = in.get(3) / FINE;
        double raise = in.get(4) / FINE;
        hands = SightControl.Hands.values()[Math.clamp(in.get(5), 0, SightControl.Hands.values().length - 1)];
        if (in.size() > 11) {
            seenYawBefore = seenYaw;
            seenPitchBefore = seenPitch;
            seenYaw += Turret.wrap(in.get(10) / FINE - seenYaw) * SMOOTH;
            seenPitch += (in.get(11) / FINE - seenPitch) * SMOOTH;
        }
        wanted = LauncherSpec.direction(in.get(6) / FINE, in.get(7) / FINE);
        range = in.get(8) / 10.0;
        if (hands != SightControl.Hands.NOBODY) {
            turret.step(vehicle.state().rotation(), wanted);
            double out = Turret.wrap(turn - turret.turn());
            if (Math.abs(out) > ASTRAY * 4) {
                turret.set(turn, raise);
            } else if (Math.abs(out) > ASTRAY) {
                turret.set(turret.turn() + out * 0.2, turret.raise());
            }
        } else {
            turret.set(turn, raise);
        }
        effort += (Math.min(1, Math.abs(turnedNow()) * 20 / spec.turning()) - effort) * 0.5;
    }
}
