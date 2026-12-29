package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** The largest vehicle on ground that is nowhere level, as a player would land it. */
class BigGroundTest {

    /** Dunes under all of it, up to four blocks high, as {@code VehicleGround} hands them over. */
    private static Ground dunes() {
        Random random = new Random(5);
        List<Box> boxes = new ArrayList<>();
        for (int x = -21; x < 21; x++) {
            for (int z = -22; z < 22; z++) {
                int top = (int) Math.round(1.5 + 1.5 * Math.sin(x * 0.4) * Math.cos(z * 0.3) + random.nextDouble());
                for (int y = -2; y < top; y++) {
                    boxes.add(new Box(x, y, z, x + 1, y + 1, z + 1));
                }
            }
        }
        boolean[] open = new boolean[boxes.size()];
        for (int i = 0; i < open.length; i++) {
            open[i] = i + 1 == open.length || boxes.get(i + 1).minY() < boxes.get(i).maxY();
        }
        return new Ground(boxes, open, 1, Double.NEGATIVE_INFINITY);
    }

    @Test
    void doesNotHoldUpTheGame() {
        Ground ground = dunes();
        VehicleState landing = new VehicleState(new Vec3(0, 1.0, 0), Quat.IDENTITY, new Vec3(0, -2, 25), Vec3.ZERO, 0, 0);
        VehicleBody body = new VehicleBody(Vehicles.A400M, landing);
        double worst = 0;
        for (int round = 0; round < 6; round++) {
            body.set(landing);
            long start = System.nanoTime();
            for (int i = 0; i < 10; i++) {
                body.tick(DriverInput.flying(0, 0, false, new Vec3(0, 0, 1)), ground);
            }
            worst = (System.nanoTime() - start) / 1e7;
        }
        // About 4 on the machine it was written on, and 80 when every point asked every block
        assertTrue(worst < 25, worst + " ms a tick");
    }
}
