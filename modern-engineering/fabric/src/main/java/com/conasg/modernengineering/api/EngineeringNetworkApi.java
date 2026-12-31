package com.conasg.modernengineering.api;

import com.conasg.modernengineering.core.BlockCoord;
import com.conasg.modernengineering.core.CableDomain;
import com.conasg.modernengineering.core.CableEndpoint;
import com.conasg.modernengineering.core.CableState;
import com.conasg.modernengineering.core.CableTension;
import com.conasg.modernengineering.core.CableType;
import com.conasg.modernengineering.core.CircuitGraph;
import com.conasg.modernengineering.core.NetworkIdentity;
import com.conasg.modernengineering.core.RadioPropagation;
import com.conasg.modernengineering.core.Vec3d;
import com.conasg.modernengineering.mc.CableWorldManager;
import com.conasg.modernengineering.mc.LevelTopologyContext;
import com.conasg.modernengineering.mc.WirelessLinkRegistry;
import com.conasg.modernengineering.mc.WirelessTransceiverBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Clean public integration facade for external mods (e.g. Modern Warfare / Ordnance) to query
 * physical + wireless Power/Data connectivity, discover {@link NetworkDevice}s filtered by named
 * VLAN, optional Network Key, and global ON/OFF mute state, register EW jamming sources, rename
 * devices, programmatically wire test spans, and sever cables from blast waves.
 */
public final class EngineeringNetworkApi {

    private static final List<JammingSource> JAMMING_SOURCES = new CopyOnWriteArrayList<>();

    private EngineeringNetworkApi() {
    }

    /** Registers an external wireless jamming source (e.g., Ordnance's EW Jammer). */
    public static void registerJammingSource(JammingSource source) {
        if (source != null) {
            JAMMING_SOURCES.add(source);
        }
    }

    /** True if any registered jamming source currently jams radio signals at {@code pos}. */
    public static boolean isPositionJammed(ServerLevel level, BlockPos pos) {
        if (DimensionInterference.isScrambled(level)) {
            return true;
        }
        for (JammingSource source : JAMMING_SOURCES) {
            if (source.isJammed(level, pos)) {
                return true;
            }
        }
        return false;
    }

    /** Continuous EW jamming intensity in {@code [0.0, 1.0]} at {@code pos} (0 = clear, 1 = point-blank). */
    public static double jammingIntensity(ServerLevel level, BlockPos pos) {
        if (DimensionInterference.isScrambled(level)) {
            return 1.0;
        }
        double peak = 0.0;
        for (JammingSource source : JAMMING_SOURCES) {
            double v = source.jammingIntensity(level, pos);
            if (v > peak) {
                peak = v;
            }
        }
        return Math.max(0.0, Math.min(1.0, peak));
    }

    /** Result of evaluating a live ground-to-UAV control/downlink connection. */
    public record UavLinkStatus(
            boolean linked,
            int signalPercent,
            RadioPropagation.AntennaTier activeTier,
            double effectiveMaxRange,
            String reason
    ) {
    }

    public static final double GROUND_STATION_RADIUS = 32.0;

