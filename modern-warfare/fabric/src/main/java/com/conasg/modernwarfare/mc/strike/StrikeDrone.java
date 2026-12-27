package com.conasg.modernwarfare.mc.strike;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.core.cctv.CameraView;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.strike.GuidedBomb;
import com.conasg.modernwarfare.core.strike.StrikePilot;
import com.conasg.modernwarfare.core.survey.SurveyPilot;
import com.conasg.modernwarfare.core.vehicle.DriverInput;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.Threat;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.flight.FlightChunkTickets;
import com.conasg.modernwarfare.mc.survey.DroneCamera;
import com.conasg.modernwarfare.mc.survey.DroneRadio;
import com.conasg.modernwarfare.mc.survey.RemoteDrone;
import com.conasg.modernwarfare.mc.survey.SurveyFlights;
import com.conasg.modernwarfare.mc.survey.SurveyPayloads;
import com.conasg.modernwarfare.mc.team.TeamManager;
import com.conasg.modernwarfare.mc.vehicle.VehicleArms;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * What makes a vehicle a combat drone: whoever flies it from a screen, whoever works its camera and bombs, and the link
 * between them. One person can do both. Everything here is on the server.
 */
public final class StrikeDrone implements RemoteDrone {

    /** Where the pilot looks out, in the nose, from {@code blender/build_tb2.py}. */
    private static final Vec3 NOSE = new Vec3(0, 1.24, 2.80);
    private static final double NOSE_VIEW = 66;
    private static final double NOSE_DOWN = 5;
    /** In chunks. It has to see the land it is about to fly over. */
    private static final int KEEPS_LOADED = 6;
    private static final int LISTENS_EVERY = 10;
    private static final int GONE_QUIET = 40;
    private static final int THINKS_EVERY = 5;
    private static final int BETWEEN_BOMBS = 12;
    /** How near the middle of the picture something has to be for the camera to follow it, as a share of the picture. */
    private static final double PICKS = 0.045;
    /** How far it may have flown since the picture that somebody clicks, in blocks. */
    private static final double OLDEST_PICTURE = 40;
    /** Out of sight for so many ticks, it is lost. */
    private static final int LOSES_AFTER = 40;

    /** One that nobody owns is taken to belong to a screen this near, in blocks. */
    private static final double JOINS = 48;

    /** Somebody at a screen. */
    private static final class Seat {
        @Nullable
        private UUID who;
        private String name = "";
        private int spokeAt;

        private boolean is(ServerPlayer player) {
            return player.getUUID().equals(who);
        }

        private void sit(ServerPlayer player, int now) {
            who = player.getUUID();
            name = player.getScoreboardName();
            spokeAt = now;
        }

        private void leave() {
            who = null;
            name = "";
        }
    }

    private final VehicleEntity vehicle;
    private final StrikePilot pilot;
    private final DroneRadio radio;
    private final DroneCamera camera;
    private final Seat flier = new Seat();
    private final Seat gunner = new Seat();
    private SurveyPilot.@Nullable Land land;
    private StrikePilot.@Nullable Hands hands;

    /** What the camera follows, or null for a place or nothing. */
    @Nullable
    private Entity target;
    private int hidden;
    private boolean inReach;
    private int droppedAt = -BETWEEN_BOMBS;
    private StrikePayloads.@Nullable Drone heard;
    private long heardAt;

    public StrikeDrone(VehicleEntity vehicle) {
        this.vehicle = vehicle;
        this.pilot = new StrikePilot(vehicle.spec());
        this.radio = new DroneRadio(vehicle);
        this.camera = new DroneCamera(vehicle, vehicle.spec().arms().orElseThrow().sight());
    }

    @Override
    public String team() {
        return radio.team();
    }

    @Override
    public boolean isAway() {
        return pilot.isAway() || (hands != null && isLinked()); // somebody has just sat down to fly it
    }

    public StrikePilot pilot() {
        return pilot;
    }

    public DroneCamera camera() {
        return camera;
    }

    /** What its camera follows, or null. */
    @Nullable
    public Entity target() {
        return target;
    }

    public boolean isLinked() {
        return radio.signal() > 0;
    }

    // --- Whose it is ---------------------------------------------------------------------------

    /** Somebody clicks it with an empty hand: from now on their team can fly it. */
    public void join(ServerPlayer player) {
        if (pilot.isAway()) {
            return;
        }
        String team = TeamManager.teamIdOf(player);
        if (!team.equals(radio.team())) {
            radio.belongTo(team, null);
            letGoOfAll();
        }
        player.sendOverlayMessage(Component.translatable("message.modern_warfare.combat_drone.linked"));
        vehicle.level().playSound(null, vehicle.blockPosition(), SoundEvents.LEVER_CLICK, SoundSource.NEUTRAL, 0.6f, 1.4f);
    }

