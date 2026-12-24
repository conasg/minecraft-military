package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.vehicle.SightControl.Hands;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SightControlTest {

    private final SightControl control = new SightControl();

    private void ticks(int n, boolean gunner, boolean gunnerPulls, boolean commander, boolean commanderPulls) {
        for (int i = 0; i < n; i++) {
            control.tick(gunner, commander, commanderPulls, gunnerPulls, commanderPulls);
        }
    }

    @Test
    void theCommanderWatchesUntilTheTriggerIsHeld() {
        ticks(5, true, false, true, false);
        assertEquals(Hands.GUNNER, control.hands());
        ticks(SightControl.HOLD_TICKS - 1, true, false, true, true);
        ticks(1, true, false, true, false);
        ticks(SightControl.HOLD_TICKS - 1, true, false, true, true);
        assertEquals(Hands.GUNNER, control.hands(), "two short presses are not one long one");
        ticks(1, true, false, true, true);
        assertEquals(Hands.COMMANDER, control.hands());
    }

    @Test
    void takingTheGunDoesNotFireIt() {
        ticks(3, true, false, true, false);
        ticks(30, true, true, true, true);
        assertEquals(Hands.COMMANDER, control.hands());
        assertFalse(control.mayFire());
        ticks(1, true, true, true, false);
        ticks(1, true, true, true, true);
        assertTrue(control.mayFire());
    }

    @Test
    void theGunGoesBackWhenTheCommanderLeaves() {
        ticks(20, true, true, true, true);
        ticks(1, true, true, false, false);
        assertEquals(Hands.GUNNER, control.hands());
        assertFalse(control.mayFire(), "the gunner had the trigger down all along");
        ticks(1, true, false, false, false);
        assertTrue(control.mayFire());
    }

    @Test
    void withNoGunnerTheCommanderHasItAtOnceAndKeepsIt() {
        ticks(1, false, false, true, false);
        assertEquals(Hands.COMMANDER, control.hands());
        assertTrue(control.mayFire());
        ticks(5, true, true, true, false);
        assertEquals(Hands.COMMANDER, control.hands());
        ticks(1, false, false, false, false);
        assertEquals(Hands.NOBODY, control.hands());
        assertFalse(control.mayFire());
    }
}
