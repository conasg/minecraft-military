package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.flight.BombFall;
import com.conasg.modernwarfare.core.intercept.AirShot;
import com.conasg.modernwarfare.core.intercept.DecoySalvo;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.AirArms;
import com.conasg.modernwarfare.core.vehicle.ArmsSpec;
import com.conasg.modernwarfare.core.vehicle.GunLead;
import com.conasg.modernwarfare.core.vehicle.GunMount;
import com.conasg.modernwarfare.core.vehicle.LauncherSpec;
import com.conasg.modernwarfare.core.vehicle.NoseAim;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.Threat;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.warhead.InertWarhead;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.CruiseMissileItem;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.GravityBombEntity;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.munition.ChaffDecoyManager;
import com.conasg.modernwarfare.mc.munition.MunitionConfig;
import com.conasg.modernwarfare.mc.munition.WarheadKind;
import com.conasg.modernwarfare.mc.radar.Emitters;
import com.conasg.modernwarfare.mc.radar.Iff;
import com.conasg.modernwarfare.mc.radar.RadarMemory;
import com.conasg.modernwarfare.mc.radar.TargetCategory;
import com.conasg.modernwarfare.mc.team.TeamManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.stream.IntStream;

/**
 * An aircraft's weapons. Each of the crew aims by looking and has a weapon of their own chosen, so both can fire at once,
 * and a pilot alone can fire everything.
 */
public final class VehicleArms {

    /** How long somebody has to look at a target before a missile knows it. */
    public static final int LOCK_TICKS = 16;

    private static final double NEAREST = 8.0;
    /** A crew member's hands are off if nothing is heard for this long. */
    private static final int HAND_TICKS = 5;
    /** A lock survives a glance away this long. */
    private static final int KEEPS_TICKS = 12;
    /** How near the middle of the view a target has to be to be picked, and to be kept, as cosines. */
    private static final double PICKS = Math.cos(Math.toRadians(2.6));
    private static final double KEEPS = Math.cos(Math.toRadians(6));
    private static final double GUN_SPREAD = 0.0035;
    private static final double ROCKET_SPREAD = 0.006;
    private static final double DOOR_SPREAD = 0.0055;
    /** A door gun is swung by hand, so it may still be this far off when it fires, in degrees. */
    private static final double DOOR_ON_AIM = 8.0;
    /** From where a door gun swings up to the sights on it. */
    private static final double DOOR_SIGHT = 0.12;
    private static final int PER_DOOR = 5;
    /** The gun does not fire while it is still this far from where it should point, in degrees. */
    private static final double ON_AIM = 3.0;
    /** A plane's gun helps out this much, in degrees: with the pilot's eyes this near to where they should be, it does the rest. */
    private static final double TRIMS = Math.cos(Math.toRadians(3.5));
    private static final double GUN_KEEPS = Math.cos(Math.toRadians(20));
    /** Further off than this, a plane's gun does little. */
    public static final double GUN_REACH = 300;
    /** How fast the pods tip, in degrees a tick. */
    private static final double POD_TIPS = 3.0;
    private static final double FINE = 1000.0;
    private static final int SHARED = 8;
    private static final int PER_SEAT = 8;
    /** A plane's missiles look for their targets themselves, further to each side of where the pilot looks. As cosines. */
    private static final double PLANE_PICKS = Math.cos(Math.toRadians(9));
    private static final double PLANE_KEEPS = Math.cos(Math.toRadians(35));
    private static final double RADAR_KEEPS = Math.cos(Math.toRadians(50));
    /** How far off a radar may be for the missile to get there. */
    private static final double FLIES = 700;
    /** Looking for something new goes through everything there is, so it is only done this often. */
    private static final int SEARCHES = 4;
    /** And working out whether a missile would get there flies the whole way. */
    private static final int REACH_EVERY = 10;
    private static final int OUT_OF_REACH = 1;
    private static final int FROM_MAP = 2;

    private final VehicleEntity vehicle;
    private final ArmsSpec spec;
    private final AirArms store;
    /** Where decoys leave its left side: low at the back, clear of the crew's view. */
    private static final Vec3 THROWS_FROM = new Vec3(1.2, 1.4, -4.0);

    /** Null without a gun that turns. */
    @Nullable
    private final GunMount gun;
    /** Null unless it carries cruise missiles. */
    @Nullable
    private final VehicleStrike strike;
    /** What is in each bomb and cruise missile. The last goes first. */
    private final Map<ShellKind, List<MunitionConfig>> hung = new EnumMap<>(ShellKind.class);
    /** What is in the next one, by its number, or 0 for nothing. */
    private final Map<ShellKind, Integer> nextIn = new EnumMap<>(ShellKind.class);
    private final Random random = new Random();
    private final Hand[] hands;
    /** The seats that have any weapons at all. */
    private final int[] armed;
    private final Door[] doors;
    private Vec3 gunWanted = new Vec3(0, 0, 1);
    private boolean gunHeld;
    private double podRaise;
    private final DecoySalvo salvo = new DecoySalvo();
    private final ThreatWatch threats;
    /** Null without a radar in the nose. */
    @Nullable
    private final AirSensors sensors;

    // Client
    private double turnBefore;
    private double raiseBefore;
    private double podBefore;
    private int sinceShot = 100;

    /** A machine gun at a door, as it points now. */
    private static final class Door {
        private final ArmsSpec.DoorGun spec;
        private final GunMount mount;
        private Vec3 wanted;
        private boolean held;
        private double wait;
        private double turnBefore;
        private double raiseBefore;
        private int sinceShot = 100;

        private Door(ArmsSpec.DoorGun spec) {
            this.spec = spec;
            this.mount = new GunMount(spec.gun(), spec.facing());
            this.wanted = LauncherSpec.direction(spec.facing(), 0);
        }

