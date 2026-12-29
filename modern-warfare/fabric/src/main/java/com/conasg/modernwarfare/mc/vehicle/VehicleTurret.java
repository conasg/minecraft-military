package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.Cannon;
import com.conasg.modernwarfare.core.vehicle.FlakAim;
import com.conasg.modernwarfare.core.vehicle.LauncherSpec;
import com.conasg.modernwarfare.core.vehicle.LoaderSpec;
import com.conasg.modernwarfare.core.vehicle.PartSpec;
import com.conasg.modernwarfare.core.vehicle.RadarMast;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.SightControl;
import com.conasg.modernwarfare.core.vehicle.TowLauncher;
import com.conasg.modernwarfare.core.vehicle.TowSpec;
import com.conasg.modernwarfare.core.vehicle.Turret;
import com.conasg.modernwarfare.core.vehicle.TurretSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.flight.Conv;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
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
    public static final double FURTHEST = Sightline.FURTHEST;
    /** Below this it is more likely the edge of something close by than a target. */
    private static final double NEAREST = 8.0;
    /** A gunner's hands are off if nothing is heard for this long. */
    private static final int HAND_TICKS = 5;
    /** Shells spread a little: one part in this many. */
    private static final double SPREAD = 0.0008;
    private static final double BULLET_SPREAD = 0.0018;
    private static final double TWIN_SPREAD = 0.0012;
    /** How long the missile launcher is. */
    private static final double TUBE = 1.3;
    /** How long after its last bullet the gun still counts as firing them. */
    private static final int RATTLE_TICKS = 4;
    /** A game's own idea of the turret is pulled back to the server's if it strays this far, in degrees. */
    private static final double ASTRAY = 2.0;
    /** Near enough to facing forwards, in degrees. */
    private static final double CENTRED = 0.1;
    private static final double FINE = 1000.0;
    /** How hard the missile launcher's motor sounds. */
    private static final double SWINGING = 0.45;
    /** How fast the picture of somebody who only watches follows, each tick. */
    private static final double SMOOTH = 0.6;

    /** The first numbers of {@link Cannon#packed} are spread out for the sake of old worlds. The rest come from here on. */
    private static final int KEPT = 5;
    private static final int AFTER = 15;

    private final VehicleEntity vehicle;
    private final TurretSpec spec;
    private final Turret turret;
    private final Cannon gun;
    @Nullable
    private final TowLauncher tow;
    @Nullable
    private final VehicleHowitzer howitzer;
    @Nullable
    private final AirSensors sensors;
    private final Random random = new Random();

    // Server
    private final SightControl control = new SightControl();
    private final Eye gunner;
    private final Eye commander;
    /** For each seat, how much longer its loader counts as working. */
    private final int[] loading;
    /** How much of a round was loaded in the last tick. */
    private double work;
    @Nullable
    private TowMissileEntity missile;
    /** Somebody has asked for the gun to face forwards. */
    private boolean centring;
    /** The trigger was down last tick. Each missile takes a pull of its own. */
    private boolean pulled;
    /** Of a pair, which barrel fired last: 1 for the left one, -1 for the right. */
    private int side = -1;
    /** How far off the shells of a pair cross. */
    private double crossing = FlakAim.CROSS;

    // Both
    private Wire wire = Wire.NONE;
    private SightControl.Hands hands = SightControl.Hands.NOBODY;
    private double yaw;
    private double pitch;
    private Vec3 wanted = new Vec3(0, 0, 1);
    private double range = FURTHEST;
    /** Against aircraft the gun points exactly where the sight looks. How far ahead of them that must be is up to the gunner. */
    private boolean straight;

    // Client
    private double turnBefore;
    private double raiseBefore;
    private double effort;
    private double openBefore;
    private double loadedBefore;
    private double seenYaw;
    private double seenPitch;
    private double seenYawBefore;
    private double seenPitchBefore;
    /** For each barrel, the left one first. */
    private final int[] sinceShot = {100, 100};
    private final RadarMast mast = new RadarMast();
    private boolean met;
    private int sinceBullet = 100;

    VehicleTurret(VehicleEntity vehicle, TurretSpec spec) {
        this.vehicle = vehicle;
        this.spec = spec;
        this.turret = new Turret(spec);
        this.gun = new Cannon(spec);
        this.tow = spec.tow().map(TowLauncher::new).orElse(null);
        this.howitzer = spec.artillery().map(a -> new VehicleHowitzer(vehicle, this, a)).orElse(null);
        this.sensors = spec.radar().map(r -> new AirSensors(vehicle, r.sees())).orElse(null);
        this.loading = new int[vehicle.spec().seats().size()];
        this.gunner = new Eye(spec.gunner(), gun.chosen());
        this.commander = new Eye(spec.commander(), gun.chosen());
    }

    /** What has become of the last missile: none in the air, one being steered, or one that no longer can be. */
    public enum Wire { NONE, WHOLE, CUT }

    /** The way somebody looks through the sight, in the world. */
    record Line(Vec3 eye, Vec3 look) {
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
        private ShellKind kind;
        private int ticks;

        private Eye(int seat, ShellKind kind) {
            this.seat = seat;
            this.kind = kind;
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

    /** Its missile launcher, if it has one. */
    @Nullable
    public TowLauncher tow() {
        return tow;
    }

    /** Whether the left one of a pair fired last. */
    public boolean firedLeft() {
        return side > 0;
    }

    /** Its radar, and what hears others, if it has those. */
    @Nullable
    public AirSensors sensors() {
        return sensors;
    }

    /** The arm of its radar, on this computer. */
    public RadarMast mast() {
        return mast;
    }

    /** What aims it at places on the map, if it can do that. */
    @Nullable
    public VehicleHowitzer howitzer() {
        return howitzer;
    }

    /** How far the missile launcher is out, from 0 to 1. */
    public double towOpen(float partialTick) {
        return tow == null ? 0 : openBefore + (tow.open() - openBefore) * partialTick;
    }

    public Wire wire() {
        return wire;
    }

    /** What keeps the missile launcher from firing. */
    public TowLauncher.Snag towSnag() {
        return tow == null ? TowLauncher.Snag.EMPTY
                : tow.snag(gun.rounds(ShellKind.MISSILE), wire == Wire.WHOLE, vehicle.state().velocity().horizontalLength());
    }

    /** How far the next round has got into the breech, from 0 to 1. */
    public double loaded(float partialTick) {
        double now = gun.loaded();
        return now < loadedBefore ? now : loadedBefore + (now - loadedBefore) * partialTick;
    }

    /** Whether somebody in this seat loads the gun. */
    public boolean isLoader(int seat) {
        return seat >= 0 && spec.loader().map(l -> l.seats().contains(seat)).orElse(false);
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

    double raise() {
        return turret.raise();
    }

    Vec3 direction() {
        return turret.direction();
    }

    Vec3 muzzle() {
        return turret.muzzle();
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

    /** Ticks since the gun last fired, on this computer. {@code which} is 1 for the left one of a pair, -1 for the right. */
    public int sinceShot(int which) {
        return sinceShot[which > 0 ? 0 : 1];
    }

    /**
     * The gun has fired, on this computer.
     *
     * @return which one of a pair it was: 1 for the left, -1 for the right. 0 if there is only one
     */
    public int kick(Vec3 muzzle) {
        if (!spec.isTwin()) {
            sinceShot[0] = 0;
            return 0;
        }
        Vec3 there = TurretSpec.turned(vehicle.state().toLocal(muzzle).sub(spec.ring()), -turret.turn());
        sinceShot[there.x() > 0 ? 0 : 1] = 0;
        return there.x() > 0 ? 1 : -1;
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

    /** The same for one barrel of a pair. {@code which} is 1 for the left one, -1 for the right, 0 for the middle. */
    public Vec3 muzzle(float partialTick, int which) {
        return vehicle.state(partialTick).toWorld(spec.muzzleAt(turn(partialTick), raise(partialTick), which));
    }

    /** The end of the machine gun in the world, part of the way through a tick. */
    public Vec3 port(float partialTick) {
        return vehicle.state(partialTick).toWorld(spec.portAt(turn(partialTick), raise(partialTick)));
    }

    /** Where the gunner's sight looks out in the world, part of the way through a tick. */
    public Vec3 sight(float partialTick) {
        return vehicle.state(partialTick).toWorld(spec.sightAt(turn(partialTick)));
    }

    /** What the cannon would fire. With missiles chosen it follows along, for when it is wanted again. */
    private ShellKind shell() {
        return gun.chosen() == ShellKind.MISSILE ? ShellKind.ARMOUR_PIERCING : gun.chosen();
    }

    /** Where a shell fired now would pass at the range that was measured. */
    public Vec3 landing(float partialTick) {
        if (straight) {
            return sight(partialTick).add(direction(partialTick).scale(range));
        }
        return muzzle(partialTick).add(direction(partialTick).scale(range)).add(0, -(sinceBullet < RATTLE_TICKS ? ShellKind.BULLET : shell()).drop(range), 0);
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

    /** The loader is at work. */
    public void load(ServerPlayer player) {
        if (isLoader(vehicle.seatOf(player))) {
            loading[vehicle.seatOf(player)] = HAND_TICKS;
        }
    }

    /** Changes over to the next kind of shell from a switch. @return false while somebody is at the sight, who chooses there */
    boolean changeShells() {
        if (hands != SightControl.Hands.NOBODY || wire == Wire.WHOLE || isBroken()) {
            return false;
        }
        gun.choose(spec.after(gun.chosen()));
        return true;
    }

    /** Turns the gun to face forwards. @return false while somebody is at the sight */
    boolean centre() {
        if (hands != SightControl.Hands.NOBODY || isBroken()) {
            return false;
        }
        if (howitzer != null) {
            howitzer.stow();
        } else {
            centring = true;
        }
        return true;
    }

    /** How much of a round gets loaded in this tick. */
    private double work() {
        LoaderSpec loader = spec.loader().orElse(null);
        if (loader == null || isBroken()) {
            return 0;
        }
        int helping = 0;
        for (Entity aboard : vehicle.getPassengers()) {
            int seat = vehicle.seatOf(aboard);
            if (isLoader(seat) && loading[seat] > 0) {
                loading[seat]--;
                helping++;
            }
        }
        return loader.work(isManned(), helping);
    }

    /** Whether anybody is in the turret. */
    boolean isManned() {
        return vehicle.getPassengers().stream().anyMatch(e -> spec.carries(vehicle.seatOf(e)));
    }

    /** How long a round takes to load at the rate they are working now, in ticks. */
    double ticksPerRound() {
        return work > 0 ? 1 / work : spec.loader().map(LoaderSpec::ticks).orElse(0);
    }

    /** How long until the gun is ready. */
    double ticksToLoad() {
        return (1 - gun.loaded()) * ticksPerRound();
    }

    void tick(ServerLevel level) {
        turnBefore = turret.turn();
        raiseBefore = turret.raise();
        vehicle.damage().setTurretTurn(turret.turn());
        if (sensors != null) {
            sensors.tick(level);
        }
        gunner.ticks = Math.max(0, gunner.ticks - 1);
        commander.ticks = Math.max(0, commander.ticks - 1);
        boolean works = !isBroken();
        work = work();
        control.tick(works && gunner.isThere(vehicle), works && commander.isThere(vehicle), commander.trigger,
                gunner.trigger || gunner.beside, commander.trigger || commander.beside);
        hands = control.hands();
        TowMissileEntity flying = missile;
        if (flying != null && flying.isRemoved()) {
            missile = null;
        }
        wire = missile == null ? Wire.NONE : missile.isSteered() ? Wire.WHOLE : Wire.CUT;
        Eye eye = hands == SightControl.Hands.COMMANDER ? commander : gunner;
        ServerPlayer player = eye.player;
        if (hands == SightControl.Hands.NOBODY || player == null) {
            fireFar(level);
            gun.tickBeside(false);
            swingTow(false);
            pulled = true;
            return;
        }
        centring = false;
        if (howitzer != null) {
            howitzer.standAside();
        }
        boolean trigger = eye.trigger && control.mayFire();
        boolean beside = eye.beside && control.mayFire();
        if (wire != Wire.WHOLE) {
            gun.choose(eye.kind); // the launcher cannot fold with a wire hanging out of it
        }
        swingTow(gun.chosen() == ShellKind.MISSILE);
        yaw = eye.yaw;
        pitch = eye.pitch;
        VehicleState state = vehicle.state();
        aim(level, state, beside && !trigger ? ShellKind.BULLET : shell());
        turret.step(state.rotation(), wanted);
        if (gun.tick(trigger, work)) {
            if (spec.isTwin()) {
                side = -side;
                Vec3 from = spec.muzzleAt(turret.turn(), turret.raise(), side);
                shoot(level, state, player, gun.chosen(), from, FlakAim.toward(turret.direction(), from.sub(turret.muzzle()), crossing), TWIN_SPREAD);
            } else {
                shoot(level, state, player, gun.chosen(), turret.muzzle(), turret.direction(), SPREAD);
            }
        }
        if (gun.tickBeside(beside)) {
            shoot(level, state, player, ShellKind.BULLET, spec.portAt(turret.turn(), turret.raise()), turret.direction(), BULLET_SPREAD);
        }
        if (trigger && !pulled && gun.chosen() == ShellKind.MISSILE && towSnag() == TowLauncher.Snag.NONE) {
            launch(level, state, player);
        }
        pulled = eye.trigger;
    }

    /** Nobody is at the sight, so the gun does what the tablet has told it. */
    private void fireFar(ServerLevel level) {
        long now = level.getGameTime();
        Vec3 way = howitzer == null ? null : howitzer.wanted(now);
        if (centring) {
            way = vehicle.state().rotation().rotate(LauncherSpec.direction(0, 0));
            centring = Math.abs(turret.turn()) > CENTRED || Math.abs(turret.raise()) > CENTRED;
        }
        if (way != null) {
            wanted = way;
            turret.step(vehicle.state().rotation(), way);
        }
        if (gun.tick(howitzer != null && howitzer.wantsToFire(now), work)) {
            howitzer.launch(level, now);
        }
    }

    private void swingTow(boolean out) {
        if (tow != null) {
            tow.tick(out);
        }
    }

    private void launch(ServerLevel level, VehicleState state, ServerPlayer player) {
        TowSpec launcher = spec.tow().orElseThrow();
        int left = gun.rounds(ShellKind.MISSILE) - 1;
        gun.setRounds(ShellKind.MISSILE, left);
        Vec3 mouth = state.toWorld(launcher.mouthAt(spec, left, turret.turn(), turret.raise()));
        Vec3 way = state.rotation().rotate(LauncherSpec.direction(turret.turn(), launcher.tip(turret.raise())));
        TowMissileEntity fired = TowMissileEntity.launch(level, vehicle, player, Conv.mc(mouth), Conv.mc(way));
        missile = fired;
        ShellPayloads.tell(level, fired.position(), new ShellPayloads.Shot(fired.getId(), vehicle.getId(), ShellKind.MISSILE,
                fired.position(), Conv.mc(way)));
        VehicleLauncher.burnBehind(level, vehicle, Conv.mc(mouth.sub(way.scale(TUBE))), Conv.mc(way.scale(-1)));
    }

    /** Where whoever has the gun looks, for a missile to follow. Null if nobody does. */
    @Nullable
    Line line() {
        return hands == SightControl.Hands.NOBODY ? null
                : new Line(vehicle.state().toWorld(spec.sightAt(turret.turn())), LauncherSpec.direction(-yaw, -pitch));
    }

    private void shoot(ServerLevel level, VehicleState state, ServerPlayer player, ShellKind kind, Vec3 from, Vec3 way, double spread) {
        Vec3 stray = new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).scale(spread);
        Shells.fire(level, vehicle, player, kind, Conv.mc(state.toWorld(from)),
                Conv.mc(state.rotation().rotate(way).add(stray).normalize()));
        if (kind.recoil() > 0) {
            recoil(level, state, kind, state.toWorld(from));
        }
    }

    /** A big gun shoves the whole vehicle, and nobody should stand in front of its muzzle. */
    void recoil(ServerLevel level, VehicleState state, ShellKind kind, Vec3 muzzle) {
        Vec3 way = state.rotation().rotate(turret.direction());
        Vec3 trunnion = state.toWorld(spec.ring().add(TurretSpec.turned(spec.trunnion(), turret.turn())));
        vehicle.push(Conv.mc(way.scale(-kind.recoil())), Conv.mc(trunnion));
        VehicleLauncher.burnBehind(level, vehicle, Conv.mc(muzzle), Conv.mc(way));
    }

    /** Points the gun so that its shell meets what the sight looks at. The two are half a block apart. */
    private void aim(ServerLevel level, VehicleState state, ShellKind kind) {
        Vec3 eye = state.toWorld(spec.sightAt(turret.turn()));
        Vec3 look = LauncherSpec.direction(-yaw, -pitch);
        range = Sightline.measure(level, vehicle, Conv.mc(eye), Conv.mc(look));
        straight = false;
        if (sensors != null) {
            double seen = FlakAim.wanted(kind, eye, look, sensors.targets()).map(t -> t.at().sub(eye).length()).orElse(FURTHEST);
            straight = seen < FURTHEST || range >= FURTHEST;
            range = straight ? seen : range;
            crossing = (range < FURTHEST ? range : FlakAim.CROSS) - spec.muzzle();
            if (straight) {
                wanted = look;
                return;
            }
        }
        Vec3 pivot = state.toWorld(spec.ring().add(TurretSpec.turned(spec.trunnion(), turret.turn())));
        Vec3 to = eye.add(look.scale(Math.max(range, NEAREST))).sub(pivot);
        double raise = kind.raiseFor(to.horizontalLength(), to.y());
        Vec3 over = to.horizontalLength() > 1e-3 ? to.horizontalUnit() : look.horizontalUnit();
        wanted = over.scale(Math.cos(raise)).add(0, Math.sin(raise), 0);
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
        out.add((int) Math.round(range * (straight ? -10 : 10)));
        // From here on, what vehicles saved by older versions do not have
        out.add(loaded.get(3));
        out.add((int) Math.round(yaw * FINE));
        out.add((int) Math.round(pitch * FINE));
        out.add(loaded.get(4));
        out.add(tow == null ? 0 : tow.ticks());
        out.add(wire.ordinal());
        out.addAll(loaded.subList(KEPT, loaded.size()));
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
        List<Integer> loaded = new ArrayList<>(List.of(in.get(0), in.get(1), in.get(2), in.size() > 9 ? in.get(9) : 0, in.size() > 12 ? in.get(12) : 0));
        for (int i = KEPT; i < ShellKind.values().length + 2; i++) {
            int at = AFTER + i - KEPT;
            loaded.add(in.size() > at ? in.get(at) : 0);
        }
        gun.unpack(loaded);
        if (tow != null) {
            tow.setTicks(in.size() > 13 ? in.get(13) : 0);
        }
    }

    /** A tick on a player's own computer. */
    void follow(List<Integer> in) {
        turnBefore = turret.turn();
        raiseBefore = turret.raise();
        sinceShot[0]++;
        sinceShot[1]++;
        if (spec.radar().isPresent()) {
            if (!met) {
                mast.set(vehicle.isRadarOn());
                met = true;
            }
            mast.tick(vehicle.isRadarOn());
        }
        sinceBullet++;
        if (in.size() < 9) {
            return;
        }
        openBefore = tow == null ? 0 : tow.open();
        loadedBefore = gun.loaded();
        load(in);
        wire = in.size() > 14 ? Wire.values()[Math.clamp(in.get(14), 0, Wire.values().length - 1)] : Wire.NONE;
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
        range = Math.abs(in.get(8)) / 10.0;
        straight = in.get(8) < 0;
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
        boolean swings = tow != null && tow.open() != openBefore;
        effort += (Math.max(swings ? SWINGING : 0, Math.min(1, Math.abs(turnedNow()) * 20 / spec.turning())) - effort) * 0.5;
    }
}
