package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.warhead.Warhead;
import com.conasg.modernwarfare.core.vehicle.Filling;
import com.conasg.modernwarfare.core.ballistic.BallisticConfig;
import com.conasg.modernwarfare.core.ballistic.BallisticSolver;
import com.conasg.modernwarfare.core.vehicle.CraneSpec;
import com.conasg.modernwarfare.core.vehicle.FireMission;
import com.conasg.modernwarfare.core.vehicle.LauncherSpec;
import com.conasg.modernwarfare.core.vehicle.PartSpec;
import com.conasg.modernwarfare.core.vehicle.PodCrane;
import com.conasg.modernwarfare.core.vehicle.PodKind;
import com.conasg.modernwarfare.core.vehicle.RocketLauncher;
import com.conasg.modernwarfare.core.vehicle.RocketLauncher.Snag;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.warhead.HighExplosiveWarhead;
import com.conasg.modernwarfare.mc.MlrsBlockEntity;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.flight.BallisticLaunches;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.flight.LevelTerrainSampler;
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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** The rocket launcher on the back of a vehicle: what its crew and tablets tell it to do, and what comes out of it. */
public final class VehicleLauncher extends FireControl {

    /** A shove for each rocket, as a change of the whole vehicle's speed. It rocks on its springs. */
    private static final double KICK = 0.14;
    /** How far the flames reach behind the tubes. */
    private static final double FLAMES = 7.0;
    /** Ticks between rockets when loading by hand. */
    private static final int LOADING = 8;
    /** A gunner's keys are let go if nothing is heard for this long. */
    private static final int HAND_TICKS = 5;
    /** Guided rockets find their way if the launcher points this near to right, in degrees. */
    private static final double CLOSE_ENOUGH = 4;
    /** Where to put a used pod down: degrees to the left of the nose, best first. */
    private static final int[] SPOTS = {90, -90, 180, 115, -115, 145, -145, 65, -65};
    private static final double STEP = 0.0625;
    /** The launcher points at its target if it is no further off than this, in degrees. */
    private static final double ON_AIM = 0.3;

    private final RocketLauncher rack;
    private final Random random = new Random();

    // Server
    private double handTurn;
    private double handRaise;
    private boolean trigger;
    private int handTicks;
    private int lastLoaded;
    @Nullable
    private FireMission plan;
    @Nullable
    private Vec3 hill;
    /** Where the truck stood, and what was aboard, when that was worked out. */
    @Nullable
    private VehicleState planned;
    @Nullable
    private PodKind plannedFor;
    private double nearest;
    private double furthest;
    @Nullable
    private java.util.UUID fetching;
    /** Whether to go for a fresh pod once the old one is down. */
    private boolean thenFetch;
    private boolean craneOut;

    // Client
    private double turnBefore;
    private double raiseBefore;
    private double jacksBefore;
    private double outBefore;
    private double cableBefore;

