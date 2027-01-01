package com.conasg.modernwarfare.mc;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.core.drone.DroneConfig;
import com.conasg.modernwarfare.core.drone.DroneInputs;
import com.conasg.modernwarfare.core.drone.DronePayload;
import com.conasg.modernwarfare.core.drone.DroneState;
import com.conasg.modernwarfare.core.drone.ImpactFuze;
import com.conasg.modernwarfare.core.drone.Quadcopter;
import com.conasg.modernwarfare.mc.drone.DroneCombatController;
import com.conasg.modernwarfare.mc.drone.DroneFlightControls;
import com.conasg.modernwarfare.mc.drone.HullContact;
import com.conasg.modernwarfare.mc.drone.DroneInteractionHandler;
import com.conasg.modernwarfare.mc.drone.DroneMotionController;
import com.conasg.modernwarfare.mc.drone.DronePayloadController;
import com.conasg.modernwarfare.mc.drone.DronePowerController;
import com.conasg.modernwarfare.mc.flight.FlightChunkTickets;
import com.conasg.modernwarfare.mc.munition.CommsLinkKind;
import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.mc.api.BlastReceiver;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LinearInterpolationHandler;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** An FPV quadcopter. Server-authoritative with native 26.3 client interpolation. */
public class DroneEntity extends Entity implements BlastReceiver {

