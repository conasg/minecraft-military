package com.conasg.modernwarfare.mc;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.ballistic.BallisticMissile;
import com.conasg.modernwarfare.core.ballistic.MirvDispersionPlanner;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sensing.DetectableTarget;
import com.conasg.modernwarfare.mc.flight.BallisticFlightSnapshot;
import com.conasg.modernwarfare.mc.flight.BallisticMission;
import com.conasg.modernwarfare.mc.flight.FlightChunkTickets;
import com.conasg.modernwarfare.mc.flight.FlightTickRunner;
import com.conasg.modernwarfare.mc.flight.LevelTerrainSampler;
import com.conasg.modernwarfare.mc.munition.MunitionConfig;
import com.conasg.modernwarfare.mc.munition.WarheadKind;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Virtual-midcourse ballistic flight manager (per level, persisted via 26.3 {@link SavedDataType}).
 */
public final class BallisticFlightManager extends SavedData {

    private static final Logger LOGGER = LoggerFactory.getLogger(BallisticFlightManager.class);
    public static final int SCHEMA_VERSION = 1;
    private static final double PREWARM_BAND = 60.0;
    /** Altitude band above reentry handoff where nuclear/heavy-HE RVs begin async target blast pre-warming. */
    private static final double BLAST_PREWARM_BAND = 200.0;

    private static final Codec<BallisticFlightManager> CODEC = RecordCodecBuilder.create(instance ->
            instance.group(
                    Codec.INT.optionalFieldOf("schemaVersion", SCHEMA_VERSION).forGetter(m -> SCHEMA_VERSION),
                    Codec.INT.optionalFieldOf("NextId", -1).forGetter(m -> m.nextId),
                    CompoundTag.CODEC.listOf().optionalFieldOf("Missions", List.of())
                            .forGetter(BallisticFlightManager::serializeMissions)
            ).apply(instance, BallisticFlightManager::fromSaved));

    private static final SavedDataType<BallisticFlightManager> TYPE = new SavedDataType<>(
            ModernWarfare.id("ballistic_flights"),
            BallisticFlightManager::new,
            CODEC,
            DataFixTypes.LEVEL);

    private final Map<Integer, BallisticMission> missions = new HashMap<>();
    private int nextId = -1;
    @Nullable
    private List<CompoundTag> pendingLoad;

    public BallisticFlightManager() {
    }

    private static BallisticFlightManager fromSaved(int schemaVersion, int nextId, List<CompoundTag> missionTags) {
        if (schemaVersion > SCHEMA_VERSION) {
            LOGGER.warn("Loading BallisticFlightManager schema v{} with v{} reader; attempting forward-compatible load",
                    schemaVersion, SCHEMA_VERSION);
        }
        BallisticFlightManager manager = new BallisticFlightManager();
        manager.nextId = nextId;
        if (!missionTags.isEmpty()) {
            manager.pendingLoad = new ArrayList<>(missionTags);
        }
        return manager;
    }

    public static void registerEvents() {
        ServerTickEvents.END_SERVER_TICK.register(BallisticFlightManager::onServerTick);
    }

