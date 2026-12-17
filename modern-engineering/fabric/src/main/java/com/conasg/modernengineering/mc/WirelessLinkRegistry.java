package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.api.EngineeringNetworkApi;
import com.conasg.modernengineering.core.BlockCoord;
import com.conasg.modernengineering.core.RadioPropagation;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-dimension live registry of {@link WirelessTransceiverBlockEntity} base units.
 * Evaluates two-part radio links via their wired outdoor antennas, mandatory SHA-256 encryption
 * keys, jamming zones, range caps (100m short-range vs unlimited long-range), and 3D terrain LOS.
 */
public final class WirelessLinkRegistry {

    private static final Map<ResourceKey<Level>, Set<WirelessTransceiverBlockEntity>> BY_LEVEL = new ConcurrentHashMap<>();

    private WirelessLinkRegistry() {
    }

    public record PeerEvaluation(List<BlockCoord> peerBaseCoords, int bestSignalPercent, String statusReason) {
    }

    public static void register(WirelessTransceiverBlockEntity be) {
        Level level = be.getLevel();
        if (level == null || level.isClientSide()) {
            return;
        }
        BY_LEVEL.computeIfAbsent(level.dimension(), k -> ConcurrentHashMap.newKeySet()).add(be);
    }

    public static void unregister(WirelessTransceiverBlockEntity be) {
        Level level = be.getLevel();
        if (level == null) {
            for (Set<WirelessTransceiverBlockEntity> set : BY_LEVEL.values()) {
                set.remove(be);
            }
            return;
        }
        Set<WirelessTransceiverBlockEntity> set = BY_LEVEL.get(level.dimension());
        if (set != null) {
            set.remove(be);
        }
    }

    public static void clearAll() {
        BY_LEVEL.clear();
    }

    /** Fast lookup of active paired wireless peers for {@link LevelTopologyContext}. */
    public static List<BlockCoord> activePeers(ServerLevel level, BlockPos origin) {
        if (!(level.getBlockEntity(origin) instanceof WirelessTransceiverBlockEntity self)) {
            return Collections.emptyList();
        }
        return self.cachedPeers();
    }

    /**
     * Full terrain-aware radio evaluation run periodically (~every 20 ticks) by each base unit.
     */
    public static PeerEvaluation evaluatePeers(ServerLevel level, WirelessTransceiverBlockEntity self) {
        if (DimensionInterference.isScrambled(level)) {
            return new PeerEvaluation(List.of(), 0, DimensionInterference.SHORT_TAG);
        }
        RadioPropagation.AntennaTier myTier = self.antennaTier();
        BlockPos myTip = self.antennaTipPos();
        if (myTier == RadioPropagation.AntennaTier.NONE || myTip == null) {
            return new PeerEvaluation(List.of(), 0, "NO ANTENNA");
        }
        if (!self.hasKey()) {
            return new PeerEvaluation(List.of(), 0, "KEY REQUIRED");
        }
        if (!self.isPowered()) {
            return new PeerEvaluation(List.of(), 0, "NO POWER");
        }
        if (self.isJammed()) {
            return new PeerEvaluation(List.of(), 0, "JAMMED");
        }

        RadioPropagation.TerrainSampler sampler = levelSampler(level);
        if (myTier == RadioPropagation.AntennaTier.SATELLITE) {
            if (!RadioPropagation.hasClearSky(toCoord(myTip), sampler)) {
                return new PeerEvaluation(List.of(), 0, "SKY OBSTRUCTED");
            }
        } else if (RadioPropagation.countOverheadSolids(toCoord(myTip), sampler) >= 4) {
            return new PeerEvaluation(List.of(), 0, "ANTENNA BURIED");
        }

        Set<WirelessTransceiverBlockEntity> candidates = BY_LEVEL.get(level.dimension());
        if (candidates == null || candidates.size() < 2) {
            return new PeerEvaluation(List.of(), 0, "STANDBY");
        }

        String keyHash = self.keyHash();
        List<BlockCoord> linkedPeers = new ArrayList<>();
        int bestSignal = 0;
        String bestReason = "STANDBY";
        String bestFailure = null;

        for (WirelessTransceiverBlockEntity other : candidates) {
            if (other == self || other.isRemoved() || other.getLevel() != level) {
                continue;
            }
            if (!keyHash.equals(other.keyHash()) || !other.isPowered()) {
                continue;
            }
            RadioPropagation.AntennaTier otherTier = other.antennaTier();
            BlockPos otherTip = other.antennaTipPos();
            if (otherTier == RadioPropagation.AntennaTier.NONE || otherTip == null) {
                continue;
            }
            boolean bothSatcom = myTier == RadioPropagation.AntennaTier.SATELLITE
                    && otherTier == RadioPropagation.AntennaTier.SATELLITE;
            double jamIntensity = Math.max(
                    Math.max(EngineeringNetworkApi.jammingIntensity(level, self.getBlockPos()),
                            EngineeringNetworkApi.jammingIntensity(level, myTip)),
                    Math.max(EngineeringNetworkApi.jammingIntensity(level, other.getBlockPos()),
                            EngineeringNetworkApi.jammingIntensity(level, otherTip)));
            if (bothSatcom) {
                if (jamIntensity > RadioPropagation.SATCOM_JAM_RESISTANCE) {
                    bestFailure = "JAMMED";
                    continue;
                }
            } else {
                if (jamIntensity > 0.0 || EngineeringNetworkApi.isLinkJammed(level, myTip, otherTip)) {
                    bestFailure = "JAMMED";
                    continue;
                }
            }
            RadioPropagation.LinkQuality q = RadioPropagation.evaluate(
                    myTier, toCoord(myTip), otherTier, toCoord(otherTip), sampler);
            if (q.linked()) {
                int effectiveSig = q.signalPercent();
                String effectiveReason = q.reason();
                if (bothSatcom && jamIntensity > 0.0) {
                    effectiveSig = Math.max(20, effectiveSig - (int) Math.round(jamIntensity * 65.0));
                    effectiveReason = "SATCOM DEGRADED";
                }
                BlockPos otherBase = other.getBlockPos();
                linkedPeers.add(new BlockCoord(otherBase.getX(), otherBase.getY(), otherBase.getZ()));
                if (effectiveSig > bestSignal) {
                    bestSignal = effectiveSig;
                    bestReason = effectiveReason;
                }
            } else if (bestFailure == null) {
                bestFailure = q.reason();
            }
        }

        if (!linkedPeers.isEmpty()) {
            return new PeerEvaluation(linkedPeers, bestSignal, bestReason);
        }
        return new PeerEvaluation(List.of(), 0, bestFailure != null ? bestFailure : "STANDBY");
    }

