package com.conasg.modernwarfare.mc.survey;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.api.EngineeringNetworkApi;
import com.conasg.modernengineering.core.RadioPropagation;
import com.conasg.modernwarfare.core.cctv.CameraView;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.survey.Route;
import com.conasg.modernwarfare.core.survey.SightingLog;
import com.conasg.modernwarfare.core.survey.SurveyPilot;
import com.conasg.modernwarfare.core.vehicle.DriverInput;
import com.conasg.modernwarfare.core.vehicle.VehicleBody;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.cctv.CameraRegistry;
import com.conasg.modernwarfare.mc.cctv.FeedPayloads;
import com.conasg.modernwarfare.mc.comms.CommsWorldRegistry;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.flight.FlightChunkTickets;
import com.conasg.modernwarfare.mc.map.ReconServerManager;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * What makes a vehicle a drone that flies itself: the pilot, the radio, the camera, and what it has seen. Everything
 * here is on the server.
 */
public final class SurveyDrone {

    /** Its camera, in vehicle space, from {@code blender/build_vbat.py}. */
    private static final Vec3 EYE = new Vec3(0, 3.02, 0.34);
    /** How far its own radio reaches in the open, in blocks. Field Relays carry it further and a dish anywhere. */
    private static final double RADIO = 1200;
    private static final double STEADY_RADIO = 0.35;
    /** In chunks. It has to see the land it is about to fly over. */
    private static final int KEEPS_LOADED = 6;
    private static final int LISTENS_EVERY = 10;
    private static final int LOOKS_EVERY = 20;
    /** Nobody has said anything for so many ticks, so they have gone. */
    private static final int GONE_QUIET = 40;
    private static final double WIDE = 60;
    private static final double CLOSE = 3;
    private static final double SEES = 256;
    private static final double SEES_FROM_ABOVE = 400;
    private static final double RESTING_PITCH = 38;
    private static final double SLEWS = 9;
    /** How far in front of somebody it is wheeled, in blocks, and how fast at most, in blocks per tick. */
    private static final double HELD_AT = 2.6;
    private static final double LETS_GO_AT = 7;
    private static final double WALKS = 0.24;
    /** Tenths of a block it can be heaved up. */
    private static final int STEPS = 6;
    /** This near a pad it is rolled into the middle. */
    private static final double PULLS = 1.35;
    private static final int SETTLES = 60;
    /** Its wings as it stands: the height of their middle and half of what they measure from top to bottom. */
    private static final double WING_HEIGHT = 1.27;
    private static final double WING_DEEP = 0.23;
    /** So many places are looked at along each. */
    private static final int WING_PIECES = 8;

    private final VehicleEntity vehicle;
    private final SurveyPilot pilot;
    private final SightingLog log = new SightingLog();
    private String team = "";
    /** Where its people listen for it: the pad it left, or the terminal that sent it. */
    @Nullable
    private BlockPos base;
    private int signal;
    /** What its people last heard from it. */
    @Nullable
    private SurveyPayloads.Drone heard;
    private long heardAt;

    @Nullable
    private UUID operator;
    private String operatorName = "";
    private int spokeAt;
    @Nullable
    private SurveyPilot.Hands hands;

    private double yaw;
    private double pitch = RESTING_PITCH;
    private double fov = WIDE;
    private boolean thermal;
    /** The spot on the ground that the camera is kept on, or null while it looks ahead. */
    @Nullable
    private Vec3 watched;

    @Nullable
    private UUID holder;
    /** Whether whoever holds it has got it clear of every pad, so that the next one it comes to is where they want it. */
    private boolean clear;
    /** Ticks left to stand up straight in the middle of its pad after landing. */
    private int settles;

    public SurveyDrone(VehicleEntity vehicle) {
        this.vehicle = vehicle;
        this.pilot = new SurveyPilot(vehicle.spec());
    }

    public String team() {
        return team;
    }

    public boolean isAway() {
        return pilot.isAway();
    }

    public SurveyPilot pilot() {
        return pilot;
    }

    /** Percent of its radio getting through to its people. */
    public int signal() {
        return signal;
    }

    public boolean isLinked() {
        return signal > 0;
    }

    // --- Orders --------------------------------------------------------------------------------

    /** A pad or a terminal claims it for its team. */
    public void belongTo(String to, BlockPos at) {
        if (!to.isEmpty()) {
            team = to;
        }
        base = at.immutable();
    }