        private void remember() {
            turnBefore = mount.turn();
            raiseBefore = mount.raise();
            sinceShot++;
        }
    }

    /** Somebody at the weapons: what they told us, and what came of it. */
    private static final class Hand {
        @Nullable
        private ServerPlayer player;
        private double yaw;
        private double pitch;
        private boolean trigger;
        private boolean pulled;
        private int ticks;
        private ShellKind kind = ShellKind.CHAIN_GUN;
        private double range = Sightline.FURTHEST;
        @Nullable
        private Entity target;
        private int targetId = -1;
        private int locked;
        private int astray;
        private boolean camera;
        /** Where that is, or the place it was shown. */
        private Vec3 spot = Vec3.ZERO;
        /** The radar it hears, or null. */
        @Nullable
        private BlockPos radar;
        private int says;

        private void forget() {
            target = null;
            targetId = -1;
            locked = 0;
            astray = 0;
            radar = null;
            says = 0;
        }
    }

    VehicleArms(VehicleEntity vehicle, ArmsSpec spec) {
        this.vehicle = vehicle;
        this.spec = spec;
        this.store = new AirArms(spec);
        this.gun = spec.gun().map(GunMount::new).orElse(null);
        this.strike = spec.room(ShellKind.CRUISE) > 0 ? new VehicleStrike(vehicle, this) : null;
        this.threats = new ThreatWatch(vehicle);
        this.sensors = spec.radar().map(r -> new AirSensors(vehicle, r)).orElse(null);
        this.doors = spec.doors().stream().map(Door::new).toArray(Door[]::new);
        this.armed = IntStream.range(0, vehicle.spec().seats().size()).filter(seat -> !spec.choices(seat, false).isEmpty()).toArray();
        this.hands = new Hand[vehicle.spec().seats().size()];
        for (int i = 0; i < hands.length; i++) {
            hands[i] = new Hand();
            hands[i].kind = spec.choices(i, false).stream().findFirst().orElse(ShellKind.BULLET);
        }
    }

    public VehicleEntity vehicle() {
        return vehicle;
    }

    public ArmsSpec spec() {
        return spec;
    }

    /** What is left to fire. */
    public AirArms store() {
        return store;
    }

    /** What sends its cruise missiles to places on the map, or null. */
    @Nullable
    public VehicleStrike strike() {
        return strike;
    }

    public List<ShellKind> choices(int seat) {
        return spec.choices(seat, spec.gunner() >= 0 && vehicle.isTaken(spec.gunner()));
    }

    /** What somebody in this seat has chosen, as the server knows it. */
    public ShellKind kind(int seat) {
        return hands[seat].kind;
    }

    /** How far away the thing they look at is. */
    public double range(int seat) {
        return hands[seat].range;
    }

    /** What their missile looks at, or -1 for a place on the ground. */
    public int target(int seat) {
        return hands[seat].targetId;
    }

    /** How well it knows that, from 0 to {@link #LOCK_TICKS}. */
    public int locked(int seat) {
        return hands[seat].locked;
    }

    /** Where their missile is meant to go, if it has been shown anything. */
    public Vec3 spot(int seat) {
        return hands[seat].spot;
    }

    /** Whether what they aim at would get away, or is too near or far. */
    public boolean isOutOfReach(int seat) {
        return (hands[seat].says & OUT_OF_REACH) != 0;
    }

    /** Whether the place comes from the map and not from their eyes. */
    public boolean isFromMap(int seat) {
        return (hands[seat].says & FROM_MAP) != 0;
    }

    /** What the next bomb or cruise missile has in it, or null for nothing. */
    @Nullable
    public WarheadKind nextWarhead(ShellKind kind) {
        int which = nextIn.getOrDefault(kind, 0);
        return which <= 0 || which > WarheadKind.values().length ? null : WarheadKind.values()[which - 1];
    }

    public double turn(float partialTick) {
        return gun == null ? 0 : turnBefore + (gun.turn() - turnBefore) * partialTick;
    }

    public double raise(float partialTick) {
        return gun == null ? 0 : raiseBefore + (gun.raise() - raiseBefore) * partialTick;
    }

    /** How far the rocket pods are tipped up, in degrees. */
    public double podRaise(float partialTick) {
        return podBefore + (podRaise - podBefore) * partialTick;
    }

    /** Ticks since the gun last fired, on this computer. */
    public int sinceShot() {
        return sinceShot;
    }

    /** The gun has fired, on this computer. */
    public void kick() {
        sinceShot = 0;
    }

    // --- Guns at the doors ---------------------------------------------------------------------

    /** How far a door gun is turned to the left of where it faces, in degrees. */
    public double doorTurn(int door, float partialTick) {
        return doors[door].turnBefore + (doors[door].mount.turn() - doors[door].turnBefore) * partialTick;
    }

    public double doorRaise(int door, float partialTick) {
        return doors[door].raiseBefore + (doors[door].mount.raise() - doors[door].raiseBefore) * partialTick;
    }

    public int doorSinceShot(int door) {
        return doors[door].sinceShot;
    }

    public Vec3 doorMuzzle(int door, float partialTick) {
        return vehicle.state(partialTick).toWorld(doors[door].spec.muzzleAt(doorTurn(door, partialTick), doorRaise(door, partialTick)));
    }

    public Vec3 doorDirection(int door, float partialTick) {
        return vehicle.state(partialTick).rotation().rotate(LauncherSpec.direction(doors[door].spec.facing() + doorTurn(door, partialTick), doorRaise(door, partialTick)));
    }

