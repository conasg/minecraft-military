package com.conasg.modernwarfare.mc.comms;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.api.EngineeringNetworkApi;
import com.conasg.modernengineering.core.RadioPropagation;
import com.conasg.modernwarfare.core.comms.CommsMesh;
import com.conasg.modernwarfare.core.comms.CommsNode;
import com.conasg.modernwarfare.core.comms.FieldPower;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.mc.JammerBlockEntity;
import com.conasg.modernwarfare.mc.flight.Conv;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-dimension live index of team relay nodes (Deployable Field Relays + base RF infrastructure),
 * overburden/underground RF sampler, and EW jamming evaluator feeding the pure-Java {@link CommsMesh}.
 */
public final class CommsWorldRegistry {

    private static final int MAX_OVERBURDEN_SCAN = 32;
    /** What a field camera's own radio manages. A better antenna at the other end reaches further. */
    private static final double FIELD_RADIO_RANGE = 200.0;
    private static final Map<ResourceKey<Level>, Set<FieldRelayBlockEntity>> RELAYS = new ConcurrentHashMap<>();

    private CommsWorldRegistry() {
    }

    public static void registerEvents() {
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> RELAYS.clear());
    }

    public static void registerRelay(FieldRelayBlockEntity relay) {
        Level level = relay.getLevel();
        if (level == null || level.isClientSide()) {
            return;
        }
        RELAYS.computeIfAbsent(level.dimension(), k -> ConcurrentHashMap.newKeySet()).add(relay);
    }

    public static void unregisterRelay(FieldRelayBlockEntity relay) {
        Level level = relay.getLevel();
        if (level == null) {
            for (Set<FieldRelayBlockEntity> set : RELAYS.values()) {
                set.remove(relay);
            }
            return;
        }
        Set<FieldRelayBlockEntity> set = RELAYS.get(level.dimension());
        if (set != null) {
            set.remove(relay);
        }
    }

    /** Collects all loaded Field Relay block entities belonging to {@code teamId} in this level. */
    public static List<FieldRelayBlockEntity> teamRelayEntities(ServerLevel level, String teamId) {
        if (DimensionInterference.isScrambled(level)) {
            return List.of();
        }
        List<FieldRelayBlockEntity> out = new ArrayList<>();
        Set<FieldRelayBlockEntity> local = RELAYS.get(level.dimension());
        if (local != null) {
            for (FieldRelayBlockEntity relay : local) {
                if (relay.isRemoved() || relay.getLevel() != level) {
                    continue;
                }
                if (matchesTeam(teamId, relay.teamId())) {
                    out.add(relay);
                }
            }
        }
        return out;
    }

    /** Collects all currently operational relay nodes belonging to {@code teamId} in this level. */
    public static List<CommsNode> teamRelays(ServerLevel level, String teamId) {
        List<CommsNode> out = new ArrayList<>();
        for (FieldRelayBlockEntity relay : teamRelayEntities(level, teamId)) {
            BlockPos p = relay.getBlockPos();
            out.add(new CommsNode(
                    "fr:" + p.asLong(),
                    relay.teamId(),
                    Conv.core(net.minecraft.world.phys.Vec3.atCenterOf(p).add(0, 1.0, 0)),
                    CommsNode.NodeKind.FIELD_RELAY,
                    FieldRelayBlockEntity.RELAY_RANGE,
                    0.0,
                    relay.isOperational(),
                    sampleOverburden(level, p.above()),
                    sampleJamming(level, p, teamId),
                    Set.of()));
        }
        long now = level.getGameTime();
        long clock = level.getDefaultClockTime();
        for (RadioRegistry.Relay relay : DimensionInterference.isScrambled(level) ? List.<RadioRegistry.Relay>of()
                : RadioRegistry.get(level).unloadedRelays(level, teamId == null ? "" : teamId)) {
            BlockPos p = relay.pos();
            out.add(new CommsNode(
                    "fr:" + p.asLong(),
                    relay.team(),
                    Conv.core(net.minecraft.world.phys.Vec3.atCenterOf(p).add(0, 1.0, 0)),
                    CommsNode.NodeKind.FIELD_RELAY,
                    FieldRelayBlockEntity.RELAY_RANGE,
                    0.0,
                    FieldPower.runs(relay.power().chargeAt(now, clock), relay.running()),
                    relay.overburden(),
                    sampleJamming(level, p, teamId),
                    Set.of()));
        }
        return out;
    }

    /**
     * How well a field camera or relay gets through to a base, 0 to 1: the best of the antennas given,
     * directly or through relays. None of the land involved needs to be loaded.
     *
     * @param overburden roof and rock above the sender, as {@link #sampleOverburden}
     */
    public static double signalToBase(ServerLevel level, String teamId, BlockPos from, double overburden,
                                      List<RadioRegistry.Receiver> antennas, List<CommsNode> relays) {
        if (antennas.isEmpty() || DimensionInterference.isScrambled(level)) {
            return 0.0;
        }
        CommsMesh.Endpoint sender = new CommsMesh.Endpoint(Conv.core(net.minecraft.world.phys.Vec3.atCenterOf(from)),
                FIELD_RADIO_RANGE, overburden, sampleJamming(level, from, teamId), 0.0);
        double best = 0.0;
        for (RadioRegistry.Receiver antenna : antennas) {
            CommsMesh.MeshLink link = CommsMesh.connectEndpoints(sender, new CommsMesh.Endpoint(
                    Conv.core(net.minecraft.world.phys.Vec3.atCenterOf(antenna.pos())), antenna.range(),
                    antenna.overburden(), sampleJamming(level, antenna.pos(), teamId), 0.0), relays);
            if (link.connected()) {
                best = Math.max(best, link.snr());
            }
        }
        return best;
    }

    /** The same, to any of the team's antennas. */
    public static double signalToBase(ServerLevel level, String teamId, BlockPos from) {
        return signalToBase(level, teamId, from, sampleOverburden(level, from),
                RadioRegistry.get(level).receivers(level, teamId), teamRelays(level, teamId));
    }

    /**
     * Evaluates an endpoint's live datalink to its team's comms mesh (including nearby
     * {@code :modern-engineering} antennas/SATCOM uplinks).
     */
    public static CommsMesh.MeshLink evaluateToMesh(ServerLevel level, String teamId,
                                                    net.minecraft.world.phys.Vec3 pos,
                                                    double directRange, double jamResistance) {
        if (DimensionInterference.isScrambled(level)) {
            return scrambledLink();
        }
        BlockPos bp = BlockPos.containing(pos);
        double overburden = sampleOverburden(level, bp);
        double jam = sampleJamming(level, bp, teamId);
        CommsMesh.Endpoint ep = new CommsMesh.Endpoint(Conv.core(pos), directRange, overburden, jam, jamResistance);

        List<CommsNode> relays = teamRelays(level, teamId);
        CommsMesh.MeshLink best = CommsMesh.connectToMesh(ep, relays);

        // Also check nearby powered ModernEngineering RF/SATCOM ground antennas as Tier-2 TOC relays.
        EngineeringNetworkApi.UavLinkStatus engSat = EngineeringNetworkApi.evaluateUavLink(
                level, bp, bp, RadioPropagation.AntennaTier.SATELLITE, true);
        if (engSat.linked() && engSat.activeTier() != RadioPropagation.AntennaTier.SHORT) {
            double engSnr = Math.max(0.0, (engSat.signalPercent() / 100.0)
                    * (overburden > 18.0 ? 0.3 : 1.0)
                    - jam * (1.0 - (engSat.activeTier() == RadioPropagation.AntennaTier.SATELLITE ? 0.70 : jamResistance)));
            if (engSnr > best.snr()) {
                var sig = new com.conasg.modernwarfare.core.comms.RfAttenuation.RfSignal(
                        Math.max(0.0, Math.min(1.0, engSnr)), 1.0, 1.0, jam, jam >= 0.20);
                best = new CommsMesh.MeshLink(sig, true, 1, "toc:" + engSat.activeTier().name());
            }
        }
        return best;
    }

    /**
     * Evaluates best RF connectivity between two world endpoints (Player A &harr; Player B voice,
     * or Operator &harr; Drone FPV link) across direct RF and multi-hop team relays.
     */
    public static CommsMesh.MeshLink evaluatePointToPoint(ServerLevel level, String teamId,
                                                          net.minecraft.world.phys.Vec3 aPos, double aRange, double aJamRes,
                                                          net.minecraft.world.phys.Vec3 bPos, double bRange, double bJamRes) {
        if (DimensionInterference.isScrambled(level)) {
            return scrambledLink();
        }
        BlockPos aBlock = BlockPos.containing(aPos);
        BlockPos bBlock = BlockPos.containing(bPos);
        CommsMesh.Endpoint a = new CommsMesh.Endpoint(
                Conv.core(aPos), aRange, sampleOverburden(level, aBlock), sampleJamming(level, aBlock, teamId), aJamRes);
        CommsMesh.Endpoint b = new CommsMesh.Endpoint(
                Conv.core(bPos), bRange, sampleOverburden(level, bBlock), sampleJamming(level, bBlock, teamId), bJamRes);
        return CommsMesh.connectEndpoints(a, b, teamRelays(level, teamId));
    }

    /**
     * Samples weighted structural/rock overburden above {@code pos} (0 in open air, high inside
     * deep caves or reinforced concrete bunkers). Never force-loads unloaded chunks.
     */
    public static double sampleOverburden(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return 0.0;
        }
        int surfaceY = level.getHeight(Heightmap.Types.WORLD_SURFACE, pos.getX(), pos.getZ());
        int depth = surfaceY - (pos.getY() + 1);
        if (depth <= 0) {
            return 0.0;
        }
        int scan = Math.min(depth, MAX_OVERBURDEN_SCAN);
        double weighted = 0.0;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos(pos.getX(), pos.getY() + 1, pos.getZ());
        for (int i = 0; i < scan; i++) {
            BlockState state = level.getBlockState(cursor);
            if (!state.isAir() && !state.getCollisionShape(level, cursor).isEmpty()) {
                float destroy = state.getDestroySpeed(level, cursor);
                if (destroy < 0 || destroy >= 8.0f) {
                    weighted += 2.2; // reinforced concrete / obsidian / heavy metal bunker
                } else if (destroy >= 1.5f) {
                    weighted += 1.0; // stone / brick / ore
                } else {
                    weighted += 0.45; // dirt / wood / thin roof
                }
            }
            cursor.move(0, 1, 0);
        }
        if (depth > MAX_OVERBURDEN_SCAN) {
            weighted += (depth - MAX_OVERBURDEN_SCAN) * 0.8;
        }
        return weighted;
    }

    /** Samples enemy EW jamming intensity in {@code [0, 1]} at {@code pos}. */
    public static double sampleJamming(ServerLevel level, BlockPos pos, String friendlyTeamId) {
        if (DimensionInterference.isScrambled(level)) {
            return 1.0;
        }
        double maxJam = 0.0;
        for (JammerBlockEntity jammer : JammerBlockEntity.activeJammers()) {
            if (jammer.isRemoved() || jammer.getLevel() != level || !jammer.isEmitting()) {
                continue;
            }
            if (!friendlyTeamId.isEmpty() && friendlyTeamId.equals(jammer.teamId())) {
                continue; // friendly jammers spare friendly comms
            }
            double dist = Math.sqrt(jammer.getBlockPos().distSqr(pos));
            double radius = JammerBlockEntity.RANGE;
            if (dist < radius) {
                double strength = 1.0 - (dist / Math.max(1.0, radius));
                maxJam = Math.max(maxJam, strength);
            }
        }
        return maxJam;
    }

    private static CommsMesh.MeshLink scrambledLink() {
        var sig = new com.conasg.modernwarfare.core.comms.RfAttenuation.RfSignal(0.0, 0.0, 0.0, 1.0, true);
        return new CommsMesh.MeshLink(sig, false, 0, "");
    }

    private static boolean matchesTeam(String queryTeam, String nodeTeam) {
        if (queryTeam == null || queryTeam.isEmpty()) {
            return nodeTeam == null || nodeTeam.isEmpty();
        }
        return queryTeam.equals(nodeTeam);
    }
}
