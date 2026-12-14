package com.conasg.modernengineering.core;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CablePhysicsTest {

    /** Simple synthetic voxel world supporting full blocks and sub-block AABBs (slabs/insulators). */
    private static final class MockWorld implements VoxelCollider {
        private final Map<BlockCoord, List<Aabb>> blocks = new HashMap<>();
        int queryCount = 0;

        void setFullBlock(int x, int y, int z) {
            blocks.put(new BlockCoord(x, y, z), List.of(new Aabb(x, y, z, x + 1, y + 1, z + 1)));
        }

        void setSlabBottom(int x, int y, int z) {
            blocks.put(new BlockCoord(x, y, z), List.of(new Aabb(x, y, z, x + 1, y + 0.5, z + 1)));
        }

        void setInsulatorUp(int x, int y, int z) {
            blocks.put(new BlockCoord(x, y, z), List.of(
                    new Aabb(x + 6.0 / 16.0, y, z + 6.0 / 16.0, x + 10.0 / 16.0, y + 7.0 / 16.0, z + 10.0 / 16.0)));
        }

        void removeBlock(int x, int y, int z) {
            blocks.remove(new BlockCoord(x, y, z));
        }

        void fillFloor(int minX, int maxX, int y, int minZ, int maxZ) {
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    setFullBlock(x, y, z);
                }
            }
        }

        @Override
        public void collectBlockColliders(int bx, int by, int bz, java.util.function.Consumer<Aabb> sink) {
            queryCount++;
            List<Aabb> list = blocks.get(new BlockCoord(bx, by, bz));
            if (list != null) {
                for (Aabb box : list) {
                    sink.accept(box);
                }
            }
        }
    }

    @Test
    void powerlineBetweenInsulatorsHasGentleSagAndNoEndVKink() {
        MockWorld world = new MockWorld();
        world.fillFloor(-2, 18, 0, -2, 2);
        // Two poles with ceramic insulators on top at (0, 10, 0) and (16, 10, 0)
        for (int y = 1; y <= 9; y++) {
            world.setFullBlock(0, y, 0);
            world.setFullBlock(16, y, 0);
        }
        world.setInsulatorUp(0, 10, 0);
        world.setInsulatorUp(16, 10, 0);

        double tipY = 10.0 + (7.5 / 16.0) + CableType.POWER.spec().radius() + 0.015;
        CableEndpoint a = CableEndpoint.pinned(new BlockCoord(0, 10, 0), new Vec3d(0.5, tipY, 0.5), Vec3d.UP);
        CableEndpoint b = CableEndpoint.pinned(new BlockCoord(16, 10, 0), new Vec3d(16.5, tipY, 0.5), Vec3d.UP);

        // Warm up JIT once before measuring elapsed wall-clock latency
        CableInitializer.createSettled(UUID.randomUUID(), CableType.POWER, a, b, world);
        world.queryCount = 0;

        long t0 = System.nanoTime();
        CableState cable = CableInitializer.createSettled(UUID.randomUUID(), CableType.POWER, a, b, world);
        long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;

        assertTrue(cable.isSleeping(), "Settled cable should sleep");
        assertTrue(elapsedMs < 150, "Placement solve should be near-instantaneous, took " + elapsedMs + "ms");
        assertTrue(world.queryCount < 300, "Lazy spatial cache should query only visited voxels, queried " + world.queryCount);

        // No node should ever kick ABOVE the insulator tip (eliminates the old "V" kink!)
        for (int i = 0; i < cable.nodeCount(); i++) {
            assertTrue(cable.node(i).y() <= tipY + 0.005,
                    "Node " + i + " should never kick upward above insulator tip: y=" + cable.node(i).y() + " vs tipY=" + tipY);
        }

        // Slope near ends should be smooth (monotonic descent to midpoint, monotonic ascent to end)
        int midIdx = cable.nodeCount() / 2;
        double midSag = tipY - cable.node(midIdx).y();
        assertTrue(midSag > 0.25 && midSag < 1.5,
                "16-block powerline should have crisp, realistic sag (0.25..1.5 blocks), got " + midSag);

        // First segment drop shouldn't be disproportionately steep relative to second segment
        double drop0 = cable.node(0).y() - cable.node(1).y();
        double drop1 = cable.node(1).y() - cable.node(2).y();
        assertTrue(drop0 >= 0.0, "Cable must descend smoothly from pin, not rise");
        assertTrue(drop0 <= drop1 * 1.8 + 0.03,
                "First segment should not kink sharply downward relative to neighbor: drop0=" + drop0 + " drop1=" + drop1);
    }

    @Test
    void powerlineRestsOnMidSpanObstructionWithoutClipping() {
        MockWorld world = new MockWorld();
        for (int z = -2; z <= 2; z++) {
            for (int y = 0; y <= 11; y++) {
                world.setFullBlock(6, y, z);
            }
        }

        CableEndpoint a = CableEndpoint.pinned(new BlockCoord(0, 10, 0), new Vec3d(0.5, 10.5, 0.5), Vec3d.UP);
        CableEndpoint b = CableEndpoint.pinned(new BlockCoord(12, 10, 0), new Vec3d(12.5, 10.5, 0.5), Vec3d.UP);

        CableState cable = CableInitializer.createSettled(UUID.randomUUID(), CableType.POWER, a, b, world);
        double r = cable.spec().radius();

        Aabb wall = new Aabb(6, 0, -2, 7, 12, 3);
        boolean restedOnTop = false;
        for (Vec3d node : cable.nodes()) {
            assertFalse(wall.contains(node), "Node clipped inside obstruction wall: " + node);
            if (node.x() >= 6.0 && node.x() <= 7.0 && node.y() >= 12.0 + r - 0.02) {
                restedOnTop = true;
            }
        }
        assertTrue(restedOnTop, "Cable should drape over and rest on top of the obstruction wall");

        // Remove wall and wake -> falls cleanly below y=10.2
        for (int z = -2; z <= 2; z++) {
            for (int y = 0; y <= 11; y++) {
                world.removeBlock(6, y, z);
            }
        }
        CableSolver.wake(cable);
        stepUntilSleep(cable, world, 180);

        Vec3d mid = cable.node(cable.nodeCount() / 2);
        assertTrue(cable.isSleeping(), "Cable should re-sleep after falling");
        assertTrue(mid.y() < 10.2, "After removing obstruction, cable should fall into a hanging sag, got y=" + mid.y());
    }

    @Test
    void fieldCableFollowsGroundSlabsAndDitch() {
        MockWorld world = new MockWorld();
        world.fillFloor(-1, 12, 0, -2, 2);
        for (int x = 4; x <= 6; x++) {
            for (int z = -2; z <= 2; z++) {
                world.removeBlock(x, 0, z);
                world.setFullBlock(x, -2, z);
            }
        }
        for (int z = -2; z <= 2; z++) {
            world.setSlabBottom(8, 1, z);
        }

        CableEndpoint a = CableEndpoint.pinned(new BlockCoord(0, 0, 0), new Vec3d(0.5, 1.04, 0.5), Vec3d.UP);
        CableEndpoint b = CableEndpoint.pinned(new BlockCoord(10, 0, 0), new Vec3d(10.5, 1.04, 0.5), Vec3d.UP);

        CableState cable = CableInitializer.createSettled(UUID.randomUUID(), CableType.COMBINED, a, b, world);

        boolean dippedIntoDitch = false;
        boolean climbedSlab = false;
        for (Vec3d node : cable.nodes()) {
            if (node.x() >= 4.5 && node.x() <= 6.5 && node.y() < 0.0) {
                dippedIntoDitch = true;
            }
            if (node.x() >= 8.1 && node.x() <= 8.9 && node.y() >= 1.5) {
                climbedSlab = true;
            }
        }
        assertTrue(dippedIntoDitch, "Field cable should drape down into the ground ditch");
        assertTrue(climbedSlab, "Field cable should climb over the bottom slab at y=1.5");
    }

    @Test
    void placingBlockOnTopOfGroundCablePushesCableCleanlyOut() {
        MockWorld world = new MockWorld();
        world.fillFloor(-1, 10, 0, -2, 2);

        CableEndpoint a = CableEndpoint.pinned(new BlockCoord(0, 0, 0), new Vec3d(0.5, 1.04, 0.5), Vec3d.UP);
        CableEndpoint b = CableEndpoint.pinned(new BlockCoord(8, 0, 0), new Vec3d(8.5, 1.04, 0.5), Vec3d.UP);

        CableState cable = CableInitializer.createSettled(UUID.randomUUID(), CableType.COMBINED, a, b, world);

        world.setFullBlock(4, 1, 0);
        CableSolver.wake(cable);
        stepUntilSleep(cable, world, 160);

        Aabb placed = new Aabb(4, 1, 0, 5, 2, 1);
        for (Vec3d node : cable.nodes()) {
            assertFalse(placed.contains(node), "No cable node should remain trapped inside newly placed block: " + node);
        }
        assertTrue(cable.isSleeping(), "Cable should settle and sleep after block placement");
    }

    @Test
    void cuttingPowerlineMidSpanMakesBothHalvesFallDown() {
        MockWorld world = new MockWorld();
        world.fillFloor(-2, 14, 0, -2, 2);

        CableEndpoint a = CableEndpoint.pinned(new BlockCoord(0, 8, 0), new Vec3d(0.5, 8.5, 0.5), Vec3d.UP);
        CableEndpoint b = CableEndpoint.pinned(new BlockCoord(10, 8, 0), new Vec3d(10.5, 8.5, 0.5), Vec3d.UP);

        CableState cable = CableInitializer.createSettled(UUID.randomUUID(), CableType.POWER, a, b, world);
        int midSeg = cable.nodeCount() / 2;

        assertTrue(CableNetworkGraph.connectedBlocksOfType(a.anchorBlock(), CableType.POWER, List.of(cable))
                .contains(b.anchorBlock()));

        CableSolver.CutResult cut = CableSolver.cutAt(cable, midSeg, UUID.randomUUID(), UUID.randomUUID());
        assertNotNull(cut.left());
        assertNotNull(cut.right());
        assertFalse(CableNetworkGraph.connectedBlocksOfType(a.anchorBlock(), CableType.POWER, List.of(cut.left(), cut.right()))
                .contains(b.anchorBlock()));

        stepUntilSleep(cut.left(), world, 200);
        stepUntilSleep(cut.right(), world, 200);

        Vec3d leftTip = cut.left().node(cut.left().nodeCount() - 1);
        Vec3d rightTip = cut.right().node(0);

        assertTrue(leftTip.y() < 4.5, "Left cut half should hang down near pole A, got tip y=" + leftTip.y());
        assertTrue(rightTip.y() < 4.5, "Right cut half should hang down near pole B, got tip y=" + rightTip.y());
        assertTrue(leftTip.x() < 2.5, "Left cut half should swing back toward pole A, got tip x=" + leftTip.x());
        assertTrue(rightTip.x() > 8.5, "Right cut half should swing back toward pole B, got tip x=" + rightTip.x());
        assertTrue(leftTip.y() >= 1.0);
        assertTrue(rightTip.y() >= 1.0);
    }

    @Test
    void doubleCutProducesCompletelyLooseSectionThatSettlesOnFloor() {
        MockWorld world = new MockWorld();
        world.fillFloor(-2, 14, 0, -2, 2);

        CableEndpoint a = CableEndpoint.pinned(new BlockCoord(0, 6, 0), new Vec3d(0.5, 6.5, 0.5), Vec3d.UP);
        CableEndpoint b = CableEndpoint.pinned(new BlockCoord(12, 6, 0), new Vec3d(12.5, 6.5, 0.5), Vec3d.UP);

        CableState cable = CableInitializer.createSettled(UUID.randomUUID(), CableType.POWER, a, b, world);
        CableSolver.CutResult firstCut = CableSolver.cutAt(cable, cable.nodeCount() / 3, UUID.randomUUID(), UUID.randomUUID());
        assertNotNull(firstCut.right());

        CableSolver.CutResult secondCut = CableSolver.cutAt(
                firstCut.right(), firstCut.right().nodeCount() / 2, UUID.randomUUID(), UUID.randomUUID());
        CableState looseMiddle = secondCut.left();
        assertNotNull(looseMiddle);
        assertTrue(looseMiddle.isCompletelyLoose());

        stepUntilSleep(looseMiddle, world, 200);
        assertTrue(looseMiddle.isSleeping());

        for (Vec3d node : looseMiddle.nodes()) {
            assertTrue(node.y() >= 1.0 && node.y() < 1.35,
                    "Every node of the loose cut section should rest cleanly on the floor, got y=" + node.y());
        }
    }

    @Test
    void raycastAndWatchSetWorkAccurately() {
        MockWorld world = new MockWorld();
        world.fillFloor(-1, 8, 0, -1, 1);
        CableEndpoint a = CableEndpoint.pinned(new BlockCoord(0, 0, 0), new Vec3d(0.5, 1.04, 0.5), Vec3d.UP);
        CableEndpoint b = CableEndpoint.pinned(new BlockCoord(6, 0, 0), new Vec3d(6.5, 1.04, 0.5), Vec3d.UP);

        CableState cable = CableInitializer.createSettled(UUID.randomUUID(), CableType.DATA, a, b, world);
        Vec3d target = cable.node(cable.nodeCount() / 2);

        CableRaycast.Hit hit = CableRaycast.raycast(
                target.add(0, 2.0, 0),
                new Vec3d(0, -1, 0),
                5.0,
                0.08,
                List.of(cable)
        );
        assertNotNull(hit);
        assertEquals(cable.id(), hit.cableId());
        assertTrue(hit.hitPoint().distanceTo(target) < 0.25);

        Set<BlockCoord> watched = CableWatchSet.compute(cable);
        assertTrue(watched.contains(new BlockCoord(0, 0, 0)));
        assertTrue(watched.contains(new BlockCoord(6, 0, 0)));
        assertTrue(watched.contains(new BlockCoord(3, 0, 0)));
    }

    @Test
    void placingBlocksUnderPowerlineDoesNotStretchIntoPileAndRetensionsWhenRemoved() {
        MockWorld world = new MockWorld();
        world.fillFloor(-2, 16, 0, -2, 2);

        CableEndpoint a = CableEndpoint.pinned(new BlockCoord(0, 10, 0), new Vec3d(0.5, 10.5, 0.5), Vec3d.UP);
        CableEndpoint b = CableEndpoint.pinned(new BlockCoord(14, 10, 0), new Vec3d(14.5, 10.5, 0.5), Vec3d.UP);

        CableState cable = CableInitializer.createSettled(UUID.randomUUID(), CableType.POWER, a, b, world);
        double originalMidY = cable.node(cable.nodeCount() / 2).y();
        double nominalLen = cable.nominalRestLength();

        // Build blocks right up under and pushing slightly into the hanging powerline
        for (int x = 6; x <= 8; x++) {
            world.setFullBlock(x, 10, 0); // top at y = 11.0 (above the cable at ~9.9!)
        }
        CableSolver.wake(cable);

        double maxObservedY = Double.NEGATIVE_INFINITY;
        double minObservedY = Double.POSITIVE_INFINITY;
        for (int t = 0; t < 160 && !cable.isSleeping(); t++) {
            CableSolver.stepTick(cable, world);
            for (Vec3d node : cable.nodes()) {
                if (node.y() > maxObservedY) maxObservedY = node.y();
                if (node.y() < minObservedY) minObservedY = node.y();
            }
        }

        assertTrue(cable.isSleeping(), "Powerline should settle calmly on top of placed blocks");
        assertTrue(maxObservedY < 12.0, "Collision pushout must never launch cable violently upward, maxY=" + maxObservedY);
        assertTrue(minObservedY > 8.5, "Powerline must NEVER stretch and spill to the ground in a pile, minY=" + minObservedY);
        assertTrue(cable.restLength() <= nominalLen * 1.19,
                "Temporary stretch must remain tightly bounded, got " + cable.restLength() + " vs nominal " + nominalLen);

        // Now remove those blocks -> cable must retension cleanly back to original catenary!
        for (int x = 6; x <= 8; x++) {
            world.removeBlock(x, 10, 0);
        }
        CableSolver.wake(cable);
        stepUntilSleep(cable, world, 160);

        assertTrue(cable.isSleeping(), "Cable should settle after removing blocks");
        assertEquals(nominalLen, cable.restLength(), 0.02, "Rest length should retension back to nominal length");
        double restoredMidY = cable.node(cable.nodeCount() / 2).y();
        assertEquals(originalMidY, restoredMidY, 0.20,
                "Powerline should retension back near its original catenary height");
    }

    private static void stepUntilSleep(CableState cable, VoxelCollider world, int maxTicks) {
        for (int t = 0; t < maxTicks && !cable.isSleeping(); t++) {
            CableSolver.stepTick(cable, world);
        }
    }
}