    /** A shot has left one of the barrels, on this computer. @return which, or -1 */
    public int doorFired(Vec3 muzzle) {
        int nearest = -1;
        double least = Double.POSITIVE_INFINITY;
        for (int i = 0; i < doors.length; i++) {
            double away = doorMuzzle(i, 1).distance(muzzle);
            if (away < least) {
                least = away;
                nearest = i;
            }
        }
        if (nearest >= 0) {
            doors[nearest].sinceShot = 0;
        }
        return nearest;
    }

    /** Whether a gun cannot fire as the ramp in front of it is shut. */
    public boolean isShutIn(int seat) {
        int door = spec.doorOf(seat);
        return door >= 0 && doors[door].spec.ramp() && !vehicle.isRampDown();
    }

    private void aimDoor(ServerLevel level, VehicleState state, Door door, ServerPlayer player, Vec3 look, Vec3 spot, boolean fires) {
        door.held = true;
        door.wanted = lobbed(ShellKind.BULLET, state.toWorld(door.spec.gun().pivot()), spot, look);
        door.mount.step(state.rotation(), door.wanted, !vehicle.isFlying());
        door.wait--;
        if (!fires || isShutIn(door.spec.seat()) || door.mount.off(state.rotation(), door.wanted) > DOOR_ON_AIM) {
            door.wait = Math.max(0, door.wait);
            return;
        }
        if (door.wait <= 0 && store.take(ShellKind.BULLET)) {
            door.wait += door.spec.gun().ticksPerShot();
            Vec3 way = state.rotation().rotate(LauncherSpec.direction(door.spec.facing() + door.mount.turn(), door.mount.raise()));
            Shells.fire(level, vehicle, player, ShellKind.BULLET, Conv.mc(state.toWorld(door.spec.muzzleAt(door.mount.turn(), door.mount.raise()))),
                    Conv.mc(strayed(way, DOOR_SPREAD)), Conv.mc(state.velocity()));
        }
    }

    /** Where somebody aims from: the sights of their own gun, or the camera in the nose. */
    public Vec3 sight(int seat, float partialTick) {
        int door = spec.doorOf(seat);
        return door < 0 ? sight(partialTick) : vehicle.state(partialTick).toWorld(doors[door].spec.gun().pivot().add(0, DOOR_SIGHT, 0));
    }

    /** Where the crew's cameras look out in the world. */
    public Vec3 sight(float partialTick) {
        return vehicle.state(partialTick).toWorld(spec.sight());
    }

    public Vec3 muzzle(float partialTick) {
        return vehicle.state(partialTick).toWorld(spec.gun().orElseThrow().muzzleAt(turn(partialTick), raise(partialTick)));
    }

    public Vec3 direction(float partialTick) {
        return vehicle.state(partialTick).rotation().rotate(LauncherSpec.direction(turn(partialTick), raise(partialTick)));
    }

    /** Where the gun would hit now, at the range that somebody measured. */
    public Vec3 landing(int seat, float partialTick) {
        double range = Math.max(hands[seat].range, NEAREST);
        int door = spec.doorOf(seat);
        if (door >= 0) {
            return doorMuzzle(door, partialTick).add(doorDirection(door, partialTick).scale(range)).add(0, -ShellKind.BULLET.drop(range), 0);
        }
        if (spec.gun().orElseThrow().isFixed()) {
            Vec3 muzzle = muzzle(partialTick);
            double away = hands[seat].targetId >= 0 ? hands[seat].spot.sub(muzzle).length() : range;
            return GunLead.lands(spec.gunKind(), muzzle, direction(partialTick), vehicle.state(partialTick).velocity(), away);
        }
        return muzzle(partialTick).add(direction(partialTick).scale(range)).add(0, -ShellKind.CHAIN_GUN.drop(range), 0);
    }

    /** Which way a plane's gun has to point to meet something that flies. */
    public GunLead.Aim lead(Vec3 target, Vec3 moving, float partialTick) {
        return GunLead.at(spec.gunKind(), muzzle(partialTick), vehicle.state(partialTick).velocity(), target, moving);
    }

    /** How the nose has to move for rockets to go where somebody looks. */
    public NoseAim noseAim(Vec3 look) {
        return NoseAim.at(vehicle.state().rotation(), look);
    }

    // --- The server ----------------------------------------------------------------------------

    /** What somebody aboard does: which way they look from the camera in the nose, in the game's degrees, and the trigger. */
    public void hold(ServerPlayer player, double yaw, double pitch, boolean fire, ShellKind kind) {
        hold(player, yaw, pitch, fire, false, kind);
    }

    /** @param camera whether they look through the camera, and so at something in particular */
    public void hold(ServerPlayer player, double yaw, double pitch, boolean fire, boolean camera, ShellKind kind) {
        int seat = vehicle.seatOf(player);
        if (seat < 0 || choices(seat).isEmpty()) {
            return;
        }
        Hand hand = hands[seat];
        if (hand.player != player) {
            hand.pulled = true; // whoever sits down with the button held has to let it go first
        }
        hand.player = player;
        hand.yaw = yaw;
        hand.pitch = Vec3.clamp(pitch, -90, 90);
        hand.trigger = fire;
        hand.camera = camera;
        hand.ticks = HAND_TICKS;
        List<ShellKind> choices = choices(seat);
        ShellKind chosen = choices.contains(kind) ? kind : choices.getFirst();
        if (chosen != hand.kind) {
            hand.kind = chosen;
            hand.forget();
        }
    }