    /**
     * Evaluates a live UAV datalink from the operator's position (automatically boosting to the
     * highest-tier powered ground {@link WirelessTransceiverBlockEntity} antenna within
     * {@value #GROUND_STATION_RADIUS} blocks, or falling back to handheld 150 m RF).
     */
    public static UavLinkStatus evaluateUavLink(
            ServerLevel level,
            BlockPos operatorPos,
            BlockPos uavPos,
            RadioPropagation.AntennaTier uavCommsTier,
            boolean consumeGroundPower
    ) {
        RadioPropagation.AntennaTier effectiveUav =
                uavCommsTier == null || uavCommsTier == RadioPropagation.AntennaTier.NONE
                        ? RadioPropagation.AntennaTier.SHORT : uavCommsTier;

        if (DimensionInterference.isScrambled(level)) {
            return new UavLinkStatus(false, 0, effectiveUav, 0.0, DimensionInterference.SHORT_TAG);
        }

        WirelessTransceiverBlockEntity station =
                WirelessLinkRegistry.findBestGroundStation(level, operatorPos, GROUND_STATION_RADIUS);

        RadioPropagation.AntennaTier groundTier = RadioPropagation.AntennaTier.NONE;
        BlockPos groundTip = operatorPos;
        BlockPos stationTip = station != null ? station.antennaTipPos() : null;
        if (station != null && stationTip != null) {
            if (!consumeGroundPower || station.consumeUavUplinkPower()) {
                groundTier = station.antennaTier();
                groundTip = stationTip;
            }
        }

        RadioPropagation.AntennaTier effGround =
                groundTier == RadioPropagation.AntennaTier.NONE ? RadioPropagation.AntennaTier.SHORT : groundTier;
        RadioPropagation.AntennaTier activeTier =
                effGround.ordinal() <= effectiveUav.ordinal() ? effGround : effectiveUav;

        RadioPropagation.TerrainSampler sampler = WirelessLinkRegistry.levelSampler(level);
        RadioPropagation.LinkQuality q = RadioPropagation.evaluateAirLink(
                groundTier,
                new BlockCoord(groundTip.getX(), groundTip.getY(), groundTip.getZ()),
                effectiveUav,
                new BlockCoord(uavPos.getX(), uavPos.getY(), uavPos.getZ()),
                sampler
        );

        // If the ground SATCOM dish has obstructed sky, try falling back to handheld 150 m RF if close enough
        if (!q.linked() && activeTier == RadioPropagation.AntennaTier.SATELLITE && "SKY OBSTRUCTED".equals(q.reason())) {
            double directDist = Math.sqrt(operatorPos.distSqr(uavPos));
            if (directDist <= RadioPropagation.SHORT_RANGE_MAX) {
                RadioPropagation.LinkQuality fallback = RadioPropagation.evaluateAirLink(
                        RadioPropagation.AntennaTier.NONE,
                        new BlockCoord(operatorPos.getX(), operatorPos.getY(), operatorPos.getZ()),
                        RadioPropagation.AntennaTier.SHORT,
                        new BlockCoord(uavPos.getX(), uavPos.getY(), uavPos.getZ()),
                        sampler
                );
                if (fallback.linked()) {
                    return new UavLinkStatus(true, fallback.signalPercent(), RadioPropagation.AntennaTier.SHORT,
                            RadioPropagation.SHORT_RANGE_MAX, "SKY OBSTRUCTED (RF-S)");
                }
            }
        }

        return new UavLinkStatus(q.linked(), q.signalPercent(), activeTier, activeTier.maxRange(), q.reason());
    }

    /** True if a wireless radio link between {@code a} and {@code b} is jammed at either end or its midpoint. */
    public static boolean isLinkJammed(ServerLevel level, BlockPos a, BlockPos b) {
        if (isPositionJammed(level, a) || isPositionJammed(level, b)) {
            return true;
        }
        BlockPos mid = new BlockPos(
                (a.getX() + b.getX()) >> 1,
                (a.getY() + b.getY()) >> 1,
                (a.getZ() + b.getZ()) >> 1
        );
        return isPositionJammed(level, mid);
    }

    /** Global per-device Data ON/OFF state controlled from any Data Network Monitor. */
    public static boolean isDeviceDataEnabled(ServerLevel level, BlockPos pos) {
        return CableWorldManager.get(level).isDeviceDataEnabled(pos);
    }

    public static void setDeviceDataEnabled(ServerLevel level, BlockPos pos, boolean enabled) {
        CableWorldManager.get(level).setDeviceDataEnabled(pos, enabled);
    }

    /** Custom display label override for any networked block (e.g. via Name Tag or monitor). */
    @Nullable
    public static String customLabel(ServerLevel level, BlockPos pos) {
        return CableWorldManager.get(level).customLabel(pos);
    }

    public static void setCustomLabel(ServerLevel level, BlockPos pos, @Nullable String label) {
        BlockPos canonical = canonicalDevicePos(level, pos);
        CableWorldManager.get(level).setCustomLabel(canonical, label);
    }

    /** Resolves multi-block devices to their canonical master position. */
    public static BlockPos canonicalDevicePos(ServerLevel level, BlockPos pos) {
        if (level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof NetworkDevice dev) {
            return dev.networkCanonicalPos(pos).immutable();
        }
        return pos.immutable();
    }

    /** Effective VLAN + optional Network Key for any block (respecting Network Configurator assignments). */
    public static NetworkIdentity effectiveIdentity(ServerLevel level, BlockPos pos) {
        BlockPos canonical = canonicalDevicePos(level, pos);
        NetworkIdentity fallback = NetworkIdentity.OPEN;
        if (level.hasChunkAt(canonical) && level.getBlockEntity(canonical) instanceof NetworkDevice dev) {
            fallback = dev.networkIdentity();
        }
        return CableWorldManager.get(level).effectiveIdentity(canonical, fallback);
    }

