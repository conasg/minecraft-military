package com.conasg.modernwarfare.core.launch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.conasg.modernwarfare.core.launch.LaunchGate.Answer;
import com.conasg.modernwarfare.core.launch.LaunchGate.Outlook;
import org.junit.jupiter.api.Test;

class LaunchGateTest {

    private final LaunchGate gate = new LaunchGate();

    @Test
    void anOpenTubeNeverWaits() {
        assertEquals(Answer.GO, gate.ask(true));
        assertTrue(gate.wantsOpen(), "a door must not shut on the round");
    }

    @Test
    void aCoveredTubeWaitsForTheCoverToFinishMoving() {
        assertEquals(Answer.WAIT, gate.ask(false));
        assertTrue(gate.wantsOpen());
        gate.tick(false);
        int waited = 0;
        while (gate.ask(true) == Answer.WAIT) {
            gate.tick(true);
            waited++;
        }
        assertEquals(LaunchGate.SETTLE_TICKS, waited);
    }

    @Test
    void coversShutAgainAfterTheLaunch() {
        gate.ask(true);
        for (int i = 1; i < LaunchGate.HOLD_TICKS; i++) {
            gate.tick(true);
        }
        assertTrue(gate.wantsOpen());
        gate.tick(true);
        assertFalse(gate.wantsOpen());
        assertFalse(gate.isActive());
    }

    @Test
    void aBlockedTubeGivesUpThenTriesAgain() {
        for (int i = 0; i < LaunchGate.GIVE_UP_TICKS; i++) {
            assertEquals(Answer.WAIT, gate.ask(false));
            gate.tick(false);
        }
        assertEquals(Answer.STUCK, gate.ask(false));
        assertTrue(gate.isStuck());
        assertFalse(gate.wantsOpen());
        for (int i = 0; i < LaunchGate.RETRY_TICKS; i++) {
            gate.tick(false);
        }
        assertEquals(Answer.WAIT, gate.ask(false));
    }

    @Test
    void clearingABlockedTubePutsItBackInService() {
        for (int i = 0; i < LaunchGate.GIVE_UP_TICKS; i++) {
            gate.ask(false);
            gate.tick(false);
        }
        gate.tick(true);
        assertFalse(gate.isStuck());
    }

    @Test
    void aTubeThatFailedComesLastUntilItIsClear() {
        assertEquals(Outlook.FREE, gate.outlook(false));
        assertEquals(Outlook.COVERED, gate.outlook(true), "a piston may still move it");
        for (int i = 0; i < LaunchGate.GIVE_UP_TICKS + LaunchGate.RETRY_TICKS; i++) {
            gate.ask(false);
            gate.tick(false);
        }
        assertFalse(gate.isStuck(), "it may try again by now");
        assertEquals(Outlook.FAILED, gate.outlook(true), "but others go first");
        assertEquals(Outlook.FREE, gate.outlook(false), "as soon as the cover is gone it is as good as any");
        gate.ask(true);
        assertEquals(Outlook.COVERED, gate.outlook(true));
        assertTrue(Outlook.FREE.compareTo(Outlook.COVERED) < 0 && Outlook.COVERED.compareTo(Outlook.FAILED) < 0);
    }
}