    void tick(ServerLevel level) {
        turnBefore = gun == null ? 0 : gun.turn();
        raiseBefore = gun == null ? 0 : gun.raise();
        store.tick();
        throwOne(level);
        threats.tick(level);
        if (strike != null) {
            strike.tick();
        }
        if (sensors != null) {
            sensors.tick(level);
        }
        for (Door door : doors) {
            door.remember();
            door.held = false;
        }
        gunHeld = false;
        boolean podsHeld = false;
        VehicleState state = vehicle.state();
        for (int seat : armed) {
            Hand hand = hands[seat];
            hand.ticks = Math.max(0, hand.ticks - 1);
            ServerPlayer player = hand.player;
            if (hand.ticks == 0 || player == null || vehicle.seatOf(player) != seat || vehicle.damage().isWreck()) {
                hand.player = null;
                hand.trigger = false;
                hand.forget();
                continue;
            }
            Vec3 eye = sight(seat, 1);
            Vec3 look = LauncherSpec.direction(-hand.yaw, -hand.pitch);
            hand.range = Sightline.measure(level, vehicle, Conv.mc(eye), Conv.mc(look));
            Vec3 spot = eye.add(look.scale(Math.max(hand.range, NEAREST)));
            if (!choices(seat).contains(hand.kind)) {
                hand.kind = choices(seat).getFirst(); // a gunner has just got in
                hand.pulled = true;
            }
            boolean fires = hand.trigger && !hand.pulled;
            switch (hand.kind) {
                case ROCKET -> {
                    podsHeld = true;
                    aimRockets(level, state, player, look, spot, fires);
                }
                case HUNTER -> {
                    look(level, hand, player, eye, look);
                    if (fires && launch(level, state, hand, player, spot)) {
                        hand.pulled = true; // each takes a pull of its own
                    }
                }
                case SEEKER -> {
                    seek(level, hand, player, eye, look, PLANE_KEEPS);
                    if (fires && chase(level, state, hand, player)) {
                        hand.pulled = true;
                    }
                }
                case HARM -> {
                    listen(level, hand, player, eye, look);
                    if (fires && hunt(level, state, hand, player)) {
                        hand.pulled = true;
                    }
                }
                case CRUISE -> {
                    mark(hand, spot);
                    if (fires && hand.locked >= LOCK_TICKS && (hand.says & OUT_OF_REACH) == 0 && sendCruise(player, Conv.mc(hand.spot), (hand.says & FROM_MAP) != 0 ? Objects.requireNonNull(strike).way() : List.of())) {
                        hand.pulled = true;
                    }
                }
                case BOMB -> {
                    if (fires) {
                        drop(level, state, player);
                    }
                }
                case BULLET -> aimDoor(level, state, doors[spec.doorOf(seat)], player, look, spot, fires);
                default -> {
                    if (hand.kind == ShellKind.FIGHTER_GUN) {
                        seek(level, hand, player, eye, look, GUN_KEEPS);
                    }
                    if (!gunHeld && gun != null) {
                        gunHeld = true;
                        aimGun(gun, level, state, hand, player, look, spot, fires);
                    }
                }
            }
            hand.pulled &= hand.trigger;
        }
        if (!gunHeld && gun != null) {
            gun.rest(!vehicle.isFlying());
        }
        for (Door door : doors) {
            if (!door.held) {
                door.wait = 0;
                door.mount.rest(!vehicle.isFlying());
            }
        }
        if (!podsHeld) {
            podRaise -= Vec3.clamp(podRaise, -POD_TIPS, POD_TIPS);
        }
    }

    /** Which way to send something so that it falls onto a place. */
    private static Vec3 lobbed(ShellKind kind, Vec3 from, Vec3 spot, Vec3 look) {
        Vec3 to = spot.sub(from);
        double raise = kind.raiseFor(to.horizontalLength(), to.y());
        Vec3 over = to.horizontalLength() > 1e-3 ? to.horizontalUnit() : look.horizontalUnit();
        return over.scale(Math.cos(raise)).add(0, Math.sin(raise), 0);
    }

