package com.conasg.modernwarfare.core.warhead;

import com.conasg.modernwarfare.core.charge.ChargeKind;
import com.conasg.modernwarfare.core.charge.Tread;
import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.FireMission;
import com.conasg.modernwarfare.core.vehicle.GunMission;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Lets shells fall on a road and drives over it. */
class MineWarheadTest {

    private static final MineWarhead SHELL = MineWarhead.HOWITZER;
    private static final int TRIES = 400;
    private static final double STRAYS = Vehicles.PZH.turret().orElseThrow().artillery().orElseThrow().scatterAt(1000);

    private static Vec3 lands(Vec3 from, Vec3 way) {
        Vec3 at = from;
        Vec3 speed = way;
        while (at.y() > 0) {
            speed = speed.add(0, -ClusterPattern.GRAVITY, 0).scale(ClusterPattern.DRAG);
            at = at.add(speed);
        }
        return new Vec3(at.x(), 0, at.z());
    }

    /** The mines of so many shells fired at the same spot from a kilometre away. */
    private static List<Vec3> field(MineWarhead kind, double strays, int shells, Random random) {
        List<Vec3> mines = new ArrayList<>();
        for (int i = 0; i < shells; i++) {
            double off = Math.sqrt(random.nextDouble()) * strays;
            double round = random.nextDouble() * Math.PI * 2;
            Vec3 burst = new Vec3(Math.sin(round) * off, kind.fuzeHeight(), Math.cos(round) * off);
            ClusterPattern.open(Vec3.ZERO, kind.fuzeHeight(), kind.mines(), kind.spread(), random).forEach(way -> mines.add(lands(burst, way)));
        }
        return mines;
    }

    /** How often somebody who drives straight through the middle without looking is stopped. */
    private static double stopped(VehicleSpec spec, MineWarhead kind, double strays, int shells) {
        Random random = new Random(11);
        int hit = 0;
        for (int i = 0; i < TRIES; i++) {
            List<Vec3> mines = field(kind, strays, shells, random);
            boolean caught = false;
            for (double z = -strays - 20; z < strays + 20 && !caught; z += 0.15) {
                VehicleState state = new VehicleState(new Vec3(0, 0, z), Quat.IDENTITY, Vec3.ZERO, Vec3.ZERO, 0, 0);
                for (Vec3 mine : mines) {
                    caught |= Tread.over(spec, state, mine, ChargeKind.SCATTERED_MINE.radius(), 0.05) >= 0;
                }
            }
            hit += caught ? 1 : 0;
        }
        return hit / (double) TRIES;
    }

    /** One shell makes a road dangerous, and three close it. */
    @Test
    void howWellItClosesARoad() {
        double one = stopped(Vehicles.BRADLEY, SHELL, STRAYS, 1);
        double three = stopped(Vehicles.BRADLEY, SHELL, STRAYS, 3);
        assertTrue(one > 0.35 && one < 0.85, "one shell stops " + one);
        assertTrue(three > 0.85, "three stop " + three);
    }

    /** Every rocket on the truck closes a wide stretch of land, and a third of them only makes it dangerous. */
    @Test
    void howWellRocketsCloseWideLand() {
        double all = stopped(Vehicles.BRADLEY, MineWarhead.ROCKET, FireMission.scatterAt(1000), 36);
        double some = stopped(Vehicles.BRADLEY, MineWarhead.ROCKET, FireMission.scatterAt(1000), 12);
        assertTrue(all > 0.9, "all stop " + all);
        assertTrue(some > 0.4 && some < 0.95, "twelve stop " + some);
    }

    @Test
    void theMinesCoverThePatch() {
        Random random = new Random(3);
        for (int i = 0; i < 50; i++) {
            List<Vec3> ways = ClusterPattern.open(Vec3.ZERO, SHELL.fuzeHeight(), SHELL.mines(), SHELL.spread(), random);
            double furthest = ways.stream().mapToDouble(way -> lands(new Vec3(0, SHELL.fuzeHeight(), 0), way).length()).max().orElse(0);
            assertTrue(furthest > 0.6 * SHELL.spread() && furthest < 1.2 * SHELL.spread(), "furthest " + furthest);
        }
    }

    /** It opens as high as the howitzer allows for, so that it can be put over the target like the incendiary shell. */
    @Test
    void itIsFiredOverTheTarget() {
        var gun = Vehicles.PZH.turret().orElseThrow().artillery().orElseThrow();
        Vec3 target = new Vec3(600, 0, 800);
        GunMission.Shot shot = GunMission.shootOver(new Vec3(0, 3, 0), Math.toRadians(45), target, SHELL.fuzeHeight(), gun, new Random(4)).orElseThrow();
        assertTrue(shot.aim().y() == SHELL.fuzeHeight() && shot.aim().horizontalDistance(target) <= gun.scatterAt(1000) + 1);
    }
}
