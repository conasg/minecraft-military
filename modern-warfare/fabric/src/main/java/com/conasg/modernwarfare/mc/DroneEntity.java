package com.conasg.modernwarfare.mc;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.core.drone.DroneConfig;
import com.conasg.modernwarfare.core.drone.DroneInputs;
import com.conasg.modernwarfare.core.drone.DroneState;
import com.conasg.modernwarfare.core.drone.Quadcopter;
import com.conasg.modernwarfare.mc.drone.DroneCombatController;
import com.conasg.modernwarfare.mc.drone.DroneFlightControls;
import com.conasg.modernwarfare.mc.drone.DroneInteractionHandler;
import com.conasg.modernwarfare.mc.drone.DroneMotionController;
import com.conasg.modernwarfare.mc.drone.DronePayloadController;
import com.conasg.modernwarfare.mc.drone.DronePowerController;
import com.conasg.modernwarfare.mc.flight.FlightChunkTickets;
import com.conasg.modernwarfare.mc.munition.CommsLinkKind;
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
public class DroneEntity extends Entity {

    private static final double DT = 1.0 / 20;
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
    private static final EntityDataAccessor<Boolean> DATA_PAYLOAD =
            SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.BOOLEAN);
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
        // A bomber deploys empty; arm it on the ground with a bomblet.
        payload.reset();
    }

    /** Bomber: payload still on the pylon. */
    public boolean hasPayload() {
        return payload.hasPayload();
    }

    /** Load a bomblet onto a parked bomber (right-click with the item). */
    public boolean loadPayload() {
        return payload.load();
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

    /** Release the belly payload: one impact-fuzed bomblet, inheriting the drone's (damped) motion. */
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
        flight.setOperator(operator, !onGround());
    }

    @Nullable
    public UUID operator() {
        return flight.operator();
    }

    /** Cut the power: the drone is falling and will break on impact. */
    public void loseLink() {
        flight.loseLink();
    }

    /**
     * The operator's off switch (kill switch): cut the motors. On the ground it just powers down
     * where it sits — rotors stop, no buzz, and it stays recoverable / re-flyable. Airborne, it
     * drops like a stone and breaks on impact; a live explosive load (a strike drone, or an armed
     * bomber) cooks off rather than dudding — a deliberate scuttle, unlike an accidental crash.
     */
    public void powerOff() {
        if (!flight.powerOff(onGround())) {
            power.stopMotors();
        } else {
            combat.armScuttle();
        }
    }

    public boolean hasLostLink() {
        return flight.lostLink();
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
            if (flight.powered() && !flight.lostLink()) {
                loseLink();
            }
        }

        boolean powered = flight.powered();
        boolean airborne = !onGround();
        // Motor spin-up. An airborne drone with the motors commanded on is already at speed (it
        // wouldn't be up there otherwise) — only a standing start spools up from zero, and a ground
        // power-off spools back down. Server-authoritative + synced: the client renders it as the
        // rotor-buzz spin-up, and we gate takeoff on it just below.
        boolean motorsReady = power.updateMotors(powered, airborne);

        if (powered && motorsReady) {
            FlightChunkTickets.keepDroneLoaded(this, 3);
            DroneInputs in = flight.effectiveInputs(tickCount);
            if (!power.drainBattery(in, config())) {
                loseLink();
                return; // battery just died: power cut mid-step
            }
            DroneState next = Quadcopter.step(state(), in, config(), DT);
            flight.setYawRad(next.yawRad());
            motion.apply(next);
            if (!isRemoved()) {
                combat.checkEntityContact(flight.velocity(), flight.yawRad());
            }
        } else if (powered) {
            // Motors still winding up from a standing start: sit on the pad, rotors spooling — don't
            // take off until the buzz is steady (the operator's throttle does nothing until then).
            FlightChunkTickets.keepDroneLoaded(this, 3);
            motion.stop();
        } else if (airborne || flight.lostLink()) {
            // Unpowered: fall (a parked drone also settles here after deployment).
            if (entityData.get(DATA_BURNING) && level() instanceof ServerLevel server) {
                server.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE,
                        getX(), getY(), getZ(), 2, 0.14, 0.12, 0.14, 0.01);
                server.sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME,
                        getX(), getY(), getZ(), 1, 0.10, 0.10, 0.10, 0.015);
            }
            motion.apply(Quadcopter.fall(state(), config(), DT));
        } else {
            motion.stop();
        }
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

    /** The strike charge (or a shot-down explosive load) goes off: a real blast, airframe gone. */
    public void detonate() {
        combat.detonate();
    }

    /**
     * The airframe is destroyed mechanically (crash, lost-link fall): end any session, a puff of
     * smoke, gone — a DUD, even with explosives aboard (the strike fuze is nose-only; remark 2).
     * Being SHOT goes through {@link #hurt}, which cooks a live load off instead.
     */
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
        loseLink();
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
        builder.define(DATA_PAYLOAD, false);
        builder.define(DATA_BATTERY, 1.0f);
        builder.define(DATA_VEL_X, 0f);
        builder.define(DATA_VEL_Y, 0f);
        builder.define(DATA_VEL_Z, 0f);
        builder.define(DATA_BURNING, false);
        builder.define(DATA_COMMS, (byte) 0);
        builder.define(DATA_ACTIVE_LINK, "RF-S");
        builder.define(DATA_HAS_THERMAL, false);
        builder.define(DATA_THERMAL_ON, false);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        entityData.set(DATA_TYPE, in.getByteOr("DroneType", (byte) 0));
        payload.load(in);
        flight.restore(in.getDoubleOr("DroneYaw", 0.0), in.getBooleanOr("HoverHold", false));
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
        out.putBoolean("HoverHold", flight.hoverHold());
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
