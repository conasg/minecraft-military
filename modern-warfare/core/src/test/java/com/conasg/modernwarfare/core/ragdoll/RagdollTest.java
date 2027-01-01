package com.conasg.modernwarfare.core.ragdoll;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.Box;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Bodies fall believably, come to rest, and get up from however they lie. */
class RagdollTest {

    private static List<Box> floor() {
        List<Box> all = new ArrayList<>();
        for (int x = -30; x < 30; x++) {
            for (int z = -30; z < 30; z++) {
                all.add(new Box(x, -1, z, x + 1, 0, z + 1));
            }
        }
        return all;
    }

    private static List<Box> near(List<Box> all, Ragdoll doll) {
        Vec3 at = doll.middle();
        return all.stream().filter(b -> b.distance(at) < 4).toList();
    }

    /** How far the parts are from hanging together. */
    private static double torn(BodyPose pose) {
        double worst = 0;
        for (BodyPart part : BodyPart.values()) {
            worst = Math.max(worst, pose.place(BodyPart.TORSO, part.socket()).distance(pose.place(part, part.joint())));
        }
        return worst;
    }

    private static Vec3 throwOf(Random random, double most) {
        return new Vec3(random.nextGaussian(), Math.abs(random.nextGaussian()), random.nextGaussian()).normalize().scale(random.nextDouble() * most);
    }

    @Test
    void everybodyThrownLandsHoldsTogetherAndComesToRest() {
        Random random = new Random(7);
        List<Box> ground = floor();
        for (int i = 0; i < 60; i++) {
            Ragdoll doll = new Ragdoll(BodyPose.standing(Vec3.ZERO, random.nextDouble() * 6), true, i);
            doll.hurl(throwOf(random, 14), random.nextDouble() * 2 - 1);
            int ticks = 0;
            while (doll.calm() < 0.5) {
                doll.tick(new Obstacles(near(ground, doll)));
                BodyPose pose = doll.pose();
                assertTrue(torn(pose) < 0.12, "throw " + i + " tore them by " + torn(pose));
                for (BodyPart part : BodyPart.values()) {
                    assertTrue(pose.at(part).y() > 0.05, "throw " + i + " puts their " + part + " at " + pose.at(part).y());
                }
                assertTrue(++ticks < 160, "throw " + i + " never ends");
            }
        }
    }

    @Test
    void nobodyGoesThroughAWall() {
        List<Box> around = floor();
        for (int x = -6; x < 6; x++) {
            for (int y = 0; y < 8; y++) {
                around.add(new Box(x, y, 3, x + 1, y + 1, 4));
            }
        }
        for (int i = 0; i < 20; i++) {
            Ragdoll doll = new Ragdoll(BodyPose.standing(Vec3.ZERO, i), i % 2 == 0, i);
            doll.hurl(new Vec3(0, 3, 10 + i), 0);
            double hardest = 0;
            for (int t = 0; t < 60; t++) {
                doll.tick(new Obstacles(near(around, doll)));
                hardest = Math.max(hardest, doll.blow());
                assertTrue(doll.middle().z() < 3, "throw " + i + " went through");
            }
            assertTrue(hardest > 6, "and it was felt, not only " + hardest);
        }
    }

    @Test
    void theDeadCrumpleWhereTheyStand() {
        Ragdoll doll = new Ragdoll(BodyPose.standing(Vec3.ZERO, 0), true, 3);
        doll.die();
        List<Box> ground = floor();
        for (int t = 0; t < 60; t++) {
            doll.tick(new Obstacles(near(ground, doll)));
        }
        assertTrue(doll.middle().y() < 0.35, "flat on the ground, not at " + doll.middle().y());
        assertTrue(doll.middle().horizontalLength() < 1.2, "near where they stood");
        assertTrue(doll.calm() > 0.5, "and still");
    }

    @Test
    void aTruckThrowsThemAndMayRollOverThem() {
        List<Box> ground = floor();
        Ragdoll doll = new Ragdoll(BodyPose.standing(Vec3.ZERO, 0), true, 5);
        VehicleState truck = new VehicleState(new Vec3(-6, 0, 0), VehicleState.facing(-90), new Vec3(12, 0, 0), Vec3.ZERO, 0, 0);
        double hit = 0;
        for (int t = 0; t < 60; t++) {
            doll.tick(new Obstacles(near(ground, doll), List.of(new Obstacles.Mover(Vehicles.UTILITY_TRUCK, truck)), Obstacles.DRY));
            truck = new VehicleState(truck.position().add(0.6, 0, 0), truck.rotation(), truck.velocity(), Vec3.ZERO, 0, 0);
            hit = Math.max(hit, doll.runOver());
            assertTrue(doll.middle().y() > 0.05 && doll.velocity().length() < 40, "it does not press them into the ground or shoot them away");
        }
        assertTrue(hit > 8, "it hits them hard, not at " + hit);
        assertTrue(doll.middle().x() > 1, "and takes them along");
    }