    public static BallisticFlightManager get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
    }

    public int register(String iffCode) {
        BallisticMission mission = new BallisticMission(nextId--, iffCode);
        missions.put(mission.id(), mission);
        setDirty();
        return mission.id();
    }

    public void attachEntity(int missionId, BallisticMissileEntity entity) {
        BallisticMission mission = missions.get(missionId);
        if (mission != null) {
            mission.attachEntity(entity);
        }
    }

    public void restoreEntityMission(int missionId, BallisticMissileEntity entity, Item round,
                                     @Nullable BlockPos originConsole, String iffCode) {
        BallisticMission mission = missions.computeIfAbsent(
                missionId, id -> new BallisticMission(id, iffCode));
        mission.restoreEntity(entity, round, originConsole, iffCode);
        nextId = Math.min(nextId, missionId - 1);
        setDirty();
    }

    public void detachEntity(int missionId, BallisticMissileEntity entity) {
        BallisticMission mission = missions.get(missionId);
        if (mission != null) {
            mission.detachEntity(entity);
        }
    }

    @Nullable
    public Vec3 positionOf(int missionId) {
        BallisticMission mission = missions.get(missionId);
        return mission != null ? mission.position() : null;
    }

    @Nullable
    public Vec3 velocityOf(int missionId) {
        BallisticMission mission = missions.get(missionId);
        return mission != null ? mission.velocity() : null;
    }

    public Vec3 accelerationOf(int missionId) {
        BallisticMission mission = missions.get(missionId);
        return mission != null ? mission.acceleration() : Vec3.ZERO;
    }

    public void intercepted(ServerLevel level, int missionId) {
        BallisticMission mission = missions.remove(missionId);
        if (mission == null) {
            return;
        }
        BallisticMissileEntity entity = mission.liveEntity();
        MissileOutcomeReporter.reportConsole(
                level, mission.originConsole(), mission.id(), FlightStatus.CRASHED);
        setDirty();
        if (entity != null && entity.isAlive()) {
            entity.discard();
        }
    }

    public void adopt(int missionId, BallisticMissile flight, Item round,
                      @Nullable BlockPos originConsole, String iffCode) {
        adopt(missionId, flight, round, originConsole, iffCode, MunitionConfig.EMPTY);
    }

    public void adopt(int missionId, BallisticMissile flight, Item round,
                      @Nullable BlockPos originConsole, String iffCode, MunitionConfig cfg) {
        BallisticMission mission = missions.computeIfAbsent(
                missionId, id -> new BallisticMission(id, iffCode));
        mission.adopt(flight, round, originConsole, iffCode);
        if (cfg != null && !cfg.isEmpty()) {
            mission.setMunitionConfig(cfg);
        }
        setDirty();
    }

    public void setMunitionConfig(int missionId, MunitionConfig cfg) {
        BallisticMission mission = missions.get(missionId);
        if (mission != null) {
            mission.setMunitionConfig(cfg);
            setDirty();
        }
    }

    public boolean isMarv(int missionId) {
        BallisticMission mission = missions.get(missionId);
        return mission != null && mission.isMarv();
    }

    public boolean isDescending(int missionId) {
        Vec3 vel = velocityOf(missionId);
        return vel != null && vel.y() < 0;
    }

    public void complete(int missionId) {
        if (missions.remove(missionId) != null) {
            setDirty();
        }
    }

    public boolean isLive(int missionId) {
        return missions.containsKey(missionId);
    }

    public static boolean isLive(Level level, int id) {
        return id < 0 && level instanceof ServerLevel server && get(server).isLive(id);
    }

    public String squawk(int missionId) {
        BallisticMission mission = missions.get(missionId);
        return mission == null ? "" : mission.iffCode();
    }

    public List<DetectableTarget> virtualContacts() {
        List<DetectableTarget> contacts = new ArrayList<>();
        for (BallisticMission mission : missions.values()) {
            DetectableTarget contact = mission.virtualContact();
            if (contact != null) {
                contacts.add(contact);
            }
        }
        return contacts;
    }

    private static void onServerTick(MinecraftServer server) {
        var profiler = net.minecraft.util.profiling.Profiler.get();
        profiler.push("modern_warfare:ballistic");
        try {
            for (ServerLevel level : server.getAllLevels()) {
                BallisticFlightManager mgr = level.getDataStorage().get(TYPE);
                if (mgr == null) {
                    continue;
                }
                if (DimensionInterference.isScrambled(level)) {
                    if (!mgr.missions.isEmpty()) {
                        mgr.missions.clear();
                        mgr.setDirty();
                    }
                    continue;
                }
                mgr.tick(level);
            }
        } finally {
            profiler.pop();
        }
    }

    private void tick(ServerLevel level) {
        materialisePending(level);
        if (missions.isEmpty()) {
            return;
        }
        for (BallisticMission mission : new ArrayList<>(missions.values())) {
            BallisticMissile flight = mission.flight();
            if (flight == null) {
                continue;
            }
            FlightTickRunner.advance(flight);

            if (flight.status().isTerminal()) {
                MissileOutcomeReporter.completeVirtual(
                        level, flight, mission.id(), mission.originConsole());
                missions.remove(mission.id());
                continue;
            }

            Vec3 pos = flight.state().position();
            boolean descending = flight.state().velocity().y() < 0;
            // MIRV bus separation at apogee: split into up to 6 independent RVs (live + Dummy decoys)
            if (descending && mission.isPendingMirvSplit()) {
                deployMirvBus(level, mission, flight);
                continue;
            }
            double handoffY = flight.target().y() + flight.config().reentryHandoff();
            if (descending && pos.y() <= handoffY + BLAST_PREWARM_BAND
                    && (level.getGameTime() % 10L) == 0L) {
                FlightChunkTickets.prewarmTargetForWarhead(level, flight.target(), flight.warhead());
            }
            if (descending && pos.y() <= handoffY + PREWARM_BAND) {
                ChunkPos chunk = ChunkPos.containing(BlockPos.containing(pos.x(), pos.y(), pos.z()));
                FlightChunkTickets.prewarmReentry(level, chunk, 4);
            }
            if (flight.inTerminalAirspace()) {
                FlightChunkTickets.prewarmTargetForWarhead(level, flight.target(), flight.warhead());
                spawnReentry(level, mission);
            }
        }
        setDirty();
    }

    /**
     * Splits a MIRV bus at apogee into N independent ballistic reentry vehicles organically dispersed
     * around the target (moderate area footprint for conventional/decoy RVs, wide strategic spacing
     * when nuclear warheads are loaded so mushroom clouds remain distinct) and staggered in arrival.
     */
    private void deployMirvBus(ServerLevel level, BallisticMission parent, BallisticMissile bus) {
        parent.markMirvDeployed();
        List<WarheadKind> rvs = parent.munitionConfig().warheads();
        if (rvs.size() < 2) {
            return;
        }
        missions.remove(parent.id());
        MissileState s = bus.state();
        LevelTerrainSampler sampler = new LevelTerrainSampler(level);
        int count = rvs.size();

        List<MirvDispersionPlanner.DispersionClass> classes = new ArrayList<>(count);
        for (WarheadKind wk : rvs) {
            classes.add(wk.isNuclear()
                    ? MirvDispersionPlanner.DispersionClass.NUCLEAR
                    : MirvDispersionPlanner.DispersionClass.CONVENTIONAL);
        }
        List<MirvDispersionPlanner.RvSolution> solutions = MirvDispersionPlanner.plan(
                bus.config(), s, bus.target(), classes, level.getRandom().nextLong());

        for (int i = 0; i < count; i++) {
            WarheadKind wk = rvs.get(i);
            MirvDispersionPlanner.RvSolution sol = solutions.get(i);

            BallisticMissile rvFlight = new BallisticMissile(
                    bus.config(), wk.createWarhead(WarheadKind.AirframeKind.MIRV), sampler, sol.plannedTarget(),
                    bus.loftRad(), bus.azimuthRad(),
                    new MissileState(sol.releasePos(), sol.releaseVelocity()), bus.totalTime());
            int childId = register(parent.iffCode());
            if (parent.isMarv()) {
                rvFlight.enableMarv(childId * 31L + i * 977L);
            }
            MunitionConfig childCfg = new MunitionConfig(List.of(wk), false, false, false, parent.isMarv());
            adopt(childId, rvFlight, ModernWarfareRegistries.BALLISTIC_MISSILE_ITEM,
                    parent.originConsole(), parent.iffCode(), childCfg);
        }
        setDirty();
    }

    private void spawnReentry(ServerLevel level, BallisticMission mission) {
        BallisticMissile flight = mission.beginEntityPhase();
        BallisticMissileEntity entity =
                new BallisticMissileEntity(ModernWarfareRegistries.BALLISTIC_MISSILE, level);
        MissileState s = flight.state();
        entity.setPos(s.position().x(), s.position().y(), s.position().z());
        entity.resumeBallistic(mission.id(), flight, mission.round(),
                mission.originConsole(), mission.iffCode(), mission.munitionConfig());
        level.addFreshEntity(entity);
    }

    private void materialisePending(ServerLevel level) {
        if (pendingLoad == null) {
            return;
        }
        List<CompoundTag> list = pendingLoad;
        pendingLoad = null;
        for (CompoundTag missionTag : list) {
            BallisticFlightSnapshot.readMission(missionTag).ifPresent(snapshot -> {
                Item round = snapshot.round();
                BallisticMissile flight = snapshot.restore(
                        new LevelTerrainSampler(level),
                        CruiseMissileItem.warheadOf(round.getDefaultInstance()));
                BallisticMission mission = new BallisticMission(snapshot.missionId(), snapshot.iffCode());
                mission.adopt(flight, round, snapshot.originConsole(), snapshot.iffCode());
                missions.put(mission.id(), mission);
            });
        }
    }

    private List<CompoundTag> serializeMissions() {
        List<CompoundTag> list = new ArrayList<>();
        if (pendingLoad != null) {
            for (CompoundTag tag : pendingLoad) {
                list.add(tag.copy());
            }
        }
        for (BallisticMission mission : missions.values()) {
            mission.snapshot().ifPresent(snapshot -> list.add(snapshot.writeMission()));
        }
        return list;
    }
}
