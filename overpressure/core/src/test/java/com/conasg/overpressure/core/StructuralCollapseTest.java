package com.conasg.overpressure.core;

import com.conasg.overpressure.core.math.BlockCoord;
import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.sim.CraterRaytracer;
import com.conasg.overpressure.core.sim.StructuralCollapse;
import com.conasg.overpressure.core.sim.WavefrontSolver;
import com.conasg.overpressure.core.spec.BlastProfile;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;
import com.conasg.overpressure.core.world.ArrayVoxelWorld;
import com.conasg.overpressure.core.world.VoxelMaterial;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StructuralCollapseTest {

    private static final int GROUND = 64;
    /** Roof height of the test house, on which bombs land. */
    private static final Vec3 ON_ROOF = new Vec3(0.5, GROUND + 6.1, 0.5);
    private static final Vec3 BESIDE_WALL = new Vec3(-5.4, GROUND + 0.1, 0.5);

    /** A 9 by 9 village house: cobblestone walls, log corners, windows, a plank floor upstairs and a plank roof. */
    private static ArrayVoxelWorld house(VoxelMaterial walls) {
        ArrayVoxelWorld world = new ArrayVoxelWorld(-40, 40, -40, 81, 60, 81);
        world.fill(-40, 40, -40, 40, GROUND - 1, 40, VoxelMaterial.STONE);
        world.fill(-40, GROUND - 4, -40, 40, GROUND - 1, 40, VoxelMaterial.DIRT);
        world.buildHollowBox(-4, GROUND, -4, 4, GROUND + 5, 4, walls);
        world.fill(-3, GROUND, -3, 3, GROUND, 3, VoxelMaterial.AIR);
        world.fill(-4, GROUND + 5, -4, 4, GROUND + 5, 4, VoxelMaterial.WOOD_PLANKS);
        for (int x : new int[] {-4, 4}) {
            for (int z : new int[] {-4, 4}) {
                world.fill(x, GROUND, z, x, GROUND + 5, z, VoxelMaterial.WOOD_LOG);
            }
        }
        world.set(-4, GROUND + 2, 0, VoxelMaterial.GLASS_PANE);
        world.set(4, GROUND + 2, 0, VoxelMaterial.GLASS_PANE);
        return world;
    }

    private static int blocksOf(ArrayVoxelWorld world) {
        int count = 0;
        for (int y = GROUND; y < GROUND + 10; y++) {
            for (int z = -8; z <= 8; z++) {
                for (int x = -8; x <= 8; x++) {
                    count += world.get(x, y, z).solid() ? 1 : 0;
                }
            }
        }
        return count;
    }

    private static BlastSpec highExplosive(Vec3 at, double kilograms) {
        return BlastSpec.builder(at).tntEquivalentKg(kilograms).burstGeometry(BurstGeometry.SURFACE)
                .profile(BlastProfile.HIGH_EXPLOSIVE).seed(7).build();
    }

    /** House blocks gone, by crater, broken glass or collapse. */
    private static int damage(ArrayVoxelWorld world, BlastSpec spec) {
        Set<BlockCoord> gone = new HashSet<>();
        CraterRaytracer.trace(world, spec).destroyedBlocks().forEach(b -> gone.add(b.pos()));
        StructuralCollapse.merge(WavefrontSolver.solve(world, spec).findFragileBlocks(world),
                StructuralCollapse.plan(world, spec, Set.of())).forEach(b -> gone.add(b.pos()));
        return (int) gone.stream().filter(p -> p.y() >= GROUND).count();
    }

    /** The same house under a block of TNT, by the game's own rules (strength 4, middling luck). */
    private static int gameTnt(ArrayVoxelWorld world, Vec3 at) {
        Set<BlockCoord> gone = new HashSet<>();
        for (int i = 0; i < 16; i++) {
            for (int j = 0; j < 16; j++) {
                for (int k = 0; k < 16; k++) {
                    if (i != 0 && i != 15 && j != 0 && j != 15 && k != 0 && k != 15) {
                        continue;
                    }
                    Vec3 way = new Vec3(i / 7.5 - 1, j / 7.5 - 1, k / 7.5 - 1).normalize().scale(0.3);
                    Vec3 p = at;
                    for (double left = 4.0; left > 0; left -= 0.225) {
                        BlockCoord block = p.toBlockCoord();
                        VoxelMaterial material = world.get(block.x(), block.y(), block.z());
                        if (!material.isAir()) {
                            left -= (material.blastResistance() + 0.3) * 0.3;
                            if (left > 0) {
                                gone.add(block);
                            }
                        }
                        p = p.add(way);
                    }
                }
            }
        }
        return (int) gone.stream().filter(b -> b.y() >= GROUND).count();
    }

    /** A post stands on the ground with a beam on top; the crater takes the post. */
    @Test
    void whatTheCraterUndercutsFalls() {
        ArrayVoxelWorld world = new ArrayVoxelWorld(-20, 0, -20, 41, 40, 41);
        world.set(0, 10, 0, VoxelMaterial.STONE);
        world.set(0, 11, 0, VoxelMaterial.MASONRY);
        world.set(1, 11, 0, VoxelMaterial.MASONRY);
        BlastSpec far = BlastSpec.builder(5.5, 11.5, 0.5).tntEquivalentKg(1).profile(BlastProfile.HIGH_EXPLOSIVE).build();
        var post = new CraterRaytracer.DestroyedBlock(new BlockCoord(0, 10, 0), 0, 1.0f);
        assertEquals(2, StructuralCollapse.plan(world, far, Set.of(), List.of(post)).size());
    }

    @Test
    void everyWarheadDoesMoreToAHouseThanABlockOfTnt() {
        ArrayVoxelWorld world = house(VoxelMaterial.MASONRY);
        int all = blocksOf(world);
        for (Vec3 at : new Vec3[] {ON_ROOF, BESIDE_WALL}) {
            int tnt = gameTnt(world, at);
            int before = tnt;
            for (double kg : new double[] {36, 157, 424, 859}) {
                int now = damage(world, highExplosive(at, kg));
                System.out.printf("%s %4.0f kg: %d of %d blocks (a TNT block: %d)%n", at == ON_ROOF ? "roof" : "wall", kg, now, all, tnt);
                assertTrue(now > before * (kg < 100 ? 1.3 : 1.0) || now > all * 0.95, kg + " kg broke only " + now + " of " + all);
                before = Math.min(now, (int) (all * 0.95));
            }
            assertTrue(damage(world, highExplosive(at, 424)) > all * 0.8, "a cruise missile levels a village house");
        }
    }

    @Test
    void groundIsLeftAloneOutsideTheCrater() {
        ArrayVoxelWorld world = new ArrayVoxelWorld(-40, 40, -40, 81, 60, 81);
        world.fill(-40, 40, -40, 40, GROUND - 1, 40, VoxelMaterial.STONE);
        world.fill(10, GROUND, -40, 40, GROUND + 12, 40, VoxelMaterial.STONE); // a cliff
        assertEquals(0, StructuralCollapse.plan(world, highExplosive(new Vec3(0.5, GROUND + 0.1, 0.5), 424), Set.of()).size());
    }

    @Test
    void stoneHousesFallButBunkersHold() {
        BlastSpec spec = highExplosive(BESIDE_WALL, 424);
        assertTrue(damage(house(VoxelMaterial.STONE), spec) > blocksOf(house(VoxelMaterial.STONE)) * 0.6);
        ArrayVoxelWorld bunker = house(VoxelMaterial.REINFORCED_CONCRETE);
        assertTrue(StructuralCollapse.plan(bunker, spec, Set.of()).stream()
                .noneMatch(h -> bunker.get(h.pos().x(), h.pos().y(), h.pos().z()) == VoxelMaterial.REINFORCED_CONCRETE));
    }

    @Test
    void nothingIsLeftHanging() {
        ArrayVoxelWorld world = house(VoxelMaterial.MASONRY);
        StructuralCollapse.plan(world, highExplosive(BESIDE_WALL, 36), Set.of())
                .forEach(h -> world.set(h.pos().x(), h.pos().y(), h.pos().z(), VoxelMaterial.AIR));
        Set<BlockCoord> held = new HashSet<>();
        for (int pass = 0; pass < 40; pass++) {
            for (int y = GROUND; y < GROUND + 8; y++) {
                for (int z = -6; z <= 6; z++) {
                    for (int x = -6; x <= 6; x++) {
                        if (world.get(x, y, z).solid() && (y == GROUND || held.contains(new BlockCoord(x, y - 1, z))
                                || held.contains(new BlockCoord(x, y + 1, z)) || held.contains(new BlockCoord(x - 1, y, z))
                                || held.contains(new BlockCoord(x + 1, y, z)) || held.contains(new BlockCoord(x, y, z - 1))
                                || held.contains(new BlockCoord(x, y, z + 1)))) {
                            held.add(new BlockCoord(x, y, z));
                        }
                    }
                }
            }
        }
        assertEquals(held.size(), blocksOf(world));
        assertFalse(held.isEmpty(), "a small drone does not level the house");
    }

    @Test
    void aBombletOnlyChipsAndHarmlessBlastsDoNothing() {
        ArrayVoxelWorld world = house(VoxelMaterial.MASONRY);
        assertTrue(damage(world, highExplosive(ON_ROOF, 0.3)) < 20);
        BlastSpec harmless = BlastSpec.builder(ON_ROOF).tntEquivalentKg(400).burstGeometry(BurstGeometry.SURFACE)
                .profile(BlastProfile.HIGH_EXPLOSIVE).destroysTerrain(false).build();
        assertEquals(0, StructuralCollapse.plan(world, harmless, Set.of()).size());
    }

    @Test
    void aNukeOverATownIsSolvedQuickly() {
        ArrayVoxelWorld world = new ArrayVoxelWorld(-130, 0, -130, 261, 130, 261);
        world.fill(-130, 0, -130, 130, GROUND - 1, 130, VoxelMaterial.STONE);
        for (int x = -120; x < 120; x += 14) {
            for (int z = -120; z < 120; z += 14) {
                world.buildHollowBox(x, GROUND, z, x + 8, GROUND + 6, z + 8, VoxelMaterial.MASONRY);
            }
        }
        BlastSpec nuke = BlastSpec.builder(new Vec3(0.5, GROUND + 0.1, 0.5)).tntEquivalentKg(500_000)
                .burstGeometry(BurstGeometry.SURFACE).profile(BlastProfile.TACTICAL_NUCLEAR).build();
        long start = System.nanoTime();
        int fallen = StructuralCollapse.plan(world, nuke, Set.of()).size();
        double ms = (System.nanoTime() - start) / 1e6;
        System.out.printf("nuke: %d blocks in %.0f ms%n", fallen, ms);
        assertTrue(fallen > 10_000);
        assertTrue(ms < 4000, "took " + ms + " ms");
    }
}