    /** Whether this team can fly it from there. One that belongs to nobody joins the first screen near it. */
    boolean answers(ServerLevel level, String team, BlockPos screen) {
        if (radio.team().isEmpty() && net.minecraft.world.phys.Vec3.atCenterOf(screen).subtract(vehicle.position()).horizontalDistance() < JOINS) {
            radio.belongTo(team, null);
        }
        if (!radio.team().equals(team)) {
            return false;
        }
        if (radio.base() == null) {
            radio.belongTo("", screen);
            radio.listen(level);
        }
        return screen.equals(radio.base()) || radio.heardAt(level, screen) > 0;
    }

    /** Its link moves to this screen, unless somebody is using it from another. */
    void answerTo(ServerLevel level, BlockPos screen) {
        if (!screen.equals(radio.base()) && flier.who == null && gunner.who == null) {
            radio.belongTo("", screen);
            radio.listen(level);
        }
    }

    // --- Flying --------------------------------------------------------------------------------

    @Override
    public DriverInput fly(ServerLevel level, VehicleState now, boolean grounded) {
        SurveyPilot.Land under = land;
        if (under == null) {
            under = (x, z) -> land(level, x, z);
            land = under;
        }
        return pilot.fly(now, under, isLinked() ? hands : null, vehicle.fuel().litres(), grounded);
    }

    private static double land(ServerLevel level, double x, double z) {
        int bx = Mth.floor(x);
        int bz = Mth.floor(z);
        return level.getChunkSource().getChunkNow(bx >> 4, bz >> 4) == null ? Double.NaN : level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
    }

    @Override
    public void tick(ServerLevel level) {
        for (Seat seat : new Seat[] {flier, gunner}) {
            if (seat.who != null && vehicle.tickCount - seat.spokeAt > GONE_QUIET) {
                seat.leave();
                hands = seat == flier ? null : hands;
            }
        }
        if (vehicle.tickCount % LISTENS_EVERY == 0) {
            BlockPos base = radio.base();
            if (base != null && level.isLoaded(base) && !(level.getBlockEntity(base) instanceof StrikeMonitorBlockEntity)) {
                radio.belongTo("", null); // that screen is gone
            }
            radio.listen(level);
        }
        follow(level);
        camera.aim(null);
        if (vehicle.tickCount % THINKS_EVERY == 0) {
            inReach = reaches();
        }
        if (!pilot.isAway()) {
            return;
        }
        FlightChunkTickets.keepMissileLoaded(vehicle, KEEPS_LOADED);
        if (vehicle.tickCount % 5 == 0) {
            FlightChunkTickets.prepareLane(level, vehicle.state().position(), vehicle.state().velocity());
        }
        SurveyFlights.get(level).note(vehicle);
    }

    // --- Who is at it --------------------------------------------------------------------------

    /** Somebody wants to fly it. Says what is wrong, or null. */
    @Nullable
    String take(ServerLevel level, ServerPlayer player) {
        if (flier.who != null && !flier.is(player)) {
            return "in_use";
        }
        if (!pilot.isAway()) {
            if (vehicle.damage().isWreck() || vehicle.damage().power() <= 0) {
                return "broken";
            }
            if (vehicle.fuel().isEmpty()) {
                return "no_fuel";
            }
            if (DimensionInterference.isScrambled(level) || !isLinked()) {
                return "no_link";
            }
            if (!SurveyFlights.get(level).mayFly()) {
                return "too_many";
            }
        }
        flier.sit(player, vehicle.tickCount);
        hands = new StrikePilot.Hands(0, 0, pilot.isAway() && vehicle.isFlying());
        if (gunner.is(player)) {
            gunner.leave(); // whoever flies it alone has the camera too
        }
        return null;
    }

    @Nullable
    String takeCamera(ServerPlayer player) {
        if (flier.is(player) && gunner.who == null) {
            return null;
        }
        if (gunner.who != null && !gunner.is(player)) {
            return "in_use";
        }
        gunner.sit(player, vehicle.tickCount);
        return null;
    }

    /** Stops flying it, and keeps the camera. */
    void toAutopilot(ServerPlayer player) {
        if (flier.is(player)) {
            flier.leave();
            hands = null;
            if (gunner.who == null) {
                gunner.sit(player, vehicle.tickCount);
            }
        }
    }

    void letGo(ServerPlayer player) {
        if (flier.is(player)) {
            flier.leave();
            hands = null;
        }
        if (gunner.is(player)) {
            gunner.leave();
        }
    }

    private void letGoOfAll() {
        flier.leave();
        gunner.leave();
        hands = null;
    }