    /** Assigns a persistent VLAN + optional Network Key to any device block. */
    public static void setDeviceIdentity(ServerLevel level, BlockPos pos, NetworkIdentity identity) {
        BlockPos canonical = canonicalDevicePos(level, pos);
        CableWorldManager.get(level).setDeviceIdentity(canonical, identity);
        if (level.hasChunkAt(canonical) && level.getBlockEntity(canonical) instanceof com.conasg.modernengineering.mc.EngineeringMonitorBlockEntity mon) {
            com.conasg.modernengineering.mc.EngineeringMonitorBlockEntity master = mon.master();
            if (master != null) {
                master.updateVlanAndKey(level, identity.vlan(), identity.networkKey());
            }
        }
    }

    /** Returns all blocks reachable from {@code origin} on the {@link CableDomain#POWER} circuit. */
    public static Set<BlockPos> reachablePowerNodes(ServerLevel level, BlockPos origin) {
        return CableWorldManager.connectedBlocks(level, origin, CableDomain.POWER);
    }

    /**
     * Returns all blocks reachable from {@code origin} on the {@link CableDomain#DATA} circuit
     * (across Data/Combined cables, Junction Hubs, Insulators, Cable Racks, Conduit Glands, and
     * active encrypted Wireless Radio Bridges).
     */
    public static Set<BlockPos> reachableDataNodes(ServerLevel level, BlockPos origin) {
        return CableWorldManager.connectedBlocks(level, origin, CableDomain.DATA);
    }

    /**
     * Finds all reachable, unmuted BlockEntities of type {@code targetClass} on the
     * {@link CableDomain#DATA} network from {@code origin}. If both caller and target implement
     * {@link NetworkDevice}, also enforces VLAN and optional Network Key matching.
     */
    public static <T extends BlockEntity> List<T> reachableDataBlockEntities(
            ServerLevel level,
            BlockPos origin,
            Class<T> targetClass,
            NetworkIdentity callerIdentity
    ) {
        if (!isDeviceDataEnabled(level, origin)) {
            return List.of();
        }
        Set<BlockPos> nodes = reachableDataNodes(level, origin);
        List<T> out = new ArrayList<>();
        for (BlockPos pos : nodes) {
            if (pos.equals(origin) || !level.hasChunkAt(pos)) {
                continue;
            }
            if (!isDeviceDataEnabled(level, pos)) {
                continue;
            }
            BlockEntity be = level.getBlockEntity(pos);
            if (!targetClass.isInstance(be)) {
                continue;
            }
            if (be instanceof NetworkDevice dev) {
                BlockPos canonical = dev.networkCanonicalPos(pos).immutable();
                NetworkIdentity devId = CableWorldManager.get(level).effectiveIdentity(canonical, dev.networkIdentity());
                if (!callerIdentity.canCommunicateWith(devId)) {
                    continue;
                }
            }
            out.add(targetClass.cast(be));
        }
        return out;
    }

    /**
     * Queries all reachable {@link NetworkDevice} block entities on the {@link CableDomain#DATA}
     * network from {@code origin} whose {@link NetworkIdentity} can communicate with {@code callerIdentity}.
     * Includes globally muted devices so Data Monitors can still display and re-enable them.
     */
    public static List<NetworkDeviceSnapshot> queryDevices(
            ServerLevel level,
            BlockPos origin,
            NetworkIdentity callerIdentity
    ) {
        CableWorldManager manager = CableWorldManager.get(level);
        CircuitGraph.TraceResult trace = CircuitGraph.traceFromBlock(
                new BlockCoord(origin.getX(), origin.getY(), origin.getZ()),
                CableDomain.DATA,
                manager.allCables(),
                new LevelTopologyContext(level)
        );
        List<NetworkDeviceSnapshot> out = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();

        for (BlockCoord coord : trace.anchorBlocks()) {
            BlockPos pos = new BlockPos(coord.x(), coord.y(), coord.z());
            if (pos.equals(origin) || !level.hasChunkAt(pos)) {
                continue;
            }
            BlockEntity be = level.getBlockEntity(pos);
            if (!(be instanceof NetworkDevice device)) {
                continue;
            }
            BlockPos canonical = device.networkCanonicalPos(pos).immutable();
            if (canonical.equals(origin) || !seen.add(canonical)) {
                continue;
            }
            // Prefer reading from the canonical master block entity when available
            if (!canonical.equals(pos) && level.hasChunkAt(canonical)
                    && level.getBlockEntity(canonical) instanceof NetworkDevice masterDev) {
                device = masterDev;
            }
            NetworkIdentity devId = manager.effectiveIdentity(canonical, device.networkIdentity());
            if (!callerIdentity.canCommunicateWith(devId)) {
                continue;
            }
            boolean wireless = trace.wirelessReachedBlocks().contains(coord);
            String custom = manager.customLabel(canonical);
            String displayName = (custom != null && !custom.isBlank()) ? custom : device.networkDisplayName();
            out.add(new NetworkDeviceSnapshot(
                    canonical,
                    device.networkDeviceType(),
                    displayName,
                    devId.vlan(),
                    device.networkStatus(),
                    device.networkStatusDetail(),
                    wireless
            ));
        }
        return out;
    }