    /** Sends it off, or gives it another route in the air. Says what is wrong, or null. */
    @Nullable
    String send(ServerLevel level, Route route) {
        if (vehicle.damage().isWreck() || vehicle.damage().power() <= 0) {
            return "broken";
        }
        if (vehicle.fuel().isEmpty()) {
            return "too_far";
        }
        if (!pilot.isAway()) {
            if (DimensionInterference.isScrambled(level)) {
                return "no_link";
            }
            if (!isOpenAbove(level)) {
                return "covered";
            }
            if (!SurveyFlights.get(level).mayFly()) {
                return "too_many";
            }
        }
        if (!pilot.send(route, vehicle.state(), vehicle.fuel().litres())) {
            return "too_far";
        }
        if (pilot.phase() == SurveyPilot.Phase.RISING) {
            net.minecraft.world.phys.Vec3 pad = padNear(level, vehicle.position());
            if (pad != null) {
                pilot.setHome(Conv.core(pad)); // the middle of it, however it was put there
            }
            log.clear();
            holder = null;
            watched = null;
            fov = WIDE;
            listen(level);
        }
        SurveyFlights.get(level).note(vehicle);
        return null;
    }

    void recall() {
        pilot.recall();
    }

    private boolean isOpenAbove(ServerLevel level) {
        BlockPos at = vehicle.blockPosition();
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX() + x, at.getZ() + z) > vehicle.getY() + 1.5) {
                    return false;
                }
            }
        }
        return true;
    }

    // --- Flying --------------------------------------------------------------------------------

    public DriverInput fly(ServerLevel level, VehicleState now) {
        if (!pilot.isAway()) {
            return DriverInput.PARKED;
        }
        settles = SETTLES;
        if (vehicle.rotorSpeed() < 0.95 && pilot.phase() == SurveyPilot.Phase.RISING) {
            return DriverInput.PARKED; // still winding up
        }
        return pilot.fly(now, (x, z) -> land(level, x, z), isLinked() ? hands : null, vehicle.fuel().litres());
    }

    /** The top of whatever stands there, trees too, or what the map says where nothing is loaded. */
    private double land(ServerLevel level, double x, double z) {
        int bx = Mth.floor(x);
        int bz = Mth.floor(z);
        if (level.getChunkSource().getChunkNow(bx >> 4, bz >> 4) != null) {
            return level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
        }
        int known = ReconServerManager.resolveTargetY(level, team, bx, bz, Integer.MIN_VALUE);
        return known == Integer.MIN_VALUE ? Double.NaN : known;
    }

    public void tick(ServerLevel level) {
        if (operator != null && vehicle.tickCount - spokeAt > GONE_QUIET) {
            letGo();
        }
        if (vehicle.tickCount % LISTENS_EVERY == 0) {
            listen(level);
        }
        if (!pilot.isAway()) {
            return;
        }
        FlightChunkTickets.keepMissileLoaded(vehicle, KEEPS_LOADED);
        if (vehicle.tickCount % 5 == 0) {
            FlightChunkTickets.prepareLane(level, vehicle.state().position(), vehicle.state().velocity());
        }
        SurveyFlights.get(level).note(vehicle);
        aim();
        if (vehicle.tickCount % LOOKS_EVERY == 0 && pilot.phase() != SurveyPilot.Phase.RISING) {
            BlockPos at = vehicle.blockPosition();
            double sees = pilot.route() == null ? 48 : pilot.route().height().sees();
            ReconServerManager.survey(level, vehicle.getUUID(), team, at, Mth.ceil(sees / 16), isLinked());
            SurveyEyes.look(level, vehicle, team, pilot.home(), sees, log);
        }
        if (isLinked() && !team.isEmpty() && !log.waiting().isEmpty()) {
            log.send(ReconServerManager.mapOf(level, team), team);
        }
    }

    /** Whether its people can hear it. */
    private void listen(ServerLevel level) {
        if (base == null || team.isEmpty() || DimensionInterference.isScrambled(level)) {
            signal = pilot.isAway() ? 0 : 100;
            return;
        }
        if (!pilot.isAway()) {
            signal = 100;
            return;
        }
        net.minecraft.world.phys.Vec3 mast = net.minecraft.world.phys.Vec3.atCenterOf(base.above(2));
        double best = CommsWorldRegistry.evaluatePointToPoint(level, team, mast, RADIO, STEADY_RADIO, vehicle.position(), RADIO, STEADY_RADIO).snr();
        EngineeringNetworkApi.UavLinkStatus antenna = EngineeringNetworkApi.evaluateUavLink(level, base, vehicle.blockPosition(),
                RadioPropagation.AntennaTier.SATELLITE, true);
        if (antenna.linked()) {
            best = Math.max(best, antenna.signalPercent() / 100.0);
        }
        signal = best < com.conasg.modernwarfare.core.comms.RfAttenuation.SQUELCH_CUTOFF ? 0 : Math.clamp(Math.round(best * 100), 1, 100);
    }

    /** What its people know of it: how things stand, or how they stood when it was last heard. */
    SurveyPayloads.Drone report(ServerLevel level) {
        if (heard == null || isLinked()) {
            heardAt = level.getGameTime();
            VehicleState s = vehicle.state();
            heard = new SurveyPayloads.Drone(vehicle.getId(), Conv.mc(s.position()), (float) heading(s), (float) s.velocity().length(), pilot.phase(),
                    (float) vehicle.fuel().litres(), (float) pilot.along(), pilot.isFinished(), signal, 0, pilot.isAway() ? Conv.mc(pilot.home()) : vehicle.position(),
                    operatorName, java.util.Optional.ofNullable(pilot.isAway() ? pilot.route() : null), log.found(), 0,
                    java.util.Optional.ofNullable(watched).map(Conv::mc));
        }
        int ago = (int) ((level.getGameTime() - heardAt) / 20);
        return heard.asOf(signal, ago, isLinked() ? ReconServerManager.unsent(level, vehicle.getUUID()) : heard.unsent());
    }

    /** Which way it goes, or faces while it stands or hovers, in the game's degrees. */
    private static double heading(VehicleState s) {
        Vec3 way = s.velocity().horizontalLength() > 3 ? s.velocity() : s.forward();
        return Math.toDegrees(Math.atan2(-way.x(), way.z()));
    }

    // --- Somebody at the controls --------------------------------------------------------------

    /** Whether this player has it, or could take it. */
    boolean isFreeFor(ServerPlayer player) {
        return operator == null || operator.equals(player.getUUID());
    }

    void take(ServerPlayer player) {
        if (isFreeFor(player) && isLinked() && pilot.isAway()) {
            operator = player.getUUID();
            operatorName = player.getScoreboardName();
            spokeAt = vehicle.tickCount;
            hands = new SurveyPilot.Hands(0, 0, false);
        }
    }

    void letGo() {
        operator = null;
        operatorName = "";
        hands = null;
    }

    void letGo(ServerPlayer player) {
        if (player.getUUID().equals(operator)) {
            letGo();
        }
    }

    /** They are still at the screen. */
    void hear(ServerPlayer player) {
        if (player.getUUID().equals(operator)) {
            spokeAt = vehicle.tickCount;
        }
    }

    void steer(ServerPlayer player, double turn, double climb, boolean hover) {
        if (player.getUUID().equals(operator)) {
            hands = new SurveyPilot.Hands(Math.clamp(turn, -1, 1), Math.clamp(climb, -1, 1), hover);
        }
    }

    // --- The camera ----------------------------------------------------------------------------

    private void aim() {
        Vec3 spot = watched;
        Route route = pilot.route();
        if (spot == null && route != null && route.shape() == Route.Shape.WATCH && pilot.phase() == SurveyPilot.Phase.ROUTE && !pilot.isFinished()) {
            Vec3 middle = route.points().getLast();
            double ground = vehicle.level() instanceof ServerLevel level ? land(level, middle.x(), middle.z()) : Double.NaN;
            spot = Double.isNaN(ground) ? null : new Vec3(middle.x(), ground, middle.z());
        }
        double wantedYaw = heading(vehicle.state());
        double wantedPitch = RESTING_PITCH;
        if (spot != null) {
            Vec3 way = spot.sub(eye());
            wantedYaw = Math.toDegrees(Math.atan2(-way.x(), way.z()));
            wantedPitch = Math.toDegrees(Math.atan2(-way.y(), way.horizontalLength()));
        }
        double by = watched != null ? 180 : SLEWS;
        yaw = Mth.wrapDegrees(yaw + Math.clamp(Mth.wrapDegrees(wantedYaw - yaw), -by, by));
        pitch += Math.clamp(wantedPitch - pitch, -by, by);
    }

    private Vec3 eye() {
        return vehicle.state().toWorld(EYE);
    }

    /** Where its camera is in the world. */
    public net.minecraft.world.phys.Vec3 eyePosition() {
        return Conv.mc(eye());
    }

    /** What its feed goes by. */
    BlockPos camera() {
        return SurveyPayloads.cameraOf(vehicle.getId());
    }

    CameraView view() {
        return new CameraView(eye(), yaw, pitch, fov, 16.0 / 9.0, reach());
    }

    /** How far the picture goes: farther from high up, or the land would be out of sight. */
    private double reach() {
        Vec3 at = eye();
        double ground = vehicle.level() instanceof ServerLevel level ? land(level, at.x(), at.z()) : Double.NaN;
        return Double.isNaN(ground) ? SEES : Math.clamp(150 + (at.y() - ground) * 1.25, SEES, SEES_FROM_ABOVE);
    }

    FeedPayloads.Status cameraStatus() {
        return new FeedPayloads.Status(thermal ? CameraRegistry.Optics.THERMAL_ON : CameraRegistry.Optics.THERMAL_OFF, operatorName, signal, FeedPayloads.Status.NONE);
    }

    /** Points the camera there and keeps it on whatever it then shows. */
    void look(ServerLevel level, double toYaw, double toPitch) {
        yaw = Mth.wrapDegrees(toYaw);
        pitch = Math.clamp(toPitch, -5.0, 90.0);
        HitResult hit = middle(level);
        Vec3 way = view().forward();
        watched = hit.getType() == HitResult.Type.MISS ? eye().add(way.scale(SEES_FROM_ABOVE * 4)) : Conv.core(hit.getLocation());
    }

    void lookAhead() {
        watched = null;
    }

    void zoom(double to) {
        fov = Math.clamp(to, CLOSE, WIDE);
    }

    void switchThermal() {
        thermal = !thermal;
    }

    private BlockHitResult middle(ServerLevel level) {
        double sees = reach();
        net.minecraft.world.phys.Vec3 from = Conv.mc(eye());
        net.minecraft.world.phys.Vec3 to = Conv.mc(eye().add(view().forward().scale(sees)));
        // Never ask for land that is not there: that would make the whole server wait for it
        for (int i = 1; i * 8 < sees; i++) {
            double far = i * 8.0;
            net.minecraft.world.phys.Vec3 at = from.lerp(to, far / sees);
            if (level.getChunkSource().getChunkNow(Mth.floor(at.x) >> 4, Mth.floor(at.z) >> 4) == null) {
                to = from.lerp(to, (far - 8) / sees);
                break;
            }
        }
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, vehicle));
    }

    /** What lies in the middle of the picture, exactly, or null if that is sky. */
    @Nullable
    BlockPos exactly(ServerLevel level) {
        BlockHitResult hit = middle(level);
        return hit.getType() == HitResult.Type.MISS ? null : hit.getBlockPos();
    }

    // --- Pushed about by hand ------------------------------------------------------------------

    /** Somebody clicks it: they take hold of it, or let go. */
    public void takeHold(Player player) {
        if (pilot.isAway()) {
            return;
        }
        boolean mine = player.getUUID().equals(holder);
        holder = mine ? null : player.getUUID();
        clear = false;
        player.sendOverlayMessage(Component.translatable(mine ? "message.modern_warfare.survey.let_go" : "message.modern_warfare.survey.held"));
        vehicle.level().playSound(null, vehicle.blockPosition(), SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.NEUTRAL, 0.8f, 0.8f);
    }

    /**
     * Moves it along in front of whoever holds it. Its wings point the way they walk, so it fits wherever they and
     * three and a half blocks of height do.
     */
    public boolean wheel(ServerLevel level, VehicleBody body) {
        if (holder == null) {
            return settle(level, body);
        }
        Player player = level.getPlayerByUUID(holder);
        VehicleState s = body.state();
        if (player == null || !player.isAlive() || player.isPassenger() || player.position().distanceTo(Conv.mc(s.position())) > LETS_GO_AT || s.up().y() < 0.8) {
            holder = null;
            return false;
        }
        double facing = Math.toRadians(player.getYRot());
        net.minecraft.world.phys.Vec3 ahead = new net.minecraft.world.phys.Vec3(-Math.sin(facing), 0, Math.cos(facing));
        net.minecraft.world.phys.Vec3 at = Conv.mc(s.position());
        net.minecraft.world.phys.Vec3 go = player.position().add(ahead.scale(HELD_AT)).subtract(at).multiply(1, 0, 1);
        go = go.length() < 0.08 ? net.minecraft.world.phys.Vec3.ZERO : go.length() > WALKS ? go.normalize().scale(WALKS) : go;
        net.minecraft.world.phys.Vec3 pad = padNear(level, at);
        clear |= pad == null;
        if (pad != null && clear) {
            // Nobody could place it so exactly by walking
            net.minecraft.world.phys.Vec3 off = pad.subtract(at).multiply(1, 0, 1);
            go = off.length() > 0.1 ? off.normalize().scale(0.1) : off;
            if (off.length() < 0.01) {
                holder = null;
                player.sendOverlayMessage(Component.translatable("message.modern_warfare.survey.on_pad"));
            }
        }
        double turned = Mth.approachDegrees((float) s.yawDegrees(), player.getYRot() + 90, 6);
        turned = isClear(level, at, turned) || !isClear(level, at, s.yawDegrees()) ? turned : s.yawDegrees();
        net.minecraft.world.phys.Vec3 next = roll(level, at, go, turned);
        body.set(new VehicleState(Conv.core(next), VehicleState.facing(turned), Vec3.ZERO, Vec3.ZERO, 0, 0));
        return true;
    }

    /** Just down, it may lean on the edge of its pad. Its people would set it straight, so it does that by itself. */
    private boolean settle(ServerLevel level, VehicleBody body) {
        VehicleState s = body.state();
        if (settles <= 0 || pilot.isAway() || s.up().y() < 0.8) {
            return false;
        }
        settles--;
        net.minecraft.world.phys.Vec3 at = Conv.mc(s.position());
        net.minecraft.world.phys.Vec3 off = Conv.mc(pilot.home()).subtract(at).multiply(1, 0, 1);
        off = off.length() > 1.5 ? net.minecraft.world.phys.Vec3.ZERO : off.length() > 0.03 ? off.normalize().scale(0.03) : off;
        body.set(new VehicleState(Conv.core(roll(level, at, off, s.yawDegrees())), s.rotation().lerp(VehicleState.facing(s.yawDegrees()), 0.15), Vec3.ZERO, Vec3.ZERO, 0, 0));
        return true;
    }

    private net.minecraft.world.phys.Vec3 roll(ServerLevel level, net.minecraft.world.phys.Vec3 at, net.minecraft.world.phys.Vec3 go, double yaw) {
        net.minecraft.world.phys.Vec3 to = at;
        boolean caught = !isClear(level, at, yaw); // with a wing in a wall already, it has to get out somehow
        for (net.minecraft.world.phys.Vec3 part : List.of(new net.minecraft.world.phys.Vec3(go.x, 0, 0), new net.minecraft.world.phys.Vec3(0, 0, go.z))) {
            for (int i = 0; i <= STEPS; i++) {
                double up = i * 0.1;
                net.minecraft.world.phys.Vec3 there = to.add(part).add(0, up, 0);
                if (level.noBlockCollision(vehicle, stand(there)) && (caught || isClear(level, there, yaw))) {
                    to = to.add(part).add(0, up, 0);
                    break;
                }
            }
        }
        for (int i = 0; i < 8 && level.noBlockCollision(vehicle, stand(to.add(0, -0.05, 0))) && (caught || isClear(level, to.add(0, -0.05, 0), yaw)); i++) {
            to = to.add(0, -0.05, 0);
        }
        return to;
    }

    /** The middle of a landing pad that it stands on, or would with a last little push. */
    @Nullable
    private static net.minecraft.world.phys.Vec3 padNear(ServerLevel level, net.minecraft.world.phys.Vec3 at) {
        BlockPos here = BlockPos.containing(at);
        for (BlockPos one : BlockPos.betweenClosed(here.offset(-1, -1, -1), here.offset(1, 1, 1))) {
            if (level.getBlockEntity(one) instanceof LandingPadBlockEntity part) {
                net.minecraft.world.phys.Vec3 middle = part.master().middle();
                if (middle.subtract(at).horizontalDistance() < PULLS && Math.abs(middle.y - at.y) < 0.6) {
                    return middle;
                }
            }
        }
        return null;
    }

    /** Whether no block is in the way of its wings when it stands there, facing that way. */
    private boolean isClear(ServerLevel level, net.minecraft.world.phys.Vec3 at, double yaw) {
        VehicleState there = VehicleState.parked(Conv.core(at), VehicleState.facing(yaw));
        for (int i = -WING_PIECES; i <= WING_PIECES; i++) {
            net.minecraft.world.phys.Vec3 middle = Conv.mc(there.toWorld(new Vec3(vehicle.spec().bounds().maxX() * i / WING_PIECES, WING_HEIGHT, 0)));
            if (!level.noBlockCollision(vehicle, new AABB(middle, middle).inflate(0.07, WING_DEEP, 0.07))) {
                return false;
            }
        }
        return true;
    }

    private static AABB stand(net.minecraft.world.phys.Vec3 at) {
        return new AABB(at.x - 0.45, at.y + 0.001, at.z - 0.45, at.x + 0.45, at.y + 3.4, at.z + 0.45);
    }

    // --- The rest ------------------------------------------------------------------------------

    /** Shot down or burnt out, with whatever it had not sent. */
    public void lost(ServerLevel level) {
        letGo();
        ReconServerManager.forget(level, vehicle.getUUID());
        SurveyFlights.get(level).forget(vehicle.getUUID());
        if (base != null && level.isLoaded(base) && level.getBlockEntity(base) instanceof LandingPadBlockEntity pad) {
            pad.lose(vehicle.getUUID());
        }
    }

    public void save(ValueOutput out) {
        out.putString("SurveyTeam", team);
        if (base != null) {
            out.putLong("SurveyBase", base.asLong());
        }
        if (!pilot.isAway()) {
            return;
        }
        out.putString("SurveyPhase", pilot.phase().name());
        Vec3 home = pilot.home();
        out.putDouble("HomeX", home.x());
        out.putDouble("HomeY", home.y());
        out.putDouble("HomeZ", home.z());
        out.putDouble("SurveyAlong", pilot.along());
        out.putBoolean("SurveyDone", pilot.isFinished());
        saveRoute(out, pilot.route());
    }

    public void load(ValueInput in) {
        team = in.getStringOr("SurveyTeam", "");
        base = in.getLong("SurveyBase").map(BlockPos::of).orElse(null);
        String phase = in.getStringOr("SurveyPhase", "");
        SurveyPilot.Phase was = Arrays.stream(SurveyPilot.Phase.values()).filter(p -> p.name().equals(phase)).findFirst().orElse(SurveyPilot.Phase.STANDING);
        if (was != SurveyPilot.Phase.STANDING) {
            pilot.restore(was, loadRoute(in), new Vec3(in.getDoubleOr("HomeX", 0), in.getDoubleOr("HomeY", 0), in.getDoubleOr("HomeZ", 0)),
                    in.getDoubleOr("SurveyAlong", 0), in.getBooleanOr("SurveyDone", false));
        }
    }

    static void saveRoute(ValueOutput out, @Nullable Route route) {
        if (route != null) {
            out.putIntArray("Route", route.points().stream().flatMapToInt(p -> java.util.stream.IntStream.of(Mth.floor(p.x()), Mth.floor(p.z()))).toArray());
            out.putInt("RouteShape", route.shape().ordinal());
            out.putInt("RouteLaps", route.laps());
            out.putInt("RouteHeight", route.height().ordinal());
        }
    }

    @Nullable
    static Route loadRoute(ValueInput in) {
        int[] xz = in.getIntArray("Route").orElse(null);
        if (xz == null) {
            return null;
        }
        List<Vec3> points = new ArrayList<>();
        for (int i = 0; i + 1 < xz.length; i += 2) {
            points.add(new Vec3(xz[i] + 0.5, 0, xz[i + 1] + 0.5));
        }
        Route.Shape[] shapes = Route.Shape.values();
        Route.Height[] heights = Route.Height.values();
        return new Route(points, shapes[Math.clamp(in.getIntOr("RouteShape", 0), 0, shapes.length - 1)], in.getIntOr("RouteLaps", 1), heights[Math.clamp(in.getIntOr("RouteHeight", 1), 0, heights.length - 1)]);
    }
}