    @Test
    void theyFloat() {
        Ragdoll doll = new Ragdoll(BodyPose.standing(new Vec3(0, 3, 0), 0), false, 5);
        for (int t = 0; t < 200; t++) {
            doll.tick(new Obstacles(List.of(), List.of(), 2));
        }
        assertEquals(2, doll.middle().y(), 0.4);
    }

    @Test
    void theyGetUpFromEveryPositionWithoutAJump() {
        Random random = new Random(11);
        List<Box> ground = floor();
        for (int i = 0; i < 60; i++) {
            Ragdoll doll = new Ragdoll(BodyPose.standing(Vec3.ZERO, random.nextDouble() * 6), true, i);
            doll.hurl(throwOf(random, 10), random.nextDouble() * 2 - 1);
            for (int t = 0; t < 160 && doll.calm() < 0.5; t++) {
                doll.tick(new Obstacles(near(ground, doll)));
            }
            GetUp up = new GetUp(doll.pose(), new Obstacles(near(ground, doll)), i % 2 == 0 ? 1 : -1);
            double look = random.nextDouble() * 6;
            BodyPose before = doll.pose();
            while (!up.isDone()) {
                BodyPose now = up.tick(look);
                for (BodyPart part : BodyPart.values()) {
                    Quat d = now.turn(part).times(before.turn(part).inverse());
                    double turned = 2 * Math.acos(Math.min(1, Math.abs(d.w())));
                    assertTrue(now.at(part).distance(before.at(part)) < 0.22, "fall " + i + ": " + part + " jumps " + now.at(part).distance(before.at(part)));
                    assertTrue(turned < 1.1, "fall " + i + ": " + part + " spins " + turned);
                    assertTrue(now.at(part).y() > 0.08, "fall " + i + ": " + part + " in the ground");
                }
                before = now;
            }
            BodyPose stands = BodyPose.standing(up.feet(), look);
            for (BodyPart part : BodyPart.values()) {
                assertTrue(before.at(part).distance(stands.at(part)) < 0.05, "fall " + i + ": " + part + " ends " + before.at(part).distance(stands.at(part)) + " off");
            }
        }
    }

    @Test
    void theHandsThatPushStayWhereTheyAre() {
        Quat prone = Quat.aroundAxis(new Vec3(1, 0, 0), Math.PI / 2);
        BodyPose lies = BodyPose.joined(new Vec3(0, 0.12, 0), prone, Quat.IDENTITY, Quat.IDENTITY, Quat.IDENTITY, Quat.IDENTITY, Quat.IDENTITY);
        GetUp up = new GetUp(lies, new Obstacles(floor()), 1);
        Vec3 palm = new Vec3(0, -BodyPart.RIGHT_ARM.half().y(), 0);
        Vec3 first = null;
        while (!up.isDone()) {
            BodyPose now = up.tick(0);
            double lean = now.turn(BodyPart.TORSO).rotate(Vec3.UP).y();
            if (lean > 0.1 && lean < 0.5) { // from when the chest comes up until the first foot is under them
                Vec3 hand = now.place(BodyPart.RIGHT_ARM, palm);
                first = first == null ? hand : first;
                assertTrue(hand.distance(first) < 0.08, "the hand slid " + hand.distance(first));
            }
        }
        assertTrue(first != null);
    }

    @Test
    void shotsMeetTheBodyWhereItLies() {
        BodyPose pose = BodyPose.standing(Vec3.ZERO, 0);
        assertEquals(BodyPart.HEAD, pose.met(new Vec3(0, 1.65, -3), new Vec3(0, 1.65, 3)));
        assertEquals(BodyPart.LEFT_LEG, pose.met(new Vec3(0.12, 0.3, -3), new Vec3(0.12, 0.3, 3)));
        assertEquals(Double.POSITIVE_INFINITY, pose.struck(new Vec3(0, 2.2, -3), new Vec3(0, 2.2, 3)));
    }
}
