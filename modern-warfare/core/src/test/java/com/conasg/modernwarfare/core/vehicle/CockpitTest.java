package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.PanelSpec.Job;
import com.conasg.modernwarfare.core.vehicle.PanelSpec.Reading;
import com.conasg.modernwarfare.core.vehicle.PanelSpec.Telltale;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CockpitTest {

    private static final VehicleSpec TANK = Vehicles.LEOPARD;
    private static final Cockpit COCKPIT = Cockpit.of(TANK).orElseThrow();

    private static final Cockpit TRUCK = Cockpit.of(Vehicles.UTILITY_TRUCK).orElseThrow();
    private static final Cockpit HIMARS = Cockpit.of(Vehicles.HIMARS).orElseThrow();
    private static final Cockpit LARS = Cockpit.of(Vehicles.LARS).orElseThrow();
    private static final Cockpit APACHE = Cockpit.of(Vehicles.APACHE).orElseThrow();
    private static final Cockpit RIB = Cockpit.of(Vehicles.RIB).orElseThrow();
    private static final Cockpit BRADLEY = Cockpit.of(Vehicles.BRADLEY).orElseThrow();
    private static final Cockpit PZH = Cockpit.of(Vehicles.PZH).orElseThrow();
    private static final Cockpit GEPARD = Cockpit.of(Vehicles.GEPARD).orElseThrow();
    private static final Cockpit CHINOOK = Cockpit.of(Vehicles.CHINOOK).orElseThrow();
    private static final Cockpit GRIPEN = Cockpit.of(Vehicles.GRIPEN).orElseThrow();

    private static Optional<Cockpit.Seen> look(int seat, double turn, Vec3 eyes, Vec3 at) {
        return COCKPIT.lookedAt(seat, TANK.swivel(), turn, eyes, at.sub(eyes).normalize());
    }

    @Test
    void everySeatHasAPanelWithAScreenAndSwitches() {
        for (int seat = 0; seat < TANK.seats().size(); seat++) {
            int which = seat;
            assertTrue(COCKPIT.panels().stream().anyMatch(p -> p.seats().contains(which) && !p.screens().isEmpty() && !p.switches().isEmpty()),
                    "seat " + seat);
        }
        assertTrue(Cockpit.of(Vehicles.VBAT).isEmpty());
    }

    @Test
    void everythingFitsOnItsPanelAndNothingOverlaps() {
        for (PanelSpec panel : Stream.of(COCKPIT, TRUCK, HIMARS, LARS, APACHE, CHINOOK, GRIPEN, RIB, BRADLEY, PZH, GEPARD).flatMap(c -> c.panels().stream()).toList()) {
            panel.switches().forEach(s -> assertTrue(Math.abs(s.x()) < panel.width() / 2 - 0.02 && Math.abs(s.y()) < panel.height() / 2 - 0.02, panel.id() + s));
            panel.screens().forEach(s -> assertTrue(Math.abs(s.x()) + s.width() / 2 < panel.width() / 2 && Math.abs(s.y()) + s.height() / 2 < panel.height() / 2, panel.id() + s));
            panel.dials().forEach(d -> assertTrue(Math.abs(d.x()) + d.radius() < panel.width() / 2 && Math.abs(d.y()) + d.radius() < panel.height() / 2, panel.id() + d));
            for (PanelSpec.Switch a : panel.switches()) {
                for (PanelSpec.Switch b : panel.switches()) {
                    assertTrue(a == b || Math.hypot(a.x() - b.x(), a.y() - b.y()) > 0.06, panel.id() + a + b);
                }
            }
        }
    }

    /** From every seat, with the turret any way round, each switch can be looked at and is within reach. */
    @Test
    void everySwitchCanBeWorkedFromItsSeat() {
        for (PanelSpec panel : COCKPIT.panels()) {
            for (int seat : panel.seats()) {
                Vec3 eyes = TANK.seats().get(seat).eyes();
                for (PanelSpec.Switch each : panel.switches()) {
                    Vec3 at = panel.place(each.x(), each.y());
                    assertTrue(at.sub(eyes).dot(panel.facing()) < 0, "it faces them: " + panel.id());
                    for (double turn : new double[] {0, 75, -160}) {
                        double by = panel.onTurret() ? turn : 0;
                        TurretSpec turret = TANK.turret().orElseThrow();
                        Cockpit.Seen seen = look(seat, turn, turret.swing(eyes, by), turret.swing(at, by)).orElseThrow(() -> new AssertionError(panel.id() + each));
                        assertEquals(each, seen.which());
                    }
                }
            }
        }
    }

    /** Everybody in a lorry's cab has something to read and something to work, and does not touch it by looking at the road. */
    @Test
    void cabsWork() {
        cabWorks(Vehicles.UTILITY_TRUCK, TRUCK, 2);
        cabWorks(Vehicles.HIMARS, HIMARS, 3);
        cabWorks(Vehicles.LARS, LARS, 3);
        cabWorks(Vehicles.APACHE, APACHE, 2);
        cabWorks(Vehicles.CHINOOK, CHINOOK, 2);
        cabWorks(Vehicles.GRIPEN, GRIPEN, 1);
        cabWorks(Vehicles.RIB, RIB, 1);
        cabWorks(Vehicles.BRADLEY, BRADLEY, 9);
        cabWorks(Vehicles.PZH, PZH, 5);
        cabWorks(Vehicles.GEPARD, GEPARD, 3);
    }

    private static void cabWorks(VehicleSpec truck, Cockpit cab, int seats) {
        for (int seat = 0; seat < seats; seat++) {
            int which = seat;
            assertTrue(cab.panels().stream().anyMatch(p -> p.seats().contains(which) && !(p.screens().isEmpty() && p.dials().isEmpty())), "seat " + seat);
            Vec3 eyes = truck.seats().get(seat).eyes();
            assertTrue(cab.lookedAt(seat, truck.swivel(), 0, eyes, new Vec3(0, 0, 1)).isEmpty());
            int switches = 0;
            for (PanelSpec panel : cab.panels().stream().filter(p -> p.seats().contains(which)).toList()) {
                for (PanelSpec.Switch each : panel.switches()) {
                    Vec3 toward = panel.place(each.x(), each.y()).sub(eyes);
                    assertTrue(toward.dot(panel.facing()) < 0, "it faces them: " + panel.id());
                    assertEquals(each, cab.lookedAt(seat, truck.swivel(), 0, eyes, toward.normalize()).orElseThrow().which());
                    switches++;
                }
            }
            assertTrue(switches > 0, "seat " + seat);
        }
    }

    /** The LARS's gunner turns with the launcher, and so must their panel. */
    @Test
    void theGunnersPanelTurnsWithTheTurntable() {
        LauncherSpec launcher = Vehicles.LARS.launcher().orElseThrow();
        PanelSpec panel = LARS.panels().stream().filter(PanelSpec::onTurret).findFirst().orElseThrow();
        Vec3 sitting = Vehicles.LARS.seats().get(launcher.gunner()).eyes();
        for (double turn : new double[] {0, 75, -160}) {
            Vec3 eyes = launcher.swing(sitting, turn);
            for (PanelSpec.Switch each : panel.switches()) {
                Vec3 at = launcher.swing(panel.place(each.x(), each.y()), turn);
                assertEquals(each, LARS.lookedAt(launcher.gunner(), Vehicles.LARS.swivel(), turn, eyes, at.sub(eyes).normalize()).orElseThrow().which());
            }
        }
    }

    @Test
    void theLorrysGaugesTellTheTruth() {
        Instruments off = new Instruments(0, 20, 0.2, 1, false, 1, 1, true, 0, false, 0, false, true);
        Instruments on = new Instruments(0, 20, 0.2, 1, true, 1, 1, true, 0, false, 0, false, false);
        Instruments hit = new Instruments(0, 20, 0.2, 1, true, 1, 0.2, true, 0, false, 0, false, false);
        assertTrue(off.isLit(Telltale.BRAKES) && !on.isLit(Telltale.BRAKES));
        assertTrue(on.read(Reading.OIL) > off.read(Reading.OIL) && on.read(Reading.OIL) > hit.read(Reading.OIL));
        assertTrue(on.read(Reading.VOLTS) > off.read(Reading.VOLTS));
        Instruments flat = new Instruments(0, 20, 0.2, 1, true, 1, 1, false, 0, false, 0, false, false);
        assertTrue(on.read(Reading.AIR) > off.read(Reading.AIR) && off.read(Reading.AIR) > flat.read(Reading.AIR));
        assertTrue(hit.read(Reading.TEMP) > on.read(Reading.TEMP), "a damaged engine runs hot");
    }

    @Test
    void lookingOutOfTheWindowTouchesNothing() {
        for (int seat = 0; seat < TANK.seats().size(); seat++) {
            Vec3 eyes = TANK.seats().get(seat).eyes();
            assertTrue(look(seat, 0, eyes, eyes.add(0, 0, 5)).isEmpty(), "seat " + seat);
        }
        Vec3 lamps = COCKPIT.panels().getFirst().place(0.29, 0.01);
        assertEquals(Job.HEADLIGHTS, look(0, 0, TANK.seats().getFirst().eyes(), lamps).orElseThrow().which().job());
        assertTrue(look(1, 0, TANK.seats().getFirst().eyes(), lamps).isEmpty(), "not somebody else's");
    }

    @Test
    void instrumentsTellTheTruth() {
        Instruments well = new Instruments(10, 20, 0.6, 3, true, 0.8, 1, true, 0, true, 16, false, false);
        assertEquals(0.5, well.read(Reading.SPEED), 1e-9);
        assertEquals("D3", well.gearName());
        assertFalse(well.isLit(Telltale.FUEL) || well.isLit(Telltale.ENGINE) || well.isLit(Telltale.TRACKS) || well.isLit(Telltale.TURRET));
        assertTrue(well.isLit(Telltale.LOADED) && well.isLit(Telltale.SMOKE));
        Instruments ill = new Instruments(-2, 20, 0.6, 1, true, 0.1, 0.3, false, -170, false, 0, true, false);
        assertEquals("R", ill.gearName());
        assertTrue(ill.isLit(Telltale.FUEL) && ill.isLit(Telltale.ENGINE) && ill.isLit(Telltale.TRACKS) && ill.isLit(Telltale.TURRET) && ill.isLit(Telltale.HEADLIGHTS));
        assertFalse(ill.isLit(Telltale.LOADED) || ill.isLit(Telltale.SMOKE));
        Instruments off = new Instruments(0, 20, 0.2, 1, false, 0, 1, true, 0, false, 0, false, false);
        assertEquals("N", off.gearName());
        assertEquals(0, off.read(Reading.REVS), 1e-9);
    }
}
