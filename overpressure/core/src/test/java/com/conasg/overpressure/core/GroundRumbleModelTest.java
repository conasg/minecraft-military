package com.conasg.overpressure.core;

import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.physics.GroundRumbleModel;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GroundRumbleModelTest {

    private static final Vec3 O = new Vec3(0, 64, 0);
    private static final BlastSpec NUKE =
            BlastSpec.tacticalNuke500t(O, BurstGeometry.SURFACE, BlastSpec.DEFAULT_WORLD_SCALE);

    @Test
    void nukeShakesAShelterHardAndSoftensWithDistance() {
        double near = GroundRumbleModel.strength(NUKE, 80, 1.0);
        double far = GroundRumbleModel.strength(NUKE, 400, 1.0);
        assertTrue(near > 0.9, "near " + near);
        assertTrue(far > 0.1 && far < near * 0.5, "far " + far);
        assertEquals(0.0, GroundRumbleModel.strength(NUKE, 80, 0.0));
    }

    @Test
    void smallDroneIsNotAnEarthquake() {
        BlastSpec drone = BlastSpec.strikeDrone(O, BlastSpec.DEFAULT_WORLD_SCALE);
        assertTrue(GroundRumbleModel.strength(drone, 80, 1.0) < 0.15);
        assertTrue(GroundRumbleModel.durationSeconds(drone) < GroundRumbleModel.durationSeconds(NUKE));
    }

    @Test
    void groundShakesBeforeTheAirBlastArrives() {
        assertTrue(GroundRumbleModel.arrivalSeconds(200) < BlastPhysics.shockwaveArrivalSeconds(NUKE, 200));
    }
}
