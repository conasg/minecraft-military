package com.conasg.overpressure.core;

import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.physics.TraumaModel;
import com.conasg.overpressure.core.spec.BlastProfile;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Deadly close by, painful farther off, and harmless to whoever threw it as far as they could. */
class HandGrenadeTest {

    private static final BlastSpec GRENADE = BlastSpec.builder(new Vec3(0, 0, 0)).tntEquivalentKg(0.20)
            .burstGeometry(BurstGeometry.SURFACE).profile(BlastProfile.HAND_GRENADE).worldScale(BlastSpec.DEFAULT_WORLD_SCALE).build();

    /** Damage from splinters alone. 20 kills. */
    private static double at(double blocks, double seen) {
        return TraumaModel.evaluateShockwave(GRENADE, new Vec3(blocks, 1, 0), 0, 0, seen).fragDamageHp();
    }

    @Test
    void splintersKillCloseByAndWoundFartherOff() {
        assertTrue(at(3.5, 1) >= 20, "at 3.5 blocks: " + at(3.5, 1));
        assertTrue(at(6, 1) > 4 && at(6, 1) < 16, "at 6 blocks: " + at(6, 1));
        assertTrue(at(9, 1) > 1, "at 9 blocks: " + at(9, 1));
        assertEquals(0, at(18, 1), 1e-9);
        assertEquals(0, at(3.5, 0), 1e-9, "a wall stops them");
    }

    /** An overhead burst kills with splinters over a wide area, and only whoever it can see. */
    @Test
    void shrapnelReachesFurtherThanItsBlast() {
        BlastSpec burst = BlastSpec.builder(new Vec3(0, 10, 0)).energyMJ(1100).burstGeometry(BurstGeometry.airburst(10))
                .profile(BlastProfile.FRAGMENTATION).worldScale(BlastSpec.DEFAULT_WORLD_SCALE).build();
        Vec3 near = new Vec3(10, 1, 0);
        assertTrue(TraumaModel.evaluateShockwave(burst, near, 0, 0, 1).fragDamageHp() >= 20);
        assertEquals(0, TraumaModel.evaluateShockwave(burst, near, 0, 0, 0).fragDamageHp(), 1e-9);
        assertTrue(TraumaModel.evaluateShockwave(burst, new Vec3(45, 1, 0), 0, 0, 1).fragDamageHp() < 6);
    }

    @Test
    void theBlastItselfIsSmall() {
        assertTrue(BlastPhysics.fireballRadiusBlocks(GRENADE) < 1);
    }

    @Test
    void lyingDownHelpsAgainstSplintersFromTheGroundOnly() {
        Vec3 body = new Vec3(0, 0.3, 0);
        assertTrue(TraumaModel.reachesLying(new Vec3(6, 0.1, 0), body) < 0.4);
        assertTrue(TraumaModel.reachesLying(new Vec3(1, 12, 0), body) > 0.95);
        assertEquals(1, TraumaModel.reachesLying(body, body), 1e-9);
        assertTrue(at(6, TraumaModel.reachesLying(new Vec3(6, 0.1, 0), body)) < 0.6 * at(6, 1));
    }
}
