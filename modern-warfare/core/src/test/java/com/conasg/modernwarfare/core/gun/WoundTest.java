package com.conasg.modernwarfare.core.gun;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.ragdoll.BodyPart;
import com.conasg.modernwarfare.core.ragdoll.BodyPose;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import java.util.List;
import org.junit.jupiter.api.Test;

class WoundTest {

    private static final double HEALTH = 20;
    private static final List<ShellKind> BULLETS = List.of(ShellKind.RIFLE_ROUND, ShellKind.BULLET, ShellKind.MARKSMAN_ROUND);

    private static double hurts(ShellKind kind, BodyPart part, double stops) {
        return Wound.of(kind, part, stops).hurts();
    }

    @Test
    void withoutArmourTheHeadIsDeadlyAndTheChestNearlySo() {
        for (ShellKind kind : BULLETS) {
            assertTrue(hurts(kind, BodyPart.HEAD, 0) >= HEALTH, kind + " in the head");
            assertTrue(hurts(kind, BodyPart.TORSO, 0) * 2 >= HEALTH, kind + " twice in the chest");
        }
        assertTrue(hurts(ShellKind.MARKSMAN_ROUND, BodyPart.TORSO, 0) >= HEALTH);
    }

    /** What a plate would stop goes right through, but in the open the ordinary round is the better one. */
    @Test
    void piercingRoundsIgnorePlatesButHurtLess() {
        ShellKind piercing = GunKind.MARKSMAN_RIFLE.round(true);
        ShellKind ordinary = GunKind.MARKSMAN_RIFLE.round(false);
        for (double stops : new double[] {0, Wound.OTHER_ARMOUR, Wound.PLATE}) {
            assertEquals(hurts(piercing, BodyPart.TORSO, 0), hurts(piercing, BodyPart.TORSO, stops), 1e-9);
            assertTrue(hurts(piercing, BodyPart.HEAD, stops) >= HEALTH, "no helmet helps");
        }
        assertTrue(hurts(piercing, BodyPart.TORSO, Wound.PLATE) < HEALTH && hurts(piercing, BodyPart.TORSO, Wound.PLATE) * 2 >= HEALTH, "two in the chest");
        for (BodyPart part : BodyPart.values()) {
            assertTrue(hurts(piercing, part, 0) < hurts(ordinary, part, 0), "without armour in the " + part);
        }
        assertEquals(ordinary.speed(), piercing.speed(), "the marks of the scope are the same for both");
        assertTrue(Wound.of(piercing, BodyPart.TORSO, Wound.PLATE).wears() > 0, "it leaves a hole");
        assertEquals(GunKind.ASSAULT_RIFLE.round(), GunKind.ASSAULT_RIFLE.round(true));
    }

    @Test
    void armsAndLegsHurtButNeverKillAtOnce() {
        for (ShellKind kind : BULLETS) {
            for (BodyPart part : List.of(BodyPart.LEFT_ARM, BodyPart.RIGHT_LEG)) {
                assertTrue(hurts(kind, part, 0) > HEALTH * 0.2 && hurts(kind, part, 0) < HEALTH * 0.5, kind + " in the " + part);
            }
        }
    }

    /** Whoever wears a whole plate or helmet lives until it is gone, and not for long after. */
    @Test
    void platesAndHelmetsHoldUntilTheyBreak() {
        for (ShellKind kind : BULLETS) {
            for (BodyPart part : List.of(BodyPart.HEAD, BodyPart.TORSO)) {
                Wound wound = Wound.of(kind, part, Wound.PLATE);
                int holds = (int) Math.ceil(1 / wound.wears());
                assertTrue(holds >= 3 && holds <= 9, kind + " breaks it after " + holds);
                assertTrue(wound.hurts() * holds < HEALTH, kind + " kills through it");
                assertTrue(wound.hurts() * holds + hurts(kind, part, 0) >= HEALTH, kind + " should kill once it is gone");
            }
        }
    }

    @Test
    void nothingWornStopsAnythingLargerThanABullet() {
        for (ShellKind kind : ShellKind.values()) {
            if (!kind.isBullet() && kind.onBodies() > 0) {
                for (BodyPart part : BodyPart.values()) {
                    assertTrue(hurts(kind, part, Wound.PLATE) >= HEALTH * 5, kind + " in the " + part);
                }
            }
        }
    }

    @Test
    void aShotCountsWhereItDoesItsWorst() {
        BodyPose body = BodyPose.standing(Vec3.ZERO, 0); // faces +Z, so its left is +X
        Vec3 ahead = new Vec3(0, 0, -3);
        assertEquals(BodyPart.HEAD, worst(body, new Vec3(0, 1.7, 1.5), ahead));
        assertEquals(BodyPart.TORSO, worst(body, new Vec3(0.1, 1.1, 1.5), ahead));
        assertEquals(BodyPart.LEFT_ARM, worst(body, new Vec3(0.36, 1.1, 1.5), ahead));
        assertEquals(BodyPart.RIGHT_LEG, worst(body, new Vec3(-0.12, 0.3, 1.5), ahead));
        Vec3 across = new Vec3(-3, 0, 0);
        assertEquals(BodyPart.TORSO, worst(body, new Vec3(1.5, 1.1, 0), across), "through the arm into the chest");
        assertEquals(BodyPart.HEAD, worst(body, new Vec3(1.5, 1.7, 0.3), across), "close before the face");
        assertTrue(worst(body, new Vec3(1.5, 0.4, 0.3), across).isLeg());
        BodyPose lies = BodyPose.lying(Vec3.ZERO, 0);
        assertEquals(BodyPart.HEAD, worst(lies, new Vec3(0, 0.2, 2), ahead), "the head is in front");
        assertTrue(worst(lies, new Vec3(0.1, 2, -0.8), new Vec3(0, -3, 0)).isLeg(), "from above on the legs");
    }

    private static BodyPart worst(BodyPose body, Vec3 from, Vec3 way) {
        return body.worst(from, from.add(way));
    }
}
