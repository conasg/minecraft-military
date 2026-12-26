package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.intercept.DecoySalvo;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.AirArms;
import com.conasg.modernwarfare.core.vehicle.ArmsSpec;
import com.conasg.modernwarfare.core.vehicle.GunMount;
import com.conasg.modernwarfare.core.vehicle.LauncherSpec;
import com.conasg.modernwarfare.core.vehicle.NoseAim;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.Threat;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.munition.ChaffDecoyManager;
import com.conasg.modernwarfare.mc.team.TeamManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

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
    /** The gun does not fire while it is still this far from where it should point, in degrees. */
    private static final double ON_AIM = 3.0;
    /** How fast the pods tip, in degrees a tick. */
    private static final double POD_TIPS = 3.0;
    private static final double FINE = 1000.0;
    private static final int SHARED = 6;
    private static final int PER_SEAT = 4;

    private final VehicleEntity vehicle;
    private final ArmsSpec spec;
    private final AirArms store;
    /** Where decoys leave its left side: low at the back, clear of the crew's view. */
    private static final Vec3 THROWS_FROM = new Vec3(1.2, 1.4, -4.0);

    private final GunMount gun;
    private final Random random = new Random();
    private final Hand[] hands;
    private Vec3 gunWanted = new Vec3(0, 0, 1);
    private boolean gunHeld;
    private double podRaise;
    private final DecoySalvo salvo = new DecoySalvo();
    private final ThreatWatch threats;

    // Client
    private double turnBefore;
    private double raiseBefore;
    private double podBefore;
    private int sinceShot = 100;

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

        private void forget() {
            target = null;
            targetId = -1;
            locked = 0;
            astray = 0;
        }
    }

    VehicleArms(VehicleEntity vehicle, ArmsSpec spec) {
        this.vehicle = vehicle;
        this.spec = spec;
        this.store = new AirArms(spec);
        this.gun = new GunMount(spec.gun());
        this.threats = new ThreatWatch(vehicle);
        this.hands = new Hand[vehicle.spec().seats().size()];
        for (int i = 0; i < hands.length; i++) {
            hands[i] = new Hand();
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

    public List<ShellKind> choices(int seat) {
        return spec.choices(seat, vehicle.isTaken(spec.gunner()));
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

    public double turn(float partialTick) {
        return turnBefore + (gun.turn() - turnBefore) * partialTick;
    }

    public double raise(float partialTick) {
        return raiseBefore + (gun.raise() - raiseBefore) * partialTick;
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

    /** Where the crew's cameras look out in the world. */
    public Vec3 sight(float partialTick) {
        return vehicle.state(partialTick).toWorld(spec.sight());
    }

    public Vec3 muzzle(float partialTick) {
        return vehicle.state(partialTick).toWorld(spec.gun().muzzleAt(turn(partialTick), raise(partialTick)));
    }

    public Vec3 direction(float partialTick) {
        return vehicle.state(partialTick).rotation().rotate(LauncherSpec.direction(turn(partialTick), raise(partialTick)));
    }

    /** Where the gun would hit now, at the range that somebody measured. */
    public Vec3 landing(int seat, float partialTick) {
        double range = Math.max(hands[seat].range, NEAREST);
        return muzzle(partialTick).add(direction(partialTick).scale(range)).add(0, -ShellKind.CHAIN_GUN.drop(range), 0);
    }

    /** How the nose has to move for rockets to go where somebody looks. */
    public NoseAim noseAim(Vec3 look) {
        return NoseAim.at(vehicle.state().rotation(), look);
    }

    // --- The server ----------------------------------------------------------------------------

    /** What somebody aboard does: which way they look from the camera in the nose, in the game's degrees, and the trigger. */
    public void hold(ServerPlayer player, double yaw, double pitch, boolean fire, ShellKind kind) {
        int seat = vehicle.seatOf(player);
        if (seat < 0) {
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
        hand.ticks = HAND_TICKS;
        List<ShellKind> choices = choices(seat);
        ShellKind chosen = choices.contains(kind) ? kind : choices.getFirst();
        if (chosen != hand.kind) {
            hand.kind = chosen;
            hand.forget();
        }
    }

    void tick(ServerLevel level) {
        turnBefore = gun.turn();
        raiseBefore = gun.raise();
        store.tick();
        throwOne(level);
        threats.tick(level);
        gunHeld = false;
        boolean podsHeld = false;
        VehicleState state = vehicle.state();
        for (int seat = 0; seat < hands.length; seat++) {
            Hand hand = hands[seat];
            hand.ticks = Math.max(0, hand.ticks - 1);
            ServerPlayer player = hand.player;
            if (hand.ticks == 0 || player == null || vehicle.seatOf(player) != seat || vehicle.damage().isWreck()) {
                hand.player = null;
                hand.trigger = false;
                hand.forget();
                continue;
            }
            Vec3 eye = state.toWorld(spec.sight());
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
                default -> {
                    if (!gunHeld) {
                        gunHeld = true;
                        aimGun(level, state, player, look, spot, fires);
                    }
                }
            }
            hand.pulled &= hand.trigger;
        }
        if (!gunHeld) {
            gun.rest(!vehicle.isFlying());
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

    private void aimGun(ServerLevel level, VehicleState state, ServerPlayer player, Vec3 look, Vec3 spot, boolean fires) {
        gunWanted = lobbed(ShellKind.CHAIN_GUN, state.toWorld(spec.gun().pivot()), spot, look);
        gun.step(state.rotation(), gunWanted, !vehicle.isFlying());
        if (fires && gun.off(state.rotation(), gunWanted) < ON_AIM && store.fire(ShellKind.CHAIN_GUN)) {
            Vec3 way = state.rotation().rotate(LauncherSpec.direction(gun.turn(), gun.raise()));
            Shells.fire(level, vehicle, player, ShellKind.CHAIN_GUN, Conv.mc(state.toWorld(spec.gun().muzzleAt(gun.turn(), gun.raise()))),
                    Conv.mc(strayed(way, GUN_SPREAD)));
        }
    }

    private void aimRockets(ServerLevel level, VehicleState state, ServerPlayer player, Vec3 look, Vec3 spot, boolean fires) {
        int pod = store.nextPod();
        Vec3 mouth = state.toWorld(spec.pods().mouthAt(pod, podRaise));
        Vec3 wanted = lobbed(ShellKind.ROCKET, mouth, spot, look);
        NoseAim nose = NoseAim.at(state.rotation(), lobbed(ShellKind.ROCKET, state.toWorld(spec.gun().pivot()), spot, look));
        podRaise += Vec3.clamp(Vec3.clamp(nose.raise(), -spec.pods().tips(), spec.pods().tips()) - podRaise, -POD_TIPS, POD_TIPS);
        if (fires && nose.isOn(spec.pods(), podRaise) && store.fire(ShellKind.ROCKET)) {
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
    private double inView(ServerLevel level, Entity other, Vec3 eye, Vec3 look) {
        Vec3 to = Conv.core(HunterMissileEntity.middle(other)).sub(eye);
        double away = to.length();
        if (away > Sightline.FURTHEST || away < 1) {
            return -1;
        }
        double near = to.dot(look) / away;
        if (near < KEEPS) {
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
        if (had != null && inView(level, had, eye, look) > 0) {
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
            double near = inView(level, other, eye, look);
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
        Vec3 rail = state.toWorld(spec.rails().places().get(store.rounds(ShellKind.HUNTER)));
        Vec3 way = state.rotation().rotate(new Vec3(0, 0, 1));
        HunterMissileEntity fired = HunterMissileEntity.launch(level, vehicle, player, Conv.mc(rail), Conv.mc(way), hand.target, Conv.mc(spot));
        ShellPayloads.tell(level, fired.position(), new ShellPayloads.Shot(fired.getId(), vehicle.getId(), ShellKind.HUNTER,
                fired.position(), Conv.mc(way)));
        return true;
    }

    /** What is after the aircraft. */
    public ThreatWatch threats() {
        return threats;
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

    List<Integer> packed() {
        List<Integer> out = new ArrayList<>(store.packed());
        out.add((int) Math.round(gun.turn() * FINE));
        out.add((int) Math.round(gun.raise() * FINE));
        out.add(gunHeld ? 1 : 0);
        out.add((int) Math.round(Math.toDegrees(Math.atan2(gunWanted.x(), gunWanted.z())) * FINE));
        out.add((int) Math.round(Math.toDegrees(Math.asin(Vec3.clamp(gunWanted.y(), -1, 1))) * FINE));
        out.add((int) Math.round(podRaise * FINE));
        for (Hand hand : hands) {
            out.add(hand.kind.ordinal());
            out.add((int) Math.round(hand.range * 10));
            out.add(hand.targetId);
            out.add(hand.locked);
        }
        return List.copyOf(out);
    }

    void unpack(List<Integer> in) {
        if (in.size() >= AirArms.PACKED) {
            store.unpack(in);
        }
    }

    /** A tick on a player's own computer. */
    void follow(List<Integer> in) {
        turnBefore = gun.turn();
        raiseBefore = gun.raise();
        podBefore = podRaise;
        sinceShot++;
        if (in.size() < AirArms.PACKED + SHARED + PER_SEAT * hands.length) {
            return;
        }
        store.unpack(in);
        int at = AirArms.PACKED;
        double turn = in.get(at) / FINE;
        double raise = in.get(at + 1) / FINE;
        if (in.get(at + 2) == 1) {
            // Worked out here on top of this game's own copy of the machine, so that it looks steady
            gun.step(vehicle.state().rotation(), LauncherSpec.direction(in.get(at + 3) / FINE, in.get(at + 4) / FINE), !vehicle.isFlying());
        } else {
            gun.set(turn, raise);
        }
        podRaise += (in.get(at + 5) / FINE - podRaise) * 0.6;
        for (int i = 0; i < hands.length; i++) {
            int from = at + SHARED + PER_SEAT * i;
            hands[i].kind = ShellKind.values()[Math.clamp(in.get(from), 0, ShellKind.values().length - 1)];
            hands[i].range = in.get(from + 1) / 10.0;
            hands[i].targetId = in.get(from + 2);
            hands[i].locked = in.get(from + 3);
        }
    }
}
