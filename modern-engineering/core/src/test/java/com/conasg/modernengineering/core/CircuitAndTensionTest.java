package com.conasg.modernengineering.core;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CircuitAndTensionTest {

    @Test
    void circuitGraphBridgesConduitGlandStackWithoutCrosstalkOrLoopHang() {
        VoxelCollider emptyWorld = (x, y, z, sink) -> {
        };

        // Two-block thick concrete wall with a stacked Conduit Gland at (5,5,0) and (6,5,0)
        BlockCoord glandA = new BlockCoord(5, 5, 0);
        BlockCoord glandB = new BlockCoord(6, 5, 0);
        BlockCoord hubOut = new BlockCoord(0, 5, 0);
        BlockCoord radarOut = new BlockCoord(0, 5, 6);
        BlockCoord roomIn = new BlockCoord(12, 5, 0);

        // Power loop outside -> glandA -> glandB -> roomIn
        CableState p1 = CableInitializer.createSettled(UUID.randomUUID(), CableType.POWER,
                CableEndpoint.pinned(hubOut, new Vec3d(0.5, 5.5, 0.5), Vec3d.UP),
                CableEndpoint.pinned(glandA, new Vec3d(4.95, 5.5, 0.25), new Vec3d(-1, 0, 0)), emptyWorld);
        CableState pLoop = CableInitializer.createSettled(UUID.randomUUID(), CableType.COMBINED,
                CableEndpoint.pinned(hubOut, new Vec3d(0.5, 5.5, 0.5), Vec3d.UP),
                CableEndpoint.pinned(radarOut, new Vec3d(0.5, 5.5, 6.5), Vec3d.UP), emptyWorld);
        CableState pLoopBack = CableInitializer.createSettled(UUID.randomUUID(), CableType.POWER,
                CableEndpoint.pinned(radarOut, new Vec3d(0.5, 5.5, 6.5), Vec3d.UP),
                CableEndpoint.pinned(glandA, new Vec3d(4.95, 5.5, 0.25), new Vec3d(-1, 0, 0)), emptyWorld);
        CableState pIn = CableInitializer.createSettled(UUID.randomUUID(), CableType.POWER,
                CableEndpoint.pinned(glandB, new Vec3d(7.05, 5.5, 0.25), new Vec3d(1, 0, 0)),
                CableEndpoint.pinned(roomIn, new Vec3d(12.5, 5.5, 0.5), Vec3d.UP), emptyWorld);

        // Data wire sharing the EXACT SAME Junction Hub & Conduit Gland stack!
        CableState dOut = CableInitializer.createSettled(UUID.randomUUID(), CableType.DATA,
                CableEndpoint.pinned(hubOut, new Vec3d(0.5, 5.5, 0.5), Vec3d.UP),
                CableEndpoint.pinned(glandA, new Vec3d(4.95, 5.5, 0.75), new Vec3d(-1, 0, 0)), emptyWorld);
        CableState dIn = CableInitializer.createSettled(UUID.randomUUID(), CableType.DATA,
                CableEndpoint.pinned(glandB, new Vec3d(7.05, 5.5, 0.75), new Vec3d(1, 0, 0)),
                CableEndpoint.pinned(roomIn, new Vec3d(12.5, 5.5, 0.5), Vec3d.UP), emptyWorld);

        List<CableState> all = List.of(p1, pLoop, pLoopBack, pIn, dOut, dIn);

        CircuitGraph.TopologyContext topo = new CircuitGraph.TopologyContext() {
            @Override
            public boolean isMultiPortConnector(BlockCoord block) {
                return block.equals(hubOut) || block.equals(roomIn);
            }

            @Override
            public List<BlockCoord> conduitGlandChain(BlockCoord block) {
                if (block.equals(glandA) || block.equals(glandB)) {
                    return List.of(glandA, glandB);
                }
                return List.of();
            }
        };

        // Power trace traverses ring + 2-block gland stack -> reaches roomIn, includes NO Data cables!
        CircuitGraph.TraceResult powerTrace = CircuitGraph.traceFromCable(p1, all, topo);
        assertEquals(CableDomain.POWER, powerTrace.domain());
        assertEquals(Set.of(p1.id(), pLoop.id(), pLoopBack.id(), pIn.id()), powerTrace.cableIds());
        assertTrue(powerTrace.anchorBlocks().contains(roomIn));
        assertEquals(Set.of(glandA, glandB), powerTrace.glandBlocks());

        // Data trace traverses the same gland stack -> includes Data cables AND the Combined cable!
        CircuitGraph.TraceResult dataTrace = CircuitGraph.traceFromCable(dOut, all, topo);
        assertEquals(CableDomain.DATA, dataTrace.domain());
        assertEquals(Set.of(dOut.id(), dIn.id(), pLoop.id()), dataTrace.cableIds());
        assertTrue(dataTrace.anchorBlocks().contains(roomIn));
    }

    @Test
    void openBreakerBlocksPowerAndWirelessBridgesDataOnly() {
        VoxelCollider emptyWorld = (x, y, z, sink) -> {
        };
        BlockCoord gen = new BlockCoord(0, 5, 0);
        BlockCoord breaker = new BlockCoord(4, 5, 0);
        BlockCoord radioA = new BlockCoord(8, 5, 0);
        BlockCoord radioB = new BlockCoord(120, 12, 0);
        BlockCoord remoteRadar = new BlockCoord(126, 12, 0);

        CableState lineIn = CableInitializer.createSettled(UUID.randomUUID(), CableType.POWER,
                CableEndpoint.pinned(gen, new Vec3d(0.5, 5.5, 0.5), Vec3d.UP),
                CableEndpoint.pinned(breaker, new Vec3d(4.5, 5.8, 0.3), new Vec3d(0, 0, -1)), emptyWorld);
        CableState loadOut = CableInitializer.createSettled(UUID.randomUUID(), CableType.POWER,
                CableEndpoint.pinned(breaker, new Vec3d(4.5, 5.2, 0.3), new Vec3d(0, 0, -1)),
                CableEndpoint.pinned(radioA, new Vec3d(8.5, 5.5, 0.5), Vec3d.UP), emptyWorld);
        CableState remoteData = CableInitializer.createSettled(UUID.randomUUID(), CableType.COMBINED,
                CableEndpoint.pinned(radioB, new Vec3d(120.5, 12.5, 0.5), Vec3d.UP),
                CableEndpoint.pinned(remoteRadar, new Vec3d(126.5, 12.5, 0.5), Vec3d.UP), emptyWorld);

        List<CableState> all = List.of(lineIn, loadOut, remoteData);

        final boolean[] breakerClosed = {false};
        CircuitGraph.TopologyContext topo = new CircuitGraph.TopologyContext() {
            @Override
            public boolean isMultiPortConnector(BlockCoord block) {
                return (block.equals(breaker) && breakerClosed[0]) || block.equals(radioA) || block.equals(radioB);
            }

            @Override
            public boolean isOpenBreaker(BlockCoord block, CableDomain domain) {
                return domain == CableDomain.POWER && block.equals(breaker) && !breakerClosed[0];
            }

            @Override
            public List<BlockCoord> conduitGlandChain(BlockCoord block) {
                return List.of();
            }

            @Override
            public List<BlockCoord> wirelessDataPeers(BlockCoord block) {
                if (block.equals(radioA)) return List.of(radioB);
                if (block.equals(radioB)) return List.of(radioA);
                return List.of();
            }
        };

        // Open breaker stops power from reaching radioA
        CircuitGraph.TraceResult openPower = CircuitGraph.traceFromBlock(gen, CableDomain.POWER, all, topo);
        assertFalse(openPower.anchorBlocks().contains(radioA));

        // Closing breaker restores power to radioA (but wireless NEVER carries power to remoteRadar!)
        breakerClosed[0] = true;
        CircuitGraph.TraceResult closedPower = CircuitGraph.traceFromBlock(gen, CableDomain.POWER, all, topo);
        assertTrue(closedPower.anchorBlocks().contains(radioA));
        assertFalse(closedPower.anchorBlocks().contains(remoteRadar), "Wireless must NEVER carry power");

        // Wireless bridges DATA cleanly from radioA -> radioB -> remoteRadar!
        CircuitGraph.TraceResult wirelessData = CircuitGraph.traceFromBlock(radioA, CableDomain.DATA, all, topo);
        assertTrue(wirelessData.anchorBlocks().contains(remoteRadar));
        assertTrue(wirelessData.wirelessReachedBlocks().contains(remoteRadar));

        // KeyHasher produces deterministic 64-char one-way SHA-256 hex digests
        String h1 = KeyHasher.hashKey("ALPHA-99");
        String h2 = KeyHasher.hashKey(" ALPHA-99 ");
        String h3 = KeyHasher.hashKey("ALPHA-98");
        assertEquals(64, h1.length());
        assertEquals(h1, h2);
        assertNotEquals(h1, h3);
        assertEquals("", KeyHasher.hashKey("   "));
    }

    @Test
    void radioPropagationEnforcesRangeBuriedCheckAndTerrainLos() {
        // Empty open sky world
        RadioPropagation.TerrainSampler openSky = new RadioPropagation.TerrainSampler() {
            @Override
            public boolean isLoaded(int bx, int bz) {
                return true;
            }

            @Override
            public boolean isSolid(int bx, int by, int bz) {
                return false;
            }
        };

        BlockCoord a = new BlockCoord(0, 70, 0);
        BlockCoord nearB = new BlockCoord(120, 70, 0);
        BlockCoord beyondShort = new BlockCoord(200, 70, 0);
        BlockCoord midLong = new BlockCoord(750, 80, 0);
        BlockCoord beyondLong = new BlockCoord(1100, 80, 0);
        BlockCoord globalSat = new BlockCoord(5000, 90, 0);

        // Short-range links cleanly inside 150m, fails outside 150m
        RadioPropagation.LinkQuality shortOk = RadioPropagation.evaluate(
                RadioPropagation.AntennaTier.SHORT, a, RadioPropagation.AntennaTier.SHORT, nearB, openSky);
        assertTrue(shortOk.linked());
        assertTrue(shortOk.signalPercent() >= 70);

        RadioPropagation.LinkQuality shortTooFar = RadioPropagation.evaluate(
                RadioPropagation.AntennaTier.SHORT, a, RadioPropagation.AntennaTier.LONG, beyondShort, openSky);
        assertFalse(shortTooFar.linked());
        assertEquals("OUT OF RANGE", shortTooFar.reason());

        // Long-range mast links up to 850m, rejects 1,100m
        RadioPropagation.LinkQuality longOk = RadioPropagation.evaluate(
                RadioPropagation.AntennaTier.LONG, a, RadioPropagation.AntennaTier.LONG, midLong, openSky);
        assertTrue(longOk.linked());
        assertTrue(longOk.signalPercent() >= 70);

        RadioPropagation.LinkQuality longTooFar = RadioPropagation.evaluate(
                RadioPropagation.AntennaTier.LONG, a, RadioPropagation.AntennaTier.LONG, beyondLong, openSky);
        assertFalse(longTooFar.linked());
        assertEquals("OUT OF RANGE", longTooFar.reason());

        // SATCOM <-> SATCOM links across 5,000+ blocks with clear sky, even over mountains!
        RadioPropagation.LinkQuality satOk = RadioPropagation.evaluate(
                RadioPropagation.AntennaTier.SATELLITE, a, RadioPropagation.AntennaTier.SATELLITE, globalSat, openSky);
        assertTrue(satOk.linked());
        assertEquals(100, satOk.signalPercent());
        assertEquals("SATCOM LOCK", satOk.reason());

        // Even a SINGLE roof block directly above a SATCOM dish breaks orbital lock!
        RadioPropagation.TerrainSampler singleRoofBlock = new RadioPropagation.TerrainSampler() {
            @Override
            public boolean isLoaded(int bx, int bz) {
                return true;
            }

            @Override
            public boolean isSolid(int bx, int by, int bz) {
                return bx == 0 && bz == 0 && by == 75;
            }
        };
        RadioPropagation.LinkQuality satBlocked = RadioPropagation.evaluate(
                RadioPropagation.AntennaTier.SATELLITE, a, RadioPropagation.AntennaTier.SATELLITE, globalSat, singleRoofBlock);
        assertFalse(satBlocked.linked());
        assertEquals("SKY OBSTRUCTED", satBlocked.reason());

        // Buried underground RF antenna (5 blocks of stone above tip) is blocked
        RadioPropagation.TerrainSampler buried = new RadioPropagation.TerrainSampler() {
            @Override
            public boolean isLoaded(int bx, int bz) {
                return true;
            }

            @Override
            public boolean isSolid(int bx, int by, int bz) {
                return bx == 0 && bz == 0 && by >= 71 && by <= 76;
            }
        };
        RadioPropagation.LinkQuality buriedLink = RadioPropagation.evaluate(
                RadioPropagation.AntennaTier.SHORT, a, RadioPropagation.AntennaTier.SHORT, nearB, buried);
        assertFalse(buriedLink.linked());
        assertEquals("ANTENNA BURIED", buriedLink.reason());

        // Thick mountain ridge between short-range antennas blocks RF, but SATCOM bypasses it!
        RadioPropagation.TerrainSampler mountain = new RadioPropagation.TerrainSampler() {
            @Override
            public boolean isLoaded(int bx, int bz) {
                return true;
            }

            @Override
            public boolean isSolid(int bx, int by, int bz) {
                return bx >= 30 && bx <= 45 && by <= 85;
            }
        };
        RadioPropagation.LinkQuality blockedByMountain = RadioPropagation.evaluate(
                RadioPropagation.AntennaTier.SHORT, a, RadioPropagation.AntennaTier.SHORT, nearB, mountain);
        assertFalse(blockedByMountain.linked());
        assertEquals("TERRAIN BLOCKED", blockedByMountain.reason());

        RadioPropagation.LinkQuality satOverMountain = RadioPropagation.evaluate(
                RadioPropagation.AntennaTier.SATELLITE, a, RadioPropagation.AntennaTier.SATELLITE, nearB, mountain);
        assertTrue(satOverMountain.linked());

        // Ground-to-UAV air links: Radio UAV gets 850m with Long Mast; SATCOM UAV gets global range with Dish
        RadioPropagation.LinkQuality uavRadioOk = RadioPropagation.evaluateAirLink(
                RadioPropagation.AntennaTier.LONG, a, RadioPropagation.AntennaTier.LONG, midLong, openSky);
        assertTrue(uavRadioOk.linked());
        RadioPropagation.LinkQuality uavRadioTooFar = RadioPropagation.evaluateAirLink(
                RadioPropagation.AntennaTier.LONG, a, RadioPropagation.AntennaTier.LONG, beyondLong, openSky);
        assertFalse(uavRadioTooFar.linked());
        RadioPropagation.LinkQuality uavSatGlobal = RadioPropagation.evaluateAirLink(
                RadioPropagation.AntennaTier.SATELLITE, a, RadioPropagation.AntennaTier.SATELLITE, globalSat, mountain);
        assertTrue(uavSatGlobal.linked());
        RadioPropagation.LinkQuality uavSatRoofed = RadioPropagation.evaluateAirLink(
                RadioPropagation.AntennaTier.SATELLITE, a, RadioPropagation.AntennaTier.SATELLITE, globalSat, singleRoofBlock);
        assertFalse(uavSatRoofed.linked());
        assertEquals("SKY OBSTRUCTED", uavSatRoofed.reason());
    }

    @Test
    void networkIdentityEnforcesNamedVlansAndOptionalKey() {
        NetworkIdentity openA = NetworkIdentity.OPEN;
        NetworkIdentity openB = new NetworkIdentity("", "");
        assertTrue(openA.canCommunicateWith(openB));
        assertFalse(openA.isEncrypted());

        NetworkIdentity cams = new NetworkIdentity("perimeter-cams", "");
        NetworkIdentity airDef = new NetworkIdentity("air-defense", "");
        assertFalse(cams.canCommunicateWith(airDef), "Different VLANs must not crosstalk");
        assertFalse(cams.canCommunicateWith(openA));

        NetworkIdentity airDefSecret = new NetworkIdentity("air-defense", "ALPHA-7");
        NetworkIdentity airDefSameSecret = new NetworkIdentity("air-defense", "ALPHA-7");
        NetworkIdentity airDefWrongSecret = new NetworkIdentity("air-defense", "WRONG");
        assertTrue(airDefSecret.isEncrypted());
        assertTrue(airDefSecret.canCommunicateWith(airDefSameSecret));
        assertFalse(airDefSecret.canCommunicateWith(airDef), "Encrypted device must reject unencrypted intruder");
        assertFalse(airDefSecret.canCommunicateWith(airDefWrongSecret));
    }

    @Test
    void tensionPresetsAndInPlaceRetensioningControlSagCleanly() {
        VoxelCollider emptyWorld = (x, y, z, sink) -> {
        };
        CableEndpoint a = CableEndpoint.pinned(new BlockCoord(0, 10, 0), new Vec3d(0.5, 10.5, 0.5), Vec3d.UP);
        CableEndpoint b = CableEndpoint.pinned(new BlockCoord(14, 10, 0), new Vec3d(14.5, 10.5, 0.5), Vec3d.UP);

        CableState taut = CableInitializer.createSettled(UUID.randomUUID(), CableType.POWER, a, b, CableTension.TAUT, emptyWorld);
        CableState normal = CableInitializer.createSettled(UUID.randomUUID(), CableType.POWER, a, b, CableTension.NORMAL, emptyWorld);
        CableState slack = CableInitializer.createSettled(UUID.randomUUID(), CableType.POWER, a, b, CableTension.SLACK, emptyWorld);

        double tautSag = 10.5 - taut.node(taut.nodeCount() / 2).y();
        double normalSag = 10.5 - normal.node(normal.nodeCount() / 2).y();
        double slackSag = 10.5 - slack.node(slack.nodeCount() / 2).y();

        assertTrue(tautSag < normalSag, "TAUT should sag less than NORMAL: " + tautSag + " vs " + normalSag);
        assertTrue(normalSag < slackSag, "NORMAL should sag less than SLACK: " + normalSag + " vs " + slackSag);

        // Retension the slack cable in-place to TAUT and step until settled
        assertEquals(CableTension.SLACK, CableTension.estimate(slack));
        assertEquals(CableTension.NORMAL, CableTension.SLACK.tighter());
        assertEquals(CableTension.TAUT, CableTension.NORMAL.tighter());
        assertEquals(CableTension.NORMAL, CableTension.TAUT.looser());

        assertTrue(CableSolver.retension(slack, CableTension.TAUT));
        assertEquals(CableTension.TAUT, CableTension.estimate(slack));
        for (int t = 0; t < 160 && !slack.isSleeping(); t++) {
            CableSolver.stepTick(slack, emptyWorld);
        }
        double tightenedSag = 10.5 - slack.node(slack.nodeCount() / 2).y();
        assertTrue(tightenedSag < normalSag && tightenedSag < 0.25,
                "In-place retensioning to TAUT should pull the slack cable straight, got sag=" + tightenedSag);
    }
}