    VehicleLauncher(VehicleEntity vehicle, LauncherSpec spec) {
        super(vehicle);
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

    @Override
    public Snag snag() {
        Snag snag = rack.snag(isBroken());
        if (rack.crane() == null || (snag != Snag.NONE && snag != Snag.HITS_TRUCK)) {
            return snag;
        } else if (vehicle.state().velocity().length() > PARKED) {
            return Snag.DRIVING;
        } else if (target == null || plan == null) {
            return Snag.NO_TARGET;
        } else if (Math.abs(rack.turnLeftTo(plan.turn())) > CLOSE_ENOUGH
                || Math.abs(plan.raise() - rack.raise()) > CLOSE_ENOUGH) {
            return Snag.OFF_AIM;
        }
        return snag;
    }

    // --- The crane -----------------------------------------------------------------------------

    /** What pressing the crane's button would do. */
    public enum CraneUse { NONE, LOAD, SWAP, PUT_DOWN, BUSY }

    public CraneUse craneUse() {
        if (rack.crane() == null) {
            return CraneUse.NONE;
        } else if (rack.isCraneBusy()) {
            return CraneUse.BUSY;
        }
        boolean fresh = freshPod() != null;
        return rack.pod() == null ? fresh ? CraneUse.LOAD : CraneUse.NONE : fresh ? CraneUse.SWAP : CraneUse.PUT_DOWN;
    }

    /**
     * Fetches a pod that lies in reach, after putting down the one aboard if there is one; or only puts it down. Pressed
     * while the crane is working, it stops.
     *
     * @return what is wrong, as the end of a message's name, or null
     */
    @Override
    @Nullable
    public String workCrane() {
        if (rack.crane() == null) {
            return "none";
        } else if (rack.isCraneBusy()) {
            thenFetch = false;
            rack.stopCrane();
            return null;
        } else if (isBroken()) {
            return "broken";
        } else if (vehicle.state().velocity().length() > PARKED) {
            return "stop_first";
        } else if (rack.isFiring()) {
            return "firing";
        }
        RocketPodEntity fresh = freshPod();
        if (rack.pod() == null) {
            return fetch(fresh) ? null : "no_pod";
        }
        CraneSpec.Reach spot = freeSpot(fresh);
        if (spot == null) {
            return "no_room";
        }
        thenFetch = fresh != null;
        rack.work(spot, false);
        return null;
    }

    private boolean fetch(@Nullable RocketPodEntity pod) {
        CraneSpec.Reach reach = pod == null ? null : reach(pod.middle(), pod.getYRot());
        if (reach == null) {
            return false;
        }
        fetching = pod.getUUID();
        rack.work(reach, true);
        return true;
    }

    /** The nearest pod in reach that still has something in it. */
    @Nullable
    private RocketPodEntity freshPod() {
        return vehicle.level().getEntitiesOfClass(RocketPodEntity.class, vehicle.getBoundingBox().inflate(7),
                        pod -> pod.full() != 0 && reach(pod.middle(), pod.getYRot()) != null).stream()
                .min(java.util.Comparator.comparingDouble(pod -> pod.distanceToSqr(vehicle))).orElse(null);
    }

    @Nullable
    private CraneSpec.Reach reach(Vec3 middle, float yaw) {
        VehicleState s = vehicle.state();
        // The game counts headings to the right, the launcher to the left
        double lies = s.yawDegrees() - yaw;
        return rack.spec().crane().orElseThrow().to(rack.spec(), s.toLocal(Conv.core(middle)), lies).orElse(null);
    }

    /** Somewhere beside or behind it where a pod can be lowered onto the ground, clear of everything. */
    @Nullable
    private CraneSpec.Reach freeSpot(@Nullable RocketPodEntity fresh) {
        VehicleState s = vehicle.state();
        CraneSpec crane = rack.spec().crane().orElseThrow();
        List<CraneSpec.Reach> free = new ArrayList<>();
        for (int turn : SPOTS) {
            Vec3 high = Conv.mc(s.toWorld(crane.hanging(rack.spec(), turn)));
            // Along the nearest block axis, as every pod lies
            float yaw = Math.round((s.yawDegrees() - turn) / 90) * 90.0f;
            for (double down = 0; down <= crane.deepest(); down += STEP) {
                Vec3 foot = high.add(0, -PodKind.HALF_HEIGHT - down, 0);
                AABB box = RocketPodEntity.box(foot, yaw);
                if (!vehicle.level().getEntitiesOfClass(RocketPodEntity.class, box).isEmpty()) {
                    break;
                }
                if (!vehicle.level().noCollision(vehicle, box)) {
                    CraneSpec.Reach reach = down < 2 * STEP ? null : reach(high.add(0, STEP - down, 0), yaw);
                    if (reach != null) {
                        free.add(reach);
                    }
                    break;
                }
            }
        }
        // Not towards the pod it is to fetch next, if there is a choice
        CraneSpec.Reach next = fresh == null ? null : reach(fresh.middle(), fresh.getYRot());
        return free.stream().filter(r -> next == null || Math.abs(net.minecraft.util.Mth.wrapDegrees(r.turn() - next.turn())) > 60)
                .findFirst().orElse(free.isEmpty() ? null : free.getFirst());
    }

    private void tickCrane(ServerLevel level) {
        if (rack.crane() == null) {
            return;
        }
        if (rack.isCraneBusy() && vehicle.state().velocity().length() > 3) {
            thenFetch = false;
            rack.stopCrane(); // knocked away
        }
        VehicleState s = vehicle.state();
        PodCrane crane = rack.crane();
        switch (rack.tickCrane(isBroken())) {
            case GRAB -> {
                if (fetching != null && level.getEntity(fetching) instanceof RocketPodEntity pod && !pod.isRemoved()
                        && rack.pod() == null) {
                    rack.setPod(pod.kind(), pod.full());
                    pod.discard();
                    clank(level, 0.9f);
                } else {
                    rack.stopCrane(); // somebody took it
                }
                fetching = null;
            }
            case LET_GO -> {
                PodKind kind = rack.pod();
                if (kind != null) {
                    RocketPodEntity pod = new RocketPodEntity(ModernWarfareRegistries.ROCKET_POD_ENTITY, level);
                    pod.fill(kind, rack.fullTubes());
                    var middle = s.toWorld(hanging());
                    float yaw = (float) (s.yawDegrees() - rack.turn() - crane.swing());
                    pod.layAt(Conv.mc(middle).add(0, -PodKind.HALF_HEIGHT, 0), yaw);
                    rack.setPod(null, 0);
                    level.addFreshEntity(pod);
                    pod.thud(level);
                }
            }
            case NONE -> {
                if (thenFetch && !rack.isCraneBusy()) {
                    thenFetch = false;
                    fetch(freshPod());
                }
            }
        }
        if (craneOut && crane.out() == 0) {
            clank(level, 0.7f);
        }
        craneOut = crane.out() > 0;
    }

    /** The middle of the pod on the hook, in the vehicle's space. */
    private com.conasg.modernwarfare.core.math.Vec3 hanging() {
        PodCrane c = rack.crane();
        return rack.spec().tipped(rack.spec().crane().orElseThrow().seat().add(0, -c.cable(),
                c.out() + c.slack() * c.lowered()), rack.turn(), rack.raise());
    }

    private void clank(ServerLevel level, float pitch) {
        level.playSound(null, vehicle.getX(), vehicle.getY() + 1.5, vehicle.getZ(), SoundEvents.IRON_DOOR_CLOSE,
                SoundSource.NEUTRAL, 0.8f, pitch);
    }

    // --- Orders --------------------------------------------------------------------------------

    /** The gunner's hands: which way to push, and whether the trigger is held. */
    public void hold(ServerPlayer gunner, double turn, double raise, boolean fire) {
        if (vehicle.seatOf(gunner) != rack.spec().gunner()) {
            return;
        }
        team = TeamManager.teamIdOf(gunner);
        if (fire && !trigger) {
            pull(gunner);
        }
        handTurn = turn;
        handRaise = raise;
        trigger = fire;
        handTicks = HAND_TICKS;
    }

    /** The gunner has pressed one of the buttons on their panel. */
    void press(ServerPlayer gunner, VehiclePayloads.Control button) {
        team = TeamManager.teamIdOf(gunner);
        switch (button) {
            case CRANE -> FirePayloads.workCrane(gunner, this);
            case JACKS -> FirePayloads.workJacks(gunner, this);
            case STOW -> stow();
            case SHELLS -> changeRound();
            case LAY -> {
                Snag snag = snag();
                if (snag == Snag.BROKEN || snag == Snag.CRANE || target == null) {
                    gunner.sendOverlayMessage(Component.translatable(message(target == null ? Snag.NO_TARGET : snag)));
                    return;
                }
                lay();
                if (plan == null) {
                    gunner.sendOverlayMessage(Component.translatable("message.modern_warfare.launcher.no_way"));
                }
            }
            case FIRE -> {
                if (!rack.isFiring()) {
                    pull(gunner);
                    if (snag() == Snag.NONE) {
                        fire(1);
                    }
                }
            }
            default -> {
            }
        }
    }

    /** Lowers the jacks if they are up, or the other way round. */
    @Override
    public boolean setJacks(boolean down) {
        if (down && vehicle.hold.isTied()) {
            return false;
        }
        if (rack.spec().jacks().isEmpty() || vehicle.damage().isWreck() || (down && vehicle.state().velocity().length() > PARKED)) {
            return false;
        }
        rack.setJacks(down);
        return true;
    }

    @Override
    void replan() {
        VehicleState state = vehicle.state();
        planned = state;
        plannedFor = rack.pod();
        if (rack.crane() != null) {
            replanPod(state, plannedFor == null ? PodKind.ROCKETS : plannedFor);
            return;
        }
        BallisticConfig rocket = MlrsBlockEntity.artilleryConfig();
        double[] reach = BallisticSolver.envelope(state.position(), state.position().y(), rocket, true);
        nearest = reach[0];
        furthest = reach[1];
        plan = null;
        hill = null;
        if (target == null) {
            return;
        }
        var aim = Conv.core(target).add(0, rack.chosen().rocket().fuzeHeight(), 0);
        plan = (opensAbove(rack.chosen()) ? FireMission.planSteep(state, rack.spec(), aim, rocket, nearest) : FireMission.plan(state, rack.spec(), aim, rocket)).orElse(null);
        if (plan != null) {
            var from = state.toWorld(FireMission.middle(rack.spec(), plan.turn(), plan.raise()));
            var way = state.rotation().rotate(LauncherSpec.direction(plan.turn(), plan.raise()));
            hill = hill(state, plan, from, opensAbove(rack.chosen()) ? FireMission.burn(from, way, aim, rocket) : rocket);
        }
    }

    /** The same for guided rockets, which leave steeply and burn for as long as they need. */
    private void replanPod(VehicleState state, PodKind pod) {
        nearest = pod.nearest();
        furthest = FireMission.furthest(pod);
        plan = target == null ? null : FireMission.plan(state, rack.spec(), Conv.core(target), pod).orElse(null);
        hill = null;
        if (plan != null) {
            var from = state.toWorld(FireMission.middle(rack.spec(), plan.turn(), plan.raise()));
            var way = state.rotation().rotate(LauncherSpec.direction(plan.turn(), plan.raise()));
            hill = BallisticSolver.solveBurn(from, Conv.core(target), Math.asin(Math.clamp(way.y(), -1, 1)), pod.flight())
                    .map(rocket -> hill(state, plan, from, rocket)).orElse(null);
        }
    }

    /** The first land in the way, if there is any. */
    @Nullable
    private Vec3 hill(VehicleState state, FireMission aim, com.conasg.modernwarfare.core.math.Vec3 from,
                      BallisticConfig rocket) {
        var way = state.rotation().rotate(LauncherSpec.direction(aim.turn(), aim.raise()));
        return BallisticSolver.firstObstacle(from, way, aim.range(), rocket, this::height).map(Conv::mc).orElse(null);
    }

    /** A pod's rockets are given their course as they leave, so it must be from where the truck stands now. */
    private void keepPlanFresh() {
        VehicleState now = vehicle.state();
        if (target != null && now.velocity().length() < PARKED && !rack.isFiring()
                && (planned == null || plannedFor != rack.pod() || planned.position().distance(now.position()) > 0.5
                || planned.forward().dot(now.forward()) < 0.9998)) {
            replan();
        }
    }

    /** Drives the launcher to where the plan says. */
    @Override
    public void lay() {
        if (target != null) {
            replan();
        }
        if (plan != null && rack.canReach(plan.raise())) {
            rack.layOn(plan.turn(), plan.raise());
        }
    }

    @Override
    public void stow() {
        rack.fire(0);
        rack.layOn(0, rack.spec().lowest());
    }

    @Override
    public void fireAll() {
        fire(rack.crane() != null ? rack.rockets() : rack.rockets(rack.chosen()));
    }

    /** Goes on to the next kind of rocket, and stays on the target: some burst above it, which needs another aim. */
    @Override
    public void changeRound() {
        if (rack.crane() != null) {
            return;
        }
        boolean aimed = rack.isLaying() || isOnAim();
        rack.change();
        newAim(aimed);
    }

    private static boolean opensAbove(Filling kind) {
        return kind.rocket().fuzeHeight() > 0;
    }

    private void newAim(boolean aimed) {
        if (aimed) {
            lay();
        } else {
            replan();
        }
    }

    private boolean isOnAim() {
        return plan != null && Math.abs(rack.turnLeftTo(plan.turn())) < ON_AIM && Math.abs(plan.raise() - rack.raise()) < ON_AIM;
    }

    @Override
    public void fire(int count) {
        rack.fire(rack.crane() != null && snag() != Snag.NONE ? 0 : count);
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
        if (rack.crane() != null && vehicle.tickCount % 10 == 0) {
            keepPlanFresh();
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
        tickCrane(level);
    }

    private void launch(ServerLevel level, int tube) {
        VehicleState state = vehicle.state();
        var way = state.rotation().rotate(LauncherSpec.direction(rack.turn(), rack.raise()));
        var mouth = state.toWorld(rack.mouth(tube, rack.turn(), rack.raise()));
        PodKind pod = rack.pod();
        if (pod != null) {
            if (target != null) {
                leave(level, state, mouth, way, FireMission.shoot(mouth, way, Conv.core(target), pod, random),
                        pod == PodKind.MISSILE ? ModernWarfareRegistries.TACTICAL_MISSILE : ModernWarfareRegistries.GUIDED_ROCKET,
                        new HighExplosiveWarhead(pod.power(), pod.radius(), true), pod.kick());
            }
            return;
        }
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
        Filling kind = rack.filling(tube);
        if (opensAbove(kind) && target != null && isOnAim()) {
            rocket = FireMission.burn(mouth, way, Conv.core(target).add(0, kind.rocket().fuzeHeight(), 0), rocket);
        }
        FireMission.Shot shot = FireMission.shoot(mouth, way, floor + kind.rocket().fuzeHeight(), rocket, random);
        leave(level, state, mouth, way, shot, item(kind), kind.rocket(), KICK);
    }

    private void leave(ServerLevel level, VehicleState state, com.conasg.modernwarfare.core.math.Vec3 mouth,
                       com.conasg.modernwarfare.core.math.Vec3 way, FireMission.Shot shot, Item round, Warhead warhead,
                       double kick) {
        LauncherSpec spec = rack.spec();
        // It starts inside its tube, so that it is seen to come out of it
        Vec3 start = Conv.mc(mouth.sub(way.scale(spec.tubeLength() * 0.45)));
        var missile = BallisticLaunches.spawn(level, start,
                new BallisticSolver.Solution(shot.loft(), shot.bearing(), shot.seconds(), mouth.y(), shot.aim()),
                shot.aim(), shot.rocket(), round,
                warhead, new LevelTerrainSampler(level), team);
        RocketTracks.follow(missile.missionId(), vehicle);

        double mass = vehicle.spec().mass();
        vehicle.push(Conv.mc(way.scale(-mass * kick)), Conv.mc(state.toWorld(spec.turntable())));
        burnBehind(level, vehicle, Conv.mc(mouth.sub(way.scale(spec.tubeLength()))), Conv.mc(way.scale(-1)));
    }

    /** Nobody should stand behind it. */
    static void burnBehind(ServerLevel level, VehicleEntity vehicle, Vec3 back, Vec3 way) {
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

    // --- Loading -------------------------------------------------------------------------------

    static Item item(Filling kind) {
        return switch (kind) {
            case EXPLOSIVE -> ModernWarfareRegistries.ARTILLERY_ROCKET_ITEM;
            case INCENDIARY -> ModernWarfareRegistries.ARTILLERY_INCENDIARY_ROCKET;
            case MINES -> ModernWarfareRegistries.ARTILLERY_MINE_ROCKET;
            case SMOKE, ILLUMINATION -> throw new IllegalArgumentException("No rocket has " + kind);
        };
    }

    /** What is in this rocket, or null if it is none that is loaded by hand. */
    @Nullable
    public static Filling filling(ItemStack held) {
        for (Filling kind : Filling.rockets()) {
            if (held.is(item(kind))) {
                return kind;
            }
        }
        return null;
    }

    /** Puts a rocket in the tube being looked at, or the nearest empty one. */
    void load(ServerLevel level, Player player, ItemStack held, Filling kind) {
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
        Filling before = rack.chosen();
        boolean aimed = rack.isLaying() || isOnAim();
        rack.load(tube, kind);
        if (rack.chosen() != before) {
            newAim(aimed);
        }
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
        player.getInventory().placeItemBackInInventory(new ItemStack(item(rack.filling(tube))),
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

    /** What a gunner needs to see: what is wrong, where the plan wants the launcher, and how far off the target is. */
    List<Integer> packedAim() {
        return packedAim(snag(), plan == null ? null : new Aim(plan.turn(), plan.raise(), plan.range()));
    }

    @Override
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
        return new FirePayloads.Status(FirePayloads.Link.OK, vehicle.getName().getString(), s.position().x(),
                s.position().z(), Math.atan2(way.x(), way.z()), rack.crane() != null ? rack.rockets() : rack.rockets(rack.chosen()), rack.tubes(), rack.pod(), !rack.spec().jacks().isEmpty(),
                rack.crane() != null, craneUse(), snag(),
                rack.isFiring(), rack.isLaying(), isOnAim(), rack.jacksWanted(), rack.jacks(), problem,
                target == null ? BlockPos.ZERO : BlockPos.containing(target),
                hill == null ? BlockPos.ZERO : BlockPos.containing(hill), nearest, furthest,
                plan == null ? 0 : plan.range(), plan == null ? 0 : plan.seconds(), plan == null ? 0 : plan.scatter(),
                hits(), false, 0, false, null, List.of(), rack.crane() != null ? null : rack.chosen());
    }

    // --- Client --------------------------------------------------------------------------------

    void remember() {
        turnBefore = rack.turn();
        raiseBefore = rack.raise();
        jacksBefore = rack.jacks();
        PodCrane crane = rack.crane();
        if (crane != null) {
            outBefore = crane.out();
            cableBefore = crane.cable();
        }
    }

    /** How far the crane's beams are out, and how far down its hook is. */
    public double craneOut(float partialTick) {
        PodCrane crane = rack.crane();
        return crane == null ? 0 : outBefore + (crane.out() - outBefore) * partialTick;
    }

    public double craneCable(float partialTick) {
        PodCrane crane = rack.crane();
        return crane == null ? 0 : cableBefore + (crane.cable() - cableBefore) * partialTick;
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
                + (rack.jacks() != jacksBefore ? 0.6 : 0)
                + (craneOut(1) != outBefore || craneCable(1) != cableBefore ? 0.6 : 0));
    }
}
