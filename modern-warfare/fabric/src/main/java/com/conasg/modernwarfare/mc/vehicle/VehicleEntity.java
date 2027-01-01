package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.warhead.PelletStorm;
import com.conasg.modernwarfare.core.vehicle.Filling;
import com.conasg.modernengineering.mc.JerrycanItem;
import com.conasg.modernengineering.mc.ModernEngineeringRegistries;
import com.conasg.modernengineering.mc.industrial.EngineeringMaterials;
import com.conasg.modernwarfare.core.charge.Tread;
import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.obstacle.BarbedWire;
import com.conasg.modernwarfare.core.obstacle.Barrier;
import com.conasg.modernwarfare.core.team.TeamRecord;
import com.conasg.modernwarfare.core.vehicle.Autopilot;
import com.conasg.modernwarfare.core.vehicle.Box;
import com.conasg.modernwarfare.core.vehicle.CrashSite;
import com.conasg.modernwarfare.core.vehicle.DriverInput;
import com.conasg.modernwarfare.core.vehicle.FuelTank;
import com.conasg.modernwarfare.core.vehicle.Glide;
import com.conasg.modernwarfare.core.vehicle.Ground;
import com.conasg.modernwarfare.core.vehicle.HullShape;
import com.conasg.modernwarfare.core.vehicle.Impact;
import com.conasg.modernwarfare.core.vehicle.Opening;
import com.conasg.modernwarfare.core.vehicle.PartSpec;
import com.conasg.modernwarfare.core.vehicle.PodKind;
import com.conasg.modernwarfare.core.vehicle.RampSpec;
import com.conasg.modernwarfare.core.vehicle.RotorSpec;
import com.conasg.modernwarfare.core.vehicle.SeatPicker;
import com.conasg.modernwarfare.core.vehicle.SeatSpec;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.Shelter;
import com.conasg.modernwarfare.core.vehicle.SmokeSpec;
import com.conasg.modernwarfare.core.vehicle.Threat;
import com.conasg.modernwarfare.core.vehicle.TowLauncher;
import com.conasg.modernwarfare.core.vehicle.TrackSpec;
import com.conasg.modernwarfare.core.vehicle.TurretSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleBody;
import com.conasg.modernwarfare.core.vehicle.VehicleDamage;
import com.conasg.modernwarfare.core.vehicle.VehiclePaint;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.vehicle.WindowSpec;
import com.conasg.modernwarfare.core.vehicle.WingSpec;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.ImpactEffects;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareConfig;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.charge.ChargeItem;
import com.conasg.modernwarfare.mc.effects.OverpressureBridge;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.flight.FlightChunkTickets;
import com.conasg.modernwarfare.mc.map.TacticalTabletItem;
import com.conasg.modernwarfare.mc.munition.MunitionConfig;
import com.conasg.modernwarfare.mc.obstacle.BarbedWireBlock;
import com.conasg.modernwarfare.mc.parachute.Parachutes;
import com.conasg.modernwarfare.mc.ragdoll.Ragdolls;
import com.conasg.modernwarfare.mc.strike.StrikeDrone;
import com.conasg.modernwarfare.mc.survey.RemoteDrone;
import com.conasg.modernwarfare.mc.survey.SurveyDrone;
import com.conasg.modernwarfare.mc.team.FriendlyFire;
import com.conasg.modernwarfare.mc.team.TeamManager;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.mc.api.BlastReceiver;
import com.conasg.overpressure.mc.api.RadiationSource;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.PositionAndRotation;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.PositionPath;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Objects;

/**
 * A vehicle you can sit in. Its shape and handling come from its {@link VehicleSpec}.
 *
 * <p>The driver's own game runs the physics, so that steering answers at once, and tells the server where the
 * vehicle has got to. With nobody driving, the server runs the same physics. Everyone else glides from one report
 * to the next, one tick behind. The game's own movement packets are ignored: they know nothing of tilting.
 */
public final class VehicleEntity extends Entity implements BlastReceiver, RadiationSource {

    /** What only a player's own game can do. Set by the client. */
    public interface Driver {
        /** The controls, if the player at this computer is driving this vehicle; otherwise null. */
        @Nullable
        DriverInput input(VehicleEntity vehicle);

        void report(VehicleEntity vehicle);

        /** The vehicle has moved, on this computer. */
        void moved(VehicleEntity vehicle, double turnedDegrees);

        /** The player at this computer. */
        @Nullable
        Player self();
    }

    @Nullable
    private static Driver driver;

    /** About as long as one honk. */
    private static final int HONK_TICKS = 10;

