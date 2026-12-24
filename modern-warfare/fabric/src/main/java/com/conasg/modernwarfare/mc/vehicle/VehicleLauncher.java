package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.ballistic.BallisticConfig;
import com.conasg.modernwarfare.core.ballistic.BallisticSolver;
import com.conasg.modernwarfare.core.vehicle.FireMission;
import com.conasg.modernwarfare.core.vehicle.LauncherSpec;
import com.conasg.modernwarfare.core.vehicle.PartSpec;
import com.conasg.modernwarfare.core.vehicle.RocketLauncher;
import com.conasg.modernwarfare.core.vehicle.RocketLauncher.Snag;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.warhead.HighExplosiveWarhead;
import com.conasg.modernwarfare.mc.MlrsBlockEntity;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.flight.BallisticLaunches;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.flight.LevelTerrainSampler;
import com.conasg.modernwarfare.mc.map.ReconServerManager;
import com.conasg.modernwarfare.mc.team.TeamManager;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.util.Prediction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Random;

/** The rocket launcher on the back of a vehicle: what its crew and tablets tell it to do, and what comes out of it. */
public final class VehicleLauncher {

    private static final double ROCKET_POWER = 3.0;
    private static final double ROCKET_RADIUS = 4.5;
    /** A shove for each rocket, as a change of the whole vehicle's speed. It rocks on its springs. */
    private static final double KICK = 0.14;
    /** How far the flames reach behind the tubes. */
    private static final double FLAMES = 7.0;
    /** Ticks between rockets when loading by hand. */
    private static final int LOADING = 8;
    /** A gunner's keys are let go if nothing is heard for this long. */
    private static final int HAND_TICKS = 5;
    private static final double PARKED = 0.3;
    private static final int HITS_KEPT = 36;
    private static final int UNKNOWN = Integer.MIN_VALUE;

    private final VehicleEntity vehicle;
    private final RocketLauncher rack;
    private final Random random = new Random();

    // Server
    private double handTurn;
    private double handRaise;
    private boolean trigger;
    private int handTicks;
    private int lastLoaded;
    private String team = "";
    @Nullable
    private Vec3 target;
    @Nullable
    private FireMission plan;
    @Nullable
    private Vec3 hill;
    private double nearest;
    private double furthest;
    private final Deque<BlockPos> hits = new ArrayDeque<>();

    // Client
    private double turnBefore;
    private double raiseBefore;
    private double jacksBefore;

    VehicleLauncher(VehicleEntity vehicle, LauncherSpec spec) {
        this.vehicle = vehicle;
        this.rack = new RocketLauncher(spec, vehicle.spec().hull());
    }

    public RocketLauncher rack() {
        return rack;
    }

    private boolean isBroken() {
        List<PartSpec> parts = vehicle.spec().parts();
        for (int i = 0; i < parts.size(); i++) {
            if (parts.get(i).kind() == PartSpec.Kind.LAUNCHER && vehicle.damage().isBroken(i)) {
                return true;
            }
        }
        return vehicle.damage().isWreck();
    }

    public Snag snag() {
        return rack.snag(isBroken());
    }

    // --- Orders --------------------------------------------------------------------------------

    /** The gunner's hands: which way to push, and whether the trigger is held. */
    public void hold(ServerPlayer gunner, double turn, double raise, boolean fire) {
        if (vehicle.seatOf(gunner) != rack.spec().gunner()) {
            return;
        }
        team = TeamManager.teamIdOf(gunner);
        if (fire && !trigger && snag() != Snag.NONE) {
            gunner.sendOverlayMessage(Component.translatable(message(snag())));
        }
        handTurn = turn;
        handRaise = raise;
        trigger = fire;
        handTicks = HAND_TICKS;
    }

    public static String message(Snag snag) {
        return "message.modern_warfare.launcher." + snag.name().toLowerCase(java.util.Locale.ROOT);
    }

