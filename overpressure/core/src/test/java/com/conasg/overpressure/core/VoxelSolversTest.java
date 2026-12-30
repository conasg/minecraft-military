package com.conasg.overpressure.core;

import com.conasg.overpressure.core.math.BlockCoord;
import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.physics.ShockwaveExposure;
import com.conasg.overpressure.core.physics.TraumaModel;
import com.conasg.overpressure.core.sim.CraterGeologyPlanner;
import com.conasg.overpressure.core.sim.CraterRaytracer;
import com.conasg.overpressure.core.sim.GasPlumeSolver;
import com.conasg.overpressure.core.sim.IncendiaryPlanner;
import com.conasg.overpressure.core.sim.WaterEvaporationPlanner;
import com.conasg.overpressure.core.sim.WavefrontSolver;
import com.conasg.overpressure.core.spec.BlastProfile;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;
import com.conasg.overpressure.core.spec.NuclearVariant;
import com.conasg.overpressure.core.world.ArrayVoxelWorld;
import com.conasg.overpressure.core.world.VoxelMaterial;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class VoxelSolversTest {

    @Test
    void nukeCraterIsSolidBowlWidestAtSurfaceWithNoStarburstStreaks() {
        // Layered world: 3 layers of dirt over deep stone (matching Superflat / Overworld)
        ArrayVoxelWorld world = new ArrayVoxelWorld(-60, 20, -60, 121, 50, 121);
        world.fill(-60, 20, -60, 60, 60, 60, VoxelMaterial.STONE);
        world.fill(-60, 61, -60, 60, 63, 60, VoxelMaterial.DIRT);

        BlastSpec nuke = BlastSpec.tacticalNuke500t(new Vec3(0.5, 64.1, 0.5), BurstGeometry.SURFACE, BlastSpec.DEFAULT_WORLD_SCALE);
        CraterRaytracer.TraceResult res = CraterRaytracer.trace(world, nuke);

        Set<BlockCoord> destroyedSet = res.destroyedBlocks().stream()
                .map(CraterRaytracer.DestroyedBlock::pos)
                .collect(Collectors.toSet());

        // 1. No radial starburst trenches far outside the practical 500t bowl radius (~18.5 blocks + roughness)
        double maxHoriz = destroyedSet.stream()
                .mapToDouble(c -> Math.hypot(c.x(), c.z()))
                .max().orElse(0.0);
        assertTrue(maxHoriz <= 28.0, "Nuke crater must stay practical (~18.5R + rim) with no radial streaks, maxHoriz=" + maxHoriz);

        // 2. Crater must be widest at surface (y=63) and narrower underground (y=58) -> true bowl, not inverted cavern!
        long surfaceArea = destroyedSet.stream().filter(c -> c.y() == 63).count();
        long deepArea = destroyedSet.stream().filter(c -> c.y() == 58).count();
        assertTrue(surfaceArea > deepArea,
                "Bowl must be wider at surface (" + surfaceArea + ") than underground (" + deepArea + ")");

        // 3. Center interior must be solid/clean (zero Swiss-cheese stone spikes in the middle of the bowl!)
        int survivorsInCore = 0;
        for (int y = 60; y <= 63; y++) {
            for (int x = -5; x <= 5; x++) {
                for (int z = -5; z <= 5; z++) {
                    if (x * x + z * z <= 25 && !destroyedSet.contains(new BlockCoord(x, y, z))) {
                        survivorsInCore++;
                    }
                }
            }
        }
        assertEquals(0, survivorsInCore, "Core of nuke crater must be cleanly excavated with zero Swiss-cheese spikes");

        // 4. Verify nuclear crater geology: raised ejecta rim (modest height), obsidian/magma/lava ground zero,
        //    and patchy dead grass with clustered ground flash-fires!
        CraterGeologyPlanner.GeologyResult geo = CraterGeologyPlanner.plan(world, nuke, res);
        assertFalse(geo.rimEjecta().isEmpty(), "Nuke crater must build a raised ejecta rim around its perimeter");
        int maxRimY = geo.rimEjecta().stream().mapToInt(r -> r.pos().y()).max().orElse(63);
        assertTrue(maxRimY >= 64 && maxRimY <= 67, "Rim mound should stay modest (1-3 blocks), maxY=" + maxRimY);

        long obsidianCount = geo.floorAlterations().stream()
                .filter(f -> f.kind() == CraterGeologyPlanner.FloorKind.VITRIFIED_OBSIDIAN).count();
        long magmaCount = geo.floorAlterations().stream()
                .filter(f -> f.kind() == CraterGeologyPlanner.FloorKind.MAGMA_CRUST).count();
        long lavaCount = geo.floorAlterations().stream()
                .filter(f -> f.kind() == CraterGeologyPlanner.FloorKind.MOLTEN_LAVA).count();
        assertTrue(obsidianCount > 15, "Nuke floor must vitrify into obsidian, got " + obsidianCount);
        assertTrue(magmaCount > 5, "Nuke floor must include glowing magma crust, got " + magmaCount);
        assertTrue(lavaCount > 0, "Nuke ground zero must include recessed molten lava pockets, got " + lavaCount);

        long groundFires = geo.surfaceScorches().stream().filter(CraterGeologyPlanner.SurfaceScorch::igniteGround).count();
        assertTrue(geo.surfaceScorches().size() > 100,
                "Nuke thermal pulse must scorch/kill grass in a wide ring, got " + geo.surfaceScorches().size());
        assertTrue(groundFires > 15, "Nuke scorch zone must include organic ground flash-fire patches, got " + groundFires);
    }

    @Test
    void conventionalBallisticBuildsSmallRimAndScorchesWithoutLava() {
        ArrayVoxelWorld world = new ArrayVoxelWorld(-24, 50, -24, 49, 25, 49);
        world.fill(-24, 50, -24, 24, 60, 24, VoxelMaterial.STONE);
        world.fill(-24, 61, -24, 24, 63, 24, VoxelMaterial.DIRT);

        BlastSpec ballistic = BlastSpec.ballisticMissile(new Vec3(0.5, 64.1, 0.5), BlastSpec.DEFAULT_WORLD_SCALE);
        CraterRaytracer.TraceResult res = CraterRaytracer.trace(world, ballistic);
        CraterGeologyPlanner.GeologyResult geo = CraterGeologyPlanner.plan(world, ballistic, res);

        assertFalse(geo.rimEjecta().isEmpty(), "Ballistic crater should kick up a small dirt/rubble rim");
        boolean hasLava = geo.floorAlterations().stream()
                .anyMatch(f -> f.kind() == CraterGeologyPlanner.FloorKind.MOLTEN_LAVA
                        || f.kind() == CraterGeologyPlanner.FloorKind.VITRIFIED_OBSIDIAN);
        assertFalse(hasLava, "Conventional HE ballistic missile should not melt rock into lava/obsidian");
    }

    @Test
    void clusterBombletCarvesSmallDivotNotHugeCrater() {
        ArrayVoxelWorld dirtWorld = new ArrayVoxelWorld(-12, 50, -12, 25, 25, 25);
        dirtWorld.fill(-12, 50, -12, 12, 63, 12, VoxelMaterial.DIRT);

        BlastSpec bomblet = BlastSpec.clusterBomblet(new Vec3(0.5, 64.1, 0.5), BlastSpec.DEFAULT_WORLD_SCALE);
        CraterRaytracer.TraceResult result = CraterRaytracer.trace(dirtWorld, bomblet);

        double maxHorizDist = result.destroyedBlocks().stream()
                .mapToDouble(b -> Math.hypot(b.pos().x() - 0.0, b.pos().z() - 0.0))
                .max().orElse(0.0);
        assertTrue(result.destroyedBlocks().size() <= 14,
                "1 kg bomblet should leave a small divot, not remove " + result.destroyedBlocks().size() + " blocks");
        assertTrue(maxHorizDist <= 2.1,
                "1 kg bomblet divot radius should be <= 2 blocks, got " + maxHorizDist);
    }

    @Test
    void dirtCraterIsDeeperAndWiderThanStoneCrater() {
        ArrayVoxelWorld dirtWorld = new ArrayVoxelWorld(-24, 40, -24, 49, 40, 49);
        dirtWorld.fill(-24, 40, -24, 24, 63, 24, VoxelMaterial.DIRT);

        ArrayVoxelWorld stoneWorld = new ArrayVoxelWorld(-24, 40, -24, 49, 40, 49);
        stoneWorld.fill(-24, 40, -24, 24, 63, 24, VoxelMaterial.STONE);

        BlastSpec spec = BlastSpec.strikeDrone(new Vec3(0.5, 64.2, 0.5), 1.0);

        CraterRaytracer.TraceResult dirtResult = CraterRaytracer.trace(dirtWorld, spec);
        CraterRaytracer.TraceResult stoneResult = CraterRaytracer.trace(stoneWorld, spec);

        int dirtMinY = dirtResult.destroyedBlocks().stream().mapToInt(b -> b.pos().y()).min().orElse(64);
        int stoneMinY = stoneResult.destroyedBlocks().stream().mapToInt(b -> b.pos().y()).min().orElse(64);

        assertTrue(dirtResult.destroyedBlocks().size() > stoneResult.destroyedBlocks().size() * 1.75,
                "Dirt crater (" + dirtResult.destroyedBlocks().size()
                        + ") must remove significantly more blocks than stone (" + stoneResult.destroyedBlocks().size() + ")");
        assertTrue(dirtMinY < stoneMinY,
                "Dirt crater floor (y=" + dirtMinY + ") must be deeper than stone floor (y=" + stoneMinY + ")");
    }

    @Test
    void sealedConcreteBunkerProtectsOccupantAndInteriorGlassWhileExteriorWindowsShatter() {
        ArrayVoxelWorld world = new ArrayVoxelWorld(-40, 56, -40, 81, 32, 81);
        world.fill(-40, 56, -40, 40, 63, 40, VoxelMaterial.STONE);

        // Build a 1-block-thick sealed reinforced concrete bunker at x=[12..20], y=[64..70], z=[-4..4]
        world.buildHollowBox(12, 64, -4, 20, 70, 4, VoxelMaterial.REINFORCED_CONCRETE);
        BlockCoord interiorGlass = new BlockCoord(16, 66, 0);
        world.set(interiorGlass.x(), interiorGlass.y(), interiorGlass.z(), VoxelMaterial.GLASS_PANE);

        // Build a recessed exterior street-facing window behind a low stone curb/fence at x=-24
        world.fill(-24, 64, -3, -24, 68, 3, VoxelMaterial.BRICK);
        BlockCoord recessedWindow = new BlockCoord(-24, 66, 0);
        world.set(recessedWindow.x(), recessedWindow.y(), recessedWindow.z(), VoxelMaterial.GLASS_PANE);
        // Low 2-block obstacle in front of the window (would have broken strict optical LOS!)
        world.fill(-20, 64, -2, -20, 65, 2, VoxelMaterial.STONE);
        // Pottery sitting around the corner behind the obstacle
        BlockCoord cornerPot = new BlockCoord(-22, 64, 2);
        world.set(cornerPot.x(), cornerPot.y(), cornerPot.z(), VoxelMaterial.POTTERY);

        BlastSpec spec = BlastSpec.cruiseMissileSmall(new Vec3(0.5, 64.5, 0.5), 0.60);
        WavefrontSolver wf = WavefrontSolver.solve(world, spec);

        // 1. Sealed bunker interior stays safe!
        double bunkerPressure = wf.sampleOverpressureKPa(16.5, 66.5, 0.5);
        assertEquals(0.0, bunkerPressure, 0.01, "Sealed 1-block reinforced concrete bunker must block overpressure");
        ShockwaveExposure bunkerExp = TraumaModel.evaluateShockwave(
                spec, new Vec3(16.5, 66.5, 0.5), bunkerPressure, 0.0, 0.0);
        assertFalse(bunkerExp.lethal());
        assertEquals(0.0, bunkerExp.totalDamageHp(), 0.01);

        // 2. Open-air target at same distance (16 blocks) is hit hard
        double openPressure = wf.sampleOverpressureKPa(0.5, 66.5, 16.5);
        assertTrue(openPressure > 30.0, "Open target 16 blocks away must receive heavy overpressure, got " + openPressure);

        // 3. Fragile sweep shatters recessed exterior glass AND diffracted corner pottery, leaves bunker glass intact!
        Set<BlockCoord> shattered = wf.findFragileBlocks(world).stream()
                .map(WavefrontSolver.FragileHit::pos)
                .collect(Collectors.toSet());
        assertTrue(shattered.contains(recessedWindow), "Recessed exterior window behind low wall must shatter via diffraction");
        assertTrue(shattered.contains(cornerPot), "Pottery behind low obstacle must shatter via diffraction");
        assertFalse(shattered.contains(interiorGlass), "Glass inside sealed concrete bunker must stay intact");
    }

    @Test
    void pressureInTheOpenIsRoundNotDiamondShaped() {
        ArrayVoxelWorld world = new ArrayVoxelWorld(-60, 60, -60, 121, 40, 121);
        world.fill(-60, 60, -60, 60, 63, 60, VoxelMaterial.STONE);
        BlastSpec spec = BlastSpec.builder(new Vec3(0.5, 64.5, 0.5)).energyMJ(1_700.0)
                .profile(BlastProfile.HIGH_EXPLOSIVE).build();
        WavefrontSolver wf = WavefrontSolver.solve(world, spec);
        for (double r : new double[] {12.0, 24.0, 36.0}) {
            for (int deg = 0; deg < 360; deg += 15) {
                double a = Math.toRadians(deg);
                // Pressure is sampled per block, so compare at that block's centre
                Vec3 at = new Vec3(Math.floor(0.5 + r * Math.cos(a)) + 0.5, 65.5, Math.floor(0.5 + r * Math.sin(a)) + 0.5);
                double open = BlastPhysics.peakOverpressureKPa(spec, spec.origin().distanceTo(at));
                double p = wf.sampleOverpressureKPa(at.x(), at.y(), at.z());
                assertEquals(open, p, open * 0.05, "at " + r + " blocks, " + deg + " degrees");
            }
        }
    }

    @Test
    void nuclearPromptThermalIgnitesOnlyFacingFlammableSurfacesAndRespectsBlastShadows() {
        ArrayVoxelWorld world = new ArrayVoxelWorld(-40, 60, -40, 81, 20, 81);
        world.fill(-40, 60, -40, 40, 63, 40, VoxelMaterial.STONE);

        // Wooden house facade facing the blast at x = 22
        world.fill(22, 64, -5, 22, 70, 5, VoxelMaterial.WOOD_PLANKS);

        // Concrete shield wall at x = -12, with wooden planks tucked behind it at x = -18
        world.fill(-12, 64, -8, -12, 74, 8, VoxelMaterial.REINFORCED_CONCRETE);
        world.fill(-18, 64, -4, -18, 69, 4, VoxelMaterial.WOOD_PLANKS);

        BlastSpec nuke = BlastSpec.tacticalNuke500t(new Vec3(0.5, 66.5, 0.5), BurstGeometry.SURFACE, 0.60);
        CraterRaytracer.TraceResult trace = CraterRaytracer.trace(world, nuke);

        boolean ignitedFrontWood = trace.promptThermalIgnitions().stream()
                .anyMatch(ig -> ig.surfaceBlock().x() == 22);
        boolean ignitedShadowedWood = trace.promptThermalIgnitions().stream()
                .anyMatch(ig -> ig.surfaceBlock().x() == -18);

        assertTrue(ignitedFrontWood, "Exposed wood wall facing the nuclear flash must ignite immediately");
        assertFalse(ignitedShadowedWood, "Wood shielded behind a concrete wall must remain in thermal shadow");
    }

    @Test
    void heavyToxicGasPoursDownIntoTrenchAndRespectsBunkerWalls() {
        ArrayVoxelWorld world = new ArrayVoxelWorld(-16, 56, -16, 33, 20, 33);
        world.fill(-16, 56, -16, 16, 63, 16, VoxelMaterial.STONE);
        // Carve a trench below the burst point: x=[-4..4], y=[58..63], z=[-4..4]
        world.fill(-4, 58, -4, 4, 63, 4, VoxelMaterial.AIR);
        // Sealed concrete bunker right beside the burst at x=[6..12]
        world.buildHollowBox(6, 64, -4, 12, 70, 4, VoxelMaterial.REINFORCED_CONCRETE);

        GasPlumeSolver gas = new GasPlumeSolver(world, 0, 66, 0, 14, 2, 1.0f);
        for (int i = 0; i < 18; i++) {
            gas.step(0.35f, 0.25f, 0.0f, 0.0f, 0.99f);
        }

        float trenchFloorConc = gas.sample(0, 59, 0);
        float highAirConc = gas.sample(0, 72, 0);
        float bunkerConc = gas.sample(9, 66, 0);

        assertTrue(trenchFloorConc > 0.05f, "Heavy toxic gas must sink down into the trench floor, got " + trenchFloorConc);
        assertTrue(trenchFloorConc > highAirConc, "Heavy gas concentration must be denser in trench than overhead");
        assertEquals(0.0f, bunkerConc, 1e-4f, "Sealed concrete bunker must keep toxic gas out");
    }

    @Test
    void severalCanistersMakeOneWallOfSmoke() {
        ArrayVoxelWorld world = new ArrayVoxelWorld(-40, 40, -40, 81, 60, 81);
        world.fill(-40, 40, -40, 40, 63, 40, VoxelMaterial.STONE);
        GasPlumeSolver smoke = new GasPlumeSolver(world, 0, 64, 0, 24, 2, 0.0f);
        for (int i = 0; i < 24; i++) {
            for (int x = -15; x <= 15; x += 5) {
                smoke.injectAt(new Vec3(x, 64.3, 0), 0.95f);
            }
            smoke.step(0.02f, 0.42f, 0.0f, 0.0f, 0.994f);
        }
        for (int x = -16; x <= 16; x++) {
            assertTrue(smoke.isLineOccluded(new Vec3(x, 66, -20), new Vec3(x, 66, 20), 0.45f), "a gap at " + x);
        }
        for (int i = 0; i < 60; i++) {
            smoke.step(0.02f, 0.42f, 0.0f, 0.0f, 0.985f);
        }
        assertTrue(smoke.sample(0, 79, 0) <= smoke.sample(0, 75, 0), "it should not pile up at the top");
    }

    @Test
    void thermiteFallsLazilyAndNapalmCoatsOpenGroundAllAtOnce() {
        BlastSpec thermite = BlastSpec.thermite(new Vec3(0, 96, 0), 32.0, 150.0, 0.60);
        List<IncendiaryPlanner.ThermiteStreamer> streamers = IncendiaryPlanner.planThermiteRain(thermite, new Vec3(0.8, 0, 0.2));
        assertTrue(streamers.size() >= 30, "thermite airburst should emit dozens of burning streamers");

        IncendiaryPlanner.ThermiteStreamer sample = streamers.getFirst();
        Vec3 pos2s = sample.positionAt(2.0);
        Vec3 pos5s = sample.positionAt(5.0);
        double avgFallSpeed = (pos2s.y() - pos5s.y()) / 3.0;
        assertTrue(avgFallSpeed >= 2.5 && avgFallSpeed <= 5.6,
                "thermite streamer should drift down lazily (~3.4-5.4 blocks/s), got " + avgFallSpeed);

        // Napalm splash over flat ground with a covered concrete roof shelter
        ArrayVoxelWorld world = new ArrayVoxelWorld(-24, 60, -24, 49, 16, 49);
        world.fill(-24, 60, -24, 24, 63, 24, VoxelMaterial.DIRT);
        world.buildHollowBox(6, 64, -3, 12, 68, 3, VoxelMaterial.REINFORCED_CONCRETE);

        BlastSpec napalm = BlastSpec.napalm(new Vec3(0.5, 64.5, 0.5), 200.0, 0.60);
        List<IncendiaryPlanner.NapalmSplashHit> hits = IncendiaryPlanner.planNapalmFlashSplash(world, napalm);
        assertTrue(hits.size() >= 40, "Napalm should coat wide surface area all at once");
        assertTrue(hits.stream().allMatch(h -> h.delayTicks() <= 10), "Napalm flash-splash should ignite nearly simultaneously");
        assertTrue(hits.stream().noneMatch(h -> h.fireAirPos().x() >= 7 && h.fireAirPos().x() <= 11
                && h.fireAirPos().y() <= 67 && Math.abs(h.fireAirPos().z()) <= 2),
                "Interior of concrete shelter must stay protected from napalm splash");
    }

    @Test
    void undergroundDetonationStaysContainedWhenDeepAndBreachesWhenShallow() {
        ArrayVoxelWorld world = new ArrayVoxelWorld(-40, 10, -40, 81, 65, 81);
        world.fill(-40, 10, -40, 40, 60, 40, VoxelMaterial.STONE);
        world.fill(-40, 61, -40, 40, 63, 40, VoxelMaterial.DIRT);

        // 1. Deeply buried nuclear charge (18 blocks below surface, thick stone overburden -> CONTAINED!)
        BlastSpec deep = BlastSpec.tacticalNuke500t(
                new Vec3(0.5, 46.0, 0.5), BurstGeometry.subsurface(18.0), BlastSpec.DEFAULT_WORLD_SCALE);
        CraterRaytracer.TraceResult deepTrace = CraterRaytracer.trace(world, deep);
        assertFalse(deepTrace.breachedSurface(), "Deep buried nuke under solid stone must stay contained underground");
        assertTrue(deepTrace.destroyedBlocks().size() > 150, "Contained underground nuke must still carve a subterranean cavity");
        assertTrue(deepTrace.promptThermalIgnitions().isEmpty(), "Contained underground nuke must not ignite surface structures");

        CraterGeologyPlanner.GeologyResult deepGeo = CraterGeologyPlanner.plan(world, deep, deepTrace);
        assertTrue(deepGeo.rimEjecta().isEmpty(), "Contained underground nuke must not build a surface rim");
        assertTrue(deepGeo.surfaceScorches().isEmpty(), "Contained underground nuke must not scorch surface grass");
        assertFalse(deepGeo.floorAlterations().isEmpty(), "Contained underground nuke should still melt/vitrify its cavity shell");

        // Verify spherical cavity geometry (upward, downward, and horizontal radii roughly symmetric)
        int oy = (int) Math.floor(deep.origin().y());
        int minY = deepTrace.destroyedBlocks().stream().mapToInt(b -> b.pos().y()).min().orElse(oy);
        int maxY = deepTrace.destroyedBlocks().stream().mapToInt(b -> b.pos().y()).max().orElse(oy);
        double maxHoriz = deepTrace.destroyedBlocks().stream()
                .mapToDouble(b -> Math.hypot(b.pos().x(), b.pos().z())).max().orElse(0.0);
        int downR = oy - minY;
        int upR = maxY - oy;
        assertTrue(Math.abs(upR - downR) <= 2,
                "Contained underground cavity must be spherical vertically (upR=" + upR + ", downR=" + downR + ")");
        assertTrue(Math.abs(maxHoriz - downR) <= 3.0,
                "Contained underground cavity must be spherical horizontally vs vertically (horiz=" + maxHoriz + ", downR=" + downR + ")");

        // Verify 360-degree all-sides scorch/vitrification: ceiling, side walls, AND floor!
        long ceilingAlts = deepGeo.floorAlterations().stream().filter(f -> f.pos().y() > oy + 2).count();
        long wallAlts = deepGeo.floorAlterations().stream().filter(f -> Math.abs(f.pos().y() - oy) <= 1).count();
        long floorAlts = deepGeo.floorAlterations().stream().filter(f -> f.pos().y() < oy - 2).count();
        assertTrue(ceilingAlts > 15, "Contained underground cavity must scorch/vitrify its CEILING, got " + ceilingAlts);
        assertTrue(wallAlts > 15, "Contained underground cavity must scorch/vitrify its SIDE WALLS, got " + wallAlts);
        assertTrue(floorAlts > 15, "Contained underground cavity must scorch/vitrify its FLOOR, got " + floorAlts);
        boolean lavaOnCeiling = deepGeo.floorAlterations().stream()
                .anyMatch(f -> f.kind() == CraterGeologyPlanner.FloorKind.MOLTEN_LAVA && f.pos().y() >= oy);
        assertFalse(lavaOnCeiling, "Molten lava pockets must only pool on the lower cavity floor, never the ceiling");

        // Also verify conventional HE underground cavity gets 360-degree scorched rock on ceiling + walls + floor
        BlastSpec deepHe = BlastSpec.builder(new Vec3(0.5, 42.0, 0.5))
                .energyMJ(2_100.0)
                .burstGeometry(BurstGeometry.subsurface(22.0))
                .profile(BlastProfile.HIGH_EXPLOSIVE)
                .worldScale(BlastSpec.DEFAULT_WORLD_SCALE)
                .seed(99L)
                .build();
        CraterRaytracer.TraceResult deepHeTrace = CraterRaytracer.trace(world, deepHe);
        assertFalse(deepHeTrace.breachedSurface(), "Deep conventional HE charge must stay contained underground");
        CraterGeologyPlanner.GeologyResult deepHeGeo = CraterGeologyPlanner.plan(world, deepHe, deepHeTrace);
        long heCeiling = deepHeGeo.floorAlterations().stream().filter(f -> f.pos().y() > 42).count();
        long heFloor = deepHeGeo.floorAlterations().stream().filter(f -> f.pos().y() < 42).count();
        assertTrue(heCeiling >= 5 && heFloor >= 5,
                "Conventional underground blast must scorch both ceiling (" + heCeiling + ") and floor (" + heFloor + ")");
        assertTrue(Math.abs(heCeiling - heFloor) <= 6,
                "Conventional underground scorch should be symmetric top-to-bottom (ceiling=" + heCeiling + ", floor=" + heFloor + ")");

        // 2. Shallow buried nuclear charge (only 3 blocks below surface -> BREACHES sky!)
        BlastSpec shallow = BlastSpec.tacticalNuke500t(
                new Vec3(0.5, 61.0, 0.5), BurstGeometry.subsurface(3.0), BlastSpec.DEFAULT_WORLD_SCALE);
        CraterRaytracer.TraceResult shallowTrace = CraterRaytracer.trace(world, shallow);
        assertTrue(shallowTrace.breachedSurface(), "Shallow buried nuke must breach through to open sky");
        CraterGeologyPlanner.GeologyResult shallowGeo = CraterGeologyPlanner.plan(world, shallow, shallowTrace);
        assertFalse(shallowGeo.rimEjecta().isEmpty(), "Breached subsurface nuke should build a surface rim");
    }

    @Test
    void nuclearAirburstProjectsThermalFiresAndDeadGrassOntoGroundWithZeroCrater() {
        ArrayVoxelWorld world = new ArrayVoxelWorld(-45, 58, -45, 91, 70, 91);
        world.fill(-45, 58, -45, 45, 62, 45, VoxelMaterial.STONE);
        world.fill(-45, 63, -45, 45, 63, 45, VoxelMaterial.DIRT);
        // Village wooden house sitting below the airburst at x=16
        world.fill(16, 64, -4, 16, 68, 4, VoxelMaterial.WOOD_PLANKS);

        BlastSpec airburst = BlastSpec.tacticalNuke500t(
                new Vec3(0.5, 112.0, 0.5), BurstGeometry.airburst(48.0), BlastSpec.DEFAULT_WORLD_SCALE);
        CraterRaytracer.TraceResult trace = CraterRaytracer.trace(world, airburst);
        CraterGeologyPlanner.GeologyResult geo = CraterGeologyPlanner.plan(world, airburst, trace);

        assertTrue(trace.destroyedBlocks().isEmpty(), "High airburst must carve zero ground crater");
        assertTrue(geo.rimEjecta().isEmpty(), "High airburst must build zero crater rim");
        assertTrue(trace.promptThermalIgnitions().stream().anyMatch(ig -> ig.surfaceBlock().x() == 16),
                "High nuclear airburst must still ignite exposed village wood below");
        assertTrue(geo.surfaceScorches().size() > 50,
                "High nuclear airburst must still scorch grass on the ground below, got " + geo.surfaceScorches().size());
    }

    @Test
    void waterEvaporationRemovesFountainsAndBoilsSmallPondNeverCarvingOceans() {
        // 1. Shallow village fountain / farm trough near a nuke -> evaporates cleanly into steam!
        ArrayVoxelWorld fountainWorld = new ArrayVoxelWorld(-36, 56, -36, 73, 20, 73);
        fountainWorld.fill(-36, 56, -36, 36, 63, 36, VoxelMaterial.DIRT);
        fountainWorld.fill(14, 63, -1, 16, 63, 1, VoxelMaterial.WATER); // 3x3x1 fountain

        BlastSpec landNuke = BlastSpec.tacticalNuke500t(
                new Vec3(0.5, 64.1, 0.5), BurstGeometry.SURFACE, BlastSpec.DEFAULT_WORLD_SCALE);
        WaterEvaporationPlanner.WaterResult fountainRes = WaterEvaporationPlanner.plan(fountainWorld, landNuke);
        assertEquals(9, fountainRes.evaporatedWaterBlocks().size(), "3x3 shallow fountain must evaporate completely");
        assertFalse(fountainRes.steamEmitterPositions().isEmpty(), "Evaporated water must emit white steam");

        // 2. Small pond (10x10x3) -> boiled dry when nuclear fireball hits inside it, untouched by distant blast!
        ArrayVoxelWorld pondWorld = new ArrayVoxelWorld(-36, 54, -36, 73, 22, 73);
        pondWorld.fill(-36, 54, -36, 36, 63, 36, VoxelMaterial.DIRT);
        pondWorld.fill(-5, 61, -5, 4, 63, 4, VoxelMaterial.WATER); // 10x10x3 = 300 water blocks

        WaterEvaporationPlanner.WaterResult directPond = WaterEvaporationPlanner.plan(pondWorld, landNuke);
        assertTrue(directPond.evaporatedWaterBlocks().size() >= 200,
                "Direct nuclear hit inside a small pond should boil it dry, got " + directPond.evaporatedWaterBlocks().size());
        assertTrue(directPond.oceanOrLakeSteamPlume(), "Boiling a small lake must trigger massive white steam plume");

        // 3. Deep ocean (depth 12) -> ZERO water blocks removed by crater OR evaporation, triggers maritime steam!
        ArrayVoxelWorld oceanWorld = new ArrayVoxelWorld(-36, 44, -36, 73, 30, 73);
        oceanWorld.fill(-36, 44, -36, 36, 51, 36, VoxelMaterial.STONE);
        oceanWorld.fill(-36, 52, -36, 36, 63, 36, VoxelMaterial.WATER); // 12 blocks deep ocean

        CraterRaytracer.TraceResult oceanCrater = CraterRaytracer.trace(oceanWorld, landNuke);
        boolean carvedAnyWater = oceanCrater.destroyedBlocks().stream()
                .anyMatch(b -> "water".equals(oceanWorld.get(b.pos().x(), b.pos().y(), b.pos().z()).id()));
        assertFalse(carvedAnyWater, "CraterRaytracer must never carve ugly holes out of ocean water");

        WaterEvaporationPlanner.WaterResult oceanWater = WaterEvaporationPlanner.plan(oceanWorld, landNuke);
        assertTrue(oceanWater.evaporatedWaterBlocks().isEmpty(), "Ocean water must NEVER be drained into a water crater");
        assertTrue(oceanWater.oceanOrLakeSteamPlume(), "Ocean detonation must switch plume into Crossroads-Baker white steam");
    }

    @Test
    void rimNeverFloatsOnTreeCanopiesOrOverRivers() {
        ArrayVoxelWorld world = new ArrayVoxelWorld(-40, 50, -40, 81, 30, 81);
        world.fill(-40, 50, -40, 40, 60, 40, VoxelMaterial.STONE);
        world.fill(-40, 61, -40, 40, 63, 40, VoxelMaterial.DIRT);

        // Place trees along the rim zone (x=18..22): wood trunks y=64..68 + leaf canopies y=68..70
        world.fill(20, 64, 0, 20, 68, 0, VoxelMaterial.WOOD_PLANKS);
        world.fill(18, 68, -2, 22, 70, 2, VoxelMaterial.LEAVES);

        // Place an open river channel cutting along z = 14..36 (y = 61..63)
        world.fill(-40, 61, 14, 40, 63, 36, VoxelMaterial.WATER);

        BlastSpec nuke = BlastSpec.tacticalNuke500t(
                new Vec3(0.5, 64.1, 0.5), BurstGeometry.SURFACE, BlastSpec.DEFAULT_WORLD_SCALE);
        CraterRaytracer.TraceResult trace = CraterRaytracer.trace(world, nuke);
        CraterGeologyPlanner.GeologyResult geo = CraterGeologyPlanner.plan(world, nuke, trace);

        assertFalse(geo.rimEjecta().isEmpty(), "Should still build rim on open solid ground");
        for (CraterGeologyPlanner.RimPlacement rim : geo.rimEjecta()) {
            assertTrue(rim.pos().y() <= 66,
                    "Rim block must NEVER perch on top of tree leaves (found y=" + rim.pos().y() + " at " + rim.pos() + ")");
            assertFalse(rim.pos().z() >= 14 && rim.pos().z() <= 36,
                    "Rim block must NEVER be placed in/over open river water (found at " + rim.pos() + ")");
        }

        // Also verify a shallow 1-2 block river arm overlapping the crater leaves ZERO floating unsupported water!
        ArrayVoxelWorld shoreWorld = new ArrayVoxelWorld(-40, 50, -40, 81, 30, 81);
        shoreWorld.fill(-40, 50, -40, 40, 60, 40, VoxelMaterial.STONE);
        shoreWorld.fill(-40, 61, -40, 40, 63, 40, VoxelMaterial.DIRT);
        // Shallow 1-block riverbank shelf overlapping edge of crater (z = 8..36, y = 63)
        shoreWorld.fill(-40, 63, 8, 40, 63, 36, VoxelMaterial.WATER);

        CraterRaytracer.TraceResult shoreTrace = CraterRaytracer.trace(shoreWorld, nuke);
        Set<BlockCoord> shoreDestroyed = shoreTrace.destroyedBlocks().stream()
                .map(CraterRaytracer.DestroyedBlock::pos).collect(Collectors.toSet());
        WaterEvaporationPlanner.WaterResult shoreWater = WaterEvaporationPlanner.plan(shoreWorld, nuke, shoreDestroyed);
        Set<BlockCoord> shoreEvap = Set.copyOf(shoreWater.evaporatedWaterBlocks());

        for (BlockCoord c : shoreDestroyed) {
            BlockCoord above = c.offset(0, 1, 0);
            if ("water".equals(shoreWorld.get(above.x(), above.y(), above.z()).id())) {
                assertTrue(shoreEvap.contains(above),
                        "Shallow water left floating above excavated crater block " + c + " must be flash-vaporized!");
            }
        }
    }

    @Test
    void gasSeepsThroughOpenOneBlockDoorBlocksClosedDoorAndSmokeOccludesLineOfSight() {
        ArrayVoxelWorld openBunker = new ArrayVoxelWorld(-12, 60, -12, 25, 14, 25);
        openBunker.fill(-12, 60, -12, 12, 63, 12, VoxelMaterial.STONE);
        // Floor is y=63, hollow interior is x=[4..8], y=[64..68], z=[-3..3]
        openBunker.buildHollowBox(3, 63, -4, 9, 69, 4, VoxelMaterial.REINFORCED_CONCRETE);
        // Carve a standard 1x2 open doorway at x=3, y=64..65, z=0
        openBunker.set(3, 64, 0, VoxelMaterial.AIR);
        openBunker.set(3, 65, 0, VoxelMaterial.AIR);

        GasPlumeSolver openSolver = new GasPlumeSolver(openBunker, 1, 65, 0, 10, 1, 2.0f);
        for (int i = 0; i < 32; i++) {
            if (i < 16) {
                openSolver.injectAtOrigin(0.95f);
            }
            openSolver.step(0.28f, 0.38f, 0.12f, 0.0f, 0.992f);
        }
        float insideOpen = openSolver.sample(4.5, 64.5, 0.5);
        assertTrue(insideOpen > 0.05f, "Gas must seep through an open 1x2 bunker door, got " + insideOpen);
        assertTrue(openSolver.isLineOccluded(new Vec3(-2, 64.5, 0.5), new Vec3(6, 64.5, 0.5), 0.25f),
                "Dense ground-hugging gas cloud should occlude optical line of sight");

        // Now close the door -> interior must remain strictly 0!
        openBunker.set(3, 64, 0, VoxelMaterial.REINFORCED_CONCRETE);
        openBunker.set(3, 65, 0, VoxelMaterial.REINFORCED_CONCRETE);
        GasPlumeSolver closedSolver = new GasPlumeSolver(openBunker, 1, 65, 0, 10, 1, 2.0f);
        for (int i = 0; i < 32; i++) {
            if (i < 16) {
                closedSolver.injectAtOrigin(0.95f);
            }
            closedSolver.step(0.28f, 0.38f, 0.12f, 0.0f, 0.992f);
        }
        assertEquals(0.0f, closedSolver.sample(4.5, 64.5, 0.5), 1e-5f,
                "Closed airtight bunker door must block 100% of gas seepage");
    }

    @Test
    void realisticGasSmokeNapalmAndWpCarveZeroCraterAndNuclearVariantsScaleCorrectly() {
        ArrayVoxelWorld dirt = new ArrayVoxelWorld(-16, 56, -16, 33, 20, 33);
        dirt.fill(-16, 56, -16, 16, 63, 16, VoxelMaterial.DIRT);

        Vec3 o = new Vec3(0.5, 64.2, 0.5);
        assertTrue(CraterRaytracer.trace(dirt, BlastSpec.toxicGas(o, 50.0, BlastSpec.DEFAULT_WORLD_SCALE)).destroyedBlocks().isEmpty());
        assertTrue(CraterRaytracer.trace(dirt, BlastSpec.builder(o).energyMJ(20.0).profile(BlastProfile.TACTICAL_SMOKE).build()).destroyedBlocks().isEmpty());
        assertTrue(CraterRaytracer.trace(dirt, BlastSpec.napalm(o, 200.0, BlastSpec.DEFAULT_WORLD_SCALE)).destroyedBlocks().isEmpty());
        assertTrue(CraterRaytracer.trace(dirt, BlastSpec.thermite(o.add(0, 26, 0), 26.0, 150.0, BlastSpec.DEFAULT_WORLD_SCALE)).destroyedBlocks().isEmpty());

        assertTrue(NuclearVariant.NEUTRON.promptRadiationMult() > NuclearVariant.STANDARD.promptRadiationMult());
        assertTrue(NuclearVariant.NEUTRON.residualRateMult() < NuclearVariant.STANDARD.residualRateMult());
        assertTrue(NuclearVariant.SALTED.residualRadiusMult() > NuclearVariant.STANDARD.residualRadiusMult());
        assertTrue(NuclearVariant.SALTED.blockHalfLifeSeconds() > NuclearVariant.STANDARD.blockHalfLifeSeconds());
        assertEquals(0.0f, NuclearVariant.PERSISTENT.blockHalfLifeSeconds(), 1e-6f);
    }

    @Test
    void frozenLakeIceMeltsFlushToWaterWhileMidAirAndGlacialIceNeverBecomeWater() {
        ArrayVoxelWorld world = new ArrayVoxelWorld(-44, 48, -44, 89, 36, 89);
        world.fill(-44, 48, -44, 44, 56, 44, VoxelMaterial.STONE);
        // Frozen lake/sea: water y=57..62 capped with 1-block surface ice at y=63
        world.fill(-44, 57, -44, 44, 62, 44, VoxelMaterial.WATER);
        world.fill(-44, 63, -44, 44, 63, 44, VoxelMaterial.ICE);

        // Elevated mid-air ice bridge & hanging ice arch at y=70 (air underneath at y=69!)
        world.fill(10, 70, -2, 16, 70, 2, VoxelMaterial.ICE);
        // Glacial packed-ice spike rising out of the ice at x=-15, y=64..74
        world.fill(-16, 64, -1, -14, 74, 1, VoxelMaterial.PACKED_ICE);

        // Verify exact water-level ice classification
        assertTrue(WaterEvaporationPlanner.isWaterLevelIce(world, 0, 63, 0),
                "Ice resting on water must classify as water-level lake ice");
        assertFalse(WaterEvaporationPlanner.isWaterLevelIce(world, 12, 70, 0),
                "Mid-air ice over air must NEVER classify as water-level ice");
        assertFalse(WaterEvaporationPlanner.isWaterLevelIce(world, -15, 68, 0),
                "Packed-ice spike must NEVER classify as water-level ice");

        BlastSpec nuke = BlastSpec.tacticalNuke500t(
                new Vec3(0.5, 64.1, 0.5), BurstGeometry.SURFACE, BlastSpec.DEFAULT_WORLD_SCALE);
        CraterRaytracer.TraceResult crater = CraterRaytracer.trace(world, nuke);
        Set<BlockCoord> destroyed = crater.destroyedBlocks().stream()
                .map(CraterRaytracer.DestroyedBlock::pos).collect(Collectors.toSet());
        WaterEvaporationPlanner.WaterResult water = WaterEvaporationPlanner.plan(world, nuke, destroyed);
        Set<BlockCoord> melted = Set.copyOf(water.meltedLakeIceBlocks());

        // 1. Frozen lake ice must NOT be carved into air holes; lakebed under 6 blocks of water stays untouched!
        assertFalse(destroyed.contains(new BlockCoord(0, 63, 0)), "Frozen lake ice must not be destroyed into an air hole");
        assertTrue(destroyed.stream().noneMatch(c -> c.y() <= 62),
                "Lakebed beneath 6 blocks of water must never be undermined into underwater air holes");

        // 2. Frozen lake ice melts cleanly into flush water blocks; mid-air ice & ice spikes NEVER turn into water!
        assertTrue(melted.contains(new BlockCoord(0, 63, 0)), "Lake ice at ground zero must melt cleanly to water");
        assertTrue(melted.size() > 200, "Nuke over frozen lake should melt an open-water polynya, got " + melted.size());
        assertTrue(melted.stream().noneMatch(c -> c.y() >= 64),
                "Elevated mid-air ice and glacial spikes must NEVER be melted into water streams!");
        assertTrue(water.evaporatedWaterBlocks().isEmpty(),
                "Deep frozen lake/sea must never have water holes evaporated out of it");
    }

    @Test
    void nukeGrassDestructionFormsProgressiveNoiseGradientInsteadOfBaldWipeout() {
        // Wide flat grassy plain with tall grass on top of dirt/grass blocks
        ArrayVoxelWorld world = new ArrayVoxelWorld(-90, 60, -90, 181, 10, 181);
        world.fill(-90, 60, -90, 90, 63, 90, VoxelMaterial.DIRT);
        world.fill(-90, 64, -90, 90, 64, 90, VoxelMaterial.TALL_GRASS);

        BlastSpec nuke = BlastSpec.tacticalNuke500t(
                new Vec3(0.5, 64.2, 0.5), BurstGeometry.SURFACE, BlastSpec.DEFAULT_WORLD_SCALE);
        CraterRaytracer.TraceResult crater = CraterRaytracer.trace(world, nuke);
        CraterGeologyPlanner.GeologyResult geo = CraterGeologyPlanner.plan(world, nuke, crater);
        WavefrontSolver wf = WavefrontSolver.solve(world, nuke);
        Set<BlockCoord> strippedGrass = wf.findFragileBlocks(world).stream()
                .map(WavefrontSolver.FragileHit::pos).collect(Collectors.toSet());
        Set<BlockCoord> scorchedGround = geo.surfaceScorches().stream()
                .map(CraterGeologyPlanner.SurfaceScorch::pos).collect(Collectors.toSet());

        // Measure tall-grass kill fraction across 3 radial bands: near (22..32), mid (44..56), far (68..82)
        double nearTall = bandKillFraction(strippedGrass, 64, 22, 32);
        double midTall = bandKillFraction(strippedGrass, 64, 44, 56);
        double farTall = bandKillFraction(strippedGrass, 64, 68, 82);

        assertTrue(nearTall > midTall && midTall > farTall,
                String.format("Tall grass removal must decrease progressively with distance (near=%.2f, mid=%.2f, far=%.2f)",
                        nearTall, midTall, farTall));
        assertTrue(midTall >= 0.12 && midTall <= 0.65,
                "Mid-range tall grass should be a patchy mix, not a 100% bald wipeout, got " + midTall);
        assertTrue(farTall < 0.25, "Far-range tall grass should mostly survive, got " + farTall);

        // Measure grass-block scorch fraction across near (20..28), mid (36..48), far (56..72)
        double nearGround = bandKillFraction(scorchedGround, 63, 20, 28);
        double midGround = bandKillFraction(scorchedGround, 63, 36, 48);
        double farGround = bandKillFraction(scorchedGround, 63, 56, 72);

        assertTrue(nearGround > midGround && midGround > farGround,
                String.format("Grass-block scorching must decrease progressively (near=%.2f, mid=%.2f, far=%.2f)",
                        nearGround, midGround, farGround));
        assertTrue(midGround >= 0.12 && midGround <= 0.65,
                "Mid-range grass blocks should leave patchy surviving green clumps, got " + midGround);
    }

    @Test
    void kineticImpactCarvesDeepCraterAndRimWithoutFireScorchOrFlash() {
        ArrayVoxelWorld world = new ArrayVoxelWorld(-24, 48, -24, 49, 24, 49);
        world.fill(-24, 48, -24, 24, 62, 24, VoxelMaterial.STONE);
        world.fill(-24, 63, -24, 24, 63, 24, VoxelMaterial.DIRT);
        // Place nearby flammable wood wall & glass window
        world.fill(10, 64, -2, 10, 67, 2, VoxelMaterial.WOOD_PLANKS);
        world.set(14, 65, 0, VoxelMaterial.GLASS_PANE);

        BlastSpec kinetic = BlastSpec.kineticImpact(new Vec3(0.5, 64.1, 0.5), 1_250.0, BlastSpec.DEFAULT_WORLD_SCALE);
        CraterRaytracer.TraceResult trace = CraterRaytracer.trace(world, kinetic);
        CraterGeologyPlanner.GeologyResult geo = CraterGeologyPlanner.plan(world, kinetic, trace);
        WavefrontSolver wf = WavefrontSolver.solve(world, kinetic);

        assertTrue(trace.destroyedBlocks().size() >= 60,
                "Pure kinetic ballistic impact must punch a substantial crater, carved " + trace.destroyedBlocks().size());
        assertTrue(trace.promptThermalIgnitions().isEmpty(),
                "Pure kinetic impact must not start thermal fire ignitions");
        assertTrue(geo.surfaceScorches().isEmpty(),
                "Pure kinetic impact must not thermally scorch surrounding ground");
        assertFalse(geo.rimEjecta().isEmpty(),
                "Pure kinetic impact must throw up an upturned rubble/dirt rim");
        assertTrue(geo.floorAlterations().stream().noneMatch(f ->
                        f.kind() == CraterGeologyPlanner.FloorKind.MOLTEN_LAVA
                                || f.kind() == CraterGeologyPlanner.FloorKind.CHARRED_ROCK),
                "Pure kinetic crater floor must crack mechanically without lava or charring");
        assertEquals(0.0, BlastPhysics.opticalFlashIndex(kinetic, 5.0), 1e-6,
                "Pure kinetic impact must have zero explosive optical flash");
        assertTrue(wf.findFragileBlocks(world).stream().anyMatch(h -> h.pos().equals(new BlockCoord(14, 65, 0))),
                "Kinetic shock-jolt should still shatter nearby glass windows");
    }

    @Test
    void nuclearFireballShinesOverLowForegroundObstacleOntoDistantHouse() {
        // Tall world (y = 60..120) so the ~25-block-tall nuclear fireball dome sits well above a 5-block fence/cottage
        ArrayVoxelWorld world = new ArrayVoxelWorld(-48, 60, -48, 97, 60, 97);
        world.fill(-48, 60, -48, 48, 63, 48, VoxelMaterial.STONE);

        // Low 5-block foreground wall at x = 18 (would completely shadow x = 36 from a ground-level y+5 point!)
        world.fill(18, 64, -12, 18, 68, 12, VoxelMaterial.REINFORCED_CONCRETE);
        // Distant wooden house at x = 36
        world.fill(36, 64, -8, 36, 69, 8, VoxelMaterial.WOOD_PLANKS);

        BlastSpec nuke = BlastSpec.tacticalNuke500t(new Vec3(0.5, 64.5, 0.5), BurstGeometry.SURFACE, 0.60);
        CraterRaytracer.TraceResult trace = CraterRaytracer.trace(world, nuke);

        boolean ignitedDistantHouse = trace.promptThermalIgnitions().stream()
                .anyMatch(ig -> ig.surfaceBlock().x() == 36);
        assertTrue(ignitedDistantHouse,
                "Elevated blinding nuclear fireball must shine over a low 5-block foreground obstacle to ignite distant timber");
    }

    @Test
    void nuclearPromptThermalIgnitionsRadiateRadiallyAcrossAllFourQuadrants() {
        ArrayVoxelWorld world = new ArrayVoxelWorld(-48, 60, -48, 97, 40, 97);
        world.fill(-48, 60, -48, 48, 63, 48, VoxelMaterial.STONE);

        // Dense wooden facades in all four cardinal directions around ground zero
        world.fill(26, 64, -14, 26, 70, 14, VoxelMaterial.WOOD_PLANKS);
        world.fill(-26, 64, -14, -26, 70, 14, VoxelMaterial.WOOD_PLANKS);
        world.fill(-14, 64, 26, 14, 70, 26, VoxelMaterial.WOOD_PLANKS);
        world.fill(-14, 64, -26, 14, 70, -26, VoxelMaterial.WOOD_PLANKS);

        BlastSpec nuke = BlastSpec.tacticalNuke500t(new Vec3(0.5, 64.5, 0.5), BurstGeometry.SURFACE, 0.60);
        CraterRaytracer.TraceResult trace = CraterRaytracer.trace(world, nuke);

        boolean hitEast = trace.promptThermalIgnitions().stream().anyMatch(ig -> ig.surfaceBlock().x() > 20);
        boolean hitWest = trace.promptThermalIgnitions().stream().anyMatch(ig -> ig.surfaceBlock().x() < -20);
        boolean hitSouth = trace.promptThermalIgnitions().stream().anyMatch(ig -> ig.surfaceBlock().z() > 20);
        boolean hitNorth = trace.promptThermalIgnitions().stream().anyMatch(ig -> ig.surfaceBlock().z() < -20);

        assertTrue(hitEast && hitWest && hitSouth && hitNorth,
                "Radial inside-out thermal sweep must ignite exposed wood in all four quadrants (E="
                        + hitEast + ", W=" + hitWest + ", S=" + hitSouth + ", N=" + hitNorth + ")");
    }

    @Test
    void loadedBoundaryFeatherSmoothlySuppressesOuterEdgeDamage() {
        ArrayVoxelWorld base = new ArrayVoxelWorld(-40, 60, -40, 81, 30, 81);
        base.fill(-40, 60, -40, 40, 62, 40, VoxelMaterial.STONE);
        base.fill(-40, 63, -40, 40, 63, 40, VoxelMaterial.DIRT);
        base.fill(28, 64, -8, 28, 69, 8, VoxelMaterial.WOOD_PLANKS);
        base.fill(-28, 64, -8, -28, 69, 8, VoxelMaterial.WOOD_PLANKS);

        // Simulate an unloaded-chunk wall starting at x = 24 on the east side
        com.conasg.overpressure.core.world.VoxelWorldView feathered = new com.conasg.overpressure.core.world.VoxelWorldView() {
            @Override public VoxelMaterial get(int x, int y, int z) { return base.get(x, y, z); }
            @Override public boolean isLoaded(int x, int y, int z) { return base.isLoaded(x, y, z); }
            @Override public int minY() { return base.minY(); }
            @Override public int maxY() { return base.maxY(); }
            @Override public double loadedBoundaryFeather(int x, int z) { return x >= 24 ? 0.0 : 1.0; }
        };

        BlastSpec nuke = BlastSpec.tacticalNuke500t(new Vec3(0.5, 64.5, 0.5), BurstGeometry.SURFACE, 0.60);
        CraterRaytracer.TraceResult trace = CraterRaytracer.trace(feathered, nuke);
        CraterGeologyPlanner.GeologyResult geology = CraterGeologyPlanner.plan(feathered, nuke, trace);

        assertTrue(trace.promptThermalIgnitions().stream().anyMatch(ig -> ig.surfaceBlock().x() == -28),
                "Interior west wood wall must still ignite normally");
        assertTrue(trace.promptThermalIgnitions().stream().noneMatch(ig -> ig.surfaceBlock().x() >= 24),
                "Thermal ignitions must vanish where loadedBoundaryFeather reaches 0");
        assertTrue(geology.surfaceScorches().stream().noneMatch(s -> s.pos().x() >= 24),
                "Surface scorch must vanish where loadedBoundaryFeather reaches 0");
    }

    private static double bandKillFraction(Set<BlockCoord> affected, int y, int rMin, int rMax) {
        int total = 0;
        int hit = 0;
        for (int x = -rMax; x <= rMax; x++) {
            for (int z = -rMax; z <= rMax; z++) {
                double r = Math.hypot(x, z);
                if (r >= rMin && r <= rMax) {
                    total++;
                    if (affected.contains(new BlockCoord(x, y, z))) {
                        hit++;
                    }
                }
            }
        }
        return total == 0 ? 0.0 : (double) hit / total;
    }
}
