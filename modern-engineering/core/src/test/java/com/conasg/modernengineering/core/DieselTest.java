package com.conasg.modernengineering.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DieselTest {

    /** How long a lump of coal burns in a furnace. */
    private static final int COAL_TICKS = 1600;

    @Test
    void refiningNeverMakesPowerFromNothing() {
        int burnt = COAL_TICKS * Diesel.COAL_GENERATOR_POWER;
        int refined = Diesel.LITRES_PER_COAL * Diesel.TICKS_PER_LITRE * Diesel.GENERATOR_POWER;
        int spent = Diesel.BATCH_TICKS * Diesel.REFINERY_POWER;
        assertTrue(refined - spent < burnt, "coal gives " + burnt + ", its diesel " + (refined - spent));
        assertTrue(refined - spent > burnt * 0.8, "but it should not be a waste");
        assertTrue(Diesel.TICKS_PER_LITRE * Diesel.GENERATOR_POWER > spent, "crops must be worth refining");
    }

    @Test
    void aTankNeverOverflowsOrRunsBelowEmpty() {
        LitreTank tank = new LitreTank(50);
        assertEquals(20, tank.fill(20));
        assertEquals(30, tank.fill(40));
        assertEquals(0, tank.space());
        assertEquals(50, tank.draw(80));
        assertEquals(0, tank.draw(5));
        assertEquals(0, tank.fill(-3));
        tank.set(900);
        assertEquals(50, tank.litres());
    }
}
