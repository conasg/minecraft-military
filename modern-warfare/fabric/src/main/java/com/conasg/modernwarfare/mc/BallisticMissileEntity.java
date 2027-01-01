package com.conasg.modernwarfare.mc;

import com.conasg.modernwarfare.core.vehicle.Filling;
import com.conasg.modernwarfare.mc.flight.BallisticFlightSnapshot;
import com.conasg.modernwarfare.mc.flight.LevelTerrainSampler;
import com.conasg.modernwarfare.mc.munition.MunitionConfig;
import com.conasg.modernwarfare.mc.radar.Iff;
import com.conasg.modernwarfare.core.ballistic.BallisticConfig;
import com.conasg.modernwarfare.core.ballistic.BallisticMissile;
import com.conasg.modernwarfare.core.ballistic.BallisticSolver;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.terrain.TerrainSampler;
import com.conasg.modernwarfare.core.warhead.Warhead;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

/**
 * The visible phases of a ballistic missile: the boost climb out of the tube and the terminal
 * reentry dive. In between, {@link #handOffMidcourse()} hands the core arc to the
 * {@link BallisticFlightManager} and discards this entity — the long coast is pure math, loads no
 * chunks, and survives save/reload. The mission id (negative, manager-issued) is the stable
 * identity across both entity incarnations: the console's salvo board and the radar picture key
 * on it, not on the entity id.
 */
public class BallisticMissileEntity extends CruiseMissileEntity {

    /** Climb this far above the launch point (in midcourse, still ascending) → go virtual. */
    private static final double VIRTUALIZE_CLIMB = 150.0;

    private static final EntityDataAccessor<Byte> DATA_BALLISTIC_FLAGS =
            SynchedEntityData.defineId(BallisticMissileEntity.class, EntityDataSerializers.BYTE);

    private static final EntityDataAccessor<Byte> DATA_FILLING = SynchedEntityData.defineId(BallisticMissileEntity.class, EntityDataSerializers.BYTE);
    private static final Map<Item, Filling> SHELLS = Map.of(
            ModernWarfareRegistries.HOWITZER_SHELL, Filling.EXPLOSIVE,
            ModernWarfareRegistries.HOWITZER_INCENDIARY_SHELL, Filling.INCENDIARY,
            ModernWarfareRegistries.HOWITZER_MINE_SHELL, Filling.MINES,
            ModernWarfareRegistries.HOWITZER_SMOKE_SHELL, Filling.SMOKE,
            ModernWarfareRegistries.HOWITZER_ILLUMINATION_SHELL, Filling.ILLUMINATION);
    private static final Map<Item, Filling> MORTAR_ROUNDS = Map.of(
            ModernWarfareRegistries.MORTAR_ROUND, Filling.EXPLOSIVE,
            ModernWarfareRegistries.MORTAR_INCENDIARY_ROUND, Filling.INCENDIARY,
            ModernWarfareRegistries.MORTAR_SMOKE_ROUND, Filling.SMOKE,
            ModernWarfareRegistries.MORTAR_ILLUMINATION_ROUND, Filling.ILLUMINATION);
    private static final Map<Item, Filling> ROCKETS = Map.of(
            ModernWarfareRegistries.ARTILLERY_INCENDIARY_ROCKET, Filling.INCENDIARY,
            ModernWarfareRegistries.ARTILLERY_MINE_ROCKET, Filling.MINES);

    private static Filling filling(Item round) {
        return SHELLS.getOrDefault(round, MORTAR_ROUNDS.getOrDefault(round, ROCKETS.getOrDefault(round, Filling.EXPLOSIVE)));
    }

    private static final byte FLAG_HEAVY_BALLISTIC = 1;
    private static final byte FLAG_REENTRY = 2;
    private static final byte FLAG_MARV = 4;
    private static final byte FLAG_BOOSTING = 8;
    private static final byte FLAG_AIRBURST = 16;
    private static final byte FLAG_GUIDED_ROCKET = 32;
    private static final byte FLAG_TACTICAL_MISSILE = 64;
    private static final byte FLAG_SHELL = -128;

