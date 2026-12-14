package com.conasg.overpressure.core;

import com.conasg.overpressure.core.math.BlockCoord;
import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.sim.TreeBlastPlanner;
import com.conasg.overpressure.core.sim.WavefrontSolver;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;
import com.conasg.overpressure.core.world.ArrayVoxelWorld;
import com.conasg.overpressure.core.world.VoxelMaterial;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class TreeBlastPlannerTest {

    @Test
    void treesFollowCoherentRadialFatesFromVaporizedToFelledStrippedDefoliated() {
        ArrayVoxelWorld world = new ArrayVoxelWorld(-20, 56, -20, 185, 32, 41);
        world.fill(-20, 56, -20, 164, 62, 20, VoxelMaterial.STONE);
        world.fill(-20, 63, -20, 164, 63, 20, VoxelMaterial.DIRT);

        // Place identical branched oak trees along +X at increasing distances from a 500t tactical nuke:
        //   r = 12             (ground zero / crater -> VAPORIZED)
        //   r = 42             (inner blast wind     -> FELLED radially along +X)
        //   r = 96..112 (x5)   (mid blast wind       -> mix of STRIPPED_TRUNK and probabilistic FELLED on flat ground)
        //   r = 144            (outer shockwave      -> DEFOLIATED: leaves gone, trunk & branches intact)
        placeBranchedTree(world, 12, 64, 0);
        placeBranchedTree(world, 42, 64, 0);
        int[] midX = {88, 92, 96, 90, 94};
        int[] midZ = {-12, -6, 0, 6, 12};
        for (int i = 0; i < midX.length; i++) {
            placeBranchedTree(world, midX[i], 64, midZ[i]);
        }
        placeBranchedTree(world, 144, 64, 0);

        BlastSpec nuke = BlastSpec.tacticalNuke500t(
                new Vec3(0.5, 64.5, 0.5), BurstGeometry.SURFACE, BlastSpec.DEFAULT_WORLD_SCALE);
        WavefrontSolver wf = WavefrontSolver.solve(world, nuke);
        TreeBlastPlanner.TreePlanResult plan = TreeBlastPlanner.plan(world, nuke, wf, null);

        Map<BlockCoord, TreeBlastPlanner.TreeAction> byRoot = plan.actions().stream()
                .collect(Collectors.toMap(TreeBlastPlanner.TreeAction::rootPos, Function.identity()));

        // 1. Close tree (r=12) is completely VAPORIZED
        TreeBlastPlanner.TreeAction close = byRoot.get(new BlockCoord(12, 64, 0));
        assertNotNull(close, "Close tree at r=12 must have a blast action");
        assertEquals(TreeBlastPlanner.TreeFate.VAPORIZED, close.fate());
        assertTrue(close.blocksToRemove().contains(new BlockCoord(12, 64, 0)), "Root log must be vaporized");
        assertTrue(close.logsToStrip().isEmpty(), "Vaporized tree leaves no logs to strip");
        assertTrue(close.felledLogs().isEmpty(), "Vaporized tree leaves no felled trunk");

        // 2. Mid-inner tree (r=42) is FELLED pointing radially away along +X
        TreeBlastPlanner.TreeAction midInner = byRoot.get(new BlockCoord(42, 64, 0));
        assertNotNull(midInner, "Tree at r=42 must have a blast action");
        assertEquals(TreeBlastPlanner.TreeFate.FELLED, midInner.fate());
        assertFalse(midInner.blocksToRemove().contains(new BlockCoord(42, 64, 0)), "Base stump must remain standing");
        assertTrue(midInner.logsToStrip().contains(new BlockCoord(42, 64, 0)), "Standing stump must be bark-stripped");
        assertTrue(midInner.blocksToRemove().contains(new BlockCoord(42, 67, 0)), "Upper standing trunk must be cleared");
        assertFalse(midInner.felledLogs().isEmpty(), "Felled tree must place horizontal trunk logs on the ground");
        for (TreeBlastPlanner.FelledLogPlacement fell : midInner.felledLogs()) {
            assertEquals(TreeBlastPlanner.FallAxis.X, fell.axis(), "Tree east of blast must fall along X axis");
            assertTrue(fell.targetPos().x() > 42, "Felled trunk must point radially AWAY from blast (+X), got " + fell.targetPos());
            assertEquals(64, fell.targetPos().y(), "Felled trunk must rest flush on terrain y=64");
        }

        // 3. Mid-outer trees (r = 96..108) on flat ground produce bare STRIPPED_TRUNK (with probabilistic FELLED)
        int strippedCount = 0;
        for (int i = 0; i < midX.length; i++) {
            BlockCoord root = new BlockCoord(midX[i], 64, midZ[i]);
            TreeBlastPlanner.TreeAction midOuter = byRoot.get(root);
            assertNotNull(midOuter, "Mid-outer tree at " + root + " must have a blast action");
            assertTrue(midOuter.fate() == TreeBlastPlanner.TreeFate.STRIPPED_TRUNK
                            || midOuter.fate() == TreeBlastPlanner.TreeFate.FELLED,
                    "Mid-outer tree must be STRIPPED_TRUNK or probabilistically FELLED, got " + midOuter.fate());
            if (midOuter.fate() == TreeBlastPlanner.TreeFate.STRIPPED_TRUNK) {
                strippedCount++;
                assertFalse(midOuter.blocksToRemove().contains(root), "Vertical trunk must remain");
                assertFalse(midOuter.blocksToRemove().contains(new BlockCoord(midX[i], 68, midZ[i])), "Top of vertical trunk must remain");
                assertTrue(midOuter.logsToStrip().contains(root), "Vertical trunk base must be bark-stripped");
                assertTrue(midOuter.logsToStrip().contains(new BlockCoord(midX[i], 68, midZ[i])), "Top of vertical trunk must be bark-stripped");
                assertFalse(midOuter.logsToStrip().contains(new BlockCoord(midX[i] + 1, 67, midZ[i])), "Removed branch must not be in logsToStrip");
                assertTrue(midOuter.blocksToRemove().contains(new BlockCoord(midX[i] + 1, 67, midZ[i])), "Side branch log must be stripped");
                assertTrue(midOuter.blocksToRemove().contains(new BlockCoord(midX[i], 70, midZ[i])), "Canopy leaves must be stripped");
            }
        }
        assertTrue(strippedCount >= 1, "At least one mid-outer tree should remain a bare STRIPPED_TRUNK");

        // 4. Outer tree (r=144) is DEFOLIATED (all leaves removed, trunk & branches intact with bark)
        TreeBlastPlanner.TreeAction outer = byRoot.get(new BlockCoord(144, 64, 0));
        assertNotNull(outer, "Tree at r=144 must have a blast action");
        assertEquals(TreeBlastPlanner.TreeFate.DEFOLIATED, outer.fate());
        assertFalse(outer.blocksToRemove().contains(new BlockCoord(144, 64, 0)), "Trunk must stay intact");
        assertFalse(outer.blocksToRemove().contains(new BlockCoord(145, 67, 0)), "Branch must stay intact");
        assertTrue(outer.logsToStrip().isEmpty(), "Outer defoliated tree should keep its bark");
        assertTrue(outer.blocksToRemove().contains(new BlockCoord(144, 70, 0)), "Leaves must be stripped cleanly");

        // 5. All tree blocks are claimed so WavefrontSolver.findFragileBlocks never chips individual pieces
        var fragile = wf.findFragileBlocks(world, plan.claimedBlocks());
        for (var hit : fragile) {
            assertFalse(plan.claimedBlocks().contains(hit.pos()),
                    "Fragile pass must never chip managed tree block " + hit.pos());
        }
    }

    @Test
    void felledTreeSouthOfBlastFallsAlongZAxisPointingSouth() {
        ArrayVoxelWorld world = new ArrayVoxelWorld(-20, 56, -20, 41, 32, 85);
        world.fill(-20, 56, -20, 20, 62, 64, VoxelMaterial.STONE);
        world.fill(-20, 63, -20, 20, 63, 64, VoxelMaterial.DIRT);

        placeBranchedTree(world, 0, 64, 36);

        BlastSpec nuke = BlastSpec.tacticalNuke500t(
                new Vec3(0.5, 64.5, 0.5), BurstGeometry.SURFACE, BlastSpec.DEFAULT_WORLD_SCALE);
        WavefrontSolver wf = WavefrontSolver.solve(world, nuke);
        TreeBlastPlanner.TreePlanResult plan = TreeBlastPlanner.plan(world, nuke, wf, null);

        TreeBlastPlanner.TreeAction action = plan.actions().stream()
                .filter(a -> a.rootPos().equals(new BlockCoord(0, 64, 36)))
                .findFirst().orElseThrow();
        assertEquals(TreeBlastPlanner.TreeFate.FELLED, action.fate());
        assertFalse(action.felledLogs().isEmpty());
        for (TreeBlastPlanner.FelledLogPlacement fell : action.felledLogs()) {
            assertEquals(TreeBlastPlanner.FallAxis.Z, fell.axis(), "Tree south of blast must fall along Z axis");
            assertTrue(fell.targetPos().z() > 36, "Felled trunk must point radially south (+Z), got " + fell.targetPos());
        }
    }

    @Test
    void treeWithoutFlatGroundFallsBackToStrippedTrunkInsteadOfFloatingLogs() {
        ArrayVoxelWorld world = new ArrayVoxelWorld(-20, 52, -20, 85, 32, 41);
        world.fill(-20, 52, -20, 64, 62, 20, VoxelMaterial.STONE);
        world.fill(-20, 63, -20, 64, 63, 20, VoxelMaterial.DIRT);

        // Tree perched right at the edge of a cliff drop-off (x=42, cliff drops to y=56 at x=44..60)
        world.fill(44, 57, -6, 60, 63, 6, VoxelMaterial.AIR);
        placeBranchedTree(world, 42, 64, 0);

        BlastSpec nuke = BlastSpec.tacticalNuke500t(
                new Vec3(0.5, 64.5, 0.5), BurstGeometry.SURFACE, BlastSpec.DEFAULT_WORLD_SCALE);
        WavefrontSolver wf = WavefrontSolver.solve(world, nuke);
        TreeBlastPlanner.TreePlanResult plan = TreeBlastPlanner.plan(world, nuke, wf, null);

        TreeBlastPlanner.TreeAction cliffTree = plan.actions().stream()
                .filter(a -> a.rootPos().equals(new BlockCoord(42, 64, 0)))
                .findFirst().orElseThrow();
        assertEquals(TreeBlastPlanner.TreeFate.STRIPPED_TRUNK, cliffTree.fate(),
                "Tree with cliff drop-off behind it must stay a stripped standing trunk rather than tipping into air");
        assertTrue(cliffTree.felledLogs().isEmpty(), "No felled logs should be placed over a cliff drop-off");
        assertFalse(cliffTree.blocksToRemove().contains(new BlockCoord(42, 68, 0)),
                "Standing vertical trunk should remain intact when falling back to STRIPPED_TRUNK");
    }

    @Test
    void diagonalAndMegaTreesTipCleanlyEndToEndAlongDominantCardinalAxis() {
        ArrayVoxelWorld world = new ArrayVoxelWorld(-20, 56, -20, 85, 32, 85);
        world.fill(-20, 56, -20, 64, 62, 64, VoxelMaterial.STONE);
        world.fill(-20, 63, -20, 64, 63, 64, VoxelMaterial.DIRT);

        // 1. Diagonal 1x1 tree at (34, 64, 24) -> dominant outward axis is +X (must stay on z=24, not checkerboard!)
        placeBranchedTree(world, 34, 64, 24);

        // 2. 2x2 mega-tree at (40..41, 64, -1..0) -> tips cleanly as a 2-wide fallen trunk along +X!
        for (int dy = 0; dy < 9; dy++) {
            world.set(40, 64 + dy, -1, VoxelMaterial.WOOD_LOG);
            world.set(41, 64 + dy, -1, VoxelMaterial.WOOD_LOG);
            world.set(40, 64 + dy, 0, VoxelMaterial.WOOD_LOG);
            world.set(41, 64 + dy, 0, VoxelMaterial.WOOD_LOG);
        }
        world.fill(39, 71, -2, 42, 73, 1, VoxelMaterial.LEAVES);

        BlastSpec nuke = BlastSpec.tacticalNuke500t(
                new Vec3(0.5, 64.5, 0.5), BurstGeometry.SURFACE, BlastSpec.DEFAULT_WORLD_SCALE);
        WavefrontSolver wf = WavefrontSolver.solve(world, nuke);
        TreeBlastPlanner.TreePlanResult plan = TreeBlastPlanner.plan(world, nuke, wf, null);

        TreeBlastPlanner.TreeAction diag = plan.actions().stream()
                .filter(a -> a.rootPos().equals(new BlockCoord(34, 64, 24)))
                .findFirst().orElseThrow();
        assertEquals(TreeBlastPlanner.TreeFate.FELLED, diag.fate());
        assertTrue(diag.felledLogs().size() >= 4, "Diagonal tree should tip end-to-end cleanly");
        for (TreeBlastPlanner.FelledLogPlacement p : diag.felledLogs()) {
            assertEquals(TreeBlastPlanner.FallAxis.X, p.axis());
            assertEquals(24, p.targetPos().z(), "Rotated trunk logs must stay collinear along Z=24 (no diagonal checkerboard!)");
            assertEquals(64, p.targetPos().y());
        }

        TreeBlastPlanner.TreeAction mega = plan.actions().stream()
                .filter(a -> a.rootPos().x() >= 40 && a.rootPos().x() <= 41 && a.rootPos().z() >= -1 && a.rootPos().z() <= 0)
                .findFirst().orElseThrow();
        assertEquals(TreeBlastPlanner.TreeFate.FELLED, mega.fate());
        assertTrue(mega.felledLogs().size() >= 10, "2x2 mega-tree should lay a 2-wide fallen trunk, got " + mega.felledLogs().size());
        boolean hasRowA = mega.felledLogs().stream().anyMatch(p -> p.targetPos().z() == -1 && p.targetPos().x() >= 42);
        boolean hasRowB = mega.felledLogs().stream().anyMatch(p -> p.targetPos().z() == 0 && p.targetPos().x() >= 42);
        assertTrue(hasRowA && hasRowB, "2x2 mega-tree must lay both side-by-side trunk rows cleanly along +X");
    }

    @Test
    void hillyTerrainStillProducesStrippedTrunksAcrossMidBlastZone() {
        // Rolling hilly terrain climbing/dipping ~15-22 blocks across x = 0..140
        ArrayVoxelWorld world = new ArrayVoxelWorld(-20, 48, -20, 175, 70, 41);
        for (int x = -20; x < 155; x++) {
            int h = 64 + (int) Math.round(12.0 * Math.sin(x * 0.055) + 6.0 * Math.max(0, x) / 80.0);
            for (int z = -20; z <= 20; z++) {
                for (int y = 48; y <= h; y++) {
                    world.set(x, y, z, y == h ? VoxelMaterial.DIRT : VoxelMaterial.STONE);
                }
            }
            if (x >= 36 && x <= 120 && x % 12 == 0) {
                placeBranchedTree(world, x, h + 1, 0);
            }
        }

        BlastSpec nuke = BlastSpec.tacticalNuke500t(
                new Vec3(0.5, 65.5, 0.5), BurstGeometry.SURFACE, BlastSpec.DEFAULT_WORLD_SCALE);
        WavefrontSolver wf = WavefrontSolver.solve(world, nuke);
        TreeBlastPlanner.TreePlanResult plan = TreeBlastPlanner.plan(world, nuke, wf, null);

        long strippedCount = plan.actions().stream()
                .filter(a -> a.fate() == TreeBlastPlanner.TreeFate.STRIPPED_TRUNK)
                .count();
        assertTrue(strippedCount >= 3,
                "Rolling hilly terrain must produce multiple standing STRIPPED_TRUNK trees across mid-zone, got " + strippedCount);
    }

    /** Places a 6-block tall tree with 2 side branches and a full leaf crown rooted at (x, baseY, z). */
    private static void placeBranchedTree(ArrayVoxelWorld world, int x, int baseY, int z) {
        for (int dy = 0; dy < 6; dy++) {
            world.set(x, baseY + dy, z, VoxelMaterial.WOOD_LOG);
        }
        // Two side branches at y = baseY + 3
        world.set(x + 1, baseY + 3, z, VoxelMaterial.WOOD_LOG);
        world.set(x - 1, baseY + 4, z, VoxelMaterial.WOOD_LOG);

        // Leaf canopy around top of trunk and branches
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int dy = 4; dy <= 6; dy++) {
                    if (Math.abs(dx) == 2 && Math.abs(dz) == 2 && dy == 6) {
                        continue;
                    }
                    int bx = x + dx;
                    int by = baseY + dy;
                    int bz = z + dz;
                    if (!"wood_log".equals(world.get(bx, by, bz).id())) {
                        world.set(bx, by, bz, VoxelMaterial.LEAVES);
                    }
                }
            }
        }
    }
}
