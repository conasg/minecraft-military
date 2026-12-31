package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Emblems and flags must lie on the real models, so this reads those. */
class MarkingTest {

    private static List<Vec3[]> mesh(String name) throws IOException {
        Path root = Path.of("").toAbsolutePath();
        while (root != null && !Files.exists(root.resolve("settings.gradle.kts"))) {
            root = root.getParent();
        }
        List<Vec3> corners = new ArrayList<>();
        List<Vec3[]> triangles = new ArrayList<>();
        for (String line : Files.readAllLines(root.resolve("modern-warfare/fabric/src/main/resources/assets/modern_warfare/models/entity/" + name + ".obj"))) {
            String[] parts = line.trim().split(" +");
            if (parts[0].equals("v")) {
                corners.add(new Vec3(Double.parseDouble(parts[1]), Double.parseDouble(parts[2]), Double.parseDouble(parts[3])));
            } else if (parts[0].equals("f")) {
                for (int i = 2; i + 1 < parts.length; i++) {
                    triangles.add(new Vec3[] {corners.get(index(parts[1])), corners.get(index(parts[i])), corners.get(index(parts[i + 1]))});
                }
            }
        }
        return triangles;
    }

    private static int index(String corner) {
        return Integer.parseInt(corner.split("/")[0]) - 1;
    }

    private static boolean covers(List<Marking.Corner> piece, double u, double v) {
        boolean left = false;
        boolean right = false;
        for (int i = 0; i < piece.size(); i++) {
            Marking.Corner a = piece.get(i);
            Marking.Corner b = piece.get((i + 1) % piece.size());
            double turn = (b.u() - a.u()) * (v - a.v()) - (b.v() - a.v()) * (u - a.u());
            left |= turn > 1e-9;
            right |= turn < -1e-9;
        }
        return piece.size() > 2 && !(left && right);
    }

    @Test
    void everyMarkingLiesOnItsVehicle() throws IOException {
        for (VehicleSpec vehicle : List.of(Vehicles.LARS, Vehicles.HIMARS, Vehicles.LEOPARD, Vehicles.PZH, Vehicles.GEPARD, Vehicles.APACHE, Vehicles.CHINOOK,
                Vehicles.A400M, Vehicles.GRIPEN, Vehicles.VBAT, Vehicles.TB2)) {
            List<Marking> markings = Marking.of(vehicle.id());
            assertTrue(!markings.isEmpty(), vehicle.id());
            for (Marking marking : markings) {
                List<List<Marking.Corner>> pieces = new ArrayList<>();
                for (Vec3[] t : mesh(marking.mesh())) {
                    pieces.add(marking.cover(t[0], t[1], t[2]));
                }
                int painted = 0;
                for (int i = 0; i < 400; i++) {
                    double u = (i % 20 + 0.5) / 20;
                    double v = (Math.floorDiv(i, 20) + 0.5) / 20;
                    painted += pieces.stream().anyMatch(piece -> covers(piece, u, v)) ? 1 : 0;
                }
                assertTrue(painted > 380, marking + " is only painted on " + painted / 4 + " %");
            }
        }
    }

    @Test
    void whatNobodyMarksStaysPlain() {
        for (VehicleSpec vehicle : List.of(Vehicles.UTILITY_TRUCK, Vehicles.BRADLEY, Vehicles.RIB)) {
            assertEquals(List.of(), Marking.of(vehicle.id()));
        }
    }

    @Test
    void picturesAreNotMirrored() {
        Marking left = Marking.of("leopard").getFirst();
        // Seen from the tank's left, its front is on the left
        Vec3 front = left.at().add(0, 0, 0.1);
        List<Marking.Corner> piece = left.cover(front, front.add(0, 0, -0.05), front.add(0, 0.05, 0));
        assertTrue(!piece.isEmpty() && piece.getFirst().u() < 0.5, piece.toString());
        assertTrue(piece.getLast().v() < 0.5, "up is up");
    }
}