    private static final double DT = 1.0 / 20;
    private static final double RESTING_GAP = 0.06;
    /** Slower than this on the ground (blocks/s) counts as landed. */
    private static final double SETTLED_SPEED = 2.0;
    /** How far down the landing help looks for the ground. */
    private static final double LOOK_DOWN = 16.0;
    /** Rotors-on flag for the client (motors commanded on; also = "is this a live air target"). */
    private static final EntityDataAccessor<Boolean> DATA_FLYING =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.BOOLEAN);
    /** Motor spin-up fraction [0,1]: 0 = stopped, 1 = at speed. Drives the rotor-buzz spin-up/down
     *  and the visual rotor spin, and gates takeoff (held on the pad until the rotors are up). */
    private static final EntityDataAccessor<Float> DATA_SPOOL =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.FLOAT);
    /** Smoothed link quality [0,1], synced for the operator's HUD static. */
    private static final EntityDataAccessor<Float> DATA_SIGNAL =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.FLOAT);
    /** Airframe type ordinal (HUD readouts; the model is shared for now). */
    private static final EntityDataAccessor<Byte> DATA_TYPE =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.BYTE);
    /** Bomber: belly payload still aboard (HUD pylon lamp; also "is this thing explosive"). */
    private static final EntityDataAccessor<Integer> DATA_PAYLOAD =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.INT);
    /** Flight battery [0,1], synced for the HUD gauge. Zero = power cut, dead stick. */
    private static final EntityDataAccessor<Float> DATA_BATTERY =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.FLOAT);
    /** Per-tick velocity (blocks/tick), synced so the operator's CCIP bomb-sight can project the
     *  belly payload's fall on the client (matching the server's release exactly). */
    private static final EntityDataAccessor<Float> DATA_VEL_X =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_VEL_Y =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_VEL_Z =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> DATA_BURNING =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.BOOLEAN);
    /** Strike drone: the charge is live. */
    private static final EntityDataAccessor<Boolean> DATA_ARMED =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_LANDING =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Byte> DATA_COMMS =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<String> DATA_ACTIVE_LINK =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> DATA_HAS_THERMAL =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_THERMAL_ON =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.BOOLEAN);

    /** Radar signature: small, low, slow — seen at well under nominal radar range. */
    public static final double DRONE_SIGNATURE = 0.4;
    public static final float MAX_AIRFRAME_HEALTH = 8.0f;

    private final DroneFlightControls flight = new DroneFlightControls(DroneConfig.defaults());
    private final DronePowerController power =
            new DronePowerController(this, DATA_FLYING, DATA_SPOOL, DATA_BATTERY);
    private final DronePayloadController payload = new DronePayloadController(this, DATA_PAYLOAD);
    private final DroneCombatController combat = new DroneCombatController(this);
    private final DroneMotionController motion = new DroneMotionController(
            this, flight, combat, DATA_VEL_X, DATA_VEL_Y, DATA_VEL_Z);
    private float airframeHealth = MAX_AIRFRAME_HEALTH;
    private boolean crippled;
    private boolean eccmHardened;
    private float jamInterference;
    private int jamDecayTicks;
    /** IFF: the code this drone squawks (only set when an IFF Transponder is installed; "" = unknown). */
    private String iffCode = "";
    /** Team that deployed/owns this drone (used for CommsMesh & map reconnaissance). */
    private String ownerTeamId = "";

    private static final java.util.Set<DroneEntity> ACTIVE =
            java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());

    public static java.util.List<DroneEntity> activeDrones() {
        ACTIVE.removeIf(DroneEntity::isRemoved);
        return java.util.List.copyOf(ACTIVE);
    }

    public DroneEntity(EntityType<? extends DroneEntity> type, Level level) {
        super(type, level);
        this.setNoGravity(true); // gravity is the core model's job (altitude hold / fall)
        if (!level.isClientSide()) {
            ACTIVE.add(this);
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        ACTIVE.remove(this);
        super.remove(reason);
    }

    public DroneConfig config() {
        return flight.config();
    }

    public DroneType droneType() {
        return DroneType.byId(entityData.get(DATA_TYPE));
    }

    public void setDroneType(DroneType type) {
        entityData.set(DATA_TYPE, (byte) type.ordinal());
        // A bomber deploys empty; arm it on the ground.
        payload.reset();
    }

    /** Bomber: payload still on the pylon. */
    public boolean hasPayload() {
        return payload.hasPayload();
    }

    /** What a bomber carries, or null. */
    @Nullable
    public DronePayload payload() {
        return payload.payload();
    }

    /** Hangs something under a parked bomber (right-click with the item), instead of what it carried. */
    public boolean loadPayload(DronePayload load) {
        return payload.load(load);
    }

    /**
     * Carrying live explosives? A strike drone's charge is built in until it detonates; a bomber
     * is explosive only while the payload is aboard. Shot down in either state → it cooks off.
     */
    public boolean isExplosive() {
        return combat.isExplosive();
    }

    /** Whether a Thermal Optics Module (FLIR) is installed on this drone airframe. */
    public boolean hasThermalOptics() {
        return entityData.get(DATA_HAS_THERMAL);
    }

    public void setHasThermalOptics(boolean installed) {
        entityData.set(DATA_HAS_THERMAL, installed);
        if (!installed) {
            entityData.set(DATA_THERMAL_ON, false);
        }
    }

    /** Whether the drone's monochrome FLIR thermal camera mode is currently toggled ON. */
    public boolean isThermalEnabled() {
        return hasThermalOptics() && entityData.get(DATA_THERMAL_ON);
    }

    public void setThermalEnabled(boolean enabled) {
        entityData.set(DATA_THERMAL_ON, hasThermalOptics() && enabled);
    }

    /** True when the drone has been crippled/shot and is trailing smoke and fire. */
    public boolean isBurning() {
        return entityData.get(DATA_BURNING);
    }

    /** Release the belly payload, inheriting the drone's (damped) motion. */
    public boolean dropPayload() {
        return payload.drop();
    }

    /** The drone's current velocity in blocks/tick. Synced (via {@code DATA_VEL_*}) so the client's
     *  CCIP pipper reads the same value the server moves by. */
    public net.minecraft.world.phys.Vec3 velocityPerTick() {
        return motion.velocityPerTick();
    }

    /** Velocity a released bomblet inherits, with damped horizontal momentum and full vertical
     *  momentum. Used by both the server release and the client CCIP projection, so the
     *  predicted impact point matches the real drop. */
    public net.minecraft.world.phys.Vec3 dropVelocity() {
        return payload.dropVelocity();
    }

    /** Stick state from the operator's input payload. {@code yawRad} is the view yaw, absolute. */
    public void acceptInputs(DroneInputs in, double yawRad) {
        flight.acceptInputs(in, yawRad, tickCount);
    }

    public void setOperator(@Nullable UUID operator) {
        flight.setOperator(operator, !isResting());
    }

    @Nullable
    public UUID operator() {
        return flight.operator();
    }

    /** The signal is gone: the drone brakes, lands itself where it is and switches off. */
    public void loseLink() {
        flight.loseLink(!isResting());
    }

    /** Everything on board is dead: the drone falls. */
    public void cutPower() {
        flight.cutPower();
    }

    /**
     * The operator's kill switch. On the ground it just powers down where it sits. In the air it drops
     * like a stone, and a live explosive load goes off when it lands: a deliberate scuttle.
     */
    public void powerOff() {
        if (isResting()) {
            setOperator(null);
            power.stopMotors();
        } else {
            flight.cutPower();
            combat.armScuttle();
        }
    }

    /** The land and motor button. */
    public void landOrToggleMotors() {
        flight.landOrToggleMotors(!isResting());
    }

    /** Fire the strike charge on the operator's command. False while it is safe. */
    public boolean detonateOnCommand() {
        if (!isArmed()) {
            return false;
        }
        detonate();
        return true;
    }

    /** Whether the strike charge would go off on a hard hit or on command. */
    public boolean isArmed() {
        return entityData.get(DATA_ARMED);
    }

    /** Coming down by itself, with or without a pilot connected. */
    public boolean isLanding() {
        return entityData.get(DATA_LANDING);
    }

    /**
     * Sitting on something solid, nearly still. {@link #onGround} only says so while the drone is pressing
     * down, and a drone about to hit the ground at speed can be this close to it without having landed.
     */
    public boolean isResting() {
        if (velocityPerTick().length() * 20 >= SETTLED_SPEED) {
            return false;
        }
        return onGround() || !level().noCollision(this, getBoundingBox().move(0, -RESTING_GAP, 0))
                || HullContact.isOnVehicle(this, RESTING_GAP);
    }

    public boolean hasLostLink() {
        return flight.outOfControl();
    }

    public void setSignal(double quality) {
        entityData.set(DATA_SIGNAL, (float) quality);
    }

    public float signal() {
        return entityData.get(DATA_SIGNAL);
    }

    public boolean isFlying() {
        return power.isFlying();
    }

    /** Motor spin-up fraction [0,1] — the client reads it for the rotor-buzz spin-up/down and the
     *  visual rotor spin. */
    public float spool() {
        return power.spool();
    }

    @Override
    protected InterpolationHandler createInterpolationHandler() {
        return LinearInterpolationHandler.create(this, 2);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            getInterpolation().interpolate();
            return;
        }

        if (DimensionInterference.isScrambled(level())) {
            setSignal(0.0);
            if (flight.operator() != null) {
                loseLink();
            }
        }

        boolean resting = isResting();
        updateArming();
        entityData.set(DATA_LANDING, flight.landing());
        if (flight.operator() != null || flight.powered()) {
            FlightChunkTickets.keepDroneLoaded(this, 3);
        }

        boolean powered = flight.powered();
        // An airborne drone with the motors on is already at speed; only a standing start spools up.
        // The client plays this as the rotor buzz, and takeoff waits for it.
        boolean motorsReady = power.updateMotors(powered, !resting);

        if (powered && resting && flight.landing()) {
            flight.shutDown();
            motion.stop();
        } else if (powered && (!motorsReady || (resting && flight.idlesOnGround(tickCount)))) {
            drainWaiting();
            motion.stop();
        } else if (powered) {
            double height = flight.velocity().y() < 0.5 ? heightAboveGround() : LOOK_DOWN;
            DroneInputs in = flight.effectiveInputs(tickCount, state(), height);
            if (!power.drainBattery(in, config())) {
                cutPower();
                return; // battery just died: power cut mid-step
            }
            DroneState next = Quadcopter.step(state(), in, config(), DT);
            flight.setYawRad(next.yawRad());
            fly(next);
        } else if (!resting) {
            if (entityData.get(DATA_BURNING) && level() instanceof ServerLevel server) {
                server.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE,
                        getX(), getY(), getZ(), 2, 0.14, 0.12, 0.14, 0.01);
                server.sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME,
                        getX(), getY(), getZ(), 1, 0.10, 0.10, 0.10, 0.015);
            }
            fly(Quadcopter.fall(state(), config(), DT));
        } else {
            if (flight.outOfControl() && !crippled) {
                flight.shutDown(); // it survived a short drop, and can be picked up or flown again
            }
            if (flight.operator() != null) {
                drainWaiting();
            }
            motion.stop();
        }
    }

    private void drainWaiting() {
        if (!power.drainWaiting(config())) {
            cutPower();
        }
    }

    private void fly(DroneState next) {
        combat.checkContact(next.velocity());
        if (!isRemoved()) {
            motion.apply(next);
        }
    }

    /** The charge follows the pilot's distance, and stays as it was once nobody is connected. */
    private void updateArming() {
        UUID pilotId = flight.operator();
        Player pilot = pilotId != null ? level().getPlayerByUUID(pilotId) : null;
        if (droneType() != DroneType.STRIKE) {
            entityData.set(DATA_ARMED, false);
        } else if (pilot != null) {
            entityData.set(DATA_ARMED, ImpactFuze.armsAt(pilot.distanceTo(this)));
        }
    }

    private double heightAboveGround() {
        net.minecraft.world.phys.Vec3 from = position();
        var hit = level().clip(new net.minecraft.world.level.ClipContext(from, from.subtract(0, LOOK_DOWN, 0),
                net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.ANY, this));
        double ground = hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS
                ? LOOK_DOWN : from.y - hit.getLocation().y;
        return Math.min(ground, HullContact.heightAbove(this, LOOK_DOWN));
    }

    private DroneState state() {
        return flight.state(getX(), getY(), getZ());
    }

    public float batteryCharge() {
        return power.batteryCharge();
    }

    /** Test/telemetry seam: set the remaining charge fraction directly. */
    public void setBatteryCharge(float charge) {
        power.setBatteryCharge(charge);
    }

    public String iffCode() {
        return iffCode;
    }

    public void setIffCode(String code) {
        this.iffCode = code == null ? "" : code;
    }

    public String ownerTeamId() {
        return ownerTeamId;
    }

    public void setOwnerTeamId(String teamId) {
        this.ownerTeamId = teamId == null ? "" : teamId.trim();
    }

    public boolean isEccmHardened() {
        return eccmHardened;
    }

    public void setEccmHardened(boolean hardened) {
        this.eccmHardened = hardened;
    }

    public CommsLinkKind commsLink() {
        byte ord = entityData.get(DATA_COMMS);
        CommsLinkKind[] values = CommsLinkKind.values();
        return ord >= 0 && ord < values.length ? values[ord] : CommsLinkKind.SHORT;
    }

    public void setCommsLink(CommsLinkKind comms) {
        CommsLinkKind resolved = comms != null ? comms : CommsLinkKind.SHORT;
        entityData.set(DATA_COMMS, (byte) resolved.ordinal());
    }

    /** What its screen says instead of the kind of link while somebody jams it. */
    public static final String JAMMED = "JAMMED";

    public String activeLinkLabel() {
        String s = entityData.get(DATA_ACTIVE_LINK);
        return s == null || s.isEmpty() ? commsLink().shortCode() : s;
    }

    public void setActiveLinkLabel(String label) {
        entityData.set(DATA_ACTIVE_LINK, label == null ? "" : label);
    }

    /** Combined EW jam rejection probability from ECCM (85%) and SATCOM (70%). */
    public double ewResistance() {
        double eccmRes = eccmHardened ? 0.85 : 0.0;
        double satRes = commsLink().jamResistance();
        return 1.0 - (1.0 - eccmRes) * (1.0 - satRes);
    }

    public float jamInterference() {
        return jamDecayTicks > 0 ? jamInterference : 0f;
    }

    /** Applied by an active EM Jammer to degrade FPV video/control link quality. */
    public void applyJamInterference(float strength) {
        this.jamInterference = Math.max(this.jamInterference, Math.min(0.95f, strength));
        this.jamDecayTicks = 12;
    }

    public void tickJamDecay() {
        if (jamDecayTicks > 0) {
            jamDecayTicks--;
            if (jamDecayTicks == 0) {
                jamInterference = 0f;
            }
        }
    }

    public DroneCombatController combat() {
        return combat;
    }

    /** A blast close by wrecks it, and sets off whatever it carries. */
    @Override
    public void receiveBlast(ServerLevel level, BlastSpec blast, double openness) {
        double distance = blast.origin().distanceTo(new Vec3(getX(), getY(), getZ()));
        if (BlastPhysics.peakOverpressureKPa(blast, distance) * openness >= ImpactFuze.BLAST_KPA) {
            combat.damage(MAX_AIRFRAME_HEALTH);
        }
    }

    /** The strike charge (or a shot-down explosive load) goes off: a real blast, airframe gone. */
    public void detonate() {
        combat.detonate();
    }

    /** The airframe breaks without its charge going off, unless it was scuttled. Being shot is {@link #hurt}. */
    public void breakUp() {
        combat.breakUp();
    }

    public boolean isCrippled() {
        return level().isClientSide() ? entityData.get(DATA_BURNING) : crippled;
    }

    public float airframeHealth() {
        return airframeHealth;
    }

    /**
     * Apply continuous point-defence (HEL laser / CIWS) damage with visible ablation effects
     * and a configurable roll between mid-air destruction and a burning ballistic crash.
     */
    public boolean applyPointDefenseDamage(ServerLevel server, float amount, double tumbleChance) {
        if (isRemoved() || amount <= 0f) {
            return false;
        }
        server.sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME,
                getX(), getY() + 0.15, getZ(), 2, 0.15, 0.10, 0.15, 0.03);
        server.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE,
                getX(), getY() + 0.15, getZ(), 2, 0.18, 0.12, 0.18, 0.02);
        server.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT,
                getX(), getY() + 0.15, getZ(), 2, 0.20, 0.15, 0.20, 0.07);

        airframeHealth -= amount;
        if (crippled) {
            if (airframeHealth <= -4.0f) {
                combat.damage(amount);
            }
            return true;
        }
        if (airframeHealth <= 0f) {
            if (!onGround() && server.getRandom().nextDouble() < tumbleChance) {
                cripple(server);
            } else {
                combat.damage(amount);
            }
        }
        return true;
    }

    /** Cut rotors and set the drone smoking so it arcs down and crashes into whatever is ahead. */
    public void cripple(ServerLevel server) {
        if (crippled || isRemoved()) {
            return;
        }
        crippled = true;
        entityData.set(DATA_BURNING, true);
        if (isExplosive()) {
            combat.armScuttle();
        }
        cutPower();
        server.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE,
                getX(), getY(), getZ(), 8, 0.2, 0.2, 0.2, 0.04);
        server.playSound(null, blockPosition(), net.minecraft.sounds.SoundEvents.ITEM_BREAK.value(),
                net.minecraft.sounds.SoundSource.NEUTRAL, 0.9f, 0.65f);
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        combat.damage(amount);
        return true;
    }

    @Override
    public boolean isPickable() {
        return true; // targetable / punchable
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand, net.minecraft.world.phys.Vec3 location) {
        InteractionResult result = DroneInteractionHandler.interact(this, player, hand);
        return result != null ? result : super.interact(player, hand, location);
    }

    // --- plumbing ---

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_FLYING, false);
        builder.define(DATA_SPOOL, 0.0f);
        builder.define(DATA_SIGNAL, 1.0f);
        builder.define(DATA_TYPE, (byte) 0);
        builder.define(DATA_PAYLOAD, 0);
        builder.define(DATA_BATTERY, 1.0f);
        builder.define(DATA_VEL_X, 0f);
        builder.define(DATA_VEL_Y, 0f);
        builder.define(DATA_VEL_Z, 0f);
        builder.define(DATA_BURNING, false);
        builder.define(DATA_ARMED, false);
        builder.define(DATA_LANDING, false);
        builder.define(DATA_COMMS, (byte) 0);
        builder.define(DATA_ACTIVE_LINK, "RF-S");
        builder.define(DATA_HAS_THERMAL, false);
        builder.define(DATA_THERMAL_ON, false);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        entityData.set(DATA_TYPE, in.getByteOr("DroneType", (byte) 0));
        payload.load(in);
        flight.restore(in.getDoubleOr("DroneYaw", 0.0), in.getBooleanOr("Landing", in.getBooleanOr("HoverHold", false)));
        entityData.set(DATA_ARMED, in.getBooleanOr("Armed", false));
        this.iffCode = in.getStringOr("IffCode", "");
        this.ownerTeamId = in.getStringOr("OwnerTeamId", "");
        this.eccmHardened = in.getBooleanOr("EccmHardened", false);
        setCommsLink(CommsLinkKind.byId(in.getStringOr("CommsLink", "short")));
        boolean hasTherm = in.getBooleanOr("HasThermalOptics", false);
        setHasThermalOptics(hasTherm);
        setThermalEnabled(hasTherm && in.getBooleanOr("ThermalEnabled", false));
        power.load(in);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        out.putDouble("DroneYaw", flight.yawRad());
        out.putByte("DroneType", (byte) droneType().ordinal());
        payload.save(out);
        // Nobody is flying it once the world reloads, so anything in the air comes down by itself.
        out.putBoolean("Landing", flight.powered() && !isResting());
        out.putBoolean("Armed", isArmed());
        if (!iffCode.isEmpty()) {
            out.putString("IffCode", iffCode);
        }
        if (!ownerTeamId.isEmpty()) {
            out.putString("OwnerTeamId", ownerTeamId);
        }
        if (eccmHardened) {
            out.putBoolean("EccmHardened", true);
        }
        if (commsLink() != CommsLinkKind.SHORT) {
            out.putString("CommsLink", commsLink().id());
        }
        if (hasThermalOptics()) {
            out.putBoolean("HasThermalOptics", true);
            if (isThermalEnabled()) {
                out.putBoolean("ThermalEnabled", true);
            }
        }
        power.save(out);
    }
}