    void hear(ServerPlayer player) {
        flier.spokeAt = flier.is(player) ? vehicle.tickCount : flier.spokeAt;
        gunner.spokeAt = gunner.is(player) ? vehicle.tickCount : gunner.spokeAt;
    }

    void steer(ServerPlayer player, double turn, double climb, boolean fast) {
        if (flier.is(player)) {
            hands = new StrikePilot.Hands(Math.clamp(turn, -1, 1), Math.clamp(climb, -1, 1), fast);
        }
    }

    /** Whether the camera and the bombs are this player's to work. */
    boolean mayAim(ServerPlayer player) {
        return gunner.is(player) || (gunner.who == null && flier.is(player));
    }

    /** Whether nobody but them is flying it, so that they may send it home. */
    boolean maySend(ServerPlayer player) {
        return flier.who == null || flier.is(player);
    }

    void sendHome(ServerPlayer player) {
        toAutopilot(player);
        pilot.sendHome();
    }

    // --- The camera and the bombs --------------------------------------------------------------

    /** What the pilot sees. */
    CameraView ahead() {
        VehicleState now = vehicle.state();
        Vec3 way = now.forward();
        double yaw = Math.toDegrees(Math.atan2(-way.x(), way.z()));
        double pitch = -Math.toDegrees(Math.asin(Vec3.clamp(way.y(), -1, 1)));
        return new CameraView(now.toWorld(NOSE), yaw, pitch + NOSE_DOWN, NOSE_VIEW, 16.0 / 9.0, camera.reach());
    }

    /**
     * @param settles whether it should follow whatever is there, and not only pass over it
     * @param seenFrom where the camera was in the picture they clicked, or null for where it is
     */
    void look(ServerLevel level, double yaw, double pitch, boolean settles, @Nullable Vec3 seenFrom) {
        Vec3 now = camera.eye();
        Vec3 from = seenFrom == null || seenFrom.distance(now) > OLDEST_PICTURE ? now : seenFrom;
        Vec3 way = camera.look(level, from, yaw, pitch);
        target = settles ? pick(level, from, way) : null;
        hidden = 0;
    }

    void lookAhead() {
        camera.lookAhead();
        target = null;
    }

    /** What moves, or could, nearest to where somebody looked from there. */
    @Nullable
    private Entity pick(ServerLevel level, Vec3 eye, Vec3 look) {
        CameraView view = camera.view();
        double far = Math.min(view.range(), Objects.requireNonNull(camera.watched()).distance(eye) + 12);
        double wide = Math.toRadians(Math.max(0.35, view.fovDeg() * PICKS));
        Entity best = null;
        double nearest = Double.POSITIVE_INFINITY;
        AABB ahead = new AABB(Conv.mc(eye), Conv.mc(eye.add(look.scale(far)))).inflate(far * wide + 3);
        for (Entity other : level.getEntities(vehicle, ahead, StrikeDrone::isWorthFollowing)) {
            Vec3 to = Conv.core(VehicleArms.middle(other)).sub(eye);
            double away = to.length();
            double size = other instanceof VehicleEntity ? 2.5 : 0.6;
            double off = Math.acos(Vec3.clamp(to.dot(look) / Math.max(1, away), -1, 1));
            if (off > wide + size / Math.max(1, away) || away > far) {
                continue;
            }
            // Vehicles before whoever stands beside them
            double wins = off - (other instanceof VehicleEntity ? wide : 0);
            if (wins < nearest && sees(level, other)) {
                nearest = wins;
                best = other;
            }
        }
        return best;
    }

    private static boolean isWorthFollowing(Entity other) {
        return other.isAlive() && !other.isSpectator() && !other.isInvisible() && !(other.getVehicle() instanceof VehicleEntity)
                && (other instanceof VehicleEntity one ? !one.damage().isWreck() : other instanceof LivingEntity);
    }

    private boolean sees(ServerLevel level, Entity other) {
        net.minecraft.world.phys.Vec3 eye = Conv.mc(camera.eye());
        net.minecraft.world.phys.Vec3 there = VehicleArms.middle(other);
        HitResult hit = level.clip(new ClipContext(eye, there, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, vehicle));
        return hit.getType() == HitResult.Type.MISS || hit.getLocation().distanceTo(there) < 2.5;
    }

    private void follow(ServerLevel level) {
        Entity followed = target;
        if (followed == null) {
            return;
        }
        if (followed.isRemoved() || !isWorthFollowing(followed) || Conv.core(followed.position()).distance(camera.eye()) > camera.reach() * 1.5) {
            target = null; // the camera stays on where it was last
            return;
        }
        if (vehicle.tickCount % THINKS_EVERY == 0) {
            hidden = sees(level, followed) ? 0 : hidden + THINKS_EVERY;
        }
        if (hidden > LOSES_AFTER) {
            target = null;
        } else if (hidden == 0) {
            camera.keepOn(Conv.core(VehicleArms.middle(followed)));
        }
    }

