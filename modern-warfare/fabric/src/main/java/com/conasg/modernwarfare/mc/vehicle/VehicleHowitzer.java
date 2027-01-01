package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.ballistic.BallisticConfig;
import com.conasg.modernwarfare.core.ballistic.BallisticSolver;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.ArtillerySpec;
import com.conasg.modernwarfare.core.vehicle.GunMission;
import com.conasg.modernwarfare.core.vehicle.LauncherSpec;
import com.conasg.modernwarfare.core.vehicle.RocketLauncher.Snag;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.SightControl;
import com.conasg.modernwarfare.core.vehicle.Together;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.warhead.HighExplosiveWarhead;
import com.conasg.modernwarfare.core.warhead.IlluminationWarhead;
import com.conasg.modernwarfare.core.warhead.MineWarhead;
import com.conasg.modernwarfare.core.warhead.SmokeWarhead;
import com.conasg.modernwarfare.core.warhead.ThermiteWarhead;
import com.conasg.modernwarfare.core.warhead.Warhead;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.flight.BallisticLaunches;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.flight.LevelTerrainSampler;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;

/**
 * Shooting far beyond what the crew can see with the gun in a vehicle's turret. {@link VehicleTurret} asks it every
 * tick where the gun should point and whether to fire, unless somebody is at the sight.
 */
public final class VehicleHowitzer extends FireControl {

    public static final double SHELL_POWER = 2.2;
    public static final double SHELL_RADIUS = 5.0;
    /** The arcs to try, in degrees, best first: no higher than the hills in the way ask for. */
    private static final double[] ARCS = {32, 45, 55, 64};
    /** Near enough to fire, in degrees. The charge makes up for the rest. */
    private static final double LAID = 0.12;
    /** Any number that the racks cannot hold. */
    private static final int WITHOUT_END = 1000;
    /** How many ticks a shot shakes the vehicle for. */
    private static final int SHAKES = 25;

    private final VehicleTurret turret;
    private final ArtillerySpec gun;
    private final Random random = new Random();

    @Nullable
    private GunMission plan;
    /** Where the gun has been told to point. */
    @Nullable
    private GunMission laid;
    @Nullable
    private net.minecraft.world.phys.Vec3 hill;
    /** The quickest and the slowest arc that clears the hills, in seconds. */
    private double shortest;
    private double longest;
    /** Where the vehicle stood when that was worked out. */
    @Nullable
    private VehicleState planned;
    private boolean stowing;
    private int left;
    private boolean pulled;
    /** When the last shot will have stopped shaking it. */
    private long settled;
    @Nullable
    private Together together;

    VehicleHowitzer(VehicleEntity vehicle, VehicleTurret turret, ArtillerySpec gun) {
        super(vehicle);
        this.turret = turret;
        this.gun = gun;
    }

    public static Warhead warhead(ShellKind kind) {
        return switch (kind.filling()) {
            case EXPLOSIVE -> new HighExplosiveWarhead(SHELL_POWER, SHELL_RADIUS, true);
            case INCENDIARY -> ThermiteWarhead.HOWITZER;
            case MINES -> MineWarhead.HOWITZER;
            case SMOKE -> SmokeWarhead.HOWITZER;
            case ILLUMINATION -> IlluminationWarhead.HOWITZER;
        };
    }

    private static Item item(ShellKind kind) {
        return switch (kind.filling()) {
            case EXPLOSIVE -> ModernWarfareRegistries.HOWITZER_SHELL;
            case INCENDIARY -> ModernWarfareRegistries.HOWITZER_INCENDIARY_SHELL;
            case MINES -> ModernWarfareRegistries.HOWITZER_MINE_SHELL;
            case SMOKE -> ModernWarfareRegistries.HOWITZER_SMOKE_SHELL;
            case ILLUMINATION -> ModernWarfareRegistries.HOWITZER_ILLUMINATION_SHELL;
        };
    }

    /** Changes over to its other shells, and stops a mission that was meant for the old ones. */
    @Override
    public void changeRound() {
        stopFiring();
        turret.changeShells();
    }

    @Override
    public Snag snag() {
        if (turret.isBroken()) {
            return Snag.BROKEN;
        } else if (turret.gun().rounds(turret.gun().chosen()) == 0) {
            return Snag.EMPTY;
        } else if (turret.hands() != SightControl.Hands.NOBODY) {
            return Snag.AT_SIGHT;
        } else if (isDriving()) {
            return Snag.DRIVING;
        } else if (plan == null) {
            return Snag.NO_TARGET;
        } else if (!turret.isManned()) {
            return Snag.UNMANNED;
        } else if (!isOnAim()) {
            boolean rocking = laid != null && vehicle.level().getGameTime() < settled;
            return rocking ? Snag.LOADING : Snag.OFF_AIM;
        }
        return turret.gun().loaded() < 1 ? Snag.LOADING : Snag.NONE;
    }