    @Nullable
    private BallisticMissile ballistic;
    private Item round = Items.AIR;
    private int missionId;
    private boolean handedOff;
    private double launchY;

    public BallisticMissileEntity(EntityType<? extends BallisticMissileEntity> type, Level level) {
        super(type, level);
    }

    /** Makes a stationary display model look like an artillery rocket. */
    void showAsArtilleryRocket() {
        this.round = ModernWarfareRegistries.ARTILLERY_ROCKET_ITEM;
        syncBallisticFlags();
    }

    /** Begin a fresh boost from the tube (server-side, entity positioned at the muzzle). */
    public void launchBallistic(int missionId, BallisticSolver.Solution solution, Vec3 target,
                                BallisticConfig config, Item round, Warhead warhead, TerrainSampler terrain) {
        this.missionId = missionId;
        this.round = round;
        this.warhead = warhead; // parent field: cookOff (an intercepted booster) fires this
        this.launchY = getY();
        BallisticMissile missile = new BallisticMissile(config, warhead, terrain, target,
                solution.loftRad(), solution.azimuthRad(), new Vec3(getX(), getY(), getZ()));
        if (hasMarv()) {
            missile.enableMarv(missionId != 0 ? missionId : getId());
        }
        this.ballistic = missile;
        beginFlight(missile);
        syncBallisticFlags();
        if (missionId != 0 && level() instanceof ServerLevel server) {
            BallisticFlightManager.get(server).attachEntity(missionId, this);
        }
    }

    /** Resume a manager mission for the terminal reentry leg (entity positioned at the arc's state). */
    public void resumeBallistic(int missionId, BallisticMissile flight, Item round,
                                @Nullable BlockPos originConsole, String iffCode) {
        resumeBallistic(missionId, flight, round, originConsole, iffCode, MunitionConfig.EMPTY);
    }

    /** Resume a manager mission for the terminal reentry leg with modular payload/MaRV config. */
    public void resumeBallistic(int missionId, BallisticMissile flight, Item round,
                                @Nullable BlockPos originConsole, String iffCode,
                                MunitionConfig cfg) {
        this.missionId = missionId;
        this.ballistic = flight;
        this.round = round;
        this.warhead = flight.warhead();
        this.launchY = Double.MAX_VALUE; // a descending arc can never re-virtualize
        setMunitionConfig(cfg);
        if (originConsole != null) {
            setOriginConsole(originConsole);
        }
        setIffCode(iffCode);
        beginFlight(flight);
        syncBallisticFlags();
        if (level() instanceof ServerLevel server) {
            BallisticFlightManager.get(server).attachEntity(missionId, this);
        }
    }