    private static final EntityDataAccessor<Quaternionfc> DATA_ROTATION =
            SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.QUATERNION);
    private static final EntityDataAccessor<List<Integer>> DATA_SEATS =
            SynchedEntityData.defineId(VehicleEntity.class, VehicleSeats.SERIALIZER);
    private static final EntityDataAccessor<List<Integer>> DATA_DAMAGE =
            SynchedEntityData.defineId(VehicleEntity.class, VehicleSeats.SERIALIZER);
    /** Which block stands at each cargo place, as its state number, or 0. */
    private static final EntityDataAccessor<List<Integer>> DATA_CARGO =
            SynchedEntityData.defineId(VehicleEntity.class, VehicleSeats.SERIALIZER);
    /** Where the rocket launcher points and what is in it. Empty for vehicles without one. */
    private static final EntityDataAccessor<List<Integer>> DATA_LAUNCHER =
            SynchedEntityData.defineId(VehicleEntity.class, VehicleSeats.SERIALIZER);
    /** For the gunner's panel: see {@link VehicleLauncher#packedAim}. */
    private static final EntityDataAccessor<List<Integer>> DATA_AIM =
            SynchedEntityData.defineId(VehicleEntity.class, VehicleSeats.SERIALIZER);
    /** What it is tied down in and where, or empty. See {@link VehicleHold}. */
    private static final EntityDataAccessor<List<Integer>> DATA_TIED =
            SynchedEntityData.defineId(VehicleEntity.class, VehicleSeats.SERIALIZER);
    /** See {@link VehicleTurret#packed}. Empty for vehicles without one. */
    private static final EntityDataAccessor<List<Integer>> DATA_TURRET =
            SynchedEntityData.defineId(VehicleEntity.class, VehicleSeats.SERIALIZER);
    /** See {@link VehicleArms#packed}. Empty for vehicles without any. */
    private static final EntityDataAccessor<List<Integer>> DATA_ARMS =
            SynchedEntityData.defineId(VehicleEntity.class, VehicleSeats.SERIALIZER);
    /** Tenths of a litre in the tank. */
    private static final EntityDataAccessor<Integer> DATA_FUEL =
            SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_RAMP =
            SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.BOOLEAN);
    /** Whether the head lamps are on, then one bit for each open window, then one for each loaded smoke tube. */
    private static final EntityDataAccessor<List<Integer>> DATA_FITTINGS =
            SynchedEntityData.defineId(VehicleEntity.class, VehicleSeats.SERIALIZER);
    /** Whether the radar on its turret is on, so that everybody sees it go up. */
    private static final EntityDataAccessor<Boolean> DATA_RADAR =
            SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.BOOLEAN);
    /** How fast the main rotor turns, for players who start watching later. */
    private static final EntityDataAccessor<Float> DATA_ROTOR =
            SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.FLOAT);
    /** Whether a drone that flies itself is on its way, which is all that anybody near it needs to know. */
    private static final EntityDataAccessor<Boolean> DATA_AWAY =
            SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.BOOLEAN);
    /** Whether a helicopter holds its place in the air while its pilot does something else. */
    private static final EntityDataAccessor<Boolean> DATA_HOVERS =
            SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.BOOLEAN);
    /** The seat whose controls work, where two have some. */
    private static final EntityDataAccessor<Integer> DATA_CONTROLS =
            SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.INT);
    /** Whether a plane's wheels are down, or on their way. */
    private static final EntityDataAccessor<Integer> DATA_PAINT =
            SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.INT);
    /** The id of the team whose emblem and flag it shows, or nothing. */
    private static final EntityDataAccessor<String> DATA_TEAM =
            SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> DATA_GEAR =
            SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.BOOLEAN);
    private static final int LIGHTS = 0;
    private static final int WINDOWS = 1;
    /** What flies about inside when a shell just gets through armour. */
    private static final double SPALL = 16;
    /** Slower than this it stands still, in blocks a second. */
    private static final double PARKED = 0.3;
    /** What each piece of burning thermite on it does, twice a second, and how near it has to lie. */
    private static final double THERMITE = 1.0;
    private static final double THERMITE_REACH = 0.4;
    private static final int SMOKE = 2;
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
    /** Faster than this, the ramp is drawn up. */
    private static final double RAMP_SPEED = 1.5;
    /** How often decoys can be thrown out for one box of them. */
    private static final int DECOYS_IN_BOX = 4;
    /** Blocks per tick, as a smoke grenade leaves its tube. */
    private static final double SMOKE_SPEED = 1.15;
    /** Someone on foot inside is where the server last heard, which is a few ticks behind: this many seconds. */
    private static final double HEARD_LATE = 0.15;
    private static final DriverInput ABANDONED = new DriverInput(0, 0, true);

    /** Work done by one stroke of the wrench. Held down, there are five a second. */
    private static final double REPAIR_STROKE = 0.8;
    /** Litres poured at a time. Held down, that is ten a second. */
    private static final int POUR = 2;
    /** Work in breaking up a wreck. An iron pickaxe does 6 a stroke, four strokes a second. */
    private static final double SCRAP_WORK = 400;
    private static final int SCRAP_PIECES = 8;
    private static final int TICKS_PER_STROKE = 4;
    /** Square blocks that catch a blast, and how much more it moves things here than in life. */
    private static final double SIDE_AREA = 8.0;
    private static final double SHOVE = 6.0;
    private static final double MOST_SHOVE = 14.0;
    /** How long to ignore jolts after we moved it ourselves, while the driver's game catches up. */
    private static final int JOLT_PAUSE = 12;
    private static final double CREW_HURT_BY = 6.0;
    private static final double STOOPING = 1.2;
    /** Between boxes of shells. */
    private static final int LOADING_TICKS = 10;
    private static final int TOW_LOADING_TICKS = 60;
    /** The blast round a missile's jet adds nothing on armour the jet has just been through, for this long. */
    private static final int JET_TICKS = 5;
    /** How far back along its path a shot is taken to have come from, in blocks. */
    private static final double SHOT_FROM = 6.0;

    /** Slower than this, a rotor does no harm. */
    private static final double BLADES_BITE = 0.25;
    /** What a rotor loses in each tick that it strikes something hard. */
    private static final double BLADES_WEAR = 8;
    private static final float BLADES_HURT = 14;
    /** This far above the ground a helicopter is flying. */
    private static final double FLYING = 0.8;

    /** How far off a missile's fuse goes, how many pieces of it hit, and how hard. */
    private static final double BURSTS_AT = 5.5;
    private static final int PIECES = 26;
    private static final double PIECE = 27;
    /** What the skin stops of every shot: see {@link VehicleDamage}. */
    private static final double SKIN_TAKES = 5;
    /** The sideways kick at the tail of a wreck in the air, blocks per second. */
    private static final double TUMBLES = 1.4;
    /** Leaning further than this it does not stand on its wheels. */
    private static final double TIPPED = 0.5;
    /** The share of its speed that an aircraft feels as a blow when it comes down on water. */
    private static final double WATER_HITS = 0.5;
    /** A plane faster than this, in blocks per second, has the land ahead made first, asked for every so many ticks. */
    private static final double LANE_SPEED = 25;
    private static final int LANE_EVERY = 5;
    private static final int LANE_KEPT = 3;
    /** How hard an ejection seat goes up, in blocks per tick, how much it hurts, and how long it stays clear of the plane. */
    private static final double EJECTS = 1.5;
    private static final float SEAT_HURTS = 4.0f;
    /** Farther than this in one tick and somebody has not walked, but was put there. */
    private static final double FARTHEST_STEP = 2.5;
    /** How far from the place they claim the server may have somebody who has just come in. */
    private static final double BOARDS_FROM = 6.0;
    /** Hitting a wall this fast can be heard, in blocks per second. */
    private static final double HARD_BUMP = 1.5;
    private static double swaying = 1;
    /** For so many ticks the game may still have somebody who got up where they sat. */
    private static final int JUST_UP = 5;
    /** Whoever has gone over the edge of the ramp in the air does not land on it again for so many ticks. */
    private static final int FALLS_CLEAR = 30;
    private int fellOut = -1;
    private int fellOutAt;
    /** How far somebody can reach, and from what length on a vehicle is only in the way of the crosshair where it really is. */
    private static final double ARM = 5.5;
    /** How far behind the crew's door a click still means it and not the ramp. */
    private static final double BY_THE_DOOR = 2.5;
    private static final double A_BIG_ONE = 25;
    /** When another game starts to work out where it goes, it jumps about for this many ticks. */
    private static final int HANDS_OVER = 12;
    @Nullable
    private Entity flewLast;
    private int handedOver;
    /** Whoever had the controls a tick ago, as the server knows it. */
    @Nullable
    private Entity hadControls;
    /** For how many ticks somebody on foot still counts as inside. In a wild turn the server loses sight of them for a moment. */
    private static final int STILL_ABOARD = 20;
    /** Slower than this, in blocks per second, somebody can step out, and with a rotor or engine slower than this. */
    private static final double STEPS_OUT = 1.5;
    private static final double GOES_OVERBOARD = 8;
    /** How fast somebody pushes a boat off the beach, in blocks per second. */
    private static final double SHOVES_OFF = 2.2;
    private static final double STANDS_STILL = 0.3;
    /** How far a drone's fan turns in a tick, in radians. Chosen so that what shows through its blur creeps round. */
    private static final double FAN_TURNS = 2.0 * Math.PI / 5 - 0.21;
    /** A plane whose pilot has gone keeps the land ahead of it loaded for so many ticks. */
    private static final int ALONE_FOR = 1200;
    /** Nobody at the stick: the throttle closes and the nose drops, a little more each tick until it goes down steeply. */
    private static final double NOSES_OVER = 0.0065;
    private static final double STEEPEST = 1.3;
    private static final int CLEAR_TICKS = 40;
    /** For so many ticks after somebody has got out, a creative player's blow does not remove it. */
    private static final int JUST_OUT = 20;
    private static final int JUST_LEFT = 10;
    private static final double SEAT_LANDS_ABOVE = 5.5;
    /** Even nearly dry it burns like this much. */
    private static final double CRASH_LITRES = 40;
    /** A wreck slower than this has stopped sliding. Blocks per second. */
    private static final double SPILLS = 0.8;
    /** Slower than this an aircraft is not flown into anything. Blocks per second. */
    private static final double STRIKES = 6;
    private static final double SMALL_CRASH_LITRES = 6;

    private final VehicleSpec spec;
    private final VehicleBody body;
    private final VehicleDamage damage;
    private final VehicleCargo cargo;
    private final FuelTank fuel;
    @Nullable
    private final VehicleLauncher launcher;
    @Nullable
    private final VehicleTurret turret;
    @Nullable
    private final VehicleArms arms;
    /** Only for a drone, which has no seats. */
    @Nullable
    private final RemoteDrone remote;

    private final VehicleNeighbours neighbours = new VehicleNeighbours(this);
    final VehicleHold hold = new VehicleHold(this);

    // Server
    private int stillTicks;
    private long honked;
    private int restingOn;
    private int wantedSeat = VehicleSeats.EMPTY;
    private int leftSeat;
    private int leftAt = -JUST_OUT;
    private int joltPause;
    private static final int RAMMING_PAUSE = 4;
    private final Ramming ramming;
    private boolean wet;
    private int jetTick = -100;
    /** Whether it was destroyed in the air and has not come down yet. */
    private boolean falling;
    /** Whether this is a burning wreck still sliding along and losing fuel. */
    private boolean spilling;
    /** What it has just run into, for as long as that is being dealt with. */
    @Nullable
    private Impact.Strike struck;
    /** The pilot is on their way out by the ejection seat. */
    private boolean pulled;
    /** When it was last flown by somebody. */
    private int flownAt = -ALONE_FOR;
    /** Whether its pilot left it in the air. However gently it meets the ground after that, it is the end of it. */
    private boolean abandoned;
    /** Who has just left it by the ejection seat, and when. */
    @Nullable
    private Entity ejected;
    private int ejectedAt;
    private double scrapped;
    private int lastStroke;

    // Client
    private final Glide glide = new Glide();
    private VehicleState before;
    private final double[] wheels;
    private final double[] wheelsBefore;
    private final double[] jackDrops;
    private double rolled;
    private double rolledBefore;
    /** How far it has turned to the right altogether, in radians. */
    private double swung;
    private double swungBefore;
    /** Which way the main rotor points, in radians. */
    private double blades;
    private double bladesBefore;
    /** How far down a plane's wheels are, and how far out its airbrakes, from 0 to 1. */
    private double gearBefore = 1;
    private double airbrakes;
    private double airbrakesBefore;
    private double pressed = 1;
    /** When the server last knew each player on foot to be inside, by their id. */
    private final Map<Integer, Integer> seenAboard = new HashMap<>();
    /** Who has just gone out by the crew's door, and when. */
    private final Map<Integer, Integer> steppedOut = new HashMap<>();
    private double ramp;
    private double rampBefore;
    /** How far down each window is, from 0 to 1. */
    private final double[] windows;
    private final double[] windowsBefore;

    public VehicleEntity(EntityType<? extends VehicleEntity> type, Level level, VehicleSpec spec) {
        super(type, level);
        this.spec = spec;
        this.ramming = new Ramming(spec);
        this.body = new VehicleBody(spec, VehicleState.parked(Conv.core(position()), Quat.IDENTITY));
        this.damage = new VehicleDamage(spec);
        this.cargo = new VehicleCargo(this, spec.cargo().size());
        this.fuel = new FuelTank(spec);
        this.launcher = spec.launcher().map(l -> new VehicleLauncher(this, l)).orElse(null);
        this.turret = spec.turret().map(t -> new VehicleTurret(this, t)).orElse(null);
        this.arms = spec.arms().map(a -> new VehicleArms(this, a)).orElse(null);
        this.remote = spec.fan().isPresent() ? new SurveyDrone(this) : spec.wing().isPresent() && spec.seats().isEmpty() ? new StrikeDrone(this) : null;
        this.jackDrops = new double[spec.launcher().map(l -> l.jacks().size()).orElse(0)];
        this.before = body.state();
        this.wheels = new double[spec.wheels().size()];
        this.wheelsBefore = new double[wheels.length];
        this.windows = new double[spec.fittings().windows().size()];
        for (int i = 0; i < windows.length; i++) {
            windows[i] = (WindowSpec.asNew(spec) & 1 << i) != 0 ? 1 : 0;
        }
        this.windowsBefore = windows.clone();
        fit(0, WindowSpec.asNew(spec), 0);
        entityData.set(DATA_SEATS, VehicleSeats.empty(spec.seats().size()));
        entityData.set(DATA_DAMAGE, damage.packed());
        shareCargo();
        shareFuel();
        shareLauncher();
        shareTurret();
        setBoundingBox(makeBoundingBox(position()));
    }

    /** A new vehicle of this kind, not yet in the world. */
    @Nullable
    public static VehicleEntity create(Level level, VehicleSpec spec) {
        return BuiltInRegistries.ENTITY_TYPE.getValue(ModernWarfare.id(spec.id()))
                .create(level, EntitySpawnReason.TRIGGERED) instanceof VehicleEntity vehicle ? vehicle : null;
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

    /** How badly hurt it is. */
    public VehicleDamage damage() {
        return damage;
    }

    /** How much is in its tank. */
    public FuelTank fuel() {
        return fuel;
    }

    /** Its rocket launcher, if it has one. */
    @Nullable
    public VehicleLauncher launcher() {
        return launcher;
    }

    /** Its weapons, if it is an aircraft that has any. */
    @Nullable
    public VehicleArms arms() {
        return arms;
    }

    private void shareArms() {
        if (arms != null) {
            entityData.set(DATA_ARMS, arms.packed());
        }
    }

    /** How many shells of a kind it has room for, wherever they go. */
    private int room(ShellKind kind) {
        return turret != null ? turret.spec().room(kind) : arms != null ? arms.spec().room(kind) : 0;
    }

    private int rounds(ShellKind kind) {
        return turret != null ? turret.gun().rounds(kind) : arms != null ? arms.store().rounds(kind) : 0;
    }

    private void setRounds(ShellKind kind, int count) {
        if (turret != null) {
            turret.gun().setRounds(kind, count);
            shareTurret();
        } else if (arms != null) {
            arms.setRounds(kind, count);
            shareArms();
        }
    }

    /** Its turret, if it has one with a gun. */
    @Nullable
    public VehicleTurret turret() {
        return turret;
    }

    /** The radar it carries and what hears others, if it has those. */
    @Nullable
    public AirSensors sensors() {
        return turret != null ? turret.sensors() : arms != null ? arms.sensors() : null;
    }

    /** Whether the radar on its turret is on. */
    public boolean isRadarOn() {
        return entityData.get(DATA_RADAR);
    }

    /** What aims it at places on the map from a tablet, if it can do that. */
    @Nullable
    public FireControl fireControl() {
        return launcher != null ? launcher : turret != null ? turret.howitzer() : arms != null ? arms.strike() : null;
    }

    private void shareTurret() {
        if (turret != null) {
            entityData.set(DATA_TURRET, turret.packed());
            AirSensors sensors = turret.sensors();
            entityData.set(DATA_RADAR, sensors != null && sensors.isOn());
            VehicleHowitzer howitzer = turret.howitzer();
            if (howitzer != null) {
                entityData.set(DATA_AIM, howitzer.packedAim());
            }
        }
    }

    /** Whether this is who works the launcher, or fires a howitzer at places on the map. */
    public boolean isGunner(Entity occupant) {
        int seat = seatOf(occupant);
        return launcher != null ? seat == launcher.rack().spec().gunner() : fireControl() != null && turret != null && seat == turret.spec().gunner();
    }

    /** What the gunner's panel shows: see {@link VehicleLauncher#packedAim}. */
    public List<Integer> aim() {
        return entityData.get(DATA_AIM);
    }

    /** Whether it stands on its jacks and so cannot drive. */
    public boolean isBraced() {
        return launcher != null && launcher.rack().isBraced();
    }

    /** How far a jack's foot is from the ground when drawn up. */
    public double jackDrop(int jack) {
        return jackDrops[jack];
    }

    private void shareLauncher() {
        if (launcher != null) {
            entityData.set(DATA_LAUNCHER, launcher.rack().packed());
            entityData.set(DATA_AIM, launcher.packedAim());
        }
    }

    /** A place in or on it that belongs to a seat. Some turn with the launcher or the turret. */
    public com.conasg.modernwarfare.core.math.Vec3 atSeat(int seat, com.conasg.modernwarfare.core.math.Vec3 place,
                                                          float partialTick) {
        if (turret != null && turret.spec().carries(seat)) {
            return turret.spec().swing(place, turret.turn(partialTick));
        }
        return launcher != null && launcher.rack().spec().carries(seat)
                ? launcher.rack().spec().swing(place, launcher.turn(partialTick)) : place;
    }

    /** How far its turret or launcher has turned to the left, in degrees. */
    public double swung(float partialTick) {
        return turret != null ? turret.turn(partialTick) : launcher != null ? launcher.turn(partialTick) : 0;
    }

    /** Which way a seat faces, in degrees to the right of the vehicle's nose. */
    public double seatFacing(int seat) {
        double facing = spec.seats().get(seat).facing();
        if (turret != null && turret.spec().carries(seat)) {
            return facing - turret.turn();
        }
        return launcher != null && launcher.rack().spec().carries(seat) ? facing - launcher.rack().turn() : facing;
    }

    /** How far a seat has turned in the last tick by itself, in the game's degrees. */
    public double seatTurned(int seat) {
        if (turret != null && turret.spec().carries(seat)) {
            return -turret.turnedNow();
        }
        return launcher != null && launcher.rack().spec().carries(seat) ? -launcher.turnedNow() : 0;
    }

    /** Whether the engine is turning over. */
    public boolean isRunning() {
        return (driverSeat() != null || isAway() || isHoldingHover()) && enginePower() > 0 && !hold.isTied();
    }

    /** Whether its engine could run: it is whole enough and has fuel. */
    boolean hasPower() {
        return enginePower() > 0;
    }

    /** What flies it instead of a crew, or null for everything with a seat. */
    @Nullable
    public RemoteDrone remote() {
        return remote;
    }

    /** The same, for a recon drone. */
    @Nullable
    public SurveyDrone survey() {
        return remote instanceof SurveyDrone one ? one : null;
    }

    /** Whether it is flying with nobody aboard, or about to. */
    public boolean isAway() {
        return entityData.get(DATA_AWAY);
    }

    private double enginePower() {
        return fuel.isEmpty() ? 0 : damage.power() * hold.share();
    }

    /** How fast it was going a tick ago, before anything it is hitting now slowed it down. */
    com.conasg.modernwarfare.core.math.Vec3 lastVelocity() {
        return before.velocity();
    }

    /** Where to draw it, part of the way through a tick. */
    public VehicleState state(float partialTick) {
        VehicleState carried = hold.state(partialTick);
        if (carried != null) {
            return carried;
        }
        return before.lerp(body.state(), partialTick);
    }

    public double wheelPressed(int wheel, float partialTick) {
        return wheelsBefore[wheel] + (wheels[wheel] - wheelsBefore[wheel]) * partialTick;
    }

    /** How far it has driven, for turning the wheels. */
    public double rolled(float partialTick) {
        return rolledBefore + (rolled - rolledBefore) * partialTick;
    }

    /** How far the track on one side has run: the two differ when it turns. */
    public double trackRolled(int side, float partialTick) {
        double apart = spec.tracks().map(TrackSpec::apart).orElse(0.0);
        return rolled(partialTick) + side * apart * (swungBefore + (swung - swungBefore) * partialTick);
    }

    /** How fast the quicker of the two tracks is running, on this computer. */
    public double trackSpeed() {
        return Math.max(Math.abs(trackRolled(1, 1) - trackRolled(1, 0)), Math.abs(trackRolled(-1, 1) - trackRolled(-1, 0))) * 20;
    }

    // --- Flying --------------------------------------------------------------------------------

    /** How fast the main rotor turns, from 0 to 1. */
    public double rotorSpeed() {
        return body.rotorSpeed();
    }

    public double blades(float partialTick) {
        return bladesBefore + (blades - bladesBefore) * partialTick;
    }

    /** How far down a plane's wheels are, from 0 to 1. */
    public double gear(float partialTick) {
        return gearBefore + (body.gear() - gearBefore) * partialTick;
    }

    /** Whether a plane's wheels are down, or coming down. */
    public boolean wantsWheels() {
        return entityData.get(DATA_GEAR);
    }

    public double airbrakes(float partialTick) {
        return airbrakesBefore + (airbrakes - airbrakesBefore) * partialTick;
    }

    /** How hard everybody aboard is pressed into their seats, 1 being their weight. */
    public double load() {
        return pressed;
    }

    /** How strongly a jet's afterburner burns, from 0 to 1. */
    public float burner() {
        return spec.wing().filter(WingSpec::isJet).isEmpty() || body.rotorSpeed() < 0.94 || !isRunning() ? 0
                : (float) Math.clamp((body.state().throttle() - WingSpec.DRY) / (1 - WingSpec.DRY), 0.0, 1.0);
    }

    /** Whether its head lamps throw any light. A plane's are on the leg of its nose wheel. */
    public boolean isShining() {
        return isLit() && body.gear() > 0.9;
    }

    /** Folds a plane's wheels away or lets them down. */
    private void workGear(ServerLevel level, Player player) {
        if (spec.wing().isEmpty()) {
            return;
        }
        if (wantsWheels() && !isFlying()) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.plane.on_its_wheels"));
            return;
        }
        entityData.set(DATA_GEAR, !wantsWheels());
        body.wantWheels(wantsWheels());
        stillTicks = 0;
        level.playSound(null, getX(), getY() + 1, getZ(), wantsWheels() ? SoundEvents.PISTON_EXTEND : SoundEvents.PISTON_CONTRACT, SoundSource.NEUTRAL, 1.0f, 0.5f);
    }

    /** The game would hide anything this small after a few dozen blocks. */
    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 800.0 * 800.0;
    }

    /** Whether it is an aircraft that is off the ground. */
    public VehiclePaint paint() {
        return VehiclePaint.of(entityData.get(DATA_PAINT));
    }

    public void setPaint(VehiclePaint paint) {
        entityData.set(DATA_PAINT, paint.ordinal());
    }

    /** The id of the team whose emblem and flag are painted on it, or nothing. */
    public String markedFor() {
        return entityData.get(DATA_TEAM);
    }

    public void markFor(String team) {
        entityData.set(DATA_TEAM, team);
    }

    /** The id of the team whose markings somebody would paint, or nothing. */
    public static String markingsOf(ServerLevel level, UUID player) {
        return TeamManager.teamOf(level, player).filter(team -> !team.solo()).map(TeamRecord::id).orElse("");
    }

    /** Standing still on the ground, so that somebody can work on it from outside. */
    public boolean isParked() {
        return !isFlying() && !isAway() && !falling && body.state().velocity().length() < PARKED;
    }

    public boolean isFlying() {
        return spec.flies() && !onGroundNow();
    }

    private boolean onGroundNow() {
        if (spec.fan().isPresent() && !isAway() && !falling) {
            return true; // standing about, however it is pushed or lifted
        }
        if (body.state().up().y() < TIPPED) {
            return !level().noCollision(getBoundingBox().inflate(0.2)); // on its side or its back
        }
        return !level().noCollision(new AABB(getX() - 1.2, getY() - FLYING, getZ() - 1.2, getX() + 1.2, getY() + 0.1, getZ() + 1.2));
    }

    /** Whether somebody could step out here: it stands, or as good as stands, on something. */
    public boolean mayLeave() {
        if (damage.isWreck()) {
            return !falling;
        }
        if (isOneRoom() || hold.isTied()) {
            return true;
        }
        // Over the side of a boat one goes at any speed that is not foolish
        if (body.state().velocity().length() > (spec.boat().isPresent() ? GOES_OVERBOARD : STEPS_OUT)) {
            return false;
        }
        // With its rotor or its engine still it can only be lying on something, however oddly
        return !isFlying() || isInWater() || body.rotorSpeed() < STANDS_STILL;
    }

    /** Whether people can get up from any seat and walk about inside. */
    private boolean isOneRoom() {
        return spec.ramp().filter(RampSpec::whole).isPresent() && !body.isOnItsSide();
    }

    /** With somebody still aboard, a helicopter stays where it is when its pilot lets go of the controls. */
    public boolean isHoldingHover() {
        return entityData.get(DATA_HOVERS);
    }

    /** What flies a plane while its pilot is out of the seat. It turns to where it was pointing then. */
    @Nullable
    private Autopilot autopilot;

    private void holdHover() {
        boolean holds = (spec.rotor().isPresent() || (spec.wing().isPresent() && isOneRoom())) && !damage.isWreck() && isFlying() && !(driverSeat() instanceof Player)
                && (getPassengers().stream().anyMatch(Player.class::isInstance)
                || level().players().stream().anyMatch(p -> p.getVehicle() instanceof VehicleEntity other ? other.hold.carrier() == this : !p.isPassenger() && !p.isSpectator() && isAboard(p)));
        if (holds && !isHoldingHover() && spec.wing().isPresent()) {
            com.conasg.modernwarfare.core.math.Vec3 way = body.state().velocity();
            autopilot = new Autopilot(way.horizontalLength() < 1 ? body.state().forward().horizontalUnit() : way.horizontalUnit(), body.state().position().y());
        }
        entityData.set(DATA_HOVERS, holds);
    }

    private void letOut(Player player) {
        if (mayLeave()) {
            player.stopRiding();
        } else {
            player.sendOverlayMessage(Component.translatable(isFlying() ? "message.modern_warfare.vehicle.land_first" : "message.modern_warfare.vehicle.stop_first"));
        }
    }

    /** The pilot pulls the loop between their knees. The seat works at any height, also from the ground. */
    private void eject(Player player) {
        int seat = seatOf(player);
        if (!spec.ejects() || seat < 0 || !spec.seats().get(seat).drives()) {
            return;
        }
        pulled = true;
        player.stopRiding();
        pulled = false;
    }

    /** Whether it still flies under control, so that an air defence should go on shooting. */
    public boolean isWorthShootingDown() {
        return isFlying() && !damage.isBurning() && !damage.isWreck() && !damage.isLost(PartSpec.Kind.ROTOR)
                && !damage.isWingLost(true) && !damage.isWingLost(false);
    }

    private int warnedAt = -20;

    /** Tells the crew that something is after them. Call it every tick for as long as it is. */
    public void warn(Threat.Kind kind, Entity from, Vec3 velocity) {
        if (arms != null) {
            arms.threats().note(kind, from, velocity);
            return;
        }
        if (tickCount - warnedAt < 12) {
            return;
        }
        boolean any = false;
        for (Entity passenger : getPassengers()) {
            if (passenger instanceof ServerPlayer crew) {
                crew.sendOverlayMessage(Component.translatable("message.modern_warfare.vehicle.locked"));
                any = true;
            }
        }
        if (any) {
            warnedAt = tickCount;
            level().playSound(null, blockPosition(), ModernWarfareSounds.WARNING_LOCK, SoundSource.PLAYERS, 0.8f, 1.0f);
        }
    }

    /** Where a missile coming from there bursts. */
    public Vec3 besideHull(Vec3 from) {
        Vec3 middle = Conv.mc(body.state().toWorld(spec.balance()));
        Vec3 way = from.subtract(middle);
        return middle.add(way.lengthSqr() < 0.01 ? new Vec3(0, -BURSTS_AT, 0) : way.normalize().scale(BURSTS_AT));
    }

    /** The pieces of a missile that burst there. */
    public void pepper(ServerLevel level, Vec3 burst) {
        pepper(level, burst, PIECES, PIECE);
    }

    /** So many pieces of that strength come from there. */
    public void pepper(ServerLevel level, Vec3 burst, int pieces, double each) {
        com.conasg.modernwarfare.core.math.Vec3 from = body.state().toLocal(Conv.core(burst));
        hurt(level, () -> damage.shrapnel(from, pieces, each, new java.util.Random(level.getRandom().nextLong())));
    }

    /**
     * Tungsten balls from a burst there, for the vehicle and whoever sits behind its armour.
     *
     * @param crew   the chance of each ball that gets in to strike each of them
     * @param struck told how many strike whom
     */
    public void riddle(ServerLevel level, Vec3 burst, double crew, java.util.function.ObjIntConsumer<LivingEntity> struck) {
        java.util.Random luck = new java.util.Random(level.getRandom().nextLong());
        List<LivingEntity> inside = level.getEntitiesOfClass(LivingEntity.class, getBoundingBox(), one -> one.isAlive() && around(one) == this && isShutIn(one, burst));
        com.conasg.modernwarfare.core.math.Vec3 from = body.state().toLocal(Conv.core(burst));
        double[] through = {0};
        hurt(level, () -> through[0] = damage.pellets(from, luck));
        for (LivingEntity one : inside) {
            struck.accept(one, PelletStorm.roll(through[0] * crew, luck));
        }
    }

    /** One tick of a gun's fire from there, somewhere on the hull. */
    public void strafe(ServerLevel level, Vec3 from, double strength) {
        com.conasg.modernwarfare.core.math.Vec3 at = body.state().toLocal(Conv.core(from));
        hurt(level, () -> damage.shrapnel(at, 1, SKIN_TAKES + strength, new java.util.Random(level.getRandom().nextLong())));
    }

    /** One tick of a laser. */
    public void burn(ServerLevel level, Vec3 from, double strength) {
        strafe(level, from, strength * 4);
        hurt(level, () -> damage.scorch(strength));
    }

    /** Hit in the air so badly that nothing is left of it but a burning wreck, it falls on the way it was going. */
    private void comeDown() {
        falling = true;
        com.conasg.modernwarfare.core.math.Vec3 side = body.state().rotation().rotate(new com.conasg.modernwarfare.core.math.Vec3(1, 0, 0));
        spec.rotor().ifPresent(r -> push(Conv.mc(side.scale(spec.mass() * (random.nextBoolean() ? TUMBLES : -TUMBLES))), Conv.mc(body.state().toWorld(r.tail()))));
        if (spec.fan().isPresent()) {
            push(Conv.mc(side.scale(spec.mass() * TUMBLES)), Conv.mc(body.state().toWorld(new com.conasg.modernwarfare.core.math.Vec3(0, spec.bounds().maxY(), 0))));
        }
        spec.wing().ifPresent(w -> push(new Vec3(0, spec.mass() * TUMBLES, 0), Conv.mc(body.state().toWorld(
                new com.conasg.modernwarfare.core.math.Vec3(random.nextBoolean() ? spec.bounds().maxX() : spec.bounds().minX(), 0, 0)))));
    }

    /** It has reached the ground, and goes up. */
    private void hitTheGround(ServerLevel level) {
        falling = false;
        ruin(level);
    }

    private double crashLitres() {
        return remote != null ? SMALL_CRASH_LITRES : CRASH_LITRES;
    }

    private void turnEngines() {
        body.turnRotor(isRunning());
        if (damage.isWreck() && spec.wing().isPresent()) {
            body.setRotorSpeed(body.rotorSpeed() * 0.9); // nothing is left of it that could run on
        }
    }

    private void tickRotor(ServerLevel level) {
        if (!spec.flies()) {
            return;
        }
        boolean flying = isFlying();
        if (tickCount % REST_CHECK == 0) {
            entityData.set(DATA_ROTOR, (float) body.rotorSpeed());
        }
        boolean alone = !(driverSeat() instanceof Player);
        if (spec.wing().isPresent() && flying && tickCount % LANE_EVERY == 0 && tickCount - flownAt < ALONE_FOR && (alone || body.state().velocity().length() > LANE_SPEED)) {
            FlightChunkTickets.prepareLane(level, body.state().position(), body.state().velocity());
            if (alone) {
                FlightChunkTickets.keepDroneLoaded(this, LANE_KEPT);
            }
        }
        if (body.rotorSpeed() > BLADES_BITE && !damage.isWreck()) {
            spec.rotor().ifPresent(rotor -> chop(level, rotor));
        }
    }

    /** The blades cut leaves, break on anything harder, and hurt whoever they meet. */
    private void chop(ServerLevel level, RotorSpec rotor) {
        VehicleState s = body.state();
        ServerPlayer flying = driverSeat() instanceof ServerPlayer player ? player : null;
        Vec3 hub = Conv.mc(s.toWorld(rotor.hub()));
        double lean = Math.sqrt(Math.max(0, 1 - s.up().y() * s.up().y())) * rotor.radius() + 0.5;
        AABB swept = new AABB(hub, hub).inflate(rotor.radius(), lean, rotor.radius());
        Vec3 struck = null;
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(swept.getMinPosition()), BlockPos.containing(swept.getMaxPosition()))) {
            BlockState block = level.getBlockState(pos);
            if (block.isAir() || !rotor.mainReaches(s, Conv.core(Vec3.atCenterOf(pos)), 0.3)) {
                continue;
            }
            if (block.is(VehicleGround.FLATTENS)) {
                if (flying == null || (flying.mayBuild() && level.mayInteract(flying, pos))) {
                    level.destroyBlock(pos.immutable(), false, flying);
                }
            } else if (!block.getCollisionShape(level, pos).isEmpty()) {
                struck = Vec3.atCenterOf(pos);
            }
        }
        if (struck != null) {
            hurt(level, () -> damage.wear(PartSpec.Kind.ROTOR, BLADES_WEAR));
            level.sendParticles(ParticleTypes.CRIT, struck.x, struck.y, struck.z, 12, 0.4, 0.3, 0.4, 0.6);
            if (tickCount % 3 == 0) {
                level.playSound(null, struck.x, struck.y, struck.z, SoundEvents.ANVIL_LAND, SoundSource.NEUTRAL, 0.8f, 1.4f);
            }
        }
        Vec3 tail = Conv.mc(s.toWorld(rotor.tail()));
        for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, swept.minmax(new AABB(tail, tail).inflate(rotor.tailRadius())),
                e -> !e.isSpectator() && !e.isPassengerOfSameVehicle(this) && !holds(e))) {
            com.conasg.modernwarfare.core.math.Vec3 top = Conv.core(other.position().add(0, other.getBbHeight() * 0.8, 0));
            if (rotor.mainReaches(s, top, 0.3) || rotor.tailReaches(s, top, 0.3)) {
                other.hurtServer(level, new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(RUN_OVER), this, flying), BLADES_HURT);
            }
        }
    }

    // --- The ramp ------------------------------------------------------------------------------

    /** How far down the ramp is, from 0 to 1. */
    public double ramp(float partialTick) {
        return rampBefore + (ramp - rampBefore) * partialTick;
    }

    public boolean isRampDown() {
        return entityData.get(DATA_RAMP);
    }

    private void setRamp(boolean down) {
        if (spec.ramp().isEmpty() || isRampDown() == down) {
            return;
        }
        entityData.set(DATA_RAMP, down);
        Vec3 at = Conv.mc(body.state().toWorld(spec.ramp().orElseThrow().hinge()));
        level().playSound(null, at.x, at.y, at.z, down ? SoundEvents.IRON_DOOR_OPEN : SoundEvents.IRON_DOOR_CLOSE,
                SoundSource.NEUTRAL, 1.0f, 0.5f);
        level().playSound(null, at.x, at.y, at.z, down ? SoundEvents.PISTON_EXTEND : SoundEvents.PISTON_CONTRACT,
                SoundSource.NEUTRAL, 0.6f, 0.5f);
    }

    /** Somebody aboard wants the ramp the other way. */
    void workRamp(Player player) {
        if (!isRampDown() && !isOneRoom() && body.state().velocity().length() > RAMP_SPEED) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.vehicle.ramp_moving"));
        } else if (isRampDown() && hold.isRampTaken()) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.vehicle.ramp_taken"));
        } else if (!damage.isWreck()) {
            setRamp(!isRampDown());
        }
    }

    public void workRampForTesting(Player player) {
        workRamp(player);
    }

    /** Whether somebody here has more to do than ride along. Nobody does who has no seat, or whose seat this game has not heard of yet. */
    public boolean isCrew(int seat) {
        return seat >= 0 && (!isBehindRamp(seat) || (arms != null && arms.spec().doorOf(seat) >= 0));
    }

    /** Whether a seat is in the back, behind the ramp. */
    private boolean isBehindRamp(int seat) {
        return seat >= 0 && spec.ramp().isPresent() && spec.ramp().orElseThrow().leadsTo(spec.seats().get(seat));
    }

    /** Whether someone on foot has to stoop here, because they are in the back of a vehicle or about to be. */
    public static boolean isUnderLowRoof(Player player) {
        for (VehicleEntity vehicle : player.level().getEntitiesOfClass(VehicleEntity.class, player.getBoundingBox().inflate(1.0))) {
            RampSpec door = vehicle.spec.ramp().orElse(null);
            if (door != null && !player.getAbilities().flying && door.isLow(vehicle.body.state().toLocal(Conv.core(player.position())),
                    vehicle.isRampDown(), vehicle.level().isClientSide() ? 0 : vehicle.speed() * HEARD_LATE)) {
                return true;
            }
        }
        return false;
    }

    private double speed() {
        return body.state().velocity().length();
    }

    /** Whether somebody is on foot in the back, as far as the server knows. */
    private boolean isAboard(Entity other) {
        RampSpec door = spec.ramp().orElse(null);
        if (door == null) {
            return false;
        }
        OnFoot place = OnFoot.of(other);
        if (place != null) {
            return place.vehicle() == this;
        }
        boolean in = door.isIn(body.state().toLocal(Conv.core(other.position())), false, speed() * HEARD_LATE);
        if (level().isClientSide()) {
            return in; // it knows exactly where its own player is
        }
        if (in) {
            seenAboard.put(other.getId(), tickCount);
        }
        Integer seen = seenAboard.get(other.getId());
        if (seen != null && tickCount - seen > STILL_ABOARD) {
            seenAboard.remove(other.getId());
            return false;
        }
        return seen != null;
    }

    /**
     * Carries someone on foot along with the floor they stand on, and keeps them between the walls. See {@link OnFoot}.
     *
     * @return whether they are in the back
     */
    private boolean carryInside(Player player) {
        RampSpec door = spec.ramp().orElse(null);
        OnFoot place = OnFoot.of(player);
        if (place != null && place.vehicle() != this) {
            return false;
        }
        if (door == null || (damage.isWreck() && !isFlying())) {
            OnFoot.set(player, null);
            return false;
        }
        if (place == null && ((isFlying() && player.getId() == fellOut && tickCount - fellOutAt < FALLS_CLEAR) || hasJustSteppedOut(player))) {
            return false;
        }
        VehicleState now = body.state();
        com.conasg.modernwarfare.core.math.Vec3 feet = place == null ? null : place.stepped(player, before, FARTHEST_STEP);
        if (feet == null) {
            place = null;
            feet = gotUpAt != null && tickCount - gotUp <= JUST_UP ? gotUpAt : before.toLocal(Conv.core(player.position()));
            gotUpAt = null;
        }
        boolean onRamp = feet.z() < door.aisle().minZ() - player.getBbWidth() / 2 - 0.05;
        if (place != null && tickCount - handedOver < HANDS_OVER) {
            place.work().ignoreJolt();
        }
        com.conasg.modernwarfare.core.math.Vec3 wanted = place == null ? feet
                : place.work().move(before, now, feet, onRamp ? door.slope() : 0, player.getDeltaMovement().y > 0);
        wanted = hold.clear(wanted, place == null ? feet : place.feet(), player.getBbWidth() / 2, player.getBbHeight());
        RampSpec.Footing at = door.walk(wanted, player.getBbWidth() / 2, player.getBbHeight(), isRampDown(), place != null && place.isInside());
        if (at == null) {
            if (place != null) {
                letGo(player, feet, now);
                fellOut = player.getId();
                fellOutAt = tickCount;
            }
            return false;
        }
        double bump = 0;
        boolean floor = !at.inside() || at.feet().y() <= door.floorAt(at.feet()) + 1e-4 || hold.holdsUp(at.feet(), player.getBbWidth() / 2);
        if (place == null) {
            place = new OnFoot(this, at.feet(), true);
            OnFoot.set(player, place);
        } else {
            bump = place.work().meet(wanted, at.feet(), floor);
        }
        Vec3 to = Conv.mc(now.toWorld(at.feet()));
        player.setPos(to);
        turnWith(player, net.minecraft.util.Mth.wrapDegrees((float) (now.yawDegrees() - before.yawDegrees())));
        place.moved(at.feet(), at.inside(), player.getYRot() - (float) now.yawDegrees(), to, swaying);
        Vec3 v = player.getDeltaMovement();
        boolean ceiling = at.feet().y() < wanted.y() - 1e-6;
        if (!at.inside() || at.feet().y() <= door.floorAt(at.feet()) + 1e-4 || (v.y <= 0 && hold.holdsUp(at.feet(), player.getBbWidth() / 2))) {
            player.setDeltaMovement(v.x, Math.max(0, v.y), v.z);
            player.setOnGround(true);
            player.resetFallDistance();
        } else if (ceiling && v.y > 0) {
            player.setDeltaMovement(v.x, 0, v.z);
        }
        if (bump > HARD_BUMP) {
            player.playSound(SoundEvents.PLAYER_SMALL_FALL, (float) Math.min(1, bump / 4), 0.8f);
        }
        return at.inside();
    }

    /** They have gone out by the ramp, and go on for a while as fast as they were. */
    private void letGo(Player player, com.conasg.modernwarfare.core.math.Vec3 feet, VehicleState now) {
        OnFoot.set(player, null);
        Vec3 speed = Conv.mc(now.toWorld(feet).sub(before.toWorld(feet)));
        if (speed.length() > STEPS_OUT / 20) {
            player.setDeltaMovement(player.getDeltaMovement().add(speed));
        }
    }

    private static void turnWith(Player player, float turned) {
        player.setYRot(player.getYRot() + turned);
        player.yRotO += turned;
        player.yHeadRot += turned;
        player.yHeadRotO += turned;
        player.yBodyRot += turned;
        player.yBodyRotO += turned;
    }

    /** How much of their swaying the player wants to see, from 0 to 1. Set by their own game. */
    public static void setSwaying(double share) {
        swaying = share;
    }

    /** Puts everybody else who is on their feet in here where they are, now that it has moved. */
    private void carryOthers() {
        if (spec.ramp().isEmpty()) {
            return;
        }
        float turned = net.minecraft.util.Mth.wrapDegrees((float) (body.state().yawDegrees() - before.yawDegrees()));
        for (Player player : level().players()) {
            OnFoot place = OnFoot.of(player);
            if (place == null || place.vehicle() != this || player.isLocalPlayer() || (!level().isClientSide() && !place.isHeard())) {
                continue;
            }
            if (!level().isClientSide() && player.position().distanceTo(Conv.mc(before.toWorld(place.feet()))) > BOARDS_FROM + speed() * 0.5) {
                OnFoot.set(player, null); // put somewhere else
                continue;
            }
            place.follow(level().isClientSide() ? 0.6 : 1);
            player.getInterpolation().cancel();
            player.setPos(Conv.mc(body.state().toWorld(place.feet())));
            turnWith(player, turned);
            player.setYRot(place.yaw());
            player.yHeadRot = place.yaw();
            player.resetFallDistance();
        }
    }

    /** Somebody else's game says where in here they stand. @return whether that can be true */
    public boolean hear(Player player, com.conasg.modernwarfare.core.math.Vec3 feet, com.conasg.modernwarfare.core.math.Vec3 leaning, float turned, boolean inside) {
        RampSpec door = spec.ramp().orElse(null);
        if (door == null || player.isPassenger() || !Double.isFinite(feet.lengthSq() + leaning.lengthSq()) || !Float.isFinite(turned)
                || door.walk(feet.add(0, inside ? 0 : -0.02, 0), player.getBbWidth() / 2, 1.0, true) == null) {
            return false;
        }
        OnFoot place = OnFoot.of(player);
        if (place == null || place.vehicle() != this) {
            if (hasJustSteppedOut(player)) {
                return false; // sent before they went out by the crew's door
            }
            if (!level().isClientSide() && player.position().distanceTo(Conv.mc(body.state().toWorld(feet))) > BOARDS_FROM + speed() * 0.5) {
                return false;
            }
            place = new OnFoot(this, feet, false);
            OnFoot.set(player, place);
        }
        place.hear(feet, leaning.length() > 0.3 ? leaning.normalize().scale(0.3) : leaning, turned, inside);
        return true;
    }

    // --- Lamps, windows and smoke ---------------------------------------------------------------

    private int fitting(int which) {
        List<Integer> all = entityData.get(DATA_FITTINGS);
        return which < all.size() ? all.get(which) : 0;
    }

    private void fit(int lights, int open, int loaded) {
        entityData.set(DATA_FITTINGS, List.of(lights, open, loaded));
        damage.setOpenWindows(open);
    }

    public boolean isLit() {
        return fitting(LIGHTS) != 0 && !damage.isWreck();
    }

    public boolean isWindowOpen(int window) {
        return (fitting(WINDOWS) & 1 << window) != 0;
    }

    /** How far open a window is, from 0 to 1. */
    public double window(int window, float partialTick) {
        return windowsBefore[window] + (windows[window] - windowsBefore[window]) * partialTick;
    }

    public int smokeGrenades() {
        return Integer.bitCount(fitting(SMOKE));
    }

    /** An occupant works something from their seat. */
    public void work(Player player, VehiclePayloads.Control control) {
        int seat = seatOf(player);
        if (seat < 0 || !(level() instanceof ServerLevel level)) {
            return;
        }
        if (control == VehiclePayloads.Control.GET_OUT) {
            letOut(player);
            return;
        }
        if (control == VehiclePayloads.Control.EJECT) {
            eject(player);
            return;
        }
        if (damage.isWreck()) {
            return;
        }
        switch (control) {
            case GET_OUT, EJECT -> {
            } // above, as they work in a wreck too
            case HEADLIGHTS -> {
                if (spec.seats().get(seat).drives() && !spec.fittings().lamps().isEmpty()) {
                    fit(1 - fitting(LIGHTS), fitting(WINDOWS), fitting(SMOKE));
                    level.playSound(null, player.blockPosition(), SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, 0.4f,
                            isLit() ? 0.9f : 0.7f);
                }
            }
            case WINDOW -> workWindow(level, player, seat);
            case SMOKE -> fireSmoke(level, player, seat);
            case HORN -> {
                if (spec.seats().get(seat).drives() && level.getGameTime() - honked >= HONK_TICKS) {
                    honked = level.getGameTime();
                    Vec3 at = Conv.mc(body.state().toWorld(new com.conasg.modernwarfare.core.math.Vec3(0, 1, spec.hull().getFirst().maxZ())));
                    level.playSound(null, at.x, at.y, at.z, ModernWarfareSounds.TRUCK_HORN, SoundSource.NEUTRAL, 1.0f, 1.0f);
                }
            }
            case GEAR -> {
                if (spec.seats().get(seat).drives()) {
                    workGear(level, player);
                }
            }
            case RADAR -> {
                AirSensors sensors = sensors();
                if (sensors != null && (turret != null ? turret.hasSight(seat) : spec.seats().get(seat).drives())) {
                    if (sensors.toggle()) {
                        level.playSound(null, player.blockPosition(), SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, 0.4f, sensors.isOn() ? 1.1f : 0.8f);
                    } else {
                        player.sendOverlayMessage(Component.translatable(turret != null
                                ? "message.modern_warfare.turret.radar_needs_power" : "message.modern_warfare.plane.radar_needs_engine"));
                    }
                }
            }
            case TAKE_CONTROLS -> takeControls(player, seat);
            case RAMP -> workRamp(player);
            case LAY, CRANE, FIRE, JACKS -> workLauncher(level, player, control);
            case SHELLS, STOW -> {
                if (launcher != null) {
                    workLauncher(level, player, control);
                    return;
                }
                if (turret == null || !turret.hasSight(seat)) {
                    return;
                }
                if (!(control == VehiclePayloads.Control.SHELLS ? turret.changeShells() : turret.centre())) {
                    player.sendOverlayMessage(Component.translatable("message.modern_warfare.turret.in_use"));
                    return;
                }
                level.playSound(null, player.blockPosition(), SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, 0.4f, 0.8f);
            }
            case FLAK_MODE -> {
                if (turret == null || !turret.hasSight(seat)) {
                    return;
                }
                var mode = turret.cycleFlakMode();
                if (mode != null) {
                    level.playSound(null, player.blockPosition(), SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, 0.5f, 0.9f + mode.ordinal() * 0.15f);
                }
            }
            case FLAK_BURST -> {
                if (turret == null || !turret.hasSight(seat)) {
                    return;
                }
                var burst = turret.cycleFlakBurst();
                if (burst != null) {
                    level.playSound(null, player.blockPosition(), SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, 0.5f, 1.0f + burst.ordinal() * 0.1f);
                }
            }
            case FLAK_LOCK -> {
                if (turret == null || !turret.hasSight(seat) || !(player instanceof ServerPlayer serverPlayer)) {
                    return;
                }
                long locked = turret.lockOrCycle(serverPlayer);
                level.playSound(null, player.blockPosition(), SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, 0.5f, locked >= 0 ? 1.3f : 0.7f);
            }
        }
    }

    private void workLauncher(ServerLevel level, Player player, VehiclePayloads.Control control) {
        VehicleHowitzer howitzer = turret == null ? null : turret.howitzer();
        if ((launcher == null && howitzer == null) || !(player instanceof ServerPlayer gunner) || !isGunner(gunner)) {
            return;
        }
        level.playSound(null, player.blockPosition(), SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, 0.4f, 1.1f);
        if (launcher != null) {
            launcher.press(gunner, control);
        } else if (howitzer != null) {
            howitzer.press(gunner, control);
        }
    }

    private void workWindow(ServerLevel level, Player player, int seat) {
        List<Integer> seats = entityData.get(DATA_SEATS);
        com.conasg.modernwarfare.core.math.Vec3 eyes = body.state().toLocal(Conv.core(player.getEyePosition()));
        com.conasg.modernwarfare.core.math.Vec3 look = localWay(player.getLookAngle());
        if (turret != null && turret.spec().carries(seat)) {
            // The windows turn too, so work it out as if it faced forwards
            eyes = turret.spec().swing(eyes, -turret.turn());
            look = TurretSpec.turned(look, -turret.turn());
        }
        int window = WindowSpec.choose(spec, seat, eyes, look, s -> seats.get(s) != VehicleSeats.EMPTY);
        if (window < 0) {
            return;
        }
        fit(fitting(LIGHTS), fitting(WINDOWS) ^ 1 << window, fitting(SMOKE));
        WindowSpec which = spec.fittings().windows().get(window);
        Vec3 at = Conv.mc(body.state().toWorld(atSeat(seat, which.panes().getFirst().middle(), 1.0f)));
        boolean open = isWindowOpen(window);
        level.playSound(null, at.x, at.y, at.z, which.shutter()
                        ? open ? SoundEvents.IRON_TRAPDOOR_OPEN : SoundEvents.IRON_TRAPDOOR_CLOSE
                        : open ? SoundEvents.BARREL_OPEN : SoundEvents.BARREL_CLOSE,
                SoundSource.NEUTRAL, 0.5f, which.shutter() ? 0.8f : 1.5f);
    }

    private void loadDecoys(ServerLevel level, Player player, ItemStack held) {
        VehicleArms mine = Objects.requireNonNull(arms);
        int full = mine.spec().decoys();
        if (mine.store().decoys() == full) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.turret.full", held.getHoverName()));
            return;
        }
        mine.store().setDecoys(mine.store().decoys() + DECOYS_IN_BOX);
        shareArms();
        player.sendOverlayMessage(Component.translatable("message.modern_warfare.helicopter.decoys", mine.store().decoys(), full));
        held.consume(1, player);
        level.playSound(null, player.blockPosition(), SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.PLAYERS, 0.8f, 0.7f);
    }

    private void fireSmoke(ServerLevel level, Player player, int seat) {
        if (arms != null) {
            if (!isCrew(seat)) {
                return;
            }
            if (arms.throwDecoys()) {
                shareArms();
            } else if (arms.store().decoys() == 0) {
                player.sendOverlayMessage(Component.translatable("message.modern_warfare.helicopter.no_decoys"));
            }
            return;
        }
        SmokeSpec smoke = spec.fittings().smoke().orElse(null);
        if (smoke == null || isBehindRamp(seat)) {
            return;
        }
        int loaded = fitting(SMOKE);
        if (loaded == 0) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.vehicle.no_smoke"));
            return;
        }
        SmokeGrenadeEntity.Volley volley = new SmokeGrenadeEntity.Volley(smokeGrenades());
        for (int i = 0; i < smoke.tubes().size(); i++) {
            if ((loaded & 1 << i) == 0) {
                continue;
            }
            SmokeSpec.Tube tube = smoke.tubes().get(i);
            // On a vehicle with a turret, the tubes are on that
            Vec3 mouth = Conv.mc(body.state().toWorld(turret == null ? tube.mouth() : turret.spec().swing(tube.mouth(), turret.turn())));
            Vec3 way = Conv.mc(body.state().rotation().rotate(turret == null ? tube.way() : TurretSpec.turned(tube.way(), turret.turn())));
            SmokeGrenadeEntity.fire(level, mouth, way.scale(SMOKE_SPEED).add(getDeltaMovement()), volley);
            level.sendParticles(ParticleTypes.POOF, mouth.x, mouth.y, mouth.z, 4, 0.08, 0.08, 0.08, 0.03);
        }
        fit(fitting(LIGHTS), fitting(WINDOWS), 0);
        level.playSound(null, getX(), getY() + 2, getZ(), SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, SoundSource.NEUTRAL, 1.2f, 0.7f);
    }

    /** Somebody outside puts one in the next empty tube. */
    private void loadSmoke(ServerLevel level, Player player, ItemStack held) {
        int empty = spec.fittings().smoke().orElseThrow().full() & ~fitting(SMOKE);
        if (empty == 0) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.vehicle.smoke_full"));
            return;
        }
        fit(fitting(LIGHTS), fitting(WINDOWS), fitting(SMOKE) | Integer.lowestOneBit(empty));
        held.consume(1, player);
        level.playSound(null, player.blockPosition(), SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.PLAYERS, 0.8f, 0.7f);
        player.sendOverlayMessage(Component.translatable("message.modern_warfare.vehicle.smoke_loaded",
                smokeGrenades(), spec.fittings().smoke().orElseThrow().tubes().size()));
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
        joltPause = JOLT_PAUSE;
        stillTicks = 0;
        if (!level().isClientSide() && driverSeat() instanceof ServerPlayer player) {
            ServerPlayNetworking.send(player, new VehiclePayloads.Push(getId(), Conv.core(impulse),
                    body.state().toLocal(Conv.core(at))));
        } else {
            body.push(Conv.core(impulse), Conv.core(at));
        }
    }

    // --- Moving --------------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        LargeEntities.remember(this);
        if (hold.isTied()) {
            tickTied();
            return;
        }
        before = body.state();
        ramming.tick(before);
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
            passControls();
            holdHover();
            turnEngines();
            tickRotor(server);
            tickServer(server);
            hold.carry();
            carryOthers();
        } else {
            gearBefore = body.gear();
            turnEngines();
            bladesBefore = blades;
            blades += spec.rotor().map(r -> r.turns() * Math.PI / 10).orElse(remote != null || spec.wing().filter(w -> !w.isJet()).isPresent() ? FAN_TURNS : 0.0) * body.rotorSpeed();
            tickClient();
            hold.carry();
            carryOthers();
        }
    }

    /** Tied down in something bigger. That moves it, with {@link #follow}. */
    private void tickTied() {
        // The game has just set these to where it is now, which may be after its carrier has moved
        Vec3 was = Conv.mc(before.position());
        xo = xOld = was.x;
        yo = yOld = was.y;
        zo = zOld = was.z;
        if (level() instanceof ServerLevel level) {
            hold.check(level);
            wearOn(level);
            if (launcher != null) {
                launcher.remember();
                launcher.tick(level);
                shareLauncher();
            }
            if (turret != null) {
                turret.tick(level);
                shareTurret();
            }
            stillTicks = 0;
            return;
        }
        glide.clear();
        rolledBefore = rolled;
        swungBefore = swung;
        rampBefore = ramp;
        System.arraycopy(wheels, 0, wheelsBefore, 0, wheels.length);
        System.arraycopy(windows, 0, windowsBefore, 0, windows.length);
        if (launcher != null) {
            launcher.remember();
            launcher.rack().unpack(entityData.get(DATA_LAUNCHER));
        }
        if (turret != null) {
            turret.follow(entityData.get(DATA_TURRET));
        }
        if (driver == null) {
            return;
        }
        DriverInput input = driver.input(this);
        if (input != null) {
            VehicleState s = body.state();
            body.set(new VehicleState(s.position(), s.rotation(), s.velocity(), s.spin(), input.steer(), input.throttle()));
            driver.report(this);
        }
        Player self = driver.self();
        if (self != null && self.getVehicle() == this) {
            driver.moved(this, net.minecraft.util.Mth.wrapDegrees(body.state().yawDegrees() - before.yawDegrees()));
        }
    }

    /** Goes where its place in the hold has gone. */
    void follow(com.conasg.modernwarfare.core.vehicle.Hold.Place place, VehicleState from, VehicleState to) {
        VehicleState s = body.state();
        before = parkedAt(place.on(from, s.steer(), s.throttle()));
        body.set(parkedAt(place.on(to, s.steer(), s.throttle())));
        settle();
        Vec3 was = Conv.mc(before.position());
        xo = xOld = was.x;
        yo = yOld = was.y;
        zo = zOld = was.z;
        for (Entity passenger : getPassengers()) {
            positionRider(passenger);
        }
    }

    private static VehicleState parkedAt(VehicleState s) {
        return new VehicleState(s.position(), s.rotation(), com.conasg.modernwarfare.core.math.Vec3.ZERO, com.conasg.modernwarfare.core.math.Vec3.ZERO, s.steer(), s.throttle());
    }

    List<Integer> tied() {
        return entityData.get(DATA_TIED);
    }

    void setTied(List<Integer> where) {
        entityData.set(DATA_TIED, where);
    }

    public VehicleHold hold() {
        return hold;
    }

    /** Free again, to be moved by its driver or by itself. */
    void letLoose() {
        stillTicks = 0;
        joltPause = JOLT_PAUSE;
        shareRotation();
        tell(true);
    }

    VehicleState lastState() {
        return before;
    }

    public boolean isFalling() {
        return falling;
    }

    void destroy(ServerLevel level) {
        hurt(level, damage::finish);
    }

    /** Whoever sat where a vehicle stands now goes to another seat, or gets up. */
    void clearSeats() {
        for (Entity passenger : List.copyOf(getPassengers())) {
            int seat = seatOf(passenger);
            if (seat >= 0 && hold.blocks(seat)) {
                nextSeat(passenger);
                if (seatOf(passenger) == seat) {
                    passenger.stopRiding();
                }
            }
        }
    }

    private void tickServer(ServerLevel level) {
        struck = null;
        joltPause = Math.max(0, joltPause - 1);
        hold.look(level);
        if (hold.isTied()) {
            return;
        }
        wearOn(level);
        useFuel(level);
        throwClear();
        if (falling && (!isFlying() || isInWater())) {
            hitTheGround(level);
        }
        if (isRampDown() && !isOneRoom() && body.state().velocity().length() > RAMP_SPEED) {
            setRamp(false);
        }
        if (launcher != null) {
            launcher.remember();
            launcher.tick(level);
            shareLauncher();
        }
        if (turret != null) {
            turret.tick(level);
            shareTurret();
        }
        if (arms != null) {
            arms.tick(level);
            shareArms();
        }
        if (driverSeat() instanceof ServerPlayer) {
            flownAt = tickCount;
            abandoned = false;
            stillTicks = 0;
            if (tickCount % 20 == 0) {
                shareRotation();
            }
            return; // moved by driveTo
        }
        if (remote != null && !damage.isWreck()) {
            remote.tick(level);
            entityData.set(DATA_AWAY, remote.isAway());
            if (remote.isAway()) {
                stillTicks = 0;
            } else if (remote instanceof SurveyDrone survey && survey.wheel(level, body)) {
                stillTicks = 0;
                settle();
                shareRotation();
                tell(false);
                return;
            }
        }
        if (stillTicks >= TICKS_TO_REST && neighbours.isAnyMovingClose()) {
            stillTicks = 0;
        }
        if (stillTicks >= TICKS_TO_REST) {
            if (tickCount % REST_CHECK == 0) {
                Ground ground = VehicleGround.around(level, spec, body.state(), ramming);
                if (ground != null && restsOn(ground) != restingOn) {
                    stillTicks = 0;
                }
            }
            return;
        }
        Ground ground = VehicleGround.around(level, spec, body.state(), ramming);
        if (ground == null) {
            return;
        }
        neighbours.tick(body, damage.isWreck() ? ABANDONED : unmanned(), ground);
        minds(level);
        ramming.feel(level, body);
        settle();
        crash(level, before, body.state());
        if (abandoned && !damage.isWreck() && (!isFlying() || isInWater())) {
            hurt(level, damage::finish);
        }
        abandoned = abandoned && isFlying();
        sweep(level, null);
        VehicleState s = body.state();
        spill(level, s);
        boolean still = s.velocity().length() < STILL && s.spin().length() < STILL && !isHoldingHover();
        stillTicks = still ? stillTicks + 1 : 0;
        if (stillTicks >= TICKS_TO_REST) {
            restingOn = restsOn(ground);
            body.set(VehicleState.parked(s.position(), s.rotation()));
            shareRotation();
        }
        tell(false);
    }

    /** Stands for the ground under it, and for a boat the water too, to tell when that has changed. */
    private int restsOn(Ground ground) {
        return spec.boat().isEmpty() ? ground.boxes().hashCode() : 31 * ground.boxes().hashCode() + Double.hashCode(ground.surface().at(getX(), getZ()));
    }

    /** What it does with nobody at the controls. A plane whose pilot has just got out goes over slowly, and down. */
    private DriverInput unmanned() {
        if (remote != null) {
            return remote.fly((ServerLevel) level(), body.state(), body.wheelsDown() > 0);
        }
        if (isHoldingHover()) {
            flownAt = tickCount;
            return autopilot == null ? DriverInput.NONE : autopilot.fly(body.state());
        }
        if (spec.wing().isEmpty() || !isFlying() || tickCount - flownAt > ALONE_FOR) {
            return DriverInput.PARKED;
        }
        com.conasg.modernwarfare.core.math.Vec3 way = body.state().velocity();
        abandoned = true;
        double level = Math.max(1, way.horizontalLength());
        double drop = -Math.min(STEEPEST, (tickCount - flownAt) * NOSES_OVER);
        return DriverInput.flying(body.state().throttle() > 0.05 ? -1 : 0, 0, false, new com.conasg.modernwarfare.core.math.Vec3(way.x() / level, drop, way.z() / level).normalize());
    }

    /** How hard its last tick pressed on those aboard, along its own up. */
    private double pull() {
        return body.state().velocity().sub(before.velocity()).scale(20).add(0, VehicleBody.GRAVITY, 0).dot(body.state().up()) / VehicleBody.GRAVITY;
    }

    private void tickClient() {
        System.arraycopy(wheels, 0, wheelsBefore, 0, wheels.length);
        rolledBefore = rolled;
        swungBefore = swung;
        rampBefore = ramp;
        airbrakesBefore = airbrakes;
        boolean slowing = spec.wing().isPresent() && body.state().throttle() < 0 && body.state().velocity().length() > 6;
        airbrakes = Math.clamp(airbrakes + (slowing ? 0.12 : -0.12), 0.0, 1.0);
        for (int i = 0; i < windows.length; i++) {
            windowsBefore[i] = windows[i];
            double by = 0.05 / WindowSpec.SECONDS;
            windows[i] = Math.clamp(windows[i] + (isWindowOpen(i) ? by : -by), 0.0, 1.0);
        }
        double step = spec.ramp().map(r -> 0.05 / r.seconds()).orElse(0.0);
        ramp = Math.clamp(ramp + (isRampDown() ? step : -step), 0.0, 1.0);
        if (launcher != null) {
            launcher.remember();
            launcher.rack().unpack(entityData.get(DATA_LAUNCHER));
        }
        Entity atControls = driverSeat();
        if (atControls != flewLast) {
            flewLast = atControls;
            handedOver = tickCount;
        }
        DriverInput input = driver == null ? null : driver.input(this);
        Ground ground = VehicleGround.around(level(), spec, body.state(), ramming);
        if (input != null) {
            glide.clear();
            if (ground != null && spec.boat().isPresent()) {
                // With nobody at the wheel the water is still, or a boat could never come to rest
                ground = ground.with(ground.surface().rough(level().getGameTime() * 0.05, VehicleGround.roughness(level(), blockPosition())));
            }
            if (ground != null) {
                neighbours.tick(body, input, ground);
                ramming.feel(level(), body);
            }
        } else if (!glide.isIdle()) {
            body.set(glide.tick(body.state()));
        }
        settle();
        pressed += (pull() - pressed) * 0.4;
        if (ground != null) {
            double[] now = new double[wheels.length];
            VehicleBody.restWheels(spec, body.state(), ground, damage.flatWheels(), now);
            for (int i = 0; i < now.length; i++) {
                wheels[i] += (now[i] - wheels[i]) * 0.7;
            }
            for (int i = 0; i < jackDrops.length; i++) {
                jackDrops[i] = spec.launcher().orElseThrow().jackDrop(i, body.state(), ground);
            }
        }
        if (turret != null) {
            turret.follow(entityData.get(DATA_TURRET));
        }
        if (arms != null) {
            arms.follow(entityData.get(DATA_ARMS));
        }
        rolled += body.state().forwardSpeed() * 0.05;
        swung += Math.toRadians(net.minecraft.util.Mth.wrapDegrees(body.state().yawDegrees() - before.yawDegrees()));
        if (driver != null) {
            if (input != null) {
                driver.report(this);
            }
            driver.moved(this, net.minecraft.util.Mth.wrapDegrees(
                    body.state().yawDegrees() - before.yawDegrees()));
        }
    }

    /** Without this it would be drawn in the middle of the world until its first tick. */
    @Override
    public void recreateFromPacket(ClientboundAddEntityPacket packet) {
        super.recreateFromPacket(packet);
        VehicleState s = body.state();
        body.set(new VehicleState(Conv.core(position()), s.rotation(), s.velocity(), s.spin(), s.steer(), s.throttle()));
        before = body.state();
    }

    /** The server's word on where this is. */
    public void receive(VehicleState state, boolean jump) {
        if (jump) {
            glide.clear();
            body.set(state);
            before = body.state();
            settle();
        } else {
            glide.add(state);
        }
    }

    /** A driver says where they have got to. */
    public void driveTo(ServerPlayer player, VehicleState next) {
        if (driverSeat() != player || !(level() instanceof ServerLevel level)) {
            return;
        }
        if (hold.isTied()) {
            if (next.isFinite()) {
                hold.pull(level, next);
            }
            return;
        }
        if (!next.isFinite() || next.position().distance(body.state().position()) > FURTHEST_REPORT
                || next.velocity().horizontalLength() > spec.engine().topSpeed() * 3) {
            ServerPlayNetworking.send(player, new VehiclePayloads.Move(getId(), body.state(), true));
            return;
        }
        VehicleState last = body.state();
        body.set(next);
        settle();
        minds(level);
        crash(level, last, next);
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

    /** Their game only knows where it is. Without this, a pilot who comes back to a flying plane would find it standing still. */
    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        ServerPlayNetworking.send(player, new VehiclePayloads.Move(getId(), body.state(), true));
    }

    /** For players who start watching later. */
    private void shareRotation() {
        Quat q = body.state().rotation();
        entityData.set(DATA_ROTATION, new Quaternionf((float) q.x(), (float) q.y(), (float) q.z(), (float) q.w()));
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> data) {
        super.onSyncedDataUpdated(data);
        if (DATA_DAMAGE.equals(data) && level().isClientSide() && damage != null) {
            damage.unpack(entityData.get(DATA_DAMAGE));
            handle();
        }
        if (DATA_ROTOR.equals(data) && level().isClientSide() && body != null
                && Math.abs(entityData.get(DATA_ROTOR) - body.rotorSpeed()) > 0.2) {
            body.setRotorSpeed(entityData.get(DATA_ROTOR));
        }
        if (DATA_GEAR.equals(data) && level().isClientSide() && body != null) {
            if (tickCount == 0) {
                body.setGear(wantsWheels());
                gearBefore = body.gear();
            } else {
                body.wantWheels(wantsWheels());
            }
        }
        if (DATA_FITTINGS.equals(data) && level().isClientSide() && damage != null) {
            damage.setOpenWindows(fitting(WINDOWS));
        }
        if (DATA_FUEL.equals(data) && level().isClientSide() && fuel != null) {
            fuel.set(entityData.get(DATA_FUEL) / 10.0);
            damage.setFuel(fuel.share());
            handle();
        }
        if (DATA_ROTATION.equals(data) && level().isClientSide() && body != null && glide.isIdle()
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

    /** Whether all the land under it has been made. The game would wait for the rest, and everybody with it. */
    private static boolean isLandReady(ServerLevel level, AABB box) {
        for (int x = net.minecraft.util.Mth.floor(box.minX) >> 4; x <= net.minecraft.util.Mth.floor(box.maxX) >> 4; x++) {
            for (int z = net.minecraft.util.Mth.floor(box.minZ) >> 4; z <= net.minecraft.util.Mth.floor(box.maxZ) >> 4; z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Breaks fences, flattens branches and tall grass, and shoves whoever is standing there. */
    private void sweep(ServerLevel level, @Nullable ServerPlayer driving) {
        VehicleState s = body.state();
        double speed = s.velocity().length();
        boolean felling = VehicleGround.isFelling(spec, s);
        if (speed > TEARING_SPEED || felling) {
            AABB box = getBoundingBox();
            if (!isLandReady(level, box)) {
                return;
            }
            BlockPos broken = null;
            boolean wall = false;
            for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.getMinPosition()),
                    BlockPos.containing(box.getMaxPosition()))) {
                BlockState block = level.getBlockState(pos);
                if (block.is(ModernWarfareRegistries.BARBED_WIRE)) {
                    wire(level, pos, block);
                    continue;
                }
                boolean flattened = block.is(VehicleGround.FLATTENS);
                boolean log = felling && block.is(BlockTags.LOGS) && Trees.isTree(level, pos);
                Barrier barrier = log ? null : ramming.gives(level, pos, block, s);
                boolean gives = flattened || log || barrier != null
                        || (speed > VehicleGround.BREAKING_SPEED && block.is(VehicleGround.BREAKS));
                if (gives
                        && ramming.touches(s, pos)
                        && (driving == null || (driving.mayBuild() && level.mayInteract(driving, pos)))) {
                    if (log) {
                        FallingTreeEntity.fell(level, pos.immutable(), heading(s), speed);
                    } else {
                        broken = barrier != null ? pos.immutable() : broken;
                        wall |= barrier == Barrier.WALL;
                        // What a tank goes through is rubble, but whatever was kept in there is not lost
                        boolean whole = barrier != null ? block.hasBlockEntity() : !flattened;
                        if (barrier != null) {
                            dust(level, pos, block, barrier);
                        }
                        level.destroyBlock(pos.immutable(), whole, driving);
                    }
                }
            }
            if (broken != null) {
                rubble(level, broken, wall);
            }
        }
        for (Entity other : level.getEntities(this, getBoundingBox().inflate(0.5),
                e -> !e.isSpectator() && !e.isPassengerOfSameVehicle(this) && !(e instanceof VehicleEntity))) {
            shove(level, other, driving);
        }
    }

    /** Going through a wall slows it as suddenly as a crash, but does it no harm. In the air a tree excuses nothing. */
    private void minds(ServerLevel level) {
        if (!isFlying() && ramming.isBusy(level, body.state())) {
            joltPause = Math.max(joltPause, RAMMING_PAUSE);
        }
    }

    private static void dust(ServerLevel level, BlockPos at, BlockState block, Barrier barrier) {
        level.sendParticles(new BlockParticleOption(ParticleTypes.DUST_PILLAR, block), at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5,
                barrier == Barrier.WALL ? 14 : 5, 0.4, 0.4, 0.4, 0.06);
    }

    /** The noise of breaking through. */
    private void rubble(ServerLevel level, BlockPos at, boolean wall) {
        level.playSound(null, at, wall ? SoundEvents.MACE_SMASH_GROUND_HEAVY : SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.BLOCKS,
                wall ? 1.6f : 0.9f, wall ? 0.7f : 0.65f);
    }

    /** It rolls barbed wire flat, and may lose a tyre to it. */
    private void wire(ServerLevel level, BlockPos pos, BlockState block) {
        Vec3 middle = Vec3.atBottomCenterOf(pos);
        int wheel = BarbedWire.bursts(spec, body.state(), Conv.core(middle), damage.flatWheels());
        if (wheel >= 0) {
            mined(level, wheel, false);
            level.playSound(null, pos, SoundEvents.PLAYER_ATTACK_NODAMAGE, getSoundSource(), 1.2f, 0.6f);
        }
        if (wheel >= 0 || Tread.over(spec, body.state(), Conv.core(middle), 0.5, 0.05) >= 0
                || HullShape.touches(spec, body.state(), Conv.core(middle), 0.45, 0.8)) {
            BarbedWireBlock.rollFlat(level, pos.immutable(), block);
        }
    }

    /** The way it is going over the ground, or trying to. */
    private static Vec3 heading(VehicleState s) {
        com.conasg.modernwarfare.core.math.Vec3 way = s.velocity().horizontalLength() > STILL ? s.velocity()
                : s.rotation().rotate(new com.conasg.modernwarfare.core.math.Vec3(0, 0, s.throttle() < 0 ? -1 : 1));
        return Conv.mc(way.horizontalUnit());
    }

    private void shove(ServerLevel level, Entity other, @Nullable ServerPlayer driving) {
        if (Ragdolls.is(other) || (other instanceof Player && isAboard(other)) || (other == ejected && tickCount - ejectedAt < CLEAR_TICKS)) {
            return;
        }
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
            boolean hurt = living.hurtServer(level, source, (float) ((closing - HURTING_SPEED) * 1.1));
            if (living instanceof ServerPlayer hit && Ragdolls.knock(hit, new Vec3(velocity.x * 0.55, 1.2 + closing * 0.16, velocity.z * 0.55), 0.5)) {
                Ragdolls.spare(hit); // from here on the hull itself throws them
            } else if (hurt) {
                living.push(velocity.x * 0.055, 0.32, velocity.z * 0.055);
            }
        }
        if (!(other instanceof Player)) {
            carry(other, out);
        }
        if (other instanceof DroneEntity drone && closing > 0) {
            drone.combat().struck(closing);
        }
    }

    private com.conasg.modernwarfare.core.math.Vec3 clearing(Entity other) {
        return HullShape.clear(spec, body.state(), Conv.core(other.position()), other.getBbWidth() / 2, other.getBbHeight());
    }

    /** Keeps something out of the bodywork, or lets it stand on top. A player does this in their own game. */
    public void keepOut(Entity other) {
        if (Ragdolls.is(other) || (other instanceof Player player && carryInside(player))) {
            return;
        }
        if (isRampDown() && spec.ramp().filter(r -> r.isOver(body.state().toLocal(Conv.core(other.position())))).isPresent()) {
            return;
        }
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

    // --- Being hurt and mended ------------------------------------------------------------------

    /** Fire, and whatever burns around it. */
    private void wearOn(ServerLevel level) {
        if (tickCount % 20 == 0 && !damage.isWreck() && level.getBlockStates(getBoundingBox().inflate(0.1))
                .anyMatch(block -> block.is(BlockTags.FIRE))) {
            hurt(level, () -> damage.scorch(1.5));
        }
        if (!damage.isBurning()) {
            return;
        }
        // A boat burns above the water. Only going down puts it out
        boolean doused = spec.boat().isEmpty() ? isInWater() : level.getFluidState(BlockPos.containing(getX(), getY() + spec.balance().y() + 0.5, getZ())).is(FluidTags.WATER);
        hurt(level, () -> damage.tick(doused));
        if (tickCount % 20 == 0) {
            for (Entity occupant : getPassengers()) {
                occupant.hurtServer(level, level.damageSources().inFire(), 1.0f);
            }
        }
    }

    /** Does something that may damage it, and then everything that follows from that. */
    private void hurt(ServerLevel level, Runnable what) {
        boolean wasWreck = damage.isWreck();
        boolean[] was = new boolean[spec.parts().size()];
        for (int i = 0; i < was.length; i++) {
            was[i] = damage.isBroken(i);
        }
        what.run();
        for (int i = 0; i < was.length; i++) {
            if (!was[i] && damage.isBroken(i)) {
                stillTicks = 0;
                breakSound(level, spec.parts().get(i));
            }
        }
        shareDamage();
        if (!wasWreck && damage.isWreck()) {
            if (remote != null) {
                remote.lost(level);
            }
            if (isFlying()) {
                comeDown();
            } else {
                ruin(level);
            }
        }
    }

    private void shareDamage() {
        entityData.set(DATA_DAMAGE, damage.packed());
        handle();
    }

    void handle() {
        body.handle(enginePower(), damage.flatWheels());
        body.loseRotors(damage.isWreck() || damage.isLost(PartSpec.Kind.ROTOR), damage.isWreck() || damage.isLost(PartSpec.Kind.TAIL_ROTOR));
        body.hole(damage.isTubeLost(true), damage.isTubeLost(false), damage.isWreck());
        body.loseFan(damage.isWreck() || damage.isLost(PartSpec.Kind.ROTOR), damage.isWreck() || damage.isWingLost(true), damage.isWreck() || damage.isWingLost(false));
        body.pullUnevenly(damage.lopsided());
        body.loseWings(damage.isWreck() || damage.isWingLost(true), damage.isWreck() || damage.isWingLost(false));
    }

    // --- Fuel ----------------------------------------------------------------------------------

    private void useFuel(ServerLevel level) {
        if (damage.isWreck()) {
            return;
        }
        if (!ModernWarfareConfig.vehiclesNeedFuel()) {
            fuel.set(spec.fuel().litres());
            shareFuel();
            return;
        }
        double before = fuel.share();
        if (damage.isLeaking()) {
            fuel.leak();
        }
        if (isRunning()) {
            fuel.burn(body.state().forwardSpeed(), body.state().throttle());
        }
        if (fuel.share() == before) {
            return;
        }
        shareFuel();
        if (fuel.isEmpty()) {
            level.playSound(null, getX(), getY() + 1, getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 0.5f, 0.5f);
            tellDriver("message.modern_warfare.vehicle.out_of_fuel");
        } else if (before > FuelTank.LOW && fuel.share() <= FuelTank.LOW) {
            tellDriver("message.modern_warfare.vehicle.low_fuel");
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        if (reason.shouldDestroy() && !level().isClientSide()) {
            hold.letGo();
        }
        if (remote != null && reason.shouldDestroy() && level() instanceof ServerLevel server) {
            remote.lost(server);
        }
        super.remove(reason);
    }

    /** Litres that somebody else has let run into its tank. */
    public void takeFuel(double litres) {
        fuel.set(fuel.litres() + litres);
        shareFuel();
    }

    private void tellDriver(String message) {
        if (driverSeat() instanceof Player player) {
            player.sendOverlayMessage(Component.translatable(message));
        }
    }

    private void shareFuel() {
        entityData.set(DATA_FUEL, (int) Math.ceil(fuel.litres() * 10));
        damage.setFuel(fuel.share());
        body.handle(enginePower(), damage.flatWheels());
    }

    public void fillUp() {
        fuel.set(spec.fuel().litres());
        shareFuel();
        fit(fitting(LIGHTS), fitting(WINDOWS), spec.fittings().smoke().map(SmokeSpec::full).orElse(0));
        for (ShellKind kind : ShellKind.values()) {
            setRounds(kind, room(kind));
        }
        if (arms != null) {
            arms.store().setDecoys(arms.spec().decoys());
            shareArms();
        }
    }

    /** Pours from a jerrycan into the tank, or the other way for someone sneaking. */
    private void refuel(ServerLevel level, Player player, ItemStack can) {
        boolean out = player.isSecondaryUseActive();
        if (damage.isBurning()) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.vehicle.burning"));
            return;
        }
        if (!out && damage.isHoled()) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.vehicle.holed_tank"));
            return;
        }
        if (!out && JerrycanItem.litres(can) == 0) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.vehicle.empty_can"));
            return;
        }
        int moved;
        if (out) {
            moved = fuel.draw(Math.min(POUR, JerrycanItem.space(can)));
            JerrycanItem.setLitres(can, JerrycanItem.litres(can) + moved);
        } else {
            moved = Math.min(Math.min(POUR, JerrycanItem.litres(can)), fuel.space());
            fuel.fill(moved);
            if (!player.hasInfiniteMaterials()) {
                JerrycanItem.setLitres(can, JerrycanItem.litres(can) - moved);
            }
        }
        if (moved > 0) {
            shareFuel();
            stillTicks = 0;
            JerrycanItem.gurgle(level, player.blockPosition());
        }
        player.sendOverlayMessage(JerrycanItem.level(getName(), (int) Math.round(fuel.litres()), (int) spec.fuel().litres()));
    }

    private void breakSound(ServerLevel level, PartSpec part) {
        Vec3 at = Conv.mc(body.state().toWorld(part.box().middle()));
        SoundEvent sound = switch (part.kind()) {
            case WINDOW -> SoundEvents.GLASS_BREAK;
            case WHEEL, TUBE -> SoundEvents.FIREWORK_ROCKET_LARGE_BLAST;
            case ENGINE, FUEL_TANK, LAUNCHER, TRACK, TURRET, ROTOR, TAIL_ROTOR, WING -> SoundEvents.ITEM_BREAK.value();
        };
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.NEUTRAL, 1.0f,
                part.kind() == PartSpec.Kind.WINDOW ? 0.8f : 0.6f);
    }

    /** The fuel goes up. It throws everybody out, and nobody lives through that. */
    private void ruin(ServerLevel level) {
        stillTicks = 0;
        hold.ruin(level);
        for (Entity occupant : List.copyOf(getPassengers())) {
            occupant.stopRiding();
            if (occupant instanceof ServerPlayer thrown) {
                Ragdolls.throwFrom(this, thrown);
            }
            occupant.hurtServer(level, level.damageSources().explosion(this, null), 1000);
            occupant.igniteForSeconds(4.0f);
        }
        double litres = fuel.litres() + cargo.diesel();
        if (spec.flies()) {
            litres = Math.max(crashLitres(), litres);
        }
        fuel.set(0);
        shareFuel();
        cargo.unloadAll(); // lost with it
        shareCargo();
        Vec3 middle = getBoundingBox().getCenter();
        if (spec.flies()) {
            Vec3 at = struck == null ? new Vec3(middle.x, getBoundingBox().minY + 0.5, middle.z) : Conv.mc(struck.at());
            double speed = struck == null ? Math.max(0, -body.state().velocity().y()) : struck.whole();
            spilling = true;
            ImpactEffects.crashSite(level, at, CrashSite.of(spec.mass(), isInWater() ? 0 : speed, litres));
        } else {
            OverpressureBridge.burnFuel(level, middle.x, middle.y, middle.z, litres);
        }
        double shells = 0;
        for (ShellKind kind : ShellKind.values()) {
            shells += rounds(kind) * kind.cooksOff();
            setRounds(kind, 0);
        }
        if (shells > 0) {
            OverpressureBridge.cookOffRockets(level, middle.x, middle.y, middle.z, (int) shells);
        }
        if (launcher != null) {
            int rockets = (launcher.rack().pod() == null ? 1 : launcher.rack().pod().cooksOff()) * launcher.rack().rockets();
            launcher.rack().stopCrane();
            launcher.rack().setPod(null, 0);
            for (int i = 0; i < launcher.rack().spec().tubes().size(); i++) {
                launcher.rack().setLoaded(i, false);
            }
            if (rockets > 0) {
                Vec3 rack = Conv.mc(body.state().toWorld(launcher.rack().spec().turntable()));
                OverpressureBridge.cookOffRockets(level, rack.x, rack.y + 0.5, rack.z, rockets);
            }
        }
    }

    /** Leaves fire behind it until it lies still. */
    private void spill(ServerLevel level, VehicleState s) {
        if (!spilling) {
            return;
        }
        if (isInWater() || s.velocity().length() < SPILLS) {
            spilling = false;
        } else if (tickCount % 2 == 0) { // when it bounces, the fuel falls to the ground below
            double wide = Math.min(3.5, (spec.bounds().maxZ() - spec.bounds().minZ()) * 0.12);
            Vec3 at = Conv.mc(s.toWorld(spec.balance()));
            ImpactEffects.spillFire(level, new Vec3(at.x, getBoundingBox().minY + 0.5, at.z), wide);
        }
    }

    /** What an aircraft has run into since then. */
    @Nullable
    private Impact.Strike strike(ServerLevel level, VehicleState was) {
        if (!spec.flies() || spec.fan().isPresent() || was.velocity().length() < STRIKES || VehicleGround.isHighUp(level, spec, was)) {
            return null;
        }
        Ground ground = VehicleGround.around(level, spec, was, ramming);
        return ground == null ? null : body.meets(was, ground);
    }

    /** Compares two states a tick apart: only hitting something changes speed that quickly. */
    private void crash(ServerLevel level, VehicleState was, VehicleState now) {
        boolean splash = spec.flies() && isInWater() && !wet;
        wet = isInWater();
        Impact.Strike hit = wet ? null : strike(level, was);
        struck = hit;
        boolean fatal = hit != null && !damage.isWreck() && Impact.isFatal(spec, hit, was);
        if (falling && hit != null) {
            hitTheGround(level);
            return;
        }
        if (joltPause > 0 && !fatal) {
            return;
        }
        com.conasg.modernwarfare.core.math.Vec3 slowed = now.velocity().sub(was.velocity());
        // Water takes the worst out of it, down to the bottom
        com.conasg.modernwarfare.core.math.Vec3 change =
                now.rotation().inverse().rotate((wet ? slowed : Impact.felt(spec, was.velocity(), slowed)).sub(
                        splash ? was.velocity().scale(WATER_HITS) : com.conasg.modernwarfare.core.math.Vec3.ZERO));
        List<Entity> crew = List.copyOf(getPassengers()); // a wreck throws them out
        double[] hard = new double[1];
        com.conasg.modernwarfare.core.math.Vec3 stop = hit != null && fatal ? now.rotation().inverse().rotate(hit.stop()) : change;
        hurt(level, () -> hard[0] = damage.jolt(stop.length() > change.length() ? stop : change, neighbours.isAnyClose()));
        if (hard[0] <= 0) {
            return;
        }
        if (spec.flies()) {
            if (!damage.isWreck() && (fatal || Impact.smashes(spec, hard[0], wet) || damage.isBurning())) {
                hurt(level, damage::finish);
            }
            if (falling) {
                hitTheGround(level);
            }
        }
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.ANVIL_LAND, SoundSource.NEUTRAL,
                (float) Math.min(1.0, 0.25 + hard[0] * 0.05), 0.55f);
        if (hard[0] > CREW_HURT_BY) {
            for (Entity occupant : crew) {
                occupant.hurtServer(level, level.damageSources().flyIntoWall(), (float) ((hard[0] - CREW_HURT_BY) * 0.8));
            }
        }
    }

    @Override
    public void receiveBlast(ServerLevel level, BlastSpec blast, double openness) {
        if (openness <= 0) {
            return;
        }
        VehicleState s = body.state();
        com.conasg.modernwarfare.core.math.Vec3 origin = new com.conasg.modernwarfare.core.math.Vec3(
                blast.origin().x(), blast.origin().y(), blast.origin().z());
        com.conasg.modernwarfare.core.math.Vec3 local = s.toLocal(origin);
        com.conasg.modernwarfare.core.math.Vec3 middle = s.toWorld(spec.balance());
        com.conasg.modernwarfare.core.math.Vec3 away = middle.sub(origin);
        double reach = Math.max(0.3, spec.bounds().distance(local));
        double speed = Math.min(MOST_SHOVE, BlastPhysics.specificImpulseKPaMs(blast, reach) * openness
                * SIDE_AREA * SHOVE / spec.mass());
        if (speed > 0.05 && away.length() > 0.01) {
            // Caught on the near side, so it rocks as well as moving.
            com.conasg.modernwarfare.core.math.Vec3 at = middle.sub(away.scale(Math.min(0.8 / away.length(), 1)));
            push(Conv.mc(away.scale(spec.mass() * speed / away.length())), Conv.mc(at));
        }
        if (!spec.fittings().armoured() || tickCount - jetTick > JET_TICKS) {
            hurt(level, () -> damage.blast(local, d -> BlastPhysics.peakOverpressureKPa(blast, d) * openness));
        }
    }

    @Override
    public void receiveFire(ServerLevel level, Vec3 at) {
        com.conasg.modernwarfare.core.math.Vec3 there = body.state().toLocal(Conv.core(at));
        if (spec.bounds().distance(there) < THERMITE_REACH) {
            hurt(level, () -> damage.scorch(THERMITE));
        }
    }

    @Override
    public double exposure(Entity rider, BlastSpec blast) {
        return damage.isWreck() ? 1 : Shelter.blastShare(spec, openings(), body.state().toLocal(new com.conasg.modernwarfare.core.math.Vec3(
                blast.origin().x(), blast.origin().y(), blast.origin().z())), head(rider));
    }

    @Override
    public boolean holds(Entity other) {
        return other.getVehicle() == this || (other instanceof Player && !other.isPassenger() && isAboard(other));
    }

    private List<Opening> openings() {
        return Shelter.openings(spec, damage, fitting(WINDOWS), isRampDown());
    }

    /** Where the head of somebody in here is, in the vehicle's space. On foot they stoop. */
    private com.conasg.modernwarfare.core.math.Vec3 head(Entity other) {
        int seat = seatOf(other);
        return seat >= 0 ? atSeat(seat, spec.seats().get(seat).eyes(), 1.0f) : body.state().toLocal(Conv.core(other.position().add(0, STOOPING, 0)));
    }

    /**
     * How much of a hit gets to somebody who may be in a vehicle. What the vehicle stops, it takes itself.
     */
    public static float reaching(ServerLevel level, LivingEntity victim, DamageSource source, float amount) {
        Vec3 from = source.getSourcePosition();
        Entity direct = source.getDirectEntity();
        if (from == null || direct instanceof VehicleEntity || Shells.isShot(source)) {
            return amount;
        }
        VehicleEntity around = around(victim);
        if (around == null || around.damage.isWreck()) {
            return amount;
        }
        VehicleState s = around.body.state();
        if (source.is(DamageTypeTags.IS_EXPLOSION)) {
            return amount * (float) Shelter.blastShare(around.spec, around.openings(), s.toLocal(Conv.core(from)), around.head(victim));
        }
        if (source.getEntity() != null && around.holds(source.getEntity())) {
            return amount;
        }
        if (direct instanceof LivingEntity attacker) {
            from = attacker.getEyePosition();
        } else if (direct != null && direct.getDeltaMovement().lengthSqr() > 0.01) {
            // It may be past the wall already when it hits
            from = direct.position().subtract(direct.getDeltaMovement().normalize().scale(SHOT_FROM));
        }
        if (Shelter.reaches(around.spec, around.openings(), s.toLocal(Conv.core(from)), around.head(victim))) {
            return amount;
        }
        around.struck(level, source, from, amount);
        return 0;
    }

    /**
     * An autocannon shell strikes the outside. Thin doors do not stop one, so it may go on into somebody. Armour takes
     * the worst out of it, but one that gets through throws splinters at whoever is behind.
     *
     * @return what it did, with the way the surface faces in the world
     */
    VehicleDamage.Strike takeShell(ServerLevel level, ShellKind kind, Vec3 at, Vec3 way, DamageSource source) {
        if (FriendlyFire.spares(level, this, source)) {
            return new VehicleDamage.Strike(-1, 0, Conv.core(way.scale(-1)));
        }
        com.conasg.modernwarfare.core.math.Vec3 along = localWay(way);
        com.conasg.modernwarfare.core.math.Vec3 start = body.state().toLocal(Conv.core(at)).sub(along.scale(0.1));
        boolean armoured = spec.fittings().armoured();
        LivingEntity behind = inLine(start, along, !armoured);
        if (behind != null) {
            if (behind instanceof Player player) {
                Shells.wound(level, player, kind, source, at, way);
            } else {
                behind.hurtServer(level, source, (float) kind.onBodies());
            }
        }
        if (kind.blasts()) {
            jetTick = tickCount;
        }
        LivingEntity crew = armoured && behind == null ? inLine(start, along, true) : null;
        VehicleDamage.Strike[] strike = new VehicleDamage.Strike[1];
        hurt(level, () -> {
            strike[0] = damage.shell(start, along, kind);
            if (kind.bursts()) {
                damage.splinters(start);
            }
        });
        if (crew != null && strike[0].through() > 0) {
            crew.hurtServer(level, source, (float) (SPALL * strike[0].through()));
        }
        stillTicks = 0;
        return new VehicleDamage.Strike(strike[0].part(), strike[0].through(), body.state().rotation().rotate(strike[0].out()));
    }

    /** Missiles go in from behind the turret, through the hatch over the soldiers or from outside, with the launcher folded. */
    private boolean canReachTow(Player player) {
        TowLauncher tow = turret == null ? null : turret.tow();
        int seat = seatOf(player);
        String snag = tow == null ? "no_tow" : seat >= 0 && !isBehindRamp(seat) ? "tow_reach" : tow.isFolded() ? null : "tow_out";
        if (snag != null) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.turret." + snag));
        }
        return snag == null;
    }

    /** Loads a box of shells into the turret's racks. */
    void loadShells(ServerLevel level, Player player, ItemStack box, ShellKind kind) {
        if ((turret == null && arms == null) || damage.isWreck() || player.getCooldowns().isOnCooldown(box)) {
            return;
        }
        int full = room(kind);
        if (full == 0) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.turret.wrong_gun", getName()));
            return;
        }
        if (isFlying()) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.helicopter.land_to_load"));
            return;
        }
        if (rounds(kind) == full) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.turret.full", box.getHoverName()));
            return;
        }
        if (kind == ShellKind.MISSILE && !canReachTow(player)) {
            return;
        }
        if (arms != null && Stores.isModular(kind)) {
            arms.hang(kind, MunitionConfig.of(box));
        } else {
            setRounds(kind, rounds(kind) + kind.inBox());
        }
        player.sendOverlayMessage(Component.translatable("message.modern_warfare.turret.loaded", box.getHoverName(),
                rounds(kind), full));
        player.getCooldowns().addCooldown(box, kind.isMissile() ? TOW_LOADING_TICKS : LOADING_TICKS);
        box.consume(1, player);
        level.playSound(null, player.blockPosition(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.8f, 0.7f);
    }

    @Nullable
    public static VehicleEntity around(LivingEntity someone) {
        if (someone.isPassenger()) {
            return someone.getVehicle() instanceof VehicleEntity vehicle ? vehicle : null;
        }
        if (someone instanceof Player) {
            for (VehicleEntity vehicle : someone.level().getEntitiesOfClass(VehicleEntity.class, someone.getBoundingBox())) {
                if (vehicle.holds(someone)) {
                    return vehicle;
                }
            }
        }
        return null;
    }

    /** Whoever is in the way of a shot that comes in through an opening, or through the wall. */
    @Nullable
    private LivingEntity inLine(com.conasg.modernwarfare.core.math.Vec3 from, com.conasg.modernwarfare.core.math.Vec3 way,
                                boolean throughWalls) {
        List<Opening> openings = openings();
        LivingEntity first = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (Entity other : level().getEntities(this, getBoundingBox(), this::holds)) {
            com.conasg.modernwarfare.core.math.Vec3 head = head(other);
            Box person = new Box(head.x() - 0.3, head.y() - 1.0, head.z() - 0.3, head.x() + 0.3, head.y() + 0.2, head.z() + 0.3);
            double at = person.enteredAt(from, way);
            if (at < nearest && other instanceof LivingEntity living
                    && (throughWalls || Shelter.reaches(spec, openings, from, from.add(way.scale(at))))) {
                nearest = at;
                first = living;
            }
        }
        return first;
    }

    /** One of its wheels has rolled over a mine. */
    public void mined(ServerLevel level, int wheel, boolean big) {
        jetTick = big ? tickCount : jetTick;
        hurt(level, () -> damage.mine(wheel, big));
    }

    /** A charge stuck to it goes off, there in its space. */
    public void breached(ServerLevel level, com.conasg.modernwarfare.core.math.Vec3 at) {
        jetTick = tickCount;
        hurt(level, () -> damage.breach(at));
    }

    /** Where somebody looking this way meets its outside, or null. */
    @Nullable
    public Touch touch(Vec3 eyes, Vec3 way) {
        com.conasg.modernwarfare.core.math.Vec3 from = body.state().toLocal(Conv.core(eyes));
        com.conasg.modernwarfare.core.math.Vec3 along = body.state().toLocal(Conv.core(eyes.add(way))).sub(from);
        double nearest = 1;
        Touch touch = null;
        for (Box box : spec.hull()) {
            double share = box.contains(from) ? Double.POSITIVE_INFINITY : box.enteredAt(from, along);
            if (share <= nearest) {
                nearest = share;
                com.conasg.modernwarfare.core.math.Vec3 at = from.add(along.scale(share));
                touch = new Touch(at, box.sideAt(at));
            }
        }
        return touch;
    }

    /** A spot on the outside and which way it faces, both in the vehicle's space. */
    public record Touch(com.conasg.modernwarfare.core.math.Vec3 at, com.conasg.modernwarfare.core.math.Vec3 out) {
    }

    /** Whether somebody sits behind a vehicle's walls, so that nothing from there gets to them. */
    public static boolean isShutIn(LivingEntity someone, Vec3 from) {
        VehicleEntity around = around(someone);
        return around != null && !around.damage.isWreck()
                && !Shelter.reaches(around.spec, around.openings(), around.body.state().toLocal(Conv.core(from)), around.head(someone));
    }

    /** Which way someone is looking, in the vehicle's space. */
    private com.conasg.modernwarfare.core.math.Vec3 localWay(Vec3 way) {
        return body.state().rotation().inverse().rotate(Conv.core(way));
    }

    private void work(ServerLevel level, Player player) {
        VehicleState s = body.state();
        if (damage.isBurning()) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.vehicle.burning"));
            return;
        }
        if (damage.isWreck()) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.vehicle.beyond_repair"));
            return;
        } else if (damage.isUnhurt()) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.vehicle.unhurt"));
            return;
        } else {
            int part = damage.repair(s.toLocal(Conv.core(player.getEyePosition())), localWay(player.getLookAngle()),
                    REPAIR_STROKE);
            shareDamage();
            stillTicks = 0;
            player.sendOverlayMessage(part >= 0
                    ? Component.translatable("message.modern_warfare.vehicle.repairing_part",
                            Component.translatable("vehicle_part.modern_warfare." + spec.parts().get(part).id()),
                            (int) (damage.part(part) * 100))
                    : Component.translatable("message.modern_warfare.vehicle.repairing", (int) (damage.health() * 100)));
        }
        if (tickCount % 3 == 0) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SMITHING_TABLE_USE,
                    SoundSource.PLAYERS, 0.35f, 1.1f + level.getRandom().nextFloat() * 0.3f);
        }
    }

    /** Breaks up a wreck with a pickaxe. Pieces come off along the way, and a better pickaxe is quicker. */
    private void scrap(ServerLevel level, LivingEntity miner, ItemStack pickaxe) {
        if (tickCount - lastStroke < TICKS_PER_STROKE) {
            return;
        }
        lastStroke = tickCount;
        int before = (int) (scrapped / SCRAP_WORK * SCRAP_PIECES);
        scrapped += pickaxe.getDestroySpeed(Blocks.IRON_BLOCK.defaultBlockState());
        int after = Math.min(SCRAP_PIECES, (int) (scrapped / SCRAP_WORK * SCRAP_PIECES));
        pickaxe.hurtAndBreak(1, miner, InteractionHand.MAIN_HAND);

        // Where the pickaxe lands, or near enough
        Vec3 at = getBoundingBox().clip(miner.getEyePosition(),
                        miner.getEyePosition().add(miner.getLookAngle().scale(6)))
                .orElse(getBoundingBox().getCenter());
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ANVIL.defaultBlockState()),
                at.x, at.y, at.z, 4, 0.15, 0.15, 0.15, 0.05);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.NETHERITE_BLOCK_HIT, SoundSource.BLOCKS, 0.8f, 0.8f);
        for (int piece = before; piece < after; piece++) {
            drop(level, at, new ItemStack(Items.IRON_INGOT, 2));
            if (piece % 2 != 0) {
                drop(level, at, new ItemStack(EngineeringMaterials.STEEL_INGOT));
            }
            level.playSound(null, at.x, at.y, at.z, SoundEvents.ITEM_BREAK.value(), SoundSource.BLOCKS, 0.8f, 0.7f);
        }
        if (scrapped >= SCRAP_WORK) {
            discard();
        } else if (miner instanceof Player player) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.vehicle.scrapping",
                    (int) (scrapped * 100 / SCRAP_WORK)));
        }
    }

    private static void drop(ServerLevel level, Vec3 at, ItemStack stack) {
        ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, stack);
        item.setDefaultPickUpDelay();
        level.addFreshEntity(item);
    }

    // --- Cargo ---------------------------------------------------------------------------------

    private void shareCargo() {
        entityData.set(DATA_CARGO, cargo.packed());
    }

    /** What stands at a cargo place, or air. */
    public BlockState cargo(int place) {
        List<Integer> shown = entityData.get(DATA_CARGO);
        return place < shown.size() ? Block.stateById(shown.get(place)) : Blocks.AIR.defaultBlockState();
    }

    @Override
    public float radiationUSvH() {
        return cargo.radiation();
    }

    /**
     * Loads, opens or lifts off a chest, if that is what someone clicking here wants.
     *
     * @return whether it was
     */
    private boolean handleCargo(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (body.isOnItsSide()) {
            return false;
        }
        int place = spec.cargoAt(body.state().toLocal(Conv.core(player.getEyePosition())), localWay(player.getLookAngle()));
        if (place < 0) {
            return false;
        }
        boolean there = !cargo(place).isAir();
        boolean sneaking = player.isSecondaryUseActive();
        if (VehicleCargo.carries(held) && (sneaking || !there)) {
            int free = freeCargoPlace(place);
            if (free < 0) {
                player.sendOverlayMessage(Component.translatable("message.modern_warfare.vehicle.no_room"));
                return true;
            }
            cargo.put(free, held);
            held.consume(1, player);
        } else if (there && !sneaking) {
            cargo.open(place, player);
        } else if (there && held.isEmpty()) {
            ItemStack box = cargo.take(place);
            if (box == null) {
                player.sendOverlayMessage(Component.translatable("message.modern_warfare.vehicle.empty_it_first"));
                return true;
            }
            player.setItemInHand(hand, box);
        } else {
            return false;
        }
        shareCargo();
        return true;
    }

    /** The wanted place if nothing and nobody is there, otherwise any other, otherwise -1. */
    private int freeCargoPlace(int wanted) {
        for (int i = 0; i < spec.cargo().size(); i++) {
            int place = (wanted + i) % spec.cargo().size();
            int seat = spec.cargo().get(place).seat();
            if (cargo(place).isAir() && (seat < 0 || isFree(seat))) {
                return place;
            }
        }
        return -1;
    }

    // --- Rockets -------------------------------------------------------------------------------

    /** Loads or unloads the launcher, or pairs a tablet with it, if that is what someone clicking here wants. */
    private boolean handleLauncher(ServerLevel level, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (fireControl() != null && held.getItem() instanceof TacticalTabletItem) {
            FirePayloads.pair(held, this);
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.launcher.paired", getName()));
            return true;
        }
        if (launcher == null) {
            return false;
        }
        Filling rocket = VehicleLauncher.filling(held);
        if (launcher.rack().crane() != null && (held.getItem() instanceof RocketPodItem
                || rocket != null)) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.crane.how"));
            return true;
        }
        if (rocket != null) {
            if (launcher.isInReach(player)) {
                launcher.load(level, player, held, rocket);
                stillTicks = 0;
            } else {
                player.sendOverlayMessage(Component.translatable("message.modern_warfare.launcher.closer"));
            }
            return true;
        }
        return launcher.rack().crane() == null && hand == InteractionHand.MAIN_HAND && held.isEmpty()
                && player.isSecondaryUseActive() && launcher.isInReach(player) && launcher.unload(level, player);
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
        Entity other = null;
        for (Entity passenger : getPassengers()) {
            int seat = seats.indexOf(passenger.getId());
            if (seat >= 0 && spec.seats().get(seat).drives()) {
                if (seat == entityData.get(DATA_CONTROLS)) {
                    return passenger;
                }
                other = passenger; // alone up front, from whichever seat
            }
        }
        return other;
    }

    /** Whether the controls at a seat are the ones that work now. */
    public boolean hasControls(int seat) {
        Entity driving = driverSeat();
        return driving != null && seat >= 0 && seatOf(driving) == seat;
    }

    /** The controls stay with whoever has them until the other pilot takes them, or is left alone up front. */
    private void passControls() {
        Entity now = driverSeat();
        if (now != null) {
            entityData.set(DATA_CONTROLS, seatOf(now));
            if (hadControls != null && hadControls != now && now instanceof ServerPlayer pilot) {
                pilot.sendOverlayMessage(Component.translatable("message.modern_warfare.vehicle.have_controls"));
            }
        }
        hadControls = now;
    }

    private void takeControls(Player player, int seat) {
        Entity had = driverSeat();
        if (!spec.seats().get(seat).drives() || had == player) {
            return;
        }
        entityData.set(DATA_CONTROLS, seat);
        if (had instanceof ServerPlayer other) {
            other.sendOverlayMessage(Component.translatable("message.modern_warfare.vehicle.has_controls", player.getDisplayName()));
        }
        if (player instanceof ServerPlayer pilot) {
            // Their game has only watched it so far, a little late
            ServerPlayNetworking.send(pilot, new VehiclePayloads.Move(getId(), body.state(), true));
        }
    }

    /** Whether somebody sits there. */
    public boolean isTaken(int seat) {
        return seat < spec.seats().size() && entityData.get(DATA_SEATS).get(seat) != VehicleSeats.EMPTY;
    }

    private boolean isFree(int seat) {
        for (int i = 0; i < spec.cargo().size(); i++) {
            if (spec.cargo().get(i).seat() == seat && !cargo(i).isAir()) {
                return false;
            }
        }
        return entityData.get(DATA_SEATS).get(seat) == VehicleSeats.EMPTY && !hold.blocks(seat);
    }

    @Nullable
    private com.conasg.modernwarfare.core.math.Vec3 gotUpAt;
    private int gotUp;

    private void setSeat(int seat, int occupant) {
        List<Integer> seats = new ArrayList<>(entityData.get(DATA_SEATS));
        seats.set(seat, occupant);
        entityData.set(DATA_SEATS, List.copyOf(seats));
    }

    /** Moves someone to the next free seat, if there is one. Counts down, so the front passenger gets the wheel. */
    public void nextSeat(Entity occupant) {
        int from = seatOf(occupant);
        int to = from < 0 ? -1 : spec.seatAfter(from, this::isFree);
        if (to >= 0) {
            setSeat(from, VehicleSeats.EMPTY);
            setSeat(to, occupant.getId());
            stillTicks = 0;
        }
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand, Vec3 where) {
        if (player.isPassenger()) {
            return InteractionResult.PASS;
        }
        VehicleEntity meant = meant(player);
        return meant != null ? meant.use(player, hand) : use(player, hand);
    }

    private InteractionResult use(Player player, InteractionHand hand) {
        boolean jerrycan = player.getItemInHand(hand).is(ModernEngineeringRegistries.JERRYCAN) && !damage.isWreck();
        if (!(level() instanceof ServerLevel level)) {
            if (player.getItemInHand(hand).getItem() instanceof VehiclePaintKitItem) {
                return InteractionResult.SUCCESS;
            }
            return player.getItemInHand(hand).is(ModernWarfareRegistries.DETONATOR) || (!jerrycan && player.isSecondaryUseActive() && !player.getItemInHand(hand).isEmpty()
                    && !VehicleCargo.carries(player.getItemInHand(hand))) ? InteractionResult.PASS : InteractionResult.SUCCESS;
        }
        // With a wrench in hand you never climb in, so that finishing a repair does not put you at the wheel.
        if (player.getItemInHand(hand).is(ModernEngineeringRegistries.WRENCH) && !player.isSecondaryUseActive()) {
            work(level, player);
            return InteractionResult.SUCCESS;
        }
        if (player.getItemInHand(hand).is(ModernWarfareRegistries.DETONATOR)) {
            return InteractionResult.PASS;
        }
        if (player.getItemInHand(hand).getItem() instanceof VehiclePaintKitItem kit) {
            return kit.paint(level, player, player.getItemInHand(hand), this) ? InteractionResult.SUCCESS : InteractionResult.FAIL;
        }
        if (player.getItemInHand(hand).is(ModernWarfareRegistries.C4)) {
            return ChargeItem.stick(level, player, player.getItemInHand(hand), this) ? InteractionResult.SUCCESS : InteractionResult.FAIL;
        }
        if (!damage.isWreck() && spec.fittings().smoke().isPresent()
                && player.getItemInHand(hand).is(ModernWarfareRegistries.SMOKE_GRENADE_ITEM)) {
            loadSmoke(level, player, player.getItemInHand(hand));
            return InteractionResult.SUCCESS;
        }
        ShellKind shells = Stores.kindOf(player.getItemInHand(hand));
        if (!damage.isWreck() && shells != null && (turret != null || arms != null) && (player.getItemInHand(hand).getItem() instanceof ShellBoxItem || room(shells) > 0)) {
            loadShells(level, player, player.getItemInHand(hand), shells);
            return InteractionResult.SUCCESS;
        }
        if (!damage.isWreck() && arms != null && player.getItemInHand(hand).is(ModernWarfareRegistries.MOD_CHAFF)) {
            loadDecoys(level, player, player.getItemInHand(hand));
            return InteractionResult.SUCCESS;
        }
        if (!damage.isWreck() && handleLauncher(level, player, hand)) {
            return InteractionResult.SUCCESS;
        }
        if (!damage.isWreck() && handleCargo(player, hand)) {
            return InteractionResult.SUCCESS;
        }
        if (jerrycan) {
            refuel(level, player, player.getItemInHand(hand));
            return InteractionResult.SUCCESS;
        }
        if (remote != null && !damage.isWreck() && !body.isOnItsSide()) {
            if (remote instanceof SurveyDrone survey) {
                survey.takeHold(player);
            } else if (remote instanceof StrikeDrone drone && player instanceof ServerPlayer one) {
                drone.join(one);
            }
            return InteractionResult.SUCCESS;
        }
        if (player.isSecondaryUseActive()) {
            if (spec.boat().isEmpty() || damage.isWreck() || !player.getItemInHand(hand).isEmpty() || body.state().velocity().length() > SHOVES_OFF) {
                return InteractionResult.PASS;
            }
            shoveOff(level, player);
            return InteractionResult.SUCCESS;
        }
        if (damage.isWreck()) {
            return InteractionResult.PASS;
        }
        if (body.isOnItsSide()) {
            body.turnUpright();
            stillTicks = 0;
            return InteractionResult.SUCCESS;
        }
        return climb(player);
    }

    /** Aground with its stern dry, a boat cannot get off by itself. Somebody has to push. */
    private void shoveOff(ServerLevel level, Player player) {
        Vec3 way = player.getLookAngle().multiply(1, 0, 1).normalize().scale(SHOVES_OFF).add(0, 1.2, 0);
        body.push(Conv.core(way).scale(spec.mass()), body.state().toWorld(spec.balance()));
        stillTicks = 0;
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.GRAVEL_STEP, SoundSource.NEUTRAL, 1.0f, 0.6f);
    }

    /** What they really point at, where this one only surrounds them. Null if it is this one. */
    @Nullable
    private VehicleEntity meant(Player player) {
        double mine;
        if (isAboard(player)) {
            com.conasg.modernwarfare.core.math.Vec3 eyes = eyesOf(player);
            com.conasg.modernwarfare.core.math.Vec3 toward = localWay(player.getLookAngle());
            int seat = SeatPicker.lookedAt(spec, eyes, toward, this::isFree);
            mine = Math.min(spec.ramp().map(r -> r.struck(eyes, toward, isRampDown())).orElse(Double.POSITIVE_INFINITY),
                    seat < 0 ? Double.POSITIVE_INFINITY : SeatPicker.distance(spec.seats().get(seat), eyes, toward));
        } else {
            mine = VehicleHold.struck(this, player, 0);
        }
        return hold.meant(player, ARM, mine);
    }

    /** Where somebody's eyes are, in the vehicle's space. In flight their place in the world is some blocks old by the time it is heard of. */
    private com.conasg.modernwarfare.core.math.Vec3 eyesOf(Player player) {
        OnFoot place = OnFoot.of(player);
        return place != null && place.vehicle() == this ? place.feet().add(0, player.getEyeHeight(), 0)
                : body.state().toLocal(Conv.core(player.getEyePosition()));
    }

    /** Works the ramp, or takes the seat being looked at. */
    private InteractionResult climb(Player player) {
        com.conasg.modernwarfare.core.math.Vec3 eyes = eyesOf(player);
        com.conasg.modernwarfare.core.math.Vec3 toward = localWay(player.getLookAngle());
        RampSpec door = spec.ramp().orElse(null);
        // On the ground there is no doubt about where somebody stands, also right after they have left
        boolean aboard = isAboard(player) && (isFlying() || speed() > STEPS_OUT || door == null || door.isIn(body.state().toLocal(Conv.core(player.position())), false, 0));
        if (isOneRoom() && !aboard) {
            boardOneRoom(player, eyes, toward);
            return InteractionResult.SUCCESS;
        }
        boolean canReachBack = aboard || (isRampDown() && door != null && eyes.z() < door.hinge().z());
        int seat = SeatPicker.lookedAt(spec, eyes, toward, s -> isFree(s) && (isBehindRamp(s) ? canReachBack : !aboard || isOneRoom()) && (!aboard || !isWallBetween(door, eyes, s)));
        boolean upFront = aboard && door != null && door.isUpFront(eyes);
        if (seat < 0 && aboard && !upFront && goesOut(player, eyes, toward)) {
            return InteractionResult.SUCCESS;
        }
        if (door != null && !upFront) {
            double toDoor = door.struck(eyes, toward, isRampDown());
            double toSeat = seat < 0 ? Double.POSITIVE_INFINITY : SeatPicker.distance(spec.seats().get(seat), eyes, toward);
            boolean inFront = aboard || spec.hull().stream().allMatch(b -> b.enteredAt(eyes, toward) > toDoor - 0.1);
            if (toDoor < toSeat && inFront) {
                workRamp(player);
                return InteractionResult.SUCCESS;
            }
        }
        if (seat < 0 && !aboard) {
            com.conasg.modernwarfare.core.math.Vec3 feet = body.state().toLocal(Conv.core(player.position()));
            int nearest = SeatPicker.nearest(spec, feet, this::isFree);
            if (nearest >= 0 && isBehindRamp(nearest)) {
                if (!isRampDown()) {
                    workRamp(player);
                }
                return InteractionResult.SUCCESS;
            }
            seat = nearest;
        }
        wantedSeat = seat;
        // The game makes people wait for seconds after getting up from anything. A moment is enough, and only here
        boolean changes = (aboard && isOneRoom()) || tickCount - leftAt > JUST_LEFT;
        return seat >= 0 && player.startRiding(this, changes, true) ? InteractionResult.SUCCESS : InteractionResult.PASS;
    }

    /** From outside nobody drops straight into a seat: they go in by a door, on their feet. */
    private void boardOneRoom(Player player, com.conasg.modernwarfare.core.math.Vec3 eyes, com.conasg.modernwarfare.core.math.Vec3 toward) {
        RampSpec ramp = spec.ramp().orElseThrow();
        double at = eyes.z() + toward.z() * Math.min(ARM, VehicleHold.struck(this, player, 0));
        if (ramp.crewDoor().filter(d -> at > d.left().minZ() - BY_THE_DOOR).isPresent()) {
            RampSpec.CrewDoor door = ramp.crewDoor().orElseThrow();
            stepThrough(player, new com.conasg.modernwarfare.core.math.Vec3(0, ramp.aisle().minY() + 0.01, Math.min(door.left().middle().z(), ramp.aisle().maxZ() - 0.35)), true);
        } else if (!isRampDown() || ramp.struck(eyes, toward, true) < ARM) {
            workRamp(player);
        } else {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.vehicle.use_ramp"));
        }
    }

    /** Whether the wall between hold and cockpit is in the way of a seat. */
    private boolean isWallBetween(@Nullable RampSpec door, com.conasg.modernwarfare.core.math.Vec3 eyes, int seat) {
        return door != null && door.isUpFront(eyes) != door.isUpFront(spec.seats().get(seat).hips());
    }

    /** Whether somebody inside looks at the crew's door, and so leaves by it. */
    private boolean goesOut(Player player, com.conasg.modernwarfare.core.math.Vec3 eyes, com.conasg.modernwarfare.core.math.Vec3 toward) {
        RampSpec.CrewDoor door = isOneRoom() ? spec.ramp().flatMap(RampSpec::crewDoor).orElse(null) : null;
        if (door == null) {
            return false;
        }
        for (int side = 1; side >= -1; side -= 2) {
            if (door.struck(eyes, toward, side) < ARM) {
                stepThrough(player, new com.conasg.modernwarfare.core.math.Vec3(side * door.stand(), 0, door.left().middle().z()), false);
                return true;
            }
        }
        return false;
    }

    private void stepThrough(Player player, com.conasg.modernwarfare.core.math.Vec3 to, boolean in) {
        if (isFlying() || speed() > STEPS_OUT) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.vehicle.door_shut"));
            return;
        }
        Vec3 at = Conv.mc(body.state().toWorld(to));
        if (!in) {
            at = null;
            for (double up : new double[] {0.05, 0.55, 1.05, -0.45, -0.95, 1.55}) {
                Vec3 feet = Conv.mc(VehicleState.parked(body.state().position(), VehicleState.facing(body.state().yawDegrees())).toWorld(to.add(0, up, 0)));
                if (level().noCollision(player, player.getDimensions(player.getPose()).makeBoundingBox(feet))) {
                    at = feet;
                    break;
                }
            }
            if (at == null) {
                player.sendOverlayMessage(Component.translatable("message.modern_warfare.vehicle.door_blocked"));
                return;
            }
        }
        wentThrough(player, in);
        if (player instanceof ServerPlayer self) {
            // Their own game would take so short a way for a step, and put them back between the walls
            ServerPlayNetworking.send(self, new VehiclePayloads.Standing(player.getId(),
                    new VehiclePayloads.Stand(getId(), to, com.conasg.modernwarfare.core.math.Vec3.ZERO, 0, in)));
        }
        player.teleportTo(at.x, at.y, at.z);
        level().playSound(null, at.x, at.y, at.z, SoundEvents.IRON_DOOR_OPEN, SoundSource.PLAYERS, 0.6f, 0.8f);
    }

    /** Somebody has just been put on the other side of the crew's door. */
    void wentThrough(Player player, boolean in) {
        OnFoot.set(player, null);
        seenAboard.remove(player.getId());
        if (in) {
            steppedOut.remove(player.getId());
        } else {
            steppedOut.put(player.getId(), tickCount);
        }
    }

    private boolean hasJustSteppedOut(Player player) {
        return tickCount - steppedOut.getOrDefault(player.getId(), -STILL_ABOARD) < STILL_ABOARD;
    }

    private int nearestFreeSeat(Entity player) {
        return SeatPicker.nearest(spec, body.state().toLocal(Conv.core(player.position())), this::isFree);
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return !damage.isWreck() && nearestFreeSeat(passenger) >= 0;
    }

    @Override
    protected void addPassenger(Entity passenger) {
        super.addPassenger(passenger);
        if (!level().isClientSide() && seatOf(passenger) < 0) {
            int seat = wantedSeat >= 0 && isFree(wantedSeat) ? wantedSeat : nearestFreeSeat(passenger);
            wantedSeat = VehicleSeats.EMPTY;
            if (seat >= 0) {
                setSeat(seat, passenger.getId());
                joltPause = JOLT_PAUSE;
                if (fireControl() != null && passenger instanceof Player player) {
                    FirePayloads.pairWorn(player, this);
                }
            }
        }
    }

    @Override
    protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        int seat = seatOf(passenger);
        if (seat >= 0) {
            leftSeat = seat;
            leftAt = tickCount;
            if (level().isClientSide() && driver != null && passenger == driver.self() && passenger instanceof Player player) {
                com.conasg.modernwarfare.core.math.Vec3 spot = standsUpAt(player);
                VehicleEntity carrier = hold.carrier();
                if (spot != null) {
                    (carrier == null ? this : carrier).standUp(spot);
                }
            }
            if (!level().isClientSide() && ejects() && !(passenger instanceof ServerPlayer player && player.hasDisconnected())) {
                ejected = passenger;
                ejectedAt = tickCount;
            }
            if (!level().isClientSide()) {
                setSeat(seat, VehicleSeats.EMPTY);
                stillTicks = 0;
            }
        }
    }

    /** Somebody who left the game in this seat is back. */
    boolean takeBack(ServerPlayer player, int seat) {
        if (damage.isWreck() || nearestFreeSeat(player) < 0) {
            return false;
        }
        wantedSeat = seat;
        return player.startRiding(this, true, true);
    }

    /** Whether somebody who leaves it now goes by the ejection seat. That still works on the way down, but not in the crash. */
    private boolean ejects() {
        return pulled || (spec.ejects() && isFlying() && (falling || !damage.isWreck()));
    }

    /** The rocket under the seat, once the game has put its passenger down beside the plane. */
    private void throwClear() {
        if (ejected == null || tickCount - ejectedAt != 1) {
            return;
        }
        Entity seat = ejected;
        Vec3 up = Conv.mc(body.state().up());
        seat.resetFallDistance();
        if (seat instanceof LivingEntity living && level() instanceof ServerLevel here) {
            // It bruises, but it does not kill
            living.hurtServer(here, here.damageSources().flyIntoWall(), Math.min(SEAT_HURTS, living.getHealth() - 1));
        }
        if (seat instanceof Player pilot) {
            Parachutes.eject(pilot);
        }
        // Whatever way up it is, the seat rights itself
        seat.setDeltaMovement(getDeltaMovement().scale(0.7).add(up.x * 0.4, EJECTS, up.z * 0.4));
        seat.syncVelocity = true;
        level().playSound(null, seat.getX(), seat.getY(), seat.getZ(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.NEUTRAL, 1.5f, 0.6f);
        if (level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.LARGE_SMOKE, seat.getX(), seat.getY(), seat.getZ(), 30, 0.3, 0.8, 0.3, 0.05);
        }
    }

    @Override
    protected void positionRider(Entity passenger, MoveFunction move) {
        int seat = Math.max(0, seatOf(passenger));
        com.conasg.modernwarfare.core.math.Vec3 hips = atSeat(seat, spec.seats().get(seat).hips(), 1.0f);
        Vec3 feet = Conv.mc(body.state().toWorld(hips.add(0, -SITTING_HIPS, 0)));
        move.accept(passenger, feet.x, feet.y, feet.z);
        if (passenger instanceof LivingEntity living) {
            living.yBodyRot = getYRot() + (float) seatFacing(seat);
        }
        if (hold.isTied()) {
            Vec3 was = Conv.mc(before.toWorld(hips.add(0, -SITTING_HIPS, 0)));
            passenger.xo = passenger.xOld = was.x;
            passenger.yo = passenger.yOld = was.y;
            passenger.zo = passenger.zOld = was.z;
        }
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        if (passenger instanceof Player player) {
            VehicleEntity room = hold.carrier() != null ? hold.carrier() : this;
            com.conasg.modernwarfare.core.math.Vec3 spot = standsUpAt(player);
            if (room != null && spot != null) {
                return Conv.mc(room.body.state().toWorld(spot));
            }
        }
        if (ejects()) {
            return Conv.mc(body.state().toWorld(spec.seats().get(leftSeat).eyes())).add(0, SEAT_LANDS_ABOVE - spec.seats().get(leftSeat).eyes().y(), 0);
        }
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

    /** Where somebody who gets up is on their feet inside, in the space of what they are in then. Null if they get out. */
    @Nullable
    private com.conasg.modernwarfare.core.math.Vec3 standsUpAt(Player player) {
        VehicleEntity carrier = hold.carrier();
        if (carrier != null) {
            return carrier.hold.beside(this, player.getBbWidth() / 2);
        }
        if ((!isBehindRamp(leftSeat) && !isOneRoom()) || damage.isWreck() || body.isOnItsSide()) {
            return null;
        }
        // The ramp is their way out
        return hold.clear(spec.ramp().orElseThrow().besideSeat(spec.seats().get(leftSeat), 0.35), com.conasg.modernwarfare.core.math.Vec3.ZERO, player.getBbWidth() / 2, 1.8);
    }

    /**
     * Somebody has got up in here. Their own game knows at once where they stand: news from the server would be a tick or two
     * old, and a plane goes a long way in that time.
     */
    private void standUp(com.conasg.modernwarfare.core.math.Vec3 feet) {
        gotUpAt = feet;
        gotUp = tickCount;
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
        Box b = VehicleBody.worldBounds(body.state().rotation(), Conv.core(at), spec.outline());
        return new AABB(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ());
    }

    @Override
    protected InterpolationHandler createInterpolationHandler() {
        return new IgnoreGameMovement();
    }

    @Override
    public boolean isPickable() {
        if (!isRemoved() && level().isClientSide() && driver != null && spec.bounds().maxZ() - spec.bounds().minZ() > A_BIG_ONE) {
            // The box around a big plane holds half an airfield. Nobody under its wing means the plane
            Player self = driver.self();
            return self == null || isAboard(self) || VehicleHold.struck(this, self, 0.3) < ARM + 1;
        }
        return !isRemoved();
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (source.isDirect() && source.getEntity() instanceof Player inside && inside.getVehicle() == this) {
            return false; // a stray click inside must not break it, or remove it in creative mode
        }
        if (source.isDirect() && source.getEntity() instanceof Player hitter) {
            VehicleEntity meant = meant(hitter);
            if (meant != null) {
                return meant.strike(level, source, amount);
            }
            if (isAboard(hitter)) {
                return false;
            }
        }
        return strike(level, source, amount);
    }

    private boolean strike(ServerLevel level, DamageSource source, float amount) {
        if (source.getEntity() instanceof Player player && player.isCreative() && source.isDirect()) {
            if (!getPassengers().isEmpty() || tickCount - leftAt < JUST_OUT) {
                return false; // never from under somebody, nor by the last click of whoever has just got out
            }
            for (ItemStack stack : cargo.unloadAll()) {
                drop(level, position().add(0, 1, 0), stack);
            }
            if (smokeGrenades() > 0) {
                drop(level, position().add(0, 1, 0), new ItemStack(ModernWarfareRegistries.SMOKE_GRENADE_ITEM, smokeGrenades()));
            }
            for (ShellKind kind : ShellKind.values()) {
                dropShells(level, kind);
            }
            PodKind pod = launcher == null ? null : launcher.rack().pod();
            if (pod != null) {
                drop(level, position().add(0, 1, 0), RocketPodItem.of(pod, launcher.rack().fullTubes()));
            } else if (launcher != null) {
                for (Filling kind : Filling.rockets()) {
                    if (launcher.rack().rockets(kind) > 0) {
                        drop(level, position().add(0, 1, 0), new ItemStack(VehicleLauncher.item(kind), launcher.rack().rockets(kind)));
                    }
                }
            }
            discard();
            return true;
        }
        if (damage.isWreck()) {
            if (source.isDirect() && source.getEntity() instanceof LivingEntity miner
                    && miner.getMainHandItem().is(ItemTags.PICKAXES)) {
                scrap(level, miner, miner.getMainHandItem());
                return true;
            }
            return false;
        }
        if (FriendlyFire.spares(level, this, source)) {
            return false;
        }
        if (source.is(DamageTypeTags.IS_FIRE)) {
            hurt(level, () -> damage.scorch(amount * 0.5));
            return true;
        }
        Vec3 from = source.getSourcePosition();
        if (from == null || amount <= 0) {
            return false;
        }
        if (source.is(DamageTypeTags.IS_EXPLOSION)) {
            com.conasg.modernwarfare.core.math.Vec3 centre = body.state().toLocal(Conv.core(from));
            double near = spec.bounds().distance(centre) + 0.5;
            hurt(level, () -> damage.blast(centre, d -> amount * 10 * Math.min(1, Math.pow(near / (d + 0.5), 2))));
            return true;
        }
        return struck(level, source, from, amount);
    }

    /** Only whole boxes: nobody wants loose shells. */
    private void dropShells(ServerLevel level, ShellKind kind) {
        if (arms != null && Stores.isModular(kind)) {
            arms.hung(kind).forEach(each -> drop(level, position().add(0, 1, 0), Stores.stack(kind, each)));
            return;
        }
        int boxes = rounds(kind) / kind.inBox();
        if (boxes > 0) {
            drop(level, position().add(0, 1, 0), Stores.stack(kind, boxes));
        }
    }

    /** Something small hits it, or somebody behind an opening. */
    private boolean struck(ServerLevel level, DamageSource source, Vec3 origin, float amount) {
        Entity direct = source.getDirectEntity();
        Vec3 from = origin;
        Vec3 way = getBoundingBox().getCenter().subtract(from);
        if (direct instanceof LivingEntity attacker) {
            from = attacker.getEyePosition();
            way = attacker.getLookAngle();
        } else if (direct != null && direct.getDeltaMovement().lengthSqr() > 0.01) {
            way = direct.getDeltaMovement();
            from = direct.position().subtract(way);
        }
        com.conasg.modernwarfare.core.math.Vec3 start = body.state().toLocal(Conv.core(from));
        com.conasg.modernwarfare.core.math.Vec3 along = localWay(way);
        LivingEntity behind = direct instanceof net.minecraft.world.entity.projectile.Projectile ? inLine(start, along, false) : null;
        if (behind != null && behind.hurtServer(level, source, amount)) {
            return true;
        }
        hurt(level, () -> damage.hit(start, along, amount));
        return true;
    }

    /** Its own flames are drawn where the fire is. */
    @Override
    public boolean displayFireAnimation() {
        return false;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_ROTATION, new Quaternionf());
        builder.define(DATA_SEATS, List.of());
        builder.define(DATA_DAMAGE, List.of());
        builder.define(DATA_CARGO, List.of());
        builder.define(DATA_FUEL, 0);
        builder.define(DATA_ROTOR, 0.0f);
        builder.define(DATA_RAMP, false);
        builder.define(DATA_RADAR, false);
        builder.define(DATA_GEAR, true);
        builder.define(DATA_PAINT, VehiclePaint.FACTORY.ordinal());
        builder.define(DATA_TEAM, "");
        builder.define(DATA_HOVERS, false);
        builder.define(DATA_CONTROLS, 0);
        builder.define(DATA_AWAY, false);
        builder.define(DATA_FITTINGS, List.of());
        builder.define(DATA_LAUNCHER, List.of());
        builder.define(DATA_TURRET, List.of());
        builder.define(DATA_ARMS, List.of());
        builder.define(DATA_AIM, List.of());
        builder.define(DATA_TIED, List.of());
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        Quat q = body.state().rotation();
        out.putIntArray("Damage", damage.packed().stream().mapToInt(Integer::intValue).toArray());
        out.putDouble("Scrapped", scrapped);
        out.putDouble("Rotor", body.rotorSpeed());
        out.putBoolean("Falling", falling);
        out.putDouble("Fuel", fuel.litres());
        out.putBoolean("Ramp", isRampDown());
        out.putBoolean("Gear", wantsWheels());
        out.putString("Paint", paint().id());
        out.putString("MarkedFor", markedFor());
        if (remote != null) {
            remote.save(out);
        }
        out.putIntArray("Fittings", new int[] {fitting(LIGHTS), fitting(WINDOWS), fitting(SMOKE)});
        cargo.save(out);
        if (launcher != null) {
            out.putIntArray("Launcher", launcher.rack().packed().stream().mapToInt(Integer::intValue).toArray());
        }
        if (arms != null) {
            out.putIntArray("Arms", arms.store().packed().stream().mapToInt(Integer::intValue).toArray());
            arms.save(out);
        }
        if (turret != null) {
            out.putIntArray("Turret", turret.packed().stream().mapToInt(Integer::intValue).toArray());
            AirSensors radar = turret.sensors();
            if (radar != null) {
                out.putString("RadarTeam", radar.ownerTeam());
                out.putBoolean("RadarOn", radar.isOn());
            }
        }
        hold.save(out);
        out.putDouble("TurnX", q.x());
        out.putDouble("TurnY", q.y());
        out.putDouble("TurnZ", q.z());
        out.putDouble("TurnW", q.w());
        com.conasg.modernwarfare.core.math.Vec3 v = body.state().velocity();
        out.putDouble("SpeedX", v.x());
        out.putDouble("SpeedY", v.y());
        out.putDouble("SpeedZ", v.z());
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        Quat q = new Quat(in.getDoubleOr("TurnX", 0), in.getDoubleOr("TurnY", 0), in.getDoubleOr("TurnZ", 0),
                in.getDoubleOr("TurnW", 1)).normalize();
        in.getIntArray("Damage").ifPresent(saved -> damage.unpack(Arrays.stream(saved).boxed().toList()));
        scrapped = in.getDoubleOr("Scrapped", 0);
        body.setRotorSpeed(in.getDoubleOr("Rotor", 0));
        falling = in.getBooleanOr("Falling", false);
        entityData.set(DATA_ROTOR, (float) body.rotorSpeed());
        fuel.set(in.getDoubleOr("Fuel", spec.fuel().litres())); // full, if saved before there was fuel
        shareFuel();
        shareDamage();
        entityData.set(DATA_RAMP, in.getBooleanOr("Ramp", false));
        entityData.set(DATA_GEAR, in.getBooleanOr("Gear", true));
        body.setGear(wantsWheels());
        setPaint(VehiclePaint.byId(in.getStringOr("Paint", "")));
        markFor(in.getStringOr("MarkedFor", ""));
        in.getIntArray("Fittings").filter(saved -> saved.length == 3)
                .ifPresent(saved -> fit(saved[LIGHTS], saved[WINDOWS], saved[SMOKE]));
        cargo.load(in);
        shareCargo();
        if (remote != null) {
            remote.load(in);
            entityData.set(DATA_AWAY, remote.isAway());
        }
        if (launcher != null) {
            in.getIntArray("Launcher").ifPresent(saved ->
                    launcher.rack().unpack(Arrays.stream(saved).boxed().toList()));
            shareLauncher();
        }
        if (arms != null) {
            in.getIntArray("Arms").ifPresent(saved -> arms.unpack(Arrays.stream(saved).boxed().toList()));
            arms.load(in);
            shareArms();
        }
        if (turret != null) {
            in.getIntArray("Turret").ifPresent(saved -> turret.unpack(Arrays.stream(saved).boxed().toList()));
            AirSensors radar = turret.sensors();
            if (radar != null) {
                radar.setOwnerTeam(in.getStringOr("RadarTeam", ""));
                if (in.getBooleanOr("RadarOn", false)) {
                    radar.setOn(true);
                }
            }
            shareTurret();
        }
        com.conasg.modernwarfare.core.math.Vec3 speed = new com.conasg.modernwarfare.core.math.Vec3(in.getDoubleOr("SpeedX", 0), in.getDoubleOr("SpeedY", 0), in.getDoubleOr("SpeedZ", 0));
        body.set(new VehicleState(Conv.core(position()), q, speed, com.conasg.modernwarfare.core.math.Vec3.ZERO, 0, 0));
        before = body.state();
        settle();
        shareRotation();
        hold.load(in);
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

        /**
         * Yes, always: otherwise the game puts the player in their seat anew with every movement packet, and forgets where they were a
         * tick ago. They would jump ahead of the vehicle and glide back.
         */
        @Override
        public boolean hasActiveInterpolation() {
            return true;
        }

        @Override
        public void cancel() {
        }
    }
}