    /** Lowers the jacks if they are up, or the other way round. */
    public boolean setJacks(boolean down) {
        if (vehicle.damage().isWreck() || (down && vehicle.state().velocity().length() > PARKED)) {
            return false;
        }
        rack.setJacks(down);
        return true;
    }

    /** Picks a point on the map and works out how to hit it. */
    public void aimAt(ServerPlayer player, int x, int z) {
        team = TeamManager.teamIdOf(player);
        target = new Vec3(x + 0.5, ground(x, z, (int) Math.round(vehicle.getY())), z + 0.5);
        replan();
    }

    private void replan() {
        VehicleState state = vehicle.state();
        BallisticConfig rocket = MlrsBlockEntity.artilleryConfig();
        double[] reach = BallisticSolver.envelope(state.position(), state.position().y(), rocket, true);
        nearest = reach[0];
        furthest = reach[1];
        plan = null;
        hill = null;
        if (target == null) {
            return;
        }
        plan = FireMission.plan(state, rack.spec(), Conv.core(target), rocket).orElse(null);
        if (plan != null) {
            var from = state.toWorld(FireMission.middle(rack.spec(), plan.turn(), plan.raise()));
            var way = state.rotation().rotate(LauncherSpec.direction(plan.turn(), plan.raise()));
            hill = BallisticSolver.firstObstacle(from, way, plan.range(), rocket, (x, z) -> {
                int y = ground((int) Math.floor(x), (int) Math.floor(z), UNKNOWN);
                return y == UNKNOWN ? Double.NaN : y;
            }).map(Conv::mc).orElse(null);
        }
    }

    /** How high the land is there: as it stands if loaded, else as the team last mapped it. */
    private int ground(int x, int z, int otherwise) {
        ServerLevel level = (ServerLevel) vehicle.level();
        if (level.hasChunk(x >> 4, z >> 4)) {
            return (int) Math.ceil(new LevelTerrainSampler(level).groundHeight(x + 0.5, z + 0.5));
        }
        return ReconServerManager.resolveTargetY(level, team, x, z, otherwise);
    }

    /** Drives the launcher to where the plan says. */
    public void lay() {
        if (target != null) {
            replan();
        }
        if (plan != null && rack.canReach(plan.raise())) {
            rack.layOn(plan.turn(), plan.raise());
        }
    }

    /** Level and facing forwards, for the road. */
    public void stow() {
        rack.fire(0);
        rack.layOn(0, rack.spec().lowest());
    }

    public void fire(int count) {
        rack.fire(count);
    }

    // --- Every tick ----------------------------------------------------------------------------

