package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GunLeadTest {

    private static final double TICK = 0.05;

    /** Flies a shell the way the game does. @return how near it comes to the target */
    private static double misses(Vec3 muzzle, Vec3 way, Vec3 carried, Vec3 target, Vec3 moving) {
        Vec3 at = muzzle;
        Vec3 velocity = way.scale(ShellKind.FIGHTER_GUN.speed()).add(carried);
        double nearest = Double.POSITIVE_INFINITY;
        for (int tick = 0; tick < 30; tick++) {
            for (int part = 0; part < 100; part++) {
                Vec3 shell = at.add(velocity.scale(TICK * part / 100));
                nearest = Math.min(nearest, shell.sub(target.add(moving.scale(TICK * (tick + part / 100.0)))).length());
            }
            at = at.add(velocity.scale(TICK));
            velocity = velocity.add(0, -ShellKind.GRAVITY * TICK, 0);
        }
        return nearest;
    }

    @Test
    void aShellMeetsAPlaneThatCrosses() {
        Vec3 muzzle = new Vec3(0, 200, 0);
        Vec3 carried = new Vec3(0, 0, 70);
        Vec3 target = new Vec3(20, 210, 200);
        Vec3 moving = new Vec3(70, 5, 10);
        GunLead.Aim aim = GunLead.at(ShellKind.FIGHTER_GUN, muzzle, carried, target, moving);
        assertEquals(0, misses(muzzle, aim.way(), carried, target, moving), 0.4);
        assertTrue(misses(muzzle, target.sub(muzzle).normalize(), carried, target, moving) > 15, "straight at it is far behind");
    }

    @Test
    void theMarkShowsWhereTheShellsGo() {
        Vec3 muzzle = new Vec3(0, 100, 0);
        Vec3 carried = new Vec3(0, -30, 60);
        Vec3 ground = new Vec3(4, 20, 180);
        GunLead.Aim aim = GunLead.at(ShellKind.FIGHTER_GUN, muzzle, carried, ground, Vec3.ZERO);
        Vec3 lands = GunLead.lands(ShellKind.FIGHTER_GUN, muzzle, aim.way(), carried, ground.sub(muzzle).length());
        assertTrue(lands.sub(ground).length() < 1, "off by " + lands.sub(ground).length());
    }

    @Test
    void theGripensGunIsFixedAndTheApachesTurns() {
        ArmsSpec gripen = Vehicles.GRIPEN.arms().orElseThrow();
        ArmsSpec apache = Vehicles.APACHE.arms().orElseThrow();
        assertTrue(gripen.gun().orElseThrow().isFixed() && !apache.gun().orElseThrow().isFixed());
        assertEquals(ShellKind.FIGHTER_GUN, gripen.gunKind());
        assertEquals(ShellKind.CHAIN_GUN, apache.gunKind());
        AirArms arms = new AirArms(gripen);
        arms.setRounds(ShellKind.FIGHTER_GUN, 1000);
        int fired = 0;
        for (int tick = 0; tick < 200; tick++) {
            arms.tick();
            fired += arms.fire(ShellKind.FIGHTER_GUN) ? 1 : 0;
        }
        assertEquals(120, fired, "six seconds of fire, and then it is empty");
    }
}