    @Override
    String message(Snag snag) {
        return "message.modern_warfare.howitzer." + snag.name().toLowerCase(Locale.ROOT);
    }

    /** Whether it is on the move, and not just rocking from its own shot. */
    private boolean isDriving() {
        return vehicle.level().getGameTime() >= settled && vehicle.state().velocity().length() > PARKED;
    }

    private boolean isOnAim() {
        // In the world, as the vehicle still rocks from the last shot
        return laid != null && vehicle.state().rotation().rotate(turret.direction()).distance(laid.way()) < Math.toRadians(LAID);
    }

    public boolean isFiring() {
        return left > 0 || together != null;
    }

    /** The trigger in the gunner's seat, without the sight. */
    void hold(ServerPlayer gunner, boolean trigger) {
        if (vehicle.seatOf(gunner) != turret.spec().gunner() || trigger == pulled) {
            return;
        }
        pulled = trigger;
        if (trigger) {
            fireOne(gunner);
        }
    }

    private void fireOne(ServerPlayer gunner) {
        pull(gunner);
        if (snag() == Snag.NONE) {
            fire(1);
        }
    }

    /** The gunner has pressed one of the buttons on their panel. */
    void press(ServerPlayer gunner, VehiclePayloads.Control button) {
        if (button == VehiclePayloads.Control.FIRE && !isFiring()) {
            fireOne(gunner);
        } else if (button == VehiclePayloads.Control.LAY) {
            Snag snag = snag();
            if (target == null || snag == Snag.BROKEN || snag == Snag.AT_SIGHT || snag == Snag.DRIVING) {
                gunner.sendOverlayMessage(Component.translatable(message(target == null ? Snag.NO_TARGET : snag)));
                return;
            }
            lay();
            if (plan == null) {
                gunner.sendOverlayMessage(Component.translatable("message.modern_warfare.launcher.no_way"));
            }
        }
    }

    /** For the gunner's panel: what is wrong, where the plan wants the gun, and how far off the target is. */
    List<Integer> packedAim() {
        return packedAim(snag(), plan == null ? null : new Aim(plan.turn(), plan.raise(), plan.range()));
    }

    // --- Orders --------------------------------------------------------------------------------

    @Override
    void replan() {
        VehicleState state = vehicle.state();
        Vec3 at = target == null ? null : Conv.core(target);
        planned = state;
        plan = null;
        hill = null;
        if (at == null) {
            return;
        }
        for (double loft : ARCS) {
            GunMission found = GunMission.plan(state, turret.spec(), gun, at, loft).orElse(null);
            if (found == null) {
                continue;
            }
            Optional<Vec3> blocked = blocked(found);
            if (blocked.isEmpty()) {
                plan = found;
                hill = null;
                break;
            }
            plan = found; // the steepest there is, if none gets over
            hill = Conv.mc(blocked.get());
        }
        List<GunMission> all = GunMission.all(state, turret.spec(), gun, at);
        if (all.isEmpty()) {
            plan = null;
            return;
        }
        longest = all.getLast().arc().seconds();
        shortest = longest;
        for (GunMission each : all) {
            if (blocked(each).isEmpty()) {
                shortest = each.arc().seconds();
                break;
            }
        }
        if (plan == null) {
            plan = all.get(all.size() / 2); // only a narrow band reaches so far
            hill = blocked(plan).map(Conv::mc).orElse(null);
        }
    }

    private Optional<Vec3> blocked(GunMission mission) {
        Vec3 from = vehicle.state().toWorld(turret.spec().muzzleAt(mission.turn(), mission.raise()));
        return BallisticSolver.firstObstacle(from, mission.way(), mission.range(), mission.arc().flight(), this::height);
    }

    @Override
    public void lay() {
        stopFiring();
        stowing = false;
        if (target != null) {
            replan();
        }
        laid = plan;
    }

    @Override
    public void stow() {
        stopFiring();
        laid = null;
        stowing = true;
    }

    private void stopFiring() {
        left = 0;
        together = null;
    }

    private boolean mayStart() {
        Snag snag = snag();
        return snag == Snag.NONE || snag == Snag.LOADING;
    }

    @Override
    public void fire(int count) {
        stopFiring();
        if (count > 0 && mayStart()) {
            left = count;
        }
    }

    @Override
    public void fireAll() {
        fire(WITHOUT_END);
    }

    @Override
    public void fireTogether() {
        Snag snag = snag();
        stopFiring();
        if (plan != null && (snag == Snag.NONE || snag == Snag.LOADING || snag == Snag.OFF_AIM)) {
            stowing = false;
            together = new Together(shortest, longest, Math.min(Together.MOST, turret.gun().rounds(turret.gun().chosen())));
        }
    }