    private Vec3 strayed(Vec3 way, double spread) {
        return way.add(new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).scale(spread)).normalize();
    }

    private void aimGun(GunMount gun, ServerLevel level, VehicleState state, Hand hand, ServerPlayer player, Vec3 look, Vec3 spot, boolean fires) {
        ArmsSpec.Gun built = spec.gun().orElseThrow();
        ShellKind kind = spec.gunKind();
        boolean fixed = built.isFixed();
        gunWanted = fixed ? trimmed(state, state.toWorld(built.pivot()), hand, look, spot) : lobbed(kind, state.toWorld(built.pivot()), spot, look);
        gun.step(state.rotation(), gunWanted, !vehicle.isFlying());
        if (fires && (fixed || gun.off(state.rotation(), gunWanted) < ON_AIM) && store.fire(kind)) {
            Vec3 way = state.rotation().rotate(LauncherSpec.direction(gun.turn(), gun.raise()));
            Shells.fire(level, vehicle, player, kind, Conv.mc(state.toWorld(built.muzzleAt(gun.turn(), gun.raise()))),
                    Conv.mc(strayed(way, GUN_SPREAD)), fixed ? Conv.mc(state.velocity()) : net.minecraft.world.phys.Vec3.ZERO);
        }
    }

    /** Where a plane's gun should point: ahead of something that flies if the pilot leads it well enough, else at what they look at. */
    private Vec3 trimmed(VehicleState state, Vec3 from, Hand hand, Vec3 look, Vec3 spot) {
        if (hand.target != null) {
            Vec3 lead = GunLead.at(spec.gunKind(), from, state.velocity(), hand.spot, moving(hand.target)).way();
            if (lead.dot(look) > TRIMS) {
                return lead;
            }
        }
        return GunLead.at(spec.gunKind(), from, state.velocity(), spot, Vec3.ZERO).way();
    }

    /** How fast something goes, in blocks per second. */
    public static Vec3 moving(Entity one) {
        return one instanceof VehicleEntity vehicle ? vehicle.state().velocity() : Conv.core(one.getDeltaMovement().scale(20));
    }

    private void aimRockets(ServerLevel level, VehicleState state, ServerPlayer player, Vec3 look, Vec3 spot, boolean fires) {
        ArmsSpec.Pods pods = spec.pods().orElseThrow();
        Vec3 mouth = state.toWorld(pods.mouthAt(store.nextPod(), podRaise));
        Vec3 wanted = lobbed(ShellKind.ROCKET, mouth, spot, look);
        NoseAim nose = NoseAim.at(state.rotation(), lobbed(ShellKind.ROCKET, state.toWorld(spec.gun().orElseThrow().pivot()), spot, look));
        podRaise += Vec3.clamp(Vec3.clamp(nose.raise(), -pods.tips(), pods.tips()) - podRaise, -POD_TIPS, POD_TIPS);
        if (fires && nose.isOn(pods, podRaise) && store.fire(ShellKind.ROCKET)) {
            Shells.fire(level, vehicle, player, ShellKind.ROCKET, Conv.mc(mouth), Conv.mc(strayed(wanted, ROCKET_SPREAD)));
        }
    }

    // --- Missiles ------------------------------------------------------------------------------

    private boolean isWorthAMissile(ServerLevel level, ServerPlayer player, Entity other) {
        if (other == vehicle || other.isRemoved() || !other.isAlive() || other.isSpectator() || other.getVehicle() instanceof VehicleEntity) {
            return false;
        }
        if (other instanceof VehicleEntity one) {
            return !one.damage().isWreck() && one.getPassengers().stream()
                    .noneMatch(e -> e instanceof Player crew && TeamManager.sameTeam(level, crew.getUUID(), player.getUUID()));
        }
        if (other instanceof Player someone) {
            return !someone.isCreative() && !TeamManager.sameTeam(level, someone.getUUID(), player.getUUID());
        }
        return other instanceof DroneEntity || (other instanceof Enemy && other instanceof LivingEntity);
    }

    /** How near the middle of the view something is, as a cosine, or -1 if it is hidden or too far. */
    private double inView(ServerLevel level, Entity other, Vec3 eye, Vec3 look, double keeps) {
        Vec3 to = Conv.core(HunterMissileEntity.middle(other)).sub(eye);
        double away = to.length();
        if (away > Sightline.FURTHEST || away < 1) {
            return -1;
        }
        double near = to.dot(look) / away;
        if (near < keeps) {
            return -1;
        }
        var seen = level.clip(new ClipContext(Conv.mc(eye), Conv.mc(eye.add(to)), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, vehicle));
        return seen.getType() == HitResult.Type.MISS || seen.getLocation().distanceTo(Conv.mc(eye.add(to))) < 2 ? near : -1;
    }

    /** The missile learns what its owner looks at. Something that can move is followed; anything else is a place. */
    private void look(ServerLevel level, Hand hand, ServerPlayer player, Vec3 eye, Vec3 look) {
        Entity had = hand.target;
        if (had != null && !isWorthAMissile(level, player, had)) {
            hand.forget();
            had = null;
        }
        if (had != null && inView(level, had, eye, look, KEEPS) > 0) {
            hand.astray = 0;
            hand.locked = Math.min(LOCK_TICKS, hand.locked + 1);
            if (had instanceof VehicleEntity one) {
                one.warn(Threat.Kind.LOCK, vehicle, Conv.mc(vehicle.state().velocity()));
            }
            return;
        }
        if (had != null && ++hand.astray < KEEPS_TICKS) {
            return;
        }
        Entity best = null;
        double nearest = PICKS;
        AABB ahead = new AABB(Conv.mc(eye), Conv.mc(eye.add(look.scale(Sightline.FURTHEST)))).inflate(18);
        for (Entity other : level.getEntities(vehicle, ahead, e -> isWorthAMissile(level, player, e))) {
            double near = inView(level, other, eye, look, KEEPS);
            // Vehicles before whoever stands beside them
            double wins = near < PICKS ? -1 : other instanceof VehicleEntity ? near + 1 : near;
            if (wins > nearest) {
                nearest = wins;
                best = other;
            }
        }
        if (best != null) {
            hand.forget();
            hand.target = best;
            hand.targetId = best.getId();
        } else {
            if (had != null) {
                hand.forget();
            }
            hand.locked = hand.range < Sightline.FURTHEST ? Math.min(LOCK_TICKS, hand.locked + 1) : 0;
        }
    }

    private boolean launch(ServerLevel level, VehicleState state, Hand hand, ServerPlayer player, Vec3 spot) {
        if (hand.locked < LOCK_TICKS || !store.fire(ShellKind.HUNTER)) {
            return false;
        }
        Vec3 rail = rail(state, ShellKind.HUNTER);
        Vec3 way = state.rotation().rotate(new Vec3(0, 0, 1));
        HunterMissileEntity fired = HunterMissileEntity.launch(level, vehicle, player, Conv.mc(rail), Conv.mc(way), hand.target, Conv.mc(spot));
        ShellPayloads.tell(level, fired.position(), new ShellPayloads.Shot(fired.getId(), vehicle.getId(), ShellKind.HUNTER,
                fired.position(), Conv.mc(way)));
        return true;
    }

    // --- What a plane carries -------------------------------------------------------------------

    /** Where the one that has just been taken off hung. */
    private Vec3 rail(VehicleState state, ShellKind kind) {
        return state.toWorld(Objects.requireNonNull(spec.rails().get(kind)).places().get(store.rounds(kind)));
    }

    /** What it does the moment it comes off. */
    private static MissileState letGo(VehicleState state, Vec3 rail) {
        return new MissileState(rail, BombFall.letGo(state.rotation(), state.velocity()));
    }

    private void tellGone(ServerLevel level, ShellKind kind, int id, Vec3 rail, VehicleState state) {
        ShellPayloads.tell(level, Conv.mc(rail), new ShellPayloads.Shot(id, vehicle.getId(), kind, Conv.mc(rail), Conv.mc(state.forward())));
    }

    private boolean isWorthChasing(ServerLevel level, ServerPlayer player, Entity other) {
        if (other == vehicle || other.isRemoved() || !other.isAlive() || other instanceof Player || !TargetCategory.fliesFree(other)) {
            return false;
        }
        String team = TeamManager.teamIdOf(player);
        return switch (other) {
            case VehicleEntity one -> one.getPassengers().stream()
                    .noneMatch(e -> e instanceof Player crew && TeamManager.sameTeam(level, crew.getUUID(), player.getUUID()));
            case CruiseMissileEntity missile -> !missile.isCrippled() && (team.isEmpty() || !team.equals(missile.iffCode()));
            case DroneEntity drone -> !drone.isCrippled() && (team.isEmpty() || !team.equals(drone.iffCode()));
            default -> true;
        };
    }

    /** The missile finds the flying thing nearest to where its owner looks, and follows it with its own eye. */
    private void seek(ServerLevel level, Hand hand, ServerPlayer player, Vec3 eye, Vec3 look, double keeps) {
        Entity had = hand.target;
        if (had != null && (!isWorthChasing(level, player, had) || inView(level, had, eye, look, keeps) < 0)) {
            if (!had.isAlive() || ++hand.astray >= KEEPS_TICKS) {
                hand.forget();
                had = null;
            } else {
                return;
            }
        }
        if (had == null) {
            if (vehicle.tickCount % SEARCHES != 0) {
                return;
            }
            double nearest = PLANE_PICKS;
            for (Entity other : level.getAllEntities()) {
                if (other.position().distanceToSqr(Conv.mc(eye)) < Sightline.FURTHEST * Sightline.FURTHEST && isWorthChasing(level, player, other)) {
                    double near = inView(level, other, eye, look, PLANE_PICKS);
                    if (near > nearest) {
                        nearest = near;
                        had = other;
                    }
                }
            }
            if (had == null) {
                return;
            }
            hand.forget();
            hand.target = had;
            hand.targetId = had.getId();
        }
        hand.astray = 0;
        hand.locked = Math.min(LOCK_TICKS, hand.locked + 1);
        hand.spot = Conv.core(HunterMissileEntity.middle(had));
        if (hand.kind == ShellKind.FIGHTER_GUN) {
            return; // nobody is warned of a gun
        }
        Vec3 moving = moving(had);
        if (vehicle.tickCount % REACH_EVERY == 0 || hand.locked == 1) {
            VehicleState state = vehicle.state();
            hand.says = AirShot.reaches(letGo(state, state.position()), hand.spot, moving) ? 0 : OUT_OF_REACH;
        }
        if (had instanceof VehicleEntity one) {
            one.warn(Threat.Kind.LOCK, vehicle, Conv.mc(vehicle.state().velocity()));
        }
    }

    private boolean chase(ServerLevel level, VehicleState state, Hand hand, ServerPlayer player) {
        Entity prey = hand.target;
        if (prey == null || hand.locked < LOCK_TICKS || !vehicle.isFlying() || !store.fire(ShellKind.SEEKER)) {
            return false;
        }
        MissileState from = letGo(state, rail(state, ShellKind.SEEKER));
        CruiseMissileEntity missile = new CruiseMissileEntity(ModernWarfareRegistries.CRUISE_MISSILE, level);
        missile.setPos(Conv.mc(from.position()));
        missile.interceptFromAir(Conv.mc(from.velocity()), prey);
        missile.setIffCode(TeamManager.teamIdOf(player));
        level.addFreshEntity(missile);
        tellGone(level, ShellKind.SEEKER, missile.getId(), from.position(), state);
        return true;
    }

    /** The missile hears radars that are switched on. The one nearest to where its owner looks is picked. */
    private void listen(ServerLevel level, Hand hand, ServerPlayer player, Vec3 eye, Vec3 look) {
        double nearest = PLANE_PICKS;
        BlockPos best = null;
        for (Emitters.Emitter radar : sensors == null ? List.<Emitters.Emitter>of() : sensors.hostileSites()) {
            BlockPos site = Objects.requireNonNull(radar.block());
            Vec3 to = Conv.core(net.minecraft.world.phys.Vec3.atCenterOf(site)).sub(eye);
            double away = to.length();
            if (away > FLIES || away < NEAREST || !RadarMemory.isOn(level, site) || Iff.isFriendly(radar.code(), player)) {
                continue;
            }
            double near = to.dot(look) / away;
            if (site.equals(hand.radar) && near > RADAR_KEEPS) {
                best = hand.radar;
                break;
            }
            if (near > nearest) {
                nearest = near;
                best = site;
            }
        }
        if (best == null) {
            hand.forget();
            return;
        }
        if (!best.equals(hand.radar)) {
            hand.forget();
            hand.radar = best;
        }
        hand.spot = Conv.core(net.minecraft.world.phys.Vec3.atCenterOf(best));
        hand.locked = Math.min(LOCK_TICKS, hand.locked + 1);
    }

    private boolean hunt(ServerLevel level, VehicleState state, Hand hand, ServerPlayer player) {
        BlockPos radar = hand.radar;
        if (radar == null || hand.locked < LOCK_TICKS || !vehicle.isFlying() || !store.fire(ShellKind.HARM)) {
            return false;
        }
        Vec3 rail = rail(state, ShellKind.HARM);
        HunterMissileEntity fired = HunterMissileEntity.launchAtRadar(level, vehicle, player, Conv.mc(rail), Conv.mc(state.forward()), radar);
        tellGone(level, ShellKind.HARM, fired.getId(), rail, state);
        return true;
    }

    /** A cruise missile goes where the map says, unless its owner looks at something else through the camera. */
    private void mark(Hand hand, Vec3 seen) {
        VehicleStrike map = Objects.requireNonNull(strike);
        net.minecraft.world.phys.Vec3 place = map.target();
        if (place != null && !hand.camera) {
            hand.spot = Conv.core(place);
            hand.locked = LOCK_TICKS;
            hand.says = FROM_MAP | (map.reachesTarget() ? 0 : OUT_OF_REACH);
            return;
        }
        if (hand.range >= Sightline.FURTHEST) {
            hand.locked = 0;
            hand.says = 0;
            return;
        }
        hand.locked = (hand.says & FROM_MAP) != 0 ? 1 : Math.min(LOCK_TICKS, hand.locked + 1);
        hand.spot = seen;
        hand.says = map.reaches(Conv.mc(seen)) ? 0 : OUT_OF_REACH;
    }

    /** Lets go of a cruise missile, which goes round by these places. @return whether it could */
    boolean sendCruise(ServerPlayer pilot, net.minecraft.world.phys.Vec3 target, List<Vec3> route) {
        if (!(vehicle.level() instanceof ServerLevel level) || !vehicle.isFlying() || vehicle.damage().isWreck() || !store.fire(ShellKind.CRUISE)) {
            return false;
        }
        VehicleState state = vehicle.state();
        ItemStack round = Stores.stack(ShellKind.CRUISE, takeOff(ShellKind.CRUISE));
        MissileState from = letGo(state, rail(state, ShellKind.CRUISE));
        CruiseMissileEntity missile = new CruiseMissileEntity(ModernWarfareRegistries.CRUISE_MISSILE, level);
        missile.setPos(Conv.mc(from.position()));
        missile.launchFromAir(Conv.mc(from.velocity()), target, CruiseMissileItem.STORM_SHADOW_CONFIG, CruiseMissileItem.warheadOf(round));
        missile.follow(route);
        missile.setMunitionConfig(MunitionConfig.of(round));
        missile.enableBuiltInChaff();
        missile.setRoundItem(round.getItem());
        missile.setIffCode(TeamManager.teamIdOf(pilot));
        level.addFreshEntity(missile);
        RocketTracks.follow(missile.reportId(), vehicle);
        tellGone(level, ShellKind.CRUISE, missile.getId(), from.position(), state);
        return true;
    }

    private void drop(ServerLevel level, VehicleState state, ServerPlayer player) {
        if (!vehicle.isFlying() || !store.fire(ShellKind.BOMB)) {
            return;
        }
        MunitionConfig inside = takeOff(ShellKind.BOMB);
        WarheadKind warhead = inside.primaryWarheadKind();
        MissileState from = letGo(state, rail(state, ShellKind.BOMB));
        GravityBombEntity bomb = new GravityBombEntity(ModernWarfareRegistries.GRAVITY_BOMB, level);
        bomb.setPos(Conv.mc(from.position()));
        bomb.fall(from, warhead == null ? new InertWarhead() : warhead.createWarhead(WarheadKind.AirframeKind.BOMB));
        bomb.setMunitionConfig(inside);
        bomb.setIffCode(TeamManager.teamIdOf(player));
        level.addFreshEntity(bomb);
        tellGone(level, ShellKind.BOMB, bomb.getId(), from.position(), state);
    }

    /** Lets go of a bomb that glides to whatever the drone's camera is on. */
    public void dropGuided(ServerLevel level, ServerPlayer gunner) {
        if (store.fire(ShellKind.GUIDED_BOMB)) {
            VehicleState state = vehicle.state();
            Vec3 rack = rail(state, ShellKind.GUIDED_BOMB);
            GuidedBombEntity bomb = GuidedBombEntity.drop(level, vehicle, gunner, rack);
            tellGone(level, ShellKind.GUIDED_BOMB, bomb.getId(), rack, state);
        }
    }

    /** The middle of something that a missile or a bomb could go for. */
    public static net.minecraft.world.phys.Vec3 middle(Entity of) {
        return HunterMissileEntity.middle(of);
    }

    private List<MunitionConfig> hanging(ShellKind kind) {
        return hung.computeIfAbsent(kind, k -> new ArrayList<>());
    }

    /** What is in each of those still aboard. */
    List<MunitionConfig> hung(ShellKind kind) {
        return List.copyOf(hanging(kind));
    }

    private MunitionConfig takeOff(ShellKind kind) {
        List<MunitionConfig> all = hanging(kind);
        return all.isEmpty() ? MunitionConfig.EMPTY : all.removeLast();
    }

    /** Hangs up one more, as it was put together. */
    void hang(ShellKind kind, MunitionConfig config) {
        hanging(kind).add(config);
        store.setRounds(kind, store.rounds(kind) + 1);
    }

    /** Any that come out of nowhere are plain high explosive. */
    void setRounds(ShellKind kind, int count) {
        store.setRounds(kind, count);
        if (Stores.isModular(kind)) {
            List<MunitionConfig> all = hanging(kind);
            while (all.size() > store.rounds(kind)) {
                all.removeLast();
            }
            while (all.size() < store.rounds(kind)) {
                all.add(Stores.PLAIN);
            }
        }
    }

    private int next(ShellKind kind) {
        List<MunitionConfig> all = hanging(kind);
        WarheadKind inside = all.isEmpty() ? null : all.getLast().primaryWarheadKind();
        return inside == null ? 0 : inside.ordinal() + 1;
    }

    /** What is after the aircraft. */
    public ThreatWatch threats() {
        return threats;
    }

    /** Its radar, and what hears other radars, or null. */
    @Nullable
    public AirSensors sensors() {
        return sensors;
    }

    /** Throws out strips and flares that draw missiles away. @return whether there were any */
    boolean throwDecoys() {
        if (!store.throwDecoys()) {
            return false;
        }
        salvo.start();
        return true;
    }

    private void throwOne(ServerLevel level) {
        if (!salvo.tick()) {
            return;
        }
        VehicleState state = vehicle.state();
        Vec3 from = state.toWorld(new Vec3(salvo.side() * THROWS_FROM.x(), THROWS_FROM.y(), THROWS_FROM.z()));
        ChaffDecoyManager.throwFlare(level, Conv.mc(from), Conv.mc(DecoySalvo.velocity(state.rotation(), state.velocity(), salvo.side())));
    }

    // --- Saving and sending --------------------------------------------------------------------

    void save(ValueOutput out) {
        hung.forEach((kind, all) -> out.store("Hung" + kind.name(), MunitionConfig.CODEC.listOf(), all));
    }

    void load(ValueInput in) {
        for (ShellKind kind : spec.kinds()) {
            if (Stores.isModular(kind)) {
                hung.put(kind, new ArrayList<>(in.read("Hung" + kind.name(), MunitionConfig.CODEC.listOf()).orElse(List.of())));
                setRounds(kind, store.rounds(kind));
            }
        }
    }

    List<Integer> packed() {
        List<Integer> out = new ArrayList<>(store.packed());
        out.add(gun == null ? 0 : (int) Math.round(gun.turn() * FINE));
        out.add(gun == null ? 0 : (int) Math.round(gun.raise() * FINE));
        out.add(gunHeld ? 1 : 0);
        out.add((int) Math.round(Math.toDegrees(Math.atan2(gunWanted.x(), gunWanted.z())) * FINE));
        out.add((int) Math.round(Math.toDegrees(Math.asin(Vec3.clamp(gunWanted.y(), -1, 1))) * FINE));
        out.add((int) Math.round(podRaise * FINE));
        out.add(next(ShellKind.CRUISE));
        out.add(next(ShellKind.BOMB));
        for (Door door : doors) {
            out.add(door.held ? 1 : 0);
            out.add((int) Math.round(Math.toDegrees(Math.atan2(door.wanted.x(), door.wanted.z())) * FINE));
            out.add((int) Math.round(Math.toDegrees(Math.asin(Vec3.clamp(door.wanted.y(), -1, 1))) * FINE));
            out.add((int) Math.round(door.mount.turn() * FINE));
            out.add((int) Math.round(door.mount.raise() * FINE));
        }
        for (int seat : armed) {
            Hand hand = hands[seat];
            out.add(hand.kind.ordinal());
            out.add((int) Math.round(hand.range * 10));
            out.add(hand.targetId);
            out.add(hand.locked);
            out.add((int) Math.round(hand.spot.x() * 10));
            out.add((int) Math.round(hand.spot.y() * 10));
            out.add((int) Math.round(hand.spot.z() * 10));
            out.add(hand.says);
        }
        return List.copyOf(out);
    }

    void unpack(List<Integer> in) {
        if (in.size() == store.size() - 1 && spec.gunKind() == ShellKind.FIGHTER_GUN) { // saved before planes had a gun
            in = new ArrayList<>(in);
            in.add(in.size() - 1, 0);
        }
        if (in.size() >= store.size()) {
            store.unpack(in);
        }
    }

    /** A tick on a player's own computer. */
    void follow(List<Integer> in) {
        turnBefore = gun == null ? 0 : gun.turn();
        raiseBefore = gun == null ? 0 : gun.raise();
        podBefore = podRaise;
        sinceShot++;
        for (Door door : doors) {
            door.remember();
        }
        if (in.size() < store.size() + SHARED + PER_DOOR * doors.length + PER_SEAT * armed.length) {
            return;
        }
        store.unpack(in);
        int at = store.size();
        double turn = in.get(at) / FINE;
        double raise = in.get(at + 1) / FINE;
        if (gun == null) {
            gunHeld = false;
        } else if (in.get(at + 2) == 1) {
            // Worked out here on top of this game's own copy of the machine, so that it looks steady
            gun.step(vehicle.state().rotation(), LauncherSpec.direction(in.get(at + 3) / FINE, in.get(at + 4) / FINE), !vehicle.isFlying());
        } else {
            gun.set(turn, raise);
        }
        podRaise += (in.get(at + 5) / FINE - podRaise) * 0.6;
        nextIn.put(ShellKind.CRUISE, in.get(at + 6));
        nextIn.put(ShellKind.BOMB, in.get(at + 7));
        for (int i = 0; i < doors.length; i++) {
            int from = at + SHARED + PER_DOOR * i;
            if (in.get(from) == 1) {
                doors[i].mount.step(vehicle.state().rotation(), LauncherSpec.direction(in.get(from + 1) / FINE, in.get(from + 2) / FINE), !vehicle.isFlying());
            } else {
                doors[i].mount.set(in.get(from + 3) / FINE, in.get(from + 4) / FINE);
            }
        }
        for (int one = 0; one < armed.length; one++) {
            int i = armed[one];
            int from = at + SHARED + PER_DOOR * doors.length + PER_SEAT * one;
            hands[i].kind = ShellKind.values()[Math.clamp(in.get(from), 0, ShellKind.values().length - 1)];
            hands[i].range = in.get(from + 1) / 10.0;
            hands[i].targetId = in.get(from + 2);
            hands[i].locked = in.get(from + 3);
            hands[i].spot = new Vec3(in.get(from + 4) / 10.0, in.get(from + 5) / 10.0, in.get(from + 6) / 10.0);
            hands[i].says = in.get(from + 7);
        }
    }
}
