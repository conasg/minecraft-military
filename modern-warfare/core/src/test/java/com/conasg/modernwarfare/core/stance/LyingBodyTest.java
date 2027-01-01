package com.conasg.modernwarfare.core.stance;

import com.conasg.modernwarfare.core.gun.GunKind;
import com.conasg.modernwarfare.core.gun.Support;
import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LyingBodyTest {

    private static final Vec3 AT = new Vec3(10, 64, 20);

    /** A shot from one side, this far in front of their middle and this high. Looking along +Z, yaw is 0. */
    private static boolean sideShotHits(double ahead, double high) {
        return LyingBody.struck(AT, 0, AT.add(new Vec3(5, high, ahead)), AT.add(new Vec3(-5, high, ahead))) <= 1;
    }

    @Test
    void bulletsMeetTheWholeBody() {
        for (double ahead : new double[] {-0.9, -0.5, 0, 0.4, 0.9}) {
            assertTrue(sideShotHits(ahead, 0.2), "at " + ahead);
        }
        assertFalse(sideShotHits(-1.2, 0.2));
        assertFalse(sideShotHits(1.1, 0.2));
    }

    @Test
    void whatWouldHitSomebodyUprightPassesOver() {
        assertFalse(sideShotHits(0, 0.9));
        assertFalse(sideShotHits(0, 0.5), "only the head is that high");
        assertTrue(sideShotHits(0.7, 0.5));
    }

    @Test
    void turnsWithThem() {
        // Yaw -90 looks along +X
        Vec3 head = AT.add(new Vec3(0.8, 0.3, 0));
        Vec3 feet = AT.add(new Vec3(-0.9, 0.2, 0));
        assertTrue(LyingBody.struck(AT, -90, head.add(new Vec3(0, 3, 0)), head) <= 1);
        assertTrue(LyingBody.struck(AT, -90, feet.add(new Vec3(0, 3, 0)), feet) <= 1);
        assertTrue(LyingBody.isHead(AT, -90, head));
        assertFalse(LyingBody.isHead(AT, -90, feet));
        assertTrue(LyingBody.struck(AT, 90, head.add(new Vec3(0, 3, 0)), AT.add(new Vec3(0.99, 0.5, 0))) > 1, "their feet are there now");
    }

    @Test
    void fromAheadTheyAreASmallTarget() {
        int lying = 0;
        int upright = 0;
        for (double x = -1; x <= 1; x += 0.05) {
            for (double y = 0.02; y < 2; y += 0.05) {
                lying += LyingBody.struck(AT, 0, AT.add(new Vec3(x, y, 50)), AT.add(new Vec3(x, y, -5))) <= 1 ? 1 : 0;
                upright += Math.abs(x) <= 0.3 && y <= 1.8 ? 1 : 0;
            }
        }
        assertTrue(lying < 0.45 * upright, lying + " of " + upright);
        assertTrue(lying > 0);
    }

    @Test
    void lyingSteadiesEveryGun() {
        for (GunKind gun : GunKind.values()) {
            assertTrue(gun.unsteady(Support.LYING) <= gun.unsteady(Support.CROUCHED), gun.name());
            assertTrue(gun.unsteady(Support.LYING) >= gun.unsteady(Support.RESTED), gun.name());
        }
        assertEquals((GunKind.ASSAULT_RIFLE.unsteady(Support.CROUCHED) + GunKind.ASSAULT_RIFLE.unsteady(Support.RESTED)) / 2,
                GunKind.ASSAULT_RIFLE.unsteady(Support.LYING), 1e-9);
    }
}
