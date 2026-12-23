package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BuildZoneTest {

    private static final VehicleSpec TRUCK = Vehicles.UTILITY_TRUCK;

    @Test
    void cornersWorkInAnyOrder() {
        BuildZone zone = BuildZone.between(-3, 63, 10, -7, 64, 2);
        assertEquals(zone, BuildZone.between(-7, 64, 2, -3, 63, 10));
        assertEquals(5, zone.width());
        assertEquals(9, zone.length());
        assertEquals(65, zone.floor(), "on top of the higher corner");
        assertEquals(new Vec3(-4.5, 65, 6.5), zone.middle());
    }

    @Test
    void aVehicleHasToFitTheWayItFaces() {
        BuildZone lane = BuildZone.between(0, 0, 0, 2, 0, 5);
        assertTrue(lane.fits(TRUCK, 0) && lane.fits(TRUCK, 2), "three by six is enough, end on");
        assertFalse(lane.fits(TRUCK, 1) || lane.fits(TRUCK, 3), "but not sideways");
        assertFalse(BuildZone.between(0, 0, 0, 1, 0, 9).fits(TRUCK, 0));
    }

    @Test
    void spaceAndFootingTurnWithTheVehicle() {
        BuildZone zone = BuildZone.between(0, 0, 0, 9, 0, 9);
        for (int turns = 0; turns < 4; turns++) {
            Box space = zone.space(TRUCK, turns);
            boolean along = turns % 2 == 0;
            assertEquals(along, space.maxZ() - space.minZ() > space.maxX() - space.minX());
            assertTrue(space.minY() > zone.floor(), "bumps are allowed");
            for (int wheel = 0; wheel < 4; wheel++) {
                Vec3 foot = zone.footing(TRUCK, turns, wheel).middle();
                assertTrue(foot.x() > space.minX() && foot.x() < space.maxX() && foot.z() > space.minZ()
                        && foot.z() < space.maxZ());
            }
        }
    }

    @Test
    void zonesAreNeitherHugeNorFarAway() {
        Vec3 controller = new Vec3(0, 0, 0);
        assertTrue(BuildZone.between(5, 0, 5, 20, 0, 20).isUsableFrom(controller));
        assertFalse(BuildZone.between(60, 0, 0, 70, 0, 8).isUsableFrom(controller));
        assertFalse(BuildZone.between(-20, 0, 0, 20, 0, 8).isUsableFrom(controller));
    }

    @Test
    void aJobRunsOnceAndCannotBeSwappedHalfway() {
        Blueprint truck = Blueprint.ALL.getFirst();
        BuildJob job = new BuildJob(truck);
        assertFalse(job.work(), "nothing was started");
        job.start();
        for (int i = 1; i < truck.ticks(); i++) {
            assertFalse(job.work());
        }
        assertFalse(job.choose(truck));
        assertEquals(1, job.secondsLeft());
        BuildJob loaded = new BuildJob(truck);
        loaded.restore(truck, true, job.done());
        assertTrue(job.work() && loaded.work(), "a save picks up where it was");
        job.stop();
        assertFalse(job.isRunning() || job.isFinished());
    }

    @Test
    void aWreckIsWorthMuchLessThanTheVehicle() {
        int steel = Blueprint.ALL.getFirst().materials().stream()
                .filter(m -> m.item().contains("steel")).mapToInt(Blueprint.Material::count).sum();
        assertTrue(steel >= 10 * 4, "a wreck gives 4 steel");
    }

    @Test
    void itFacesTheWayAskedUnlessItOnlyFitsTheOther() {
        BuildZone lane = BuildZone.between(0, 0, 0, 3, 0, 8);
        assertEquals(2, lane.turnsToFit(TRUCK, 2));
        assertEquals(2, lane.turnsToFit(TRUCK, 1));
        assertEquals(0, lane.turnsToFit(TRUCK, 3));
        assertEquals(3, BuildZone.between(0, 0, 0, 1, 0, 1).turnsToFit(TRUCK, 3), "too small either way");
    }

    @Test
    void onlyBoatsAreBuiltOnWater() {
        for (Blueprint.Kind kind : Blueprint.Kind.values()) {
            Blueprint b = new Blueprint(TRUCK, kind, java.util.List.of(), 1, 1);
            assertEquals(kind == Blueprint.Kind.SEA, b.suits(true));
            assertEquals(kind != Blueprint.Kind.SEA, b.suits(false));
        }
    }
}
