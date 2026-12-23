package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.vehicle.Box;
import com.conasg.modernwarfare.core.vehicle.DriverInput;
import com.conasg.modernwarfare.core.vehicle.Ground;
import com.conasg.modernwarfare.core.vehicle.HullShape;
import com.conasg.modernwarfare.core.vehicle.SeatSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleBody;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.flight.Conv;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.PositionAndRotation;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.PositionPath;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * A vehicle you can sit in. Its shape and handling come from its {@link VehicleSpec}.
 *
 * <p>The driver's own game runs the physics, so that steering answers at once, and tells the server where the
 * vehicle has got to. With nobody driving, the server runs the same physics. Everyone else glides from one report
 * to the next, one tick behind. The game's own movement packets are ignored: they know nothing of tilting.
 */
public final class VehicleEntity extends Entity {

    /** What only a player's own game can do. Set by the client. */
    public interface Driver {
        /** The controls, if the player at this computer is driving this vehicle; otherwise null. */
        @Nullable
        DriverInput input(VehicleEntity vehicle);

        void report(VehicleEntity vehicle);

        /** The vehicle has moved, on this computer. */
        void moved(VehicleEntity vehicle, double turnedDegrees);
    }

    @Nullable
    private static Driver driver;

    private static final EntityDataAccessor<Quaternionfc> DATA_ROTATION =
            SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.QUATERNION);
    private static final EntityDataAccessor<List<Integer>> DATA_SEATS =
            SynchedEntityData.defineId(VehicleEntity.class, VehicleSeats.SERIALIZER);
    private static final ResourceKey<DamageType> RUN_OVER =
            ResourceKey.create(Registries.DAMAGE_TYPE, ModernWarfare.id("run_over"));

    /** From an occupant's feet to their hips when sitting, as the game draws them. */
    private static final double SITTING_HIPS = 0.6;
    private static final double STILL = 0.06;
    private static final int TICKS_TO_REST = 20;
    private static final int REST_CHECK = 10;
    /** The most a driver's report may move a vehicle at once. */
    private static final double FURTHEST_REPORT = 8.0;
    /** Low branches and tall grass go even at a crawl, or they would hang through the cab. */
    private static final double TEARING_SPEED = 0.5;
    private static final double HURTING_SPEED = 4.0;
    private static final int GLIDE_QUEUE = 4;

    private final VehicleSpec spec;
    private final VehicleBody body;

    // Server
    private int stillTicks;
    private int restingOn;
    private int wantedSeat = VehicleSeats.EMPTY;
    private int leftSeat;

    // Client
    private final Deque<VehicleState> reports = new ArrayDeque<>();
    private VehicleState before;
    private final double[] wheels;
    private final double[] wheelsBefore;
    private double rolled;
    private double rolledBefore;

    public VehicleEntity(EntityType<? extends VehicleEntity> type, Level level, VehicleSpec spec) {
        super(type, level);
        this.spec = spec;
        this.body = new VehicleBody(spec, VehicleState.parked(Conv.core(position()), Quat.IDENTITY));
        this.before = body.state();
        this.wheels = new double[spec.wheels().size()];
        this.wheelsBefore = new double[wheels.length];
        entityData.set(DATA_SEATS, VehicleSeats.empty(spec.seats().size()));
        setBoundingBox(makeBoundingBox(position()));
    }

    public static void setDriver(Driver value) {
        driver = value;
    }

    public VehicleSpec spec() {
        return spec;
    }

    public VehicleState state() {
        return body.state();
    }

    /** Where to draw it, part of the way through a tick. */
    public VehicleState state(float partialTick) {
        return before.lerp(body.state(), partialTick);
    }

    public double wheelPressed(int wheel, float partialTick) {
        return wheelsBefore[wheel] + (wheels[wheel] - wheelsBefore[wheel]) * partialTick;
    }

    /** How far it has driven, for turning the wheels. */
    public double rolled(float partialTick) {
        return rolledBefore + (rolled - rolledBefore) * partialTick;
    }

    /** Sets it down somewhere, level and still. */
    public void park(Vec3 at, float yaw) {
        body.set(VehicleState.parked(Conv.core(at), VehicleState.facing(yaw)));
        before = body.state();
        settle();
        shareRotation();
    }

    /** Shoves it at a point in the world, in kilogram blocks per second: recoil, a blast, a tow. */
    public void push(Vec3 impulse, Vec3 at) {
        body.push(Conv.core(impulse), Conv.core(at));
        stillTicks = 0;
        if (driverSeat() != null) {
            tell(true);
        }
    }

    // --- Moving --------------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        before = body.state();
        if (!position().equals(Conv.mc(before.position()))) {
            // Something else moved it, such as a teleport.
            VehicleState s = before;
            body.set(new VehicleState(Conv.core(position()), s.rotation(), s.velocity(), s.spin(), s.steer(), s.throttle()));
            before = body.state();
            stillTicks = 0;
            if (!level().isClientSide()) {
                tell(true);
            }
        }
        if (level() instanceof ServerLevel server) {
            tickServer(server);
        } else {
            tickClient();
        }
    }

    private void tickServer(ServerLevel level) {
        if (driverSeat() instanceof ServerPlayer) {
            stillTicks = 0;
            if (tickCount % 20 == 0) {
                shareRotation();
            }
            return; // moved by driveTo
        }
        if (stillTicks >= TICKS_TO_REST) {
            if (tickCount % REST_CHECK == 0) {
                Ground ground = VehicleGround.around(level, spec, body.state());
                if (ground != null && ground.boxes().hashCode() != restingOn) {
                    stillTicks = 0;
                }
            }
            return;
        }
        Ground ground = VehicleGround.around(level, spec, body.state());
        if (ground == null) {
            return;
        }
        body.tick(DriverInput.PARKED, ground);
        settle();
        sweep(level, null);
        VehicleState s = body.state();
        boolean still = s.velocity().length() < STILL && s.spin().length() < STILL;
        stillTicks = still ? stillTicks + 1 : 0;
        if (stillTicks >= TICKS_TO_REST) {
            restingOn = ground.boxes().hashCode();
            body.set(VehicleState.parked(s.position(), s.rotation()));
            shareRotation();
        }
        tell(false);
    }

    private void tickClient() {
        System.arraycopy(wheels, 0, wheelsBefore, 0, wheels.length);
        rolledBefore = rolled;
        DriverInput input = driver == null ? null : driver.input(this);
        Ground ground = VehicleGround.around(level(), spec, body.state());
        if (input != null) {
            reports.clear();
            if (ground != null) {
                body.tick(input, ground);
            }
        } else if (!reports.isEmpty()) {
            do {
                body.set(reports.poll());
            } while (reports.size() > GLIDE_QUEUE);
        }
        settle();
        if (ground != null) {
            double[] now = new double[wheels.length];
            VehicleBody.restWheels(spec, body.state(), ground, now);
            for (int i = 0; i < now.length; i++) {
                wheels[i] += (now[i] - wheels[i]) * 0.7;
            }
        }
        rolled += body.state().forwardSpeed() * 0.05;
        if (driver != null) {
            if (input != null) {
                driver.report(this);
            }
            driver.moved(this, net.minecraft.util.Mth.wrapDegrees(
                    body.state().yawDegrees() - before.yawDegrees()));
        }
    }

    /** The server's word on where this is. */
    public void receive(VehicleState state, boolean jump) {
        if (jump) {
            reports.clear();
            body.set(state);
            before = body.state();
            settle();
        } else {
            reports.add(state);
        }
    }

    /** A driver says where they have got to. */
    void driveTo(ServerPlayer player, VehicleState next) {
        if (driverSeat() != player || !(level() instanceof ServerLevel level)) {
            return;
        }
        if (!next.isFinite() || next.position().distance(body.state().position()) > FURTHEST_REPORT
                || next.velocity().horizontalLength() > spec.engine().topSpeed() * 3) {
            ServerPlayNetworking.send(player, new VehiclePayloads.Move(getId(), body.state(), true));
            return;
        }
        body.set(next);
        settle();
        sweep(level, player);
        tell(false);
    }

    /** Puts the entity where the physics says it is. */
    private void settle() {
        VehicleState s = body.state();
        setPos(Conv.mc(s.position()));
        setYRot((float) s.yawDegrees());
        setXRot((float) -Math.toDegrees(Math.asin(Math.clamp(s.forward().y(), -1, 1))));
        setDeltaMovement(Conv.mc(s.velocity()).scale(0.05));
    }

    private void tell(boolean jump) {
        VehiclePayloads.Move move = new VehiclePayloads.Move(getId(), body.state(), jump);
        Entity atTheWheel = driverSeat();
        for (ServerPlayer player : PlayerLookup.tracking(this)) {
            if (jump || player != atTheWheel) {
                ServerPlayNetworking.send(player, move);
            }
        }
    }

    /** For players who start watching later. */
    private void shareRotation() {
        Quat q = body.state().rotation();
        entityData.set(DATA_ROTATION, new Quaternionf((float) q.x(), (float) q.y(), (float) q.z(), (float) q.w()));
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> data) {
        super.onSyncedDataUpdated(data);
        if (DATA_ROTATION.equals(data) && level().isClientSide() && body != null && reports.isEmpty()
                && (tickCount == 0 || body.state().velocity().length() < STILL)
                && (driver == null || driver.input(this) == null)) {
            Quaternionfc q = entityData.get(DATA_ROTATION);
            VehicleState s = body.state();
            body.set(new VehicleState(s.position(), new Quat(q.x(), q.y(), q.z(), q.w()), s.velocity(), s.spin(),
                    s.steer(), s.throttle()));
            if (tickCount == 0) {
                before = body.state();
            }
        }
    }

    // --- Things in the way ---------------------------------------------------------------------

    /** Breaks fences, flattens branches and tall grass, and shoves whoever is standing there. */
    private void sweep(ServerLevel level, @Nullable ServerPlayer driving) {
        VehicleState s = body.state();
        double speed = s.velocity().length();
        if (speed > TEARING_SPEED) {
            AABB box = getBoundingBox();
            for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.getMinPosition()),
                    BlockPos.containing(box.getMaxPosition()))) {
                BlockState block = level.getBlockState(pos);
                boolean flattened = block.is(VehicleGround.FLATTENS);
                boolean gives = flattened
                        || (speed > VehicleGround.BREAKING_SPEED && block.is(VehicleGround.BREAKS));
                if (gives
                        && HullShape.touches(spec, s, Conv.core(Vec3.atBottomCenterOf(pos)), 0.45, 1.0)
                        && (driving == null || (driving.mayBuild() && level.mayInteract(driving, pos)))) {
                    level.destroyBlock(pos.immutable(), !flattened, driving);
                }
            }
        }
        for (Entity other : level.getEntities(this, getBoundingBox().inflate(0.5),
                e -> !e.isSpectator() && !e.isPassengerOfSameVehicle(this) && !(e instanceof VehicleEntity))) {
            shove(level, other, driving);
        }
    }

    private void shove(ServerLevel level, Entity other, @Nullable ServerPlayer driving) {
        com.conasg.modernwarfare.core.math.Vec3 way = clearing(other);
        if (way.lengthSq() == 0) {
            return;
        }
        Vec3 out = Conv.mc(way);
        Vec3 velocity = Conv.mc(body.state().velocity()).subtract(other.getDeltaMovement().scale(20));
        double closing = way.y() > Math.abs(way.x()) + Math.abs(way.z()) ? 0 : velocity.dot(out.normalize());
        if (closing > HURTING_SPEED && other instanceof LivingEntity living) {
            DamageSource source = new DamageSource(
                    level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(RUN_OVER), this, driving);
            if (living.hurtServer(level, source, (float) ((closing - HURTING_SPEED) * 1.1))) {
                living.push(velocity.x * 0.055, 0.32, velocity.z * 0.055);
            }
        }
        if (!(other instanceof Player)) {
            carry(other, out);
        }
    }

    private com.conasg.modernwarfare.core.math.Vec3 clearing(Entity other) {
        return HullShape.clear(spec, body.state(), Conv.core(other.position()), other.getBbWidth() / 2, other.getBbHeight());
    }

    /** Keeps something out of the bodywork, or lets it stand on top. A player does this in their own game. */
    public void keepOut(Entity other) {
        com.conasg.modernwarfare.core.math.Vec3 way = clearing(other);
        if (way.lengthSq() > 0) {
            carry(other, Conv.mc(way));
        }
    }

    private void carry(Entity other, Vec3 out) {
        boolean standing = out.y > 0.7 * out.length();
        Vec3 ride = standing ? getDeltaMovement().multiply(1, 0, 1) : Vec3.ZERO;
        other.move(MoverType.SELF, out.add(ride));
        if (standing) {
            Vec3 v = other.getDeltaMovement();
            other.setDeltaMovement(v.x, Math.max(0, v.y), v.z);
            other.setOnGround(true);
            other.resetFallDistance();
        }
    }

    // --- Seats ---------------------------------------------------------------------------------

    /** The seat this occupant is in, or -1. */
    public int seatOf(Entity occupant) {
        return entityData.get(DATA_SEATS).indexOf(occupant.getId());
    }

    /** Whoever is at the controls. */
    @Nullable
    public Entity driverSeat() {
        List<Integer> seats = entityData.get(DATA_SEATS);
        for (Entity passenger : getPassengers()) {
            int seat = seats.indexOf(passenger.getId());
            if (seat >= 0 && spec.seats().get(seat).drives()) {
                return passenger;
            }
        }
        return null;
    }

    private boolean isFree(int seat) {
        return entityData.get(DATA_SEATS).get(seat) == VehicleSeats.EMPTY;
    }

    private void setSeat(int seat, int occupant) {
        List<Integer> seats = new ArrayList<>(entityData.get(DATA_SEATS));
        seats.set(seat, occupant);
        entityData.set(DATA_SEATS, List.copyOf(seats));
    }

    /** Moves someone along to the next free seat, if there is one. */
    public void nextSeat(Entity occupant) {
        int from = seatOf(occupant);
        int count = spec.seats().size();
        for (int i = 1; from >= 0 && i < count; i++) {
            int to = (from + i) % count;
            if (isFree(to)) {
                setSeat(from, VehicleSeats.EMPTY);
                setSeat(to, occupant.getId());
                stillTicks = 0;
                return;
            }
        }
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand, Vec3 where) {
        if (player.isSecondaryUseActive() || player.isPassenger()) {
            return InteractionResult.PASS;
        }
        if (level().isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (body.isOnItsSide()) {
            body.turnUpright();
            stillTicks = 0;
            return InteractionResult.SUCCESS;
        }
        wantedSeat = nearestFreeSeat(player);
        return wantedSeat >= 0 && player.startRiding(this) ? InteractionResult.SUCCESS : InteractionResult.PASS;
    }

    private int nearestFreeSeat(Entity player) {
        com.conasg.modernwarfare.core.math.Vec3 at = body.state().toLocal(Conv.core(player.position()));
        int best = VehicleSeats.EMPTY;
        for (int i = 0; i < spec.seats().size(); i++) {
            if (isFree(i) && (best < 0 || spec.seats().get(i).exit().distance(at)
                    < spec.seats().get(best).exit().distance(at))) {
                best = i;
            }
        }
        return best;
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return getPassengers().size() < spec.seats().size();
    }

    @Override
    protected void addPassenger(Entity passenger) {
        super.addPassenger(passenger);
        if (!level().isClientSide() && seatOf(passenger) < 0) {
            int seat = wantedSeat >= 0 && isFree(wantedSeat) ? wantedSeat : nearestFreeSeat(passenger);
            wantedSeat = VehicleSeats.EMPTY;
            if (seat >= 0) {
                setSeat(seat, passenger.getId());
            }
        }
    }

    @Override
    protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        int seat = seatOf(passenger);
        if (seat >= 0) {
            leftSeat = seat;
            if (!level().isClientSide()) {
                setSeat(seat, VehicleSeats.EMPTY);
                stillTicks = 0;
            }
        }
    }

    @Override
    protected void positionRider(Entity passenger, MoveFunction move) {
        int seat = Math.max(0, seatOf(passenger));
        com.conasg.modernwarfare.core.math.Vec3 hips = spec.seats().get(seat).hips();
        Vec3 feet = Conv.mc(body.state().toWorld(hips.add(0, -SITTING_HIPS, 0)));
        move.accept(passenger, feet.x, feet.y, feet.z);
        if (passenger instanceof LivingEntity living) {
            living.yBodyRot = getYRot();
        }
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        List<com.conasg.modernwarfare.core.math.Vec3> spots = new ArrayList<>();
        spots.add(spec.seats().get(leftSeat).exit());
        for (SeatSpec seat : spec.seats()) {
            spots.add(seat.exit());
        }
        Box hull = spec.bounds();
        spots.add(new com.conasg.modernwarfare.core.math.Vec3(0, 0, hull.minZ() - 0.6));
        spots.add(new com.conasg.modernwarfare.core.math.Vec3(0, 0, hull.maxZ() + 0.6));
        double yaw = body.state().yawDegrees();
        VehicleState level = VehicleState.parked(body.state().position(), VehicleState.facing(yaw));
        for (com.conasg.modernwarfare.core.math.Vec3 spot : spots) {
            Vec3 at = Conv.mc(level.toWorld(spot));
            for (double up : new double[] {0.05, 0.55, 1.05, 1.55, -0.45, -0.95, 2.05}) {
                Vec3 feet = at.add(0, up, 0);
                if (level().noCollision(passenger, passenger.getDimensions(passenger.getPose()).makeBoundingBox(feet))) {
                    return feet;
                }
            }
        }
        // Walled in on every side: out through the roof.
        return new Vec3(getX(), getBoundingBox().maxY + 0.05, getZ());
    }

    /** Otherwise the game takes the vehicle away with a player who logs out in it. */
    @Override
    public boolean hasExactlyOnePlayerPassenger() {
        return false;
    }

    // --- Being an entity -----------------------------------------------------------------------

    @Override
    protected AABB makeBoundingBox(Vec3 at) {
        if (body == null) {
            return super.makeBoundingBox(at);
        }
        Box b = VehicleBody.worldBounds(body.state().rotation(), Conv.core(at), spec.bounds());
        return new AABB(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ());
    }

    @Override
    protected InterpolationHandler createInterpolationHandler() {
        return new IgnoreGameMovement();
    }

    @Override
    public boolean isPickable() {
        return !isRemoved();
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        // Damage comes later. Until then, this is how to get rid of one.
        if (source.getEntity() instanceof Player player && player.isCreative() && source.isDirect()) {
            ejectPassengers();
            discard();
            return true;
        }
        return false;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_ROTATION, new Quaternionf());
        builder.define(DATA_SEATS, List.of());
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        Quat q = body.state().rotation();
        out.putDouble("TurnX", q.x());
        out.putDouble("TurnY", q.y());
        out.putDouble("TurnZ", q.z());
        out.putDouble("TurnW", q.w());
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        Quat q = new Quat(in.getDoubleOr("TurnX", 0), in.getDoubleOr("TurnY", 0), in.getDoubleOr("TurnZ", 0),
                in.getDoubleOr("TurnW", 1)).normalize();
        body.set(VehicleState.parked(Conv.core(position()), q));
        before = body.state();
        settle();
        shareRotation();
    }

    private final class IgnoreGameMovement implements InterpolationHandler {
        @Override
        public PositionAndRotation target() {
            return PositionAndRotation.of(position(), getYRot(), getXRot());
        }

        @Override
        public boolean interpolateTo(PositionPath path, float yRot, float xRot, boolean turn) {
            return level().isClientSide();
        }

        @Override
        public void interpolate() {
        }

        @Override
        public void applyPredictedMovement(Vec3 movement) {
        }

        @Override
        public boolean hasActiveInterpolation() {
            return false;
        }

        @Override
        public void cancel() {
        }
    }
}