    /** Where a bomb should go now, or null if the camera is not on anything. */
    @Nullable
    public Vec3 guide() {
        return vehicle.isRemoved() || vehicle.damage().isWreck() ? null : camera.watched();
    }

    /** How fast that moves, in blocks per second. */
    public Vec3 guided() {
        Entity followed = target;
        return followed == null ? Vec3.ZERO : VehicleArms.moving(followed);
    }

    private VehicleArms arms() {
        return Objects.requireNonNull(vehicle.arms());
    }

    public int bombs() {
        return arms().store().rounds(ShellKind.GUIDED_BOMB);
    }

    private boolean reaches() {
        Vec3 spot = camera.watched();
        return spot != null && bombs() > 0 && vehicle.isFlying() && GuidedBomb.reaches(vehicle.state().toWorld(new Vec3(0, 1, 0)), vehicle.state().velocity(), spot);
    }

    /** Lets go of a bomb. Says what is wrong, or null. */
    @Nullable
    String drop(ServerLevel level, ServerPlayer player) {
        if (bombs() == 0) {
            return "no_bombs";
        }
        if (!vehicle.isFlying()) {
            return "on_ground";
        }
        if (camera.watched() == null) {
            return "no_target";
        }
        if (!reaches()) {
            return "out_of_reach";
        }
        if (vehicle.tickCount - droppedAt < BETWEEN_BOMBS) {
            return "dropped";
        }
        droppedAt = vehicle.tickCount;
        arms().dropGuided(level, player);
        return null;
    }

    // --- What its people see -------------------------------------------------------------------

    StrikePayloads.Drone report(ServerLevel level) {
        StrikePayloads.Drone last = heard;
        if (last == null || isLinked()) {
            heardAt = level.getGameTime();
            VehicleState now = vehicle.state();
            double under = land(level, now.position().x(), now.position().z());
            Threat worst = arms().threats().worst(now);
            Vec3 way = now.forward();
            last = new StrikePayloads.Drone(vehicle.getId(), Conv.mc(now.position()), Conv.mc(now.velocity()), (float) DroneCamera.heading(now), (float) -Math.toDegrees(Math.asin(Vec3.clamp(way.y(), -1, 1))),
                    (float) Math.toDegrees(Math.atan2(now.rotation().rotate(new Vec3(1, 0, 0)).y(), now.up().y())), pilot.phase(), vehicle.isFlying(), (float) (Double.isNaN(under) ? -1 : now.position().y() - under),
                    (float) vehicle.fuel().litres(), pilot.isLow(now, vehicle.fuel().litres()), radio.signal(), 0, bombs(), inReach, vehicle.damage().power() > 0,
                    flier.name, gunner.name, pilot.isAway() ? Conv.mc(pilot.home()) : vehicle.position(), Optional.ofNullable(camera.watched()).map(Conv::mc),
                    target == null ? Optional.empty() : Optional.of(target.getName().getString()), Optional.ofNullable(worst).map(Threat::kind),
                    worst == null ? 0 : (float) Math.min(99, worst.seconds(now.position(), now.velocity())));
            heard = last;
        }
        return last.asOf(radio.signal(), (int) ((level.getGameTime() - heardAt) / 20));
    }

    com.conasg.modernwarfare.mc.cctv.FeedPayloads.Status status() {
        return camera.status("", radio.signal());
    }

    /** The feed of the camera in the nose. */
    BlockPos noseId() {
        return SurveyPayloads.noseOf(vehicle.getId());
    }

    // --- The rest ------------------------------------------------------------------------------

    @Override
    public void lost(ServerLevel level) {
        letGoOfAll();
        SurveyFlights.get(level).forget(vehicle.getUUID());
    }

    @Override
    public void save(ValueOutput out) {
        radio.save(out);
        if (pilot.isAway()) {
            out.putString("StrikePhase", pilot.phase().name());
            Vec3 home = pilot.home();
            out.putDouble("HomeX", home.x());
            out.putDouble("HomeY", home.y());
            out.putDouble("HomeZ", home.z());
        }
    }

    @Override
    public void load(ValueInput in) {
        radio.load(in);
        String phase = in.getStringOr("StrikePhase", "");
        Arrays.stream(StrikePilot.Phase.values()).filter(p -> p.name().equals(phase)).findFirst().ifPresent(was ->
                pilot.restore(was, new Vec3(in.getDoubleOr("HomeX", 0), in.getDoubleOr("HomeY", 0), in.getDoubleOr("HomeZ", 0))));
    }
}
