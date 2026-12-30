package com.conasg.overpressure.core;

import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.sim.IncendiaryPlanner;
import com.conasg.overpressure.core.sim.ThermitePiece;
import com.conasg.overpressure.core.spec.BlastSpec;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ThermiteTest {

    private static final double MORTAR = 2.0;
    private static final double HOWITZER = 30.0;

    /** Flat ground at 64, with a wall across it at x = 5 if wanted. */
    private static final class Field implements ThermitePiece.Surroundings {
        private double ground = 64;
        private boolean wall;

        @Override
        public Optional<ThermitePiece.Hit> hit(Vec3 from, Vec3 to) {
            if (wall && from.x() < 5 && to.x() >= 5) {
                return Optional.of(new ThermitePiece.Hit(new Vec3(5, from.y(), from.z()), false));
            }
            return to.y() > ground ? Optional.empty() : Optional.of(new ThermitePiece.Hit(new Vec3(to.x(), ground, to.z()), true));
        }
    }

    private static List<ThermitePiece> burst(double megajoules, double height) {
        List<ThermitePiece> pieces = new ArrayList<>();
        IncendiaryPlanner.planThermite(BlastSpec.thermite(new Vec3(0, 64.1 + height, 0), height, megajoules, BlastSpec.DEFAULT_WORLD_SCALE))
                .forEach(plan -> pieces.add(new ThermitePiece(plan)));
        return pieces;
    }

    private static double[] reach(double megajoules) {
        Field field = new Field();
        double highest = 0;
        double furthest = 0;
        List<ThermitePiece> pieces = burst(megajoules, 0);
        for (int tick = 0; tick < 120; tick++) {
            for (ThermitePiece piece : pieces) {
                piece.tick(field);
                highest = Math.max(highest, piece.at().y() - 64);
                furthest = Math.max(furthest, Math.hypot(piece.at().x(), piece.at().z()));
            }
        }
        assertTrue(pieces.stream().allMatch(ThermitePiece::isLying), "all of it is down after six seconds");
        return new double[] {pieces.size(), highest, furthest};
    }

    @Test
    void aShellThrowsItsPiecesOutInArcs() {
        double[] mortar = reach(MORTAR);
        double[] howitzer = reach(HOWITZER);
        assertTrue(mortar[2] > 7 && mortar[2] < 16, "mortar reaches " + mortar[2]);
        assertTrue(howitzer[2] > 15 && howitzer[2] < 28, "howitzer reaches " + howitzer[2]);
        assertTrue(mortar[1] > 3 && howitzer[1] > 8, "up to " + mortar[1] + " and " + howitzer[1]);
        assertTrue(howitzer[0] > 1.5 * mortar[0], "pieces " + mortar[0] + " and " + howitzer[0]);
    }

    @Test
    void itBurnsForAWhileWhereItLies() {
        Field field = new Field();
        List<ThermitePiece> pieces = burst(HOWITZER, 0);
        for (int tick = 0; tick < 300; tick++) {
            pieces.forEach(piece -> piece.tick(field));
        }
        assertTrue(pieces.stream().allMatch(ThermitePiece::isBurning), "after 15 seconds all of it still burns");
        for (int tick = 0; tick < 700; tick++) {
            pieces.forEach(piece -> piece.tick(field));
        }
        assertTrue(pieces.stream().allMatch(ThermitePiece::isOut), "after 50 it has burnt away");
    }

    @Test
    void aWallStopsItAndWithoutGroundItFallsOn() {
        Field field = new Field();
        field.wall = true;
        List<ThermitePiece> pieces = burst(HOWITZER, 0);
        for (int tick = 0; tick < 160; tick++) {
            pieces.forEach(piece -> piece.tick(field));
        }
        assertTrue(pieces.stream().allMatch(piece -> piece.at().x() < 5), "nothing goes through a wall");
        field.ground = 60;
        for (int tick = 0; tick < 60; tick++) {
            pieces.forEach(piece -> piece.tick(field));
        }
        assertTrue(pieces.stream().allMatch(piece -> piece.isLying() && piece.at().y() < 60.1), "it lies on what is left of the ground");
    }

    @Test
    void aHighBurstRainsDownOverTheTarget() {
        for (double[] shell : new double[][] {{MORTAR, 24, 9, 24}, {HOWITZER, 42, 18, 40}}) {
            Field field = new Field();
            List<ThermitePiece> pieces = burst(shell[0], shell[1]);
            assertTrue(pieces.size() > 50, "lots of them, not " + pieces.size());
            int seconds = 0;
            while (pieces.stream().filter(piece -> piece.isLying() || piece.isOut()).count() < pieces.size() * 0.9) {
                for (int tick = 0; tick < 20; tick++) {
                    pieces.forEach(piece -> piece.tick(field));
                }
                seconds++;
            }
            assertTrue(seconds >= 5 && seconds <= 15, "down after " + seconds);
            assertTrue(pieces.stream().filter(ThermitePiece::isLying).count() > pieces.size() * 0.6, "most of them get there");
            double furthest = pieces.stream().mapToDouble(piece -> Math.hypot(piece.at().x(), piece.at().z())).max().orElse(0);
            assertTrue(furthest > shell[2] && furthest < shell[3], "over " + furthest);
        }
    }

    @Test
    void itFallsAsPlanned() {
        List<ThermitePiece> pieces = burst(150, 26);
        Field field = new Field();
        for (int tick = 0; tick < 60; tick++) {
            pieces.forEach(piece -> piece.tick(field));
        }
        assertTrue(pieces.stream().noneMatch(ThermitePiece::isLying), "after three seconds it is all still in the air");
        var plan = IncendiaryPlanner.planThermite(BlastSpec.thermite(new Vec3(0, 90.1, 0), 26, 150, BlastSpec.DEFAULT_WORLD_SCALE)).getFirst();
        ThermitePiece piece = new ThermitePiece(plan);
        for (int tick = 0; tick < 40; tick++) {
            piece.tick(field);
        }
        assertEquals(0, piece.at().distanceTo(plan.positionAt(2.0)), 1e-6, "stepping and working it out at once agree");
    }
}
