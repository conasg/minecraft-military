package com.conasg.modernwarfare.core.uniform;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GoggleFlipTest {

    @Test
    void theHandIsThereBeforeTheyMove() {
        GoggleFlip flip = new GoggleFlip(false);
        int arrived = -1;
        for (int tick = 1; tick <= 30; tick++) {
            double before = flip.swing();
            if (flip.advance(1, true)) {
                assertEquals(-1, arrived, "they come to rest once");
                arrived = tick;
            }
            if (flip.swing() != before) {
                assertEquals(1, flip.hand(), 1e-9);
            }
        }
        assertEquals(GoggleFlip.REACH + GoggleFlip.SWING, arrived, 1e-9);
        assertTrue(flip.isAtTheEyes());
        assertFalse(flip.isBusy(), "the hand comes down again");
    }

    @Test
    void nothingIsSeenThroughThemOnTheirWayUp() {
        GoggleFlip flip = new GoggleFlip(true);
        assertTrue(flip.isAtTheEyes());
        flip.advance(GoggleFlip.REACH, false);
        assertTrue(flip.isAtTheEyes(), "the hand has only just got there");
        flip.advance(GoggleFlip.SWING / 2, false);
        assertFalse(flip.isAtTheEyes());
    }

    @Test
    void changingOnesMindMakesNoJump() {
        GoggleFlip flip = new GoggleFlip(false);
        double hand = flip.hand();
        double swing = flip.swing();
        for (int i = 0; i < 400; i++) {
            flip.advance(0.1, i / 37 % 2 == 0);
            assertEquals(hand, flip.hand(), 0.05);
            assertEquals(swing, flip.swing(), 0.05);
            hand = flip.hand();
            swing = flip.swing();
        }
    }
}