    @Override
    public void setMunitionConfig(MunitionConfig cfg) {
        super.setMunitionConfig(cfg);
        BallisticMissile missile = this.ballistic;
        if (missile != null && hasMarv() && !missile.isMarvEnabled()) {
            missile.enableMarv(missionId != 0 ? missionId : getId());
        }
        if (!level().isClientSide()) {
            syncBallisticFlags();
        }
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_BALLISTIC_FLAGS, (byte) 0);
        builder.define(DATA_FILLING, (byte) 0);
    }

    @Override
    protected net.minecraft.world.entity.InterpolationHandler createInterpolationHandler() {
        // 1-tick interpolation keeps fast hypersonic & curving MaRV trajectories tightly locked to server ticks
        return net.minecraft.world.entity.LinearInterpolationHandler.create(this, 1);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distanceSq) {
        // Keep descending hypersonic reentry vehicles & sky streaks visible across 520+ blocks
        return distanceSq < 520.0 * 520.0;
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide()) {
            syncBallisticFlags();
        }
    }

    private void syncBallisticFlags() {
        byte flags = 0;
        if (isHeavyBallistic()) {
            flags |= FLAG_HEAVY_BALLISTIC;
        }
        if (ballistic != null && !ballistic.status().isTerminal()) {
            if (ballistic.phase() == BallisticMissile.Phase.BOOST) {
                flags |= FLAG_BOOSTING;
            } else if (ballistic.state().velocity().y() < -4.0) {
                flags |= FLAG_REENTRY;
            }
        }
        if (hasMarv() || (ballistic != null && ballistic.isMarvEnabled())) {
            flags |= FLAG_MARV;
        }
        if (ballistic != null && ballistic.warhead().fuzeHeight() > 0.0) {
            flags |= FLAG_AIRBURST;
        }
        if (round == ModernWarfareRegistries.GUIDED_ROCKET || round == ModernWarfareRegistries.TUNGSTEN_ROCKET) {
            flags |= FLAG_GUIDED_ROCKET;
        } else if (round == ModernWarfareRegistries.TACTICAL_MISSILE) {
            flags |= FLAG_TACTICAL_MISSILE;
        } else if (SHELLS.containsKey(round)) {
            flags |= FLAG_SHELL;
        } else if (MORTAR_ROUNDS.containsKey(round)) {
            flags |= FLAG_SHELL | FLAG_GUIDED_ROCKET; // all eight are taken, and no shell is a rocket
        }
        entityData.set(DATA_FILLING, (byte) filling(round).ordinal());
        entityData.set(DATA_BALLISTIC_FLAGS, flags);
    }

    /** Client-synced flag: true for heavy ballistic missiles & MIRV RVs (false for MLRS rockets). */
    public boolean isClientHeavyBallistic() {
        return (entityData.get(DATA_BALLISTIC_FLAGS) & FLAG_HEAVY_BALLISTIC) != 0;
    }

    /** Client-synced flags: which of a HIMARS pod's rounds it is, if it is one. */
    public boolean isClientGuidedRocket() {
        return (entityData.get(DATA_BALLISTIC_FLAGS) & FLAG_GUIDED_ROCKET) != 0 && !isClientShell();
    }

    public boolean isClientTacticalMissile() {
        return (entityData.get(DATA_BALLISTIC_FLAGS) & FLAG_TACTICAL_MISSILE) != 0 && !isClientShell();
    }

    /** Client-synced: what is in a howitzer's shell, a mortar's round or an artillery rocket. */
    public Filling clientFilling() {
        return Filling.of(entityData.get(DATA_FILLING));
    }

    /** Client-synced flags: a round from a mortar, which {@link #isClientShell} is true for as well. */
    public boolean isClientMortarRound() {
        return (entityData.get(DATA_BALLISTIC_FLAGS) & FLAG_GUIDED_ROCKET) != 0 && isClientShell();
    }

    /** Client-synced flag: a howitzer's shell or a mortar's round, which has no motor. */
    public boolean isClientShell() {
        return (entityData.get(DATA_BALLISTIC_FLAGS) & FLAG_SHELL) != 0;
    }

    /** Client-synced flag: true during hypersonic atmospheric reentry descent. */
    public boolean isClientReentry() {
        return (entityData.get(DATA_BALLISTIC_FLAGS) & FLAG_REENTRY) != 0;
    }

    /** Client-synced flag: true when MaRV aerodynamic terminal evasion is active. */
    public boolean isClientMarv() {
        return (entityData.get(DATA_BALLISTIC_FLAGS) & FLAG_MARV) != 0;
    }

    /** Client-synced flag: true during powered boost climb out of the launch tube. */
    public boolean isClientBoosting() {
        return (entityData.get(DATA_BALLISTIC_FLAGS) & FLAG_BOOSTING) != 0;
    }

    /** Client-synced flag: true for proximity-fuzed airburst payloads (airburst nuke, EMP, cluster). */
    public boolean isClientAirburst() {
        return (entityData.get(DATA_BALLISTIC_FLAGS) & FLAG_AIRBURST) != 0;
    }

    @Override
    protected boolean handOffMidcourse() {
        if (ballistic == null || handedOff || ballistic.status().isTerminal()) {
            return false;
        }
        boolean climbedOut = ballistic.phase() == BallisticMissile.Phase.MIDCOURSE
                && ballistic.state().velocity().y() > 0
                && getY() > launchY + VIRTUALIZE_CLIMB;
        if (climbedOut && level() instanceof ServerLevel server) {
            handedOff = true;
            BallisticFlightManager.get(server)
                    .adopt(missionId, ballistic, round, originConsole(), iffCode(), munitionConfig());
            discard();
            return true;
        }
        return false;
    }

    @Override
    public void remove(RemovalReason reason) {
        // Any end of this entity that isn't the midcourse handoff ends the mission: impact (after
        // the console report), interception cook-off, /kill. Keeps the salvo board honest.
        if (!level().isClientSide() && missionId != 0 && level() instanceof ServerLevel server) {
            BallisticFlightManager.get(server).detachEntity(missionId, this);
            if (!handedOff) {
                BallisticFlightManager.get(server).complete(missionId);
            }
        }
        super.remove(reason);
    }

    /**
     * Radar signature of a burning booster: the plume is seen at this multiple of a radar's
     * nominal range — launch detection, the early-warning staple. (Midcourse/reentry are 1.0.)
     */
    public static final double BOOST_PLUME_SIGNATURE = 2.5;

    /** True while the motor burns — the launch-flare phase. */
    public boolean isBoosting() {
        return ballistic != null && !ballistic.status().isTerminal()
                && ballistic.phase() == BallisticMissile.Phase.BOOST;
    }

    /** True for full ballistic missiles & MIRV RVs (excludes lightweight rail-launched MLRS rockets). */
    public boolean isHeavyBallistic() {
        if (round == ModernWarfareRegistries.ARTILLERY_ROCKET_ITEM || round == ModernWarfareRegistries.ARTILLERY_INCENDIARY_ROCKET
                || round == ModernWarfareRegistries.ARTILLERY_MINE_ROCKET) {
            return false;
        }
        return ballistic == null || !ballistic.config().railLaunch();
    }

    /** Terminal speed in blocks/s for kinetic impact energy scaling on ground strike. */
    public double impactSpeedBlocksPerSec() {
        if (ballistic != null) {
            return ballistic.state().velocity().length();
        }
        return getDeltaMovement().length() * 20.0;
    }

    /** The manager-issued mission id — stable across the despawn/respawn, negative by construction. */
    public int missionId() {
        return missionId;
    }

    @Override
    public int reportId() {
        return missionId != 0 ? missionId : getId();
    }

    @Override
    protected String broadcastName() {
        return "Ballistic missile";
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        if (ballistic == null || ballistic.status().isTerminal() || handedOff || missionId == 0) {
            return;
        }
        CompoundTag tag = new CompoundTag();
        BallisticFlightSnapshot.captureEntity(
                missionId, ballistic, round, launchY, originConsole(), iffCode()).writeEntity(tag);
        out.store("BallisticData", CompoundTag.CODEC, tag);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        if (!(level() instanceof ServerLevel server)) {
            return;
        }
        in.read("BallisticData", CompoundTag.CODEC)
                .flatMap(BallisticFlightSnapshot::readEntity)
                .ifPresent(snapshot -> {
                    this.missionId = snapshot.missionId();
                    this.round = snapshot.round();
                    this.launchY = snapshot.launchY();
                    this.warhead = CruiseMissileItem.warheadOf(round.getDefaultInstance());
                    this.ballistic = snapshot.restore(new LevelTerrainSampler(server), warhead);
                    if (snapshot.originConsole() != null) {
                        setOriginConsole(snapshot.originConsole());
                    }
                    setIffCode(snapshot.iffCode());
                    beginFlight(ballistic);
                    BallisticFlightManager.get(server).restoreEntityMission(
                            missionId, this, round, snapshot.originConsole(), snapshot.iffCode());
                });
    }
}
