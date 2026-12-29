package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FlakControlTest {

    private static final Vec3 MUZZLE = new Vec3(0, 3, 0);

    @Test
    void manualModeStaysIdle() {
        FlakControl fc = new FlakControl();
        FlakAim.Target drone = new FlakAim.Target(1, new Vec3(0, 40, 150), new Vec3(0, 0, -20));
        FlakControl.Output out = fc.step(true, true, MUZZLE, new Vec3(0, 0.25, 1).normalize(), List.of(drone), List.of(), p -> true, true);
        assertFalse(out.slaved());
        assertFalse(out.fire());
        assertEquals(FlakControl.Status.OFF, fc.status());
    }

    @Test
    void trackModeSlewsLocksAndFiresControlledBurst() {
        FlakControl fc = new FlakControl();
        FlakAim.Target drone = new FlakAim.Target(7, new Vec3(0, 40, 150), new Vec3(0, 0, -20));
        fc.designate(7);
        assertEquals(FlakControl.Mode.TRACK, fc.mode());

        // Looking away -> SLEWING
        FlakControl.Output away = fc.step(true, true, MUZZLE, new Vec3(0, 0, -1), List.of(drone), List.of(), p -> true, false);
        assertTrue(away.slaved());
        assertFalse(away.hardLock());
        assertEquals(FlakControl.Status.SLEWING, fc.status());

        // Slewed onto target -> LOCKING for LOCK_TICKS, then IN_RANGE
        Vec3 aim = away.aimDirection();
        assertNotNull(aim);
        for (int i = 0; i < FlakControl.LOCK_TICKS - 1; i++) {
            FlakControl.Output locking = fc.step(true, true, MUZZLE, aim, List.of(drone), List.of(), p -> true, true);
            assertEquals(FlakControl.Status.LOCKING, fc.status());
            assertFalse(locking.fire(), "must not fire before tracking lock is acquired");
        }
        FlakControl.Output ready = fc.step(true, true, MUZZLE, aim, List.of(drone), List.of(), p -> true, false);
        assertTrue(ready.hardLock());
        assertEquals(FlakControl.Status.IN_RANGE, fc.status());
        assertFalse(ready.fire());

        // Single trigger tap in SHORT burst fires exactly 12 rounds
        int fired = 0;
        for (int i = 0; i < 20; i++) {
            FlakControl.Output shot = fc.step(true, true, MUZZLE, aim, List.of(drone), List.of(), p -> true, i == 0);
            if (shot.fire()) {
                fired++;
            }
        }
        assertEquals(FlakControl.Burst.SHORT.rounds(), fired);
    }

    @Test
    void autoModePrioritizesClosingThreatAndFiresTimedBursts() {
        FlakControl fc = new FlakControl();
        fc.setMode(FlakControl.Mode.AUTO);
        FlakAim.Target receding = new FlakAim.Target(1, new Vec3(0, 40, 120), new Vec3(0, 0, 30));
        FlakAim.Target incoming = new FlakAim.Target(2, new Vec3(0, 40, 200), new Vec3(0, 0, -60));
        List<FlakAim.Target> hostiles = List.of(receding, incoming);

        Vec3 aim = FlakAim.lead(ShellKind.FLAK, MUZZLE, incoming).way();
        for (int i = 0; i < FlakControl.LOCK_TICKS - 1; i++) {
            assertFalse(fc.step(true, true, MUZZLE, aim, hostiles, List.of(), p -> true, false).fire());
        }
        assertEquals(2L, fc.targetId(), "fast-closing threat should take priority over receding target");

        // Fires AUTO_BURST_ROUNDS (starting on the tick lock completes) then pauses for AUTO_PAUSE_TICKS
        int burst = 0;
        for (int i = 0; i < FlakControl.AUTO_BURST_ROUNDS; i++) {
            assertTrue(fc.step(true, true, MUZZLE, aim, hostiles, List.of(), p -> true, false).fire(), "tick " + i);
            burst++;
        }
        assertEquals(FlakControl.Status.IN_RANGE, fc.status());
        assertEquals(FlakControl.AUTO_BURST_ROUNDS, burst);
        for (int i = 0; i < FlakControl.AUTO_PAUSE_TICKS; i++) {
            assertFalse(fc.step(true, true, MUZZLE, aim, hostiles, List.of(), p -> true, false).fire(), "pause tick " + i);
        }
        assertTrue(fc.step(true, true, MUZZLE, aim, hostiles, List.of(), p -> true, false).fire(), "next burst starts after pause");
    }

    @Test
    void iffSafetyAndChaffBreakHoldFire() {
        FlakControl fc = new FlakControl();
        fc.setMode(FlakControl.Mode.AUTO);
        FlakAim.Target hostile = new FlakAim.Target(10, new Vec3(0, 50, 200), Vec3.ZERO);
        FlakAim.Target friend = new FlakAim.Target(11, new Vec3(0, 25, 100), Vec3.ZERO);
        Vec3 aim = FlakAim.lead(ShellKind.FLAK, MUZZLE, hostile).way();

        // In AUTO, a hostile behind a friend is skipped
        FlakControl.Output skipped = fc.step(true, true, MUZZLE, aim, List.of(hostile), List.of(friend), p -> true, false);
        assertFalse(skipped.fire());
        assertEquals(FlakControl.Status.SEARCHING, fc.status());

        // In TRACK, designating a hostile behind a friend yields HOLD_FIRE
        fc.setMode(FlakControl.Mode.TRACK);
        fc.designate(10);
        for (int i = 0; i < FlakControl.LOCK_TICKS; i++) {
            fc.step(true, true, MUZZLE, aim, List.of(hostile), List.of(friend), p -> true, true);
        }
        assertEquals(FlakControl.Status.HOLD_FIRE, fc.status());

        // Clear of friend -> IN_RANGE, then chaff breaks lock
        assertEquals(FlakControl.Status.IN_RANGE,
                fc.step(true, true, MUZZLE, aim, List.of(hostile), List.of(), p -> true, false).slaved() ? fc.status() : null);
        fc.breakLock();
        assertFalse(fc.isLocked());
        FlakControl.Output afterChaff = fc.step(true, true, MUZZLE, aim, List.of(hostile), List.of(), p -> true, true);
        assertFalse(afterChaff.hardLock());
        assertFalse(afterChaff.fire());
        assertEquals(FlakControl.Status.LOCKING, fc.status());
    }

    @Test
    void lockOrCycleCyclesThroughContacts() {
        FlakControl fc = new FlakControl();
        FlakAim.Target a = new FlakAim.Target(1, new Vec3(0, 30, 100), Vec3.ZERO);
        FlakAim.Target b = new FlakAim.Target(2, new Vec3(100, 30, 0), Vec3.ZERO);
        List<FlakAim.Target> all = List.of(a, b);

        assertEquals(1L, fc.lockOrCycle(MUZZLE, new Vec3(0, 0.3, 1).normalize(), all));
        assertEquals(FlakControl.Mode.TRACK, fc.mode());
        assertEquals(2L, fc.lockOrCycle(MUZZLE, new Vec3(0, 0.3, 1).normalize(), all));
        assertEquals(1L, fc.lockOrCycle(MUZZLE, new Vec3(0, 0.3, 1).normalize(), all));
    }

    @Test
    void commanderCanLookAtRadarScreen() {
        Cockpit gepard = Cockpit.of(Vehicles.GEPARD).orElseThrow();
        PanelSpec commander = gepard.panels().stream().filter(p -> p.id().equals("commander")).findFirst().orElseThrow();
        PanelSpec.Screen radar = commander.screens().getFirst();
        Vec3 eyes = Vehicles.GEPARD.seats().get(2).eyes();
        Vec3 toward = commander.place(radar.x(), radar.y()).sub(eyes).normalize();
        Cockpit.SeenScreen seen = gepard.lookedAtScreen(2, Vehicles.GEPARD.swivel(), 0, eyes, toward).orElseThrow();
        assertEquals(PanelSpec.View.RADAR, seen.which().view());
    }
}