    /**
     * Programmatically lays a settled flexible cable between two blocks (useful for GameTests,
     * structure generation, and scripted scenarios).
     */
    public static CableState connectBlocks(ServerLevel level, BlockPos a, BlockPos b, CableType type) {
        double r = type.spec().radius() + 0.02;
        CableEndpoint epA = CableEndpoint.pinned(
                new BlockCoord(a.getX(), a.getY(), a.getZ()),
                new Vec3d(a.getX() + 0.5, a.getY() + 1.0 + r, a.getZ() + 0.5),
                Vec3d.UP);
        CableEndpoint epB = CableEndpoint.pinned(
                new BlockCoord(b.getX(), b.getY(), b.getZ()),
                new Vec3d(b.getX() + 0.5, b.getY() + 1.0 + r, b.getZ() + 0.5),
                Vec3d.UP);
        return CableWorldManager.get(level).placeCable(level, type, epA, epB, CableTension.NORMAL);
    }

    /**
     * Physically severs any cables intersecting a blast sphere (for explosions / artillery / missiles).
     *
     * @return number of cables snapped
     */
    public static int severCablesInSphere(ServerLevel level, Vec3d center, double radius) {
        return CableWorldManager.get(level).severInSphere(level, center, radius);
    }

    /**
     * Triggers an Electromagnetic Pulse across all Modern Engineering infrastructure within
     * {@code radius} blocks of {@code center}:
     * <ul>
     *   <li>Jams &amp; disables Wireless Radio Base Units for {@code durationTicks}.</li>
     *   <li>Blacks out all Data &amp; Power Monitors with CRT malfunction static.</li>
     *   <li>Temporarily malfunctions Coal Generators &amp; Solar Panels (sparks, zero output).</li>
     *   <li>Drains all Battery Banks completely to {@code 0 E}.</li>
     *   <li>Trips all Breaker Panels in range to {@code OFF} (OPEN).</li>
     * </ul>
     *
     * @return total number of affected infrastructure blocks
     */
    public static int applyEmpPulse(ServerLevel level, BlockPos center, double radius, int durationTicks) {
        if (radius <= 0.0 || durationTicks <= 0) {
            return 0;
        }
        double clampedR = Math.min(256.0, radius);
        double rSq = clampedR * clampedR;
        int affected = 0;
        Set<BlockPos> trippedBreakers = new HashSet<>();

        // 1. Scan all loaded block entities in chunk radius (O(loaded BEs), fast even for huge EMPs)
        int minCx = (center.getX() - (int) Math.ceil(clampedR)) >> 4;
        int maxCx = (center.getX() + (int) Math.ceil(clampedR)) >> 4;
        int minCz = (center.getZ() - (int) Math.ceil(clampedR)) >> 4;
        int maxCz = (center.getZ() + (int) Math.ceil(clampedR)) >> 4;

        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                // Not hasChunk: that says yes to land still being made, and asking for it would stop the server
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) {
                    continue;
                }
                for (BlockEntity be : new ArrayList<>(chunk.getBlockEntities().values())) {
                    if (be.isRemoved()) {
                        continue;
                    }
                    BlockPos pos = be.getBlockPos();
                    if (pos.distSqr(center) > rSq) {
                        continue;
                    }
                    if (be instanceof com.conasg.modernengineering.mc.BatteryBankBlockEntity bat) {
                        bat.drainByEmp();
                        empSpark(level, pos);
                        affected++;
                    } else if (be instanceof com.conasg.modernengineering.mc.GeneratorBlockEntity gen) {
                        gen.applyEmpDisable(durationTicks);
                        empSpark(level, pos);
                        affected++;
                    } else if (be instanceof com.conasg.modernengineering.mc.SolarPanelBlockEntity solar) {
                        solar.applyEmpDisable(durationTicks);
                        empSpark(level, pos);
                        affected++;
                    } else if (be instanceof com.conasg.modernengineering.mc.WirelessTransceiverBlockEntity radio) {
                        radio.applyEmpDisable(durationTicks);
                        empSpark(level, pos);
                        affected++;
                    } else if (be instanceof com.conasg.modernengineering.mc.EngineeringMonitorBlockEntity mon) {
                        if (mon.isMaster()) {
                            mon.applyEmpDisable(durationTicks);
                            empSpark(level, pos);
                            affected++;
                        }
                    } else if (be instanceof com.conasg.modernengineering.mc.industrial.AbstractProcessorBlockEntity proc) {
                        proc.applyEmpDisable(durationTicks);
                        empSpark(level, pos);
                        affected++;
                    } else if (be instanceof com.conasg.modernengineering.mc.LightFixtureBlockEntity light) {
                        light.applyEmpDisable(durationTicks);
                        affected++;
                    }
                }
            }
        }

        // 2. Trip all wired Breaker Panels within full EMP radius (instantaneous via cable anchor index)
        for (CableState cable : CableWorldManager.get(level).allCables()) {
            if (cable.start().pinned() && cable.start().anchorBlock() != null) {
                BlockCoord c = cable.start().anchorBlock();
                BlockPos p = new BlockPos(c.x(), c.y(), c.z());
                if (p.distSqr(center) <= rSq && trippedBreakers.add(p) && tryTripBreaker(level, p)) {
                    affected++;
                }
            }
            if (cable.end().pinned() && cable.end().anchorBlock() != null) {
                BlockCoord c = cable.end().anchorBlock();
                BlockPos p = new BlockPos(c.x(), c.y(), c.z());
                if (p.distSqr(center) <= rSq && trippedBreakers.add(p) && tryTripBreaker(level, p)) {
                    affected++;
                }
            }
        }

        // 3. Also catch any standalone unwired Breaker Panels within a tight local radius (up to 40 blocks)
        int localR = (int) Math.min(40.0, Math.ceil(clampedR));
        int minY = Math.max(level.getMinY(), center.getY() - localR);
        int maxY = Math.min(level.getMaxY(), center.getY() + localR);
        for (int cx = (center.getX() - localR) >> 4; cx <= (center.getX() + localR) >> 4; cx++) {
            for (int cz = (center.getZ() - localR) >> 4; cz <= (center.getZ() + localR) >> 4; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                for (int cy = minY >> 4; chunk != null && cy <= maxY >> 4; cy++) {
                    // Nearly no part of the world has one, and each part knows which blocks it is made of
                    if (!chunk.getSection(level.getSectionIndexFromSectionY(cy)).maybeHas(EngineeringNetworkApi::isBreaker)) {
                        continue;
                    }
                    for (BlockPos p : BlockPos.betweenClosed(cx << 4, Math.max(minY, cy << 4), cz << 4,
                            (cx << 4) + 15, Math.min(maxY, (cy << 4) + 15), (cz << 4) + 15)) {
                        if (p.distSqr(center) <= Math.min(rSq, 3.0 * localR * localR) && isBreaker(chunk.getBlockState(p))) {
                            BlockPos imm = p.immutable();
                            if (Math.abs(p.getX() - center.getX()) <= localR && Math.abs(p.getZ() - center.getZ()) <= localR
                                    && trippedBreakers.add(imm) && tryTripBreaker(level, imm)) {
                                affected++;
                            }
                        }
                    }
                }
            }
        }
        return affected;
    }

    private static boolean isBreaker(BlockState state) {
        return state.getBlock() instanceof com.conasg.modernengineering.mc.BreakerPanelBlock;
    }

    private static boolean tryTripBreaker(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) {
            return false;
        }
        net.minecraft.world.level.block.state.BlockState st = level.getBlockState(pos);
        if (st.getBlock() instanceof com.conasg.modernengineering.mc.BreakerPanelBlock
                && st.getValue(com.conasg.modernengineering.mc.BreakerPanelBlock.CLOSED)) {
            level.setBlock(pos, st.setValue(com.conasg.modernengineering.mc.BreakerPanelBlock.CLOSED, false), 3);
            level.playSound(null, pos, net.minecraft.sounds.SoundEvents.LEVER_CLICK,
                    net.minecraft.sounds.SoundSource.BLOCKS, 0.8f, 0.55f);
            empSpark(level, pos);
            return true;
        }
        return false;
    }

    private static void empSpark(ServerLevel level, BlockPos pos) {
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK,
                pos.getX() + 0.5, pos.getY() + 0.8, pos.getZ() + 0.5,
                10, 0.35, 0.3, 0.35, 0.08);
    }
}
