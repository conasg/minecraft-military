package com.conasg.overpressure.core;

import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.physics.BlastRadii;
import com.conasg.overpressure.core.physics.BlastWindField;
import com.conasg.overpressure.core.spec.BlastProfile;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlastWindFieldTest {

    private static final Vec3 O = new Vec3(0, 64, 0);

    private static BlastWindField field(BlastSpec spec) {
        BlastRadii r = BlastPhysics.characteristicRadii(spec);
        return BlastWindField.of(spec, r);
    }

    @Test
    void smallNonExplosiveAndUndergroundBlastsDoNotActivateWind() {
        assertFalse(field(BlastSpec.strikeDrone(O, BlastSpec.DEFAULT_WORLD_SCALE)).active());
        assertFalse(field(BlastSpec.clusterBomblet(O, BlastSpec.DEFAULT_WORLD_SCALE)).active());
        assertFalse(field(BlastSpec.toxicGas(O, 5000, BlastSpec.DEFAULT_WORLD_SCALE)).active());
        assertFalse(field(BlastSpec.napalm(O, 5000, BlastSpec.DEFAULT_WORLD_SCALE)).active());
        assertFalse(field(BlastSpec.tacticalNuke500t(O, BurstGeometry.subsurface(10), BlastSpec.DEFAULT_WORLD_SCALE)).active());
        assertFalse(field(BlastSpec.tacticalNuke500t(O, BurstGeometry.airburst(90), BlastSpec.DEFAULT_WORLD_SCALE)).active());
    }

    @Test
    void nukeHasSpeedOfSoundCausalityOutwardThenInwardReversalAndStemUpdraft() {
        BlastSpec nuke = BlastSpec.tacticalNuke500t(O, BurstGeometry.SURFACE, BlastSpec.DEFAULT_WORLD_SCALE);
        BlastWindField wind = field(nuke);
        assertTrue(wind.active());

        Vec3 samplePos = new Vec3(40, 65, 0); // 40 blocks east (+X)
        double arrival = BlastPhysics.shockwaveArrivalSeconds(nuke, 40.0);

        // 1. Before shock arrival: zero wind (causality)
        assertEquals(Vec3.ZERO, wind.velocityDelta(samplePos, arrival * 0.5, 1.0, 1.0, BlastWindField.EntityClass.ITEM_OR_PROJECTILE));

        // 2. Positive phase on items/vehicles: outward (+X)
        Vec3 posItem = wind.velocityDelta(samplePos, arrival + 0.1, 1.0, 1.0, BlastWindField.EntityClass.ITEM_OR_PROJECTILE);
        assertTrue(posItem.x() > 0.01, "items blow outward during positive phase, got " + posItem);

        // 2b. Players do NOT get double-pushed outward (Stage 2 already delivers knockback)
        Vec3 posPlayer = wind.velocityDelta(samplePos, arrival + 0.1, 1.0, 1.0, BlastWindField.EntityClass.PLAYER);
        assertEquals(0.0, posPlayer.x(), 1e-6);

        // 3. Negative phase + afterwind: pulls inward (-X) toward ground zero
        Vec3 negItem = wind.velocityDelta(samplePos, arrival + 2.2, 1.0, 1.0, BlastWindField.EntityClass.ITEM_OR_PROJECTILE);
        assertTrue(negItem.x() < -0.005, "items pull back inward during negative phase/afterwind, got " + negItem);

        Vec3 negPlayer = wind.velocityDelta(samplePos, arrival + 1.2, 1.0, 1.0, BlastWindField.EntityClass.PLAYER);
        assertTrue(negPlayer.x() < -0.020, "players feel a visible inward pull during negative phase, got " + negPlayer);
        assertEquals(0.0, negPlayer.y(), 1e-9, "players are never lifted off the ground");
        assertTrue(Math.abs(negPlayer.x()) <= 0.0681, "player wind stays bounded and outwalkable");

        // 4. Inside the stem throat during afterwind: items lift upward into the column
        Vec3 throatPos = new Vec3(4, 67, 0);
        Vec3 throatWind = wind.velocityDelta(throatPos, 4.0, 1.0, 1.0, BlastWindField.EntityClass.ITEM_OR_PROJECTILE);
        assertTrue(throatWind.y() > 0.015, "items inside stem throat lift upward, got " + throatWind);
        assertEquals(0.0, wind.velocityDelta(throatPos, 4.0, 1.0, 1.0, BlastWindField.EntityClass.PLAYER).y(), 1e-9);
    }

    @Test
    void shelterAndExpirySuppressWindCleanly() {
        BlastSpec cruise = BlastSpec.cruiseMissileMedium(O, BlastSpec.DEFAULT_WORLD_SCALE);
        BlastWindField wind = field(cruise);
        assertTrue(wind.active());

        Vec3 pos = new Vec3(15, 65, 0);
        assertEquals(Vec3.ZERO, wind.velocityDelta(pos, 1.5, 1.0, 0.0, BlastWindField.EntityClass.ITEM_OR_PROJECTILE),
                "fully sheltered bunker receives zero wind");
        assertEquals(Vec3.ZERO, wind.velocityDelta(pos, wind.durationSeconds() + 0.5, 1.0, 1.0, BlastWindField.EntityClass.ITEM_OR_PROJECTILE),
                "expired wind field returns zero");
    }

    @Test
    void capsAreStrictlyEnforcedAcrossAllClasses() {
        BlastSpec nuke = BlastSpec.tacticalNuke500t(O, BurstGeometry.SURFACE, BlastSpec.DEFAULT_WORLD_SCALE);
        BlastWindField wind = field(nuke);
        double[] capsH = {0.068, 0.065, 0.075, 0.095, 0.115};
        double[] capsY = {0.0, 0.018, 0.015, 0.068, 0.090};
        BlastWindField.EntityClass[] classes = BlastWindField.EntityClass.values();

        for (int ci = 0; ci < classes.length; ci++) {
            for (double r = 1.0; r <= 80.0; r += 7.0) {
                for (double t = 0.05; t <= wind.durationSeconds(); t += 0.35) {
                    Vec3 v = wind.velocityDelta(new Vec3(r, 66, 0), t, 1.0, 1.0, classes[ci]);
                    assertTrue(Math.hypot(v.x(), v.z()) <= capsH[ci] + 1e-9, classes[ci] + " horiz cap exceeded: " + v);
                    assertTrue(v.y() >= -1e-9 && v.y() <= capsY[ci] + 1e-9, classes[ci] + " up cap exceeded: " + v);
                }
            }
        }
    }
}