    // --- Every tick, for the turret ------------------------------------------------------------

    /** Somebody has taken the gun over at the sight. */
    void standAside() {
        stopFiring();
        laid = null;
        stowing = false;
    }

    /** Which way in the world the gun should point, or null to leave it alone. */
    @Nullable
    Vec3 wanted(long now) {
        VehicleState state = vehicle.state();
        if (stowing) {
            if (Math.abs(turret.turn()) < LAID && Math.abs(turret.raise()) < LAID) {
                stowing = false;
            }
            return state.rotation().rotate(LauncherSpec.direction(0, 0));
        }
        if (isDriving()) {
            stopFiring();
            laid = null;
            return null;
        }
        if (target != null && planned != null && (planned.position().distance(state.position()) > 0.5
                || planned.forward().dot(state.forward()) < 0.99998) && now % 5 == 0) {
            boolean follow = laid != null;
            replan();
            laid = follow ? plan : null;
        }
        Together salvo = together;
        if (salvo != null && target != null) {
            salvo.keepUp(now, turret.ticksToLoad());
            GunMission next = salvo.isOver() ? null
                    : GunMission.lasting(state, turret.spec(), gun, Conv.core(target), salvo.seconds()).orElse(null);
            if (next == null || turret.gun().rounds(turret.gun().chosen()) == 0 || !turret.isManned()) {
                together = null;
            } else {
                laid = next;
            }
        }
        return laid == null ? null : laid.way();
    }

    /** Whether to fire now, if the gun is loaded. */
    boolean wantsToFire(long now) {
        Together salvo = together;
        return isOnAim() && (left > 0 || (salvo != null && salvo.isDue(now)));
    }

    /** A shell leaves the gun. */
    void launch(ServerLevel level, long now) {
        if (target == null) {
            return;
        }
        ShellKind kind = turret.gun().chosen();
        VehicleState state = vehicle.state();
        Vec3 way = state.rotation().rotate(turret.direction());
        Vec3 muzzle = state.toWorld(turret.muzzle());
        GunMission.Shot shot = GunMission.shootOver(muzzle, Math.asin(Math.clamp(way.y(), -1, 1)), Conv.core(target),
                warhead(kind).fuzeHeight(), gun, random).orElse(null);
        if (shot == null) {
            return;
        }
        BallisticConfig flight = shot.arc().flight();
        var shell = BallisticLaunches.spawn(level, Conv.mc(muzzle),
                new BallisticSolver.Solution(shot.arc().loft(), shot.bearing(), shot.arc().seconds(), muzzle.y(), shot.aim()),
                shot.aim(), flight, item(kind), warhead(kind),
                new LevelTerrainSampler(level), team);
        RocketTracks.follow(shell.missionId(), vehicle);
        ShellPayloads.tell(level, Conv.mc(muzzle), new ShellPayloads.Shot(ShellPayloads.LOBBED, vehicle.getId(), kind,
                Conv.mc(muzzle), Conv.mc(way)));
        turret.recoil(level, state, kind, muzzle);
        settled = now + SHAKES;
        left = Math.max(0, left - 1);
        if (together != null) {
            together.fired(now, shot.arc().seconds(), turret.ticksToLoad());
        }
    }

    @Override
    FirePayloads.Status status() {
        VehicleState s = vehicle.state();
        Vec3 way = s.rotation().rotate(turret.direction());
        FirePayloads.Problem problem = target == null ? FirePayloads.Problem.NO_TARGET
                : plan == null ? s.position().horizontalDistance(Conv.core(target)) < gun.nearest() * 1.2
                        ? FirePayloads.Problem.TOO_NEAR : FirePayloads.Problem.TOO_FAR
                : hill != null ? FirePayloads.Problem.HILL : FirePayloads.Problem.NONE;
        int rounds = turret.gun().rounds(turret.gun().chosen());
        int atOnce = plan == null ? 0 : Math.min(rounds, Together.count(shortest, longest, turret.ticksPerRound()));
        return new FirePayloads.Status(FirePayloads.Link.OK, vehicle.getName().getString(), s.position().x(), s.position().z(),
                Math.atan2(way.x(), way.z()), rounds, turret.spec().room(turret.gun().chosen()), null, false, false,
                VehicleLauncher.CraneUse.NONE, snag(), isFiring(), (laid != null || stowing) && !isOnAim(), isOnAim(), false, 0, problem,
                target == null ? BlockPos.ZERO : BlockPos.containing(target), hill == null ? BlockPos.ZERO : BlockPos.containing(hill),
                gun.nearest(), gun.furthest(), plan == null ? 0 : plan.range(), plan == null ? 0 : plan.arc().seconds(),
                plan == null ? 0 : plan.scatter(), hits(), true, atOnce, false, null, List.of(), turret.gun().chosen().filling());
    }
}
