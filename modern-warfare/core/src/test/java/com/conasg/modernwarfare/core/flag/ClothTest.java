package com.conasg.modernwarfare.core.flag;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ClothTest {
    private static final double TICK = 0.05;

    private static double gap(Cloth a, int column, int row, Cloth b, int otherColumn, int otherRow) {
        return Math.sqrt(Math.pow(a.x(column, row) - b.x(otherColumn, otherRow), 2) + Math.pow(a.y(column, row) - b.y(otherColumn, otherRow), 2)
                + Math.pow(a.z(column, row) - b.z(otherColumn, otherRow), 2));
    }

    @Test
    void flagNeverStretchesAndStaysOnItsPole() {
        for (double strength = 0; strength <= 1; strength += 0.25) {
            for (double t = 0; t < 20; t += 0.37) {
                Cloth flag = Cloth.flying(4.5, 3, 18, 4, strength, t, 1);
                for (int row = 0; row <= 4; row++) {
                    assertEquals(0, flag.x(0, row));
                    assertEquals(0, flag.z(0, row));
                    double length = 0;
                    for (int column = 1; column <= 18; column++) {
                        length += gap(flag, column, row, flag, column - 1, row);
                    }
                    assertEquals(4.5, length, 1e-3);
                }
            }
        }
    }

    @Test
    void flagFliesInWindAndDroopsWithout() {
        assertTrue(Cloth.flying(1.5, 1, 12, 3, 0.9, 5, 0).x(12, 0) > 1.2, "it flies");
        Cloth calm = Cloth.flying(1.5, 1, 12, 3, 0.06, 5, 0);
        assertTrue(calm.x(12, 0) < 0.8 && calm.y(12, 0) < -1.1, "it hangs down");
    }

    /** How far the free corner gets in a tick. */
    private static double step(double wide, double t, double rain, double thunder) {
        double haste = Wind.haste(rain, thunder);
        Cloth now = Cloth.flying(wide, wide * 2 / 3, 12, 3, Wind.at(10, 20, t, rain, thunder, true).strength(), t * haste, 0);
        Cloth next = Cloth.flying(wide, wide * 2 / 3, 12, 3, Wind.at(10, 20, t + TICK, rain, thunder, true).strength(), (t + TICK) * haste, 0);
        return gap(now, 12, 3, next, 12, 3);
    }

    @Test
    void stormsWaveMuchMore() {
        double fair = 0;
        double rain = 0;
        double storm = 0;
        for (double t = 0; t < 60; t += TICK) {
            fair += step(3, t, 0, 0);
            rain += step(3, t, 1, 0);
            storm += step(3, t, 1, 1);
        }
        assertTrue(rain > 1.8 * fair, "rain " + rain / fair);
        assertTrue(storm > 5 * fair, "storm " + storm / fair);
    }

    @Test
    void nothingJerks() {
        for (double wide : new double[] {1.5, 3}) {
            for (double t = 3000; t < 3060; t += TICK) {
                assertTrue(step(wide, t, 0, 0) < 0.06, "calm in fair weather");
                assertTrue(step(wide, t, 1, 0) < 0.14, "more in rain");
                assertTrue(step(wide, t, 1, 1) < 0.4, "the free corner moves too fast, even for a thunderstorm");
            }
        }
    }

    @Test
    void bannerOnlySwingsForward() {
        for (double t = 0; t < 60; t += 0.13) {
            Cloth banner = Cloth.hanging(0.83, 1.67, 8, 1, t, 2);
            for (int row = 1; row <= 8; row++) {
                assertTrue(banner.z(0, row) >= banner.z(0, row - 1), "never into the wall behind it");
            }
            assertTrue(banner.z(0, 8) < 0.8, "it stays below its bar");
            assertTrue(banner.normal(0, 4, 2) > 0.7, "its front looks forward");
        }
    }

    @Test
    void windIsTheSameAllOverABaseAndTurnsSlowly() {
        for (double t = 0; t < 7200; t += 11) {
            Wind here = Wind.at(1000, -500, t, 0, 0, true);
            assertEquals(here.heading(), Wind.at(1080, -440, t, 0, 0, true).heading(), 0.12);
            assertEquals(here.heading(), Wind.at(1000, -500, t + 1, 0, 0, true).heading(), 0.01);
            assertTrue(here.strength() >= 0.2 && here.strength() <= 1);
            assertTrue(Wind.at(1000, -500, t, 1, 0, true).strength() > here.strength(), "more in the rain");
            assertTrue(Wind.at(1000, -500, t, 1, 1, false).strength() < 0.1, "hardly any indoors");
        }
    }
}