    void tick(ServerLevel level) {
        if (handTicks > 0) {
            handTicks--;
        } else {
            handTurn = 0;
            handRaise = 0;
            trigger = false;
        }
        if (rack.isBraced() && vehicle.state().velocity().length() > 3) {
            rack.setJacks(false); // knocked off its feet
        }
        if (trigger && !rack.isFiring() && snag() == Snag.NONE) {
            rack.fire(1);
        }
        double jacks = rack.jacks();
        int tube = rack.tick(handTurn, handRaise, isBroken());
        if (rack.jacks() == 1 && jacks < 1) {
            Vec3 at = vehicle.position();
            level.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_PLACE, SoundSource.NEUTRAL, 0.5f, 0.55f);
        }
        if (tube >= 0) {
            launch(level, tube);
        }
    }

    private void launch(ServerLevel level, int tube) {
        VehicleState state = vehicle.state();
        LauncherSpec spec = rack.spec();
        var way = state.rotation().rotate(LauncherSpec.direction(rack.turn(), rack.raise()));
        var mouth = state.toWorld(spec.mouth(tube, rack.turn(), rack.raise()));
        BallisticConfig rocket = MlrsBlockEntity.artilleryConfig();

        double floor = target != null ? target.y : state.position().y();
        if (target == null) {
            var lands = BallisticSolver.fly(mouth, Math.asin(Math.clamp(way.y(), -1, 1)), Math.atan2(way.x(), way.z()),
                    floor, rocket);
            if (lands.isPresent()) {
                var at = lands.get().impact();
                floor = ground((int) Math.floor(at.x()), (int) Math.floor(at.z()), (int) floor);
            }
        }
        FireMission.Shot shot = FireMission.shoot(mouth, way, floor, rocket, random);
        // It starts inside its tube, so that it is seen to come out of it
        Vec3 start = Conv.mc(mouth.sub(way.scale(spec.tubeLength() * 0.45)));
        var missile = BallisticLaunches.spawn(level, start,
                new BallisticSolver.Solution(shot.loft(), shot.bearing(), shot.seconds(), mouth.y(), shot.aim()),
                shot.aim(), shot.rocket(), ModernWarfareRegistries.ARTILLERY_ROCKET_ITEM,
                new HighExplosiveWarhead(ROCKET_POWER, ROCKET_RADIUS, true), new LevelTerrainSampler(level), team);
        RocketTracks.follow(missile.missionId(), vehicle);

        double mass = vehicle.spec().mass();
        vehicle.push(Conv.mc(way.scale(-mass * KICK)), Conv.mc(state.toWorld(spec.turntable())));
        burnBehind(level, Conv.mc(mouth.sub(way.scale(spec.tubeLength()))), Conv.mc(way.scale(-1)));
    }

    /** Nobody should stand behind it. */
    private void burnBehind(ServerLevel level, Vec3 back, Vec3 way) {
        for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class,
                new AABB(back, back.add(way.scale(FLAMES))).inflate(2.0), e -> e.getVehicle() != vehicle)) {
            Vec3 to = other.getBoundingBox().getCenter().subtract(back);
            double along = to.dot(way);
            if (along > 0 && along < FLAMES && to.subtract(way.scale(along)).length() < 0.8 + along * 0.25) {
                other.hurtServer(level, level.damageSources().inFire(), (float) (9.0 * (1.2 - along / FLAMES)));
                other.igniteForSeconds(3.0f);
            }
        }
    }

    /** One of ours came down. */
    void landed(BlockPos at) {
        hits.addLast(at);
        while (hits.size() > HITS_KEPT) {
            hits.removeFirst();
        }
    }

    // --- Loading -------------------------------------------------------------------------------

    /** Puts a rocket in the tube being looked at, or the nearest empty one. */
    void load(ServerLevel level, Player player, ItemStack held) {
        if (rack.isFiring()) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.launcher.firing"));
            return;
        }
        if (vehicle.tickCount - lastLoaded < LOADING) {
            return;
        }
        int tube = lookedAt(player, false);
        if (tube < 0) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.launcher.full"));
            return;
        }
        rack.setLoaded(tube, true);
        held.consume(1, player);
        moved(level, player, tube, 0.8f);
    }

    /** Takes one out again. @return whether there was one to take */
    boolean unload(ServerLevel level, Player player) {
        int tube = lookedAt(player, true);
        if (tube < 0 || rack.isFiring()) {
            return false;
        }
        rack.setLoaded(tube, false);
        player.getInventory().placeItemBackInInventory(new ItemStack(ModernWarfareRegistries.ARTILLERY_ROCKET_ITEM),
                Prediction.SERVER_ONLY);
        moved(level, player, tube, 1.1f);
        return true;
    }

    private int lookedAt(Player player, boolean full) {
        VehicleState s = vehicle.state();
        return rack.tubeLookedAt(s.toLocal(Conv.core(player.getEyePosition())),
                s.rotation().inverse().rotate(Conv.core(player.getLookAngle())), full);
    }

    private void moved(ServerLevel level, Player player, int tube, float pitch) {
        lastLoaded = vehicle.tickCount;
        Vec3 at = Conv.mc(vehicle.state().toWorld(rack.spec().mouth(tube, rack.turn(), rack.raise())));
        level.playSound(null, at.x, at.y, at.z, SoundEvents.IRON_DOOR_CLOSE, SoundSource.PLAYERS, 0.5f, pitch);
        player.sendOverlayMessage(Component.translatable("message.modern_warfare.launcher.rockets", rack.rockets(),
                rack.spec().tubes().size()));
    }

    /** Whether someone is near enough to the launcher to work on it. */
    boolean isInReach(Entity player) {
        Vec3 middle = Conv.mc(vehicle.state().toWorld(rack.spec().turntable()));
        return player.position().distanceTo(middle) < 5.0;
    }

    // --- For the tablet and the gunner's panel ---------------------------------------------------

    /** What a gunner needs to see: what is wrong, and where the plan wants the launcher. */
    List<Integer> packedAim() {
        List<Integer> out = new ArrayList<>();
        out.add(snag().ordinal());
        if (plan != null) {
            out.add((int) Math.round((plan.turn() + 180) * 100));
            out.add((int) Math.round(plan.raise() * 100) + 9000);
        }
        return out;
    }

    FirePayloads.Status status() {
        VehicleState s = vehicle.state();
        if (furthest == 0) {
            replan();
        }
        var way = s.rotation().rotate(LauncherSpec.direction(rack.turn(), rack.raise()));
        FirePayloads.Problem problem = target == null ? FirePayloads.Problem.NO_TARGET
                : plan == null ? s.position().horizontalDistance(Conv.core(target)) < (nearest + furthest) / 2
                        ? FirePayloads.Problem.TOO_NEAR : FirePayloads.Problem.TOO_FAR
                : !rack.canReach(plan.raise()) ? FirePayloads.Problem.TILTED
                : !rack.wouldClear(plan.turn(), plan.raise()) ? FirePayloads.Problem.CAB
                : hill != null ? FirePayloads.Problem.HILL : FirePayloads.Problem.NONE;
        boolean onAim = plan != null && Math.abs(rack.turnLeftTo(plan.turn())) < 0.3
                && Math.abs(plan.raise() - rack.raise()) < 0.3;
        return new FirePayloads.Status(FirePayloads.Link.OK, vehicle.getName().getString(), s.position().x(),
                s.position().z(), Math.atan2(way.x(), way.z()), rack.rockets(), rack.spec().tubes().size(), snag(),
                rack.isFiring(), rack.isLaying(), onAim, rack.jacksWanted(), rack.jacks(), problem,
                target == null ? BlockPos.ZERO : BlockPos.containing(target),
                hill == null ? BlockPos.ZERO : BlockPos.containing(hill), nearest, furthest,
                plan == null ? 0 : plan.range(), plan == null ? 0 : plan.seconds(), plan == null ? 0 : plan.scatter(),
                List.copyOf(hits));
    }

    // --- Client --------------------------------------------------------------------------------

    void remember() {
        turnBefore = rack.turn();
        raiseBefore = rack.raise();
        jacksBefore = rack.jacks();
    }

    public double turn(float partialTick) {
        return turnBefore + rack.turnFrom(turnBefore) * partialTick;
    }

    public double raise(float partialTick) {
        return raiseBefore + (rack.raise() - raiseBefore) * partialTick;
    }

    public double jacks(float partialTick) {
        return jacksBefore + (rack.jacks() - jacksBefore) * partialTick;
    }

    /** How far it has turned in this tick. */
    double turnedNow() {
        return rack.turnFrom(turnBefore);
    }

    /** How hard its motors are working, from 0 to 1. */
    public double effort() {
        LauncherSpec s = rack.spec();
        return Math.min(1, Math.abs(turnedNow()) * 20 / s.turning() + Math.abs(rack.raise() - raiseBefore) * 20 / s.raising()
                + (rack.jacks() != jacksBefore ? 0.6 : 0));
    }
}
