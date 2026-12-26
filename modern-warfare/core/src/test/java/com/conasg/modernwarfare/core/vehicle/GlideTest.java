package com.conasg.modernwarfare.core.vehicle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.conasg.modernwarfare.core.math.Vec3;
import java.util.Random;
import org.junit.jupiter.api.Test;

class GlideTest {

    private static final double SPEED = 200;

    /** A plane in a steady turn. */
    private static VehicleState plane(int tick) {
        double turn = 0.3;
        double angle = turn * tick * 0.05;
        double radius = SPEED / turn;
        return new VehicleState(new Vec3(radius * (1 - Math.cos(angle)), 50, radius * Math.sin(angle)), VehicleState.facing(-Math.toDegrees(angle)),
                new Vec3(SPEED * Math.sin(angle), 0, SPEED * Math.cos(angle)), new Vec3(0, turn, 0), 0, 1);
    }

    /** The worst difference between a tick's movement and what the speed calls for, once it is under way. */
    private static double worst(double late, double hiccups) {
        Random random = new Random(3);
        Glide glide = new Glide();
        VehicleState now = plane(0);
        double[] arrives = new double[2000];
        double last = 0;
        for (int i = 0; i < arrives.length; i++) {
            last = Math.max(last, i + random.nextDouble() * late + (random.nextDouble() < hiccups ? 1.8 : 0));
            arrives[i] = last;
        }
        int next = 1;
        double worst = 0;
        for (int tick = 1; tick < arrives.length - 5; tick++) {
            while (next < arrives.length && arrives[next] <= tick) {
                glide.add(plane(next++));
            }
            VehicleState then = now;
            now = glide.tick(now);
            if (tick > 60) {
                worst = Math.max(worst, Math.abs(now.position().distance(then.position()) / (SPEED * 0.05) - 1));
                assertTrue(now.position().sub(then.position()).dot(now.velocity()) > 0, "never backwards, at " + tick);
                assertTrue(now.position().distance(plane(tick).position()) < SPEED * 0.05 * 4.5, "not far behind, at " + tick);
            }
        }
        return worst;
    }

    @Test
    void movesEvenlyThoughReportsDoNotComeEvenly() {
        assertTrue(worst(0, 0) < 0.01, "" + worst(0, 0));
        assertTrue(worst(0.9, 0) < 0.25, "" + worst(0.9, 0));
        assertTrue(worst(0.9, 0.01) < 0.4, "" + worst(0.9, 0.01));
    }

    @Test
    void carriesOnForAMomentThenWaits() {
        Glide glide = new Glide();
        VehicleState now = plane(0);
        glide.add(plane(1));
        for (int i = 0; i < 40; i++) {
            now = glide.tick(now);
        }
        double gone = now.position().z();
        assertTrue(gone > SPEED * 0.05 && gone < SPEED * 0.05 * 4.5, "" + gone);
        assertTrue(glide.isIdle());
        assertEquals(gone, glide.tick(now).position().z());
    }

    @Test
    void endsExactlyWhereItWasParked() {
        Glide glide = new Glide();
        VehicleState now = plane(0);
        VehicleState parked = VehicleState.parked(new Vec3(3, 50, 20), VehicleState.facing(12));
        glide.add(plane(1));
        glide.add(plane(2));
        glide.add(parked);
        for (int i = 0; i < 20; i++) {
            now = glide.tick(now);
        }
        assertEquals(parked, now);
        assertTrue(glide.isIdle());
    }

    @Test
    void jumpsWhenItHasFallenFarBehind() {
        Glide glide = new Glide();
        VehicleState now = plane(0);
        for (int i = 1; i <= 100; i++) {
            glide.add(plane(i));
        }
        now = glide.tick(now);
        assertTrue(now.position().distance(plane(100).position()) < SPEED * 0.05 * 3);
    }
}