    /**
     * Finds the highest-tier powered, non-EMP'd ground station transceiver within {@code radius}
     * blocks of {@code operatorPos} (used by UAV controllers and command stations).
     */
    @org.jetbrains.annotations.Nullable
    public static WirelessTransceiverBlockEntity findBestGroundStation(
            ServerLevel level, BlockPos operatorPos, double radius) {
        if (DimensionInterference.isScrambled(level)) {
            return null;
        }
        Set<WirelessTransceiverBlockEntity> candidates = BY_LEVEL.get(level.dimension());
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }
        double maxDistSq = radius * radius;
        WirelessTransceiverBlockEntity best = null;
        RadioPropagation.AntennaTier bestTier = RadioPropagation.AntennaTier.NONE;
        double bestDistSq = Double.MAX_VALUE;
        for (WirelessTransceiverBlockEntity tx : candidates) {
            if (tx.isRemoved() || tx.getLevel() != level || tx.isEmpDisabled() || !tx.isPowered()) {
                continue;
            }
            RadioPropagation.AntennaTier tier = tx.antennaTier();
            if (tier == RadioPropagation.AntennaTier.NONE || tx.antennaTipPos() == null) {
                continue;
            }
            double dSq = tx.getBlockPos().distSqr(operatorPos);
            if (dSq > maxDistSq) {
                continue;
            }
            if (tier.isHigherThan(bestTier) || (tier == bestTier && dSq < bestDistSq)) {
                best = tx;
                bestTier = tier;
                bestDistSq = dSq;
            }
        }
        return best;
    }

    public static RadioPropagation.TerrainSampler levelSampler(ServerLevel level) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        return new RadioPropagation.TerrainSampler() {
            @Override
            public boolean isLoaded(int bx, int bz) {
                return level.hasChunk(bx >> 4, bz >> 4);
            }

            @Override
            public boolean isSolid(int bx, int by, int bz) {
                if (by < level.getMinY() || by >= level.getMaxY()) {
                    return false;
                }
                cursor.set(bx, by, bz);
                BlockState s = level.getBlockState(cursor);
                if (s.isAir()
                        || s.getBlock() instanceof ShortRangeAntennaBlock
                        || s.getBlock() instanceof LongRangeAntennaBlock
                        || s.getBlock() instanceof SatelliteDishBlock) {
                    return false;
                }
                return !s.getCollisionShape(level, cursor).isEmpty();
            }
        };
    }

    private static BlockCoord toCoord(BlockPos pos) {
        return new BlockCoord(pos.getX(), pos.getY(), pos.getZ());
    }
}
