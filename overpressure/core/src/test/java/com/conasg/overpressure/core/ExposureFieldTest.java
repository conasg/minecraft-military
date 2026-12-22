package com.conasg.overpressure.core;

import com.conasg.overpressure.core.sim.ExposureField;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExposureFieldTest {

    private static final int SX = 40;
    private static final int SY = 30;
    private static final int SZ = 40;
    private static final int GROUND = 20;
    private static final byte ROCK = ExposureField.BLOCKS_LIGHT | ExposureField.BLOCKS_AIR;

    private final ExposureField field = new ExposureField(SX, SY, SZ);
    private final byte[] flags = new byte[field.cellCount()];
    private final boolean[] covered = new boolean[SX * SZ];

    private void solidGround() {
        for (int y = 0; y < GROUND; y++) {
            fill(0, y, 0, SX - 1, y, SZ - 1, ROCK);
        }
    }

    private void fill(int x0, int y0, int z0, int x1, int y1, int z1, byte value) {
        for (int y = y0; y <= y1; y++) {
            for (int z = z0; z <= z1; z++) {
                for (int x = x0; x <= x1; x++) {
                    flags[field.index(x, y, z)] = value;
                }
            }
        }
    }

    private int[] solve(int mask) {
        byte[] out = new byte[field.cellCount()];
        field.solve(flags, covered, mask, out);
        int[] r = new int[out.length];
        Arrays.setAll(r, i -> out[i] & 0xFF);
        return r;
    }

    @Test
    void openGroundIsFullyExposedAndRockIsNot() {
        solidGround();
        int[] e = solve(ExposureField.BLOCKS_LIGHT);
        assertEquals(255, e[field.index(20, GROUND, 20)]);
        assertEquals(0, e[field.index(20, GROUND - 1, 20)]);
    }

    @Test
    void sealedRoomUnderOneBlockOfRockStaysAtZero() {
        solidGround();
        fill(15, 14, 15, 20, 18, 20, (byte) 0);
        int[] e = solve(ExposureField.BLOCKS_LIGHT);
        assertEquals(0, e[field.index(17, 18, 17)]);
    }

    @Test
    void shaftAndTunnelDimSteadilyWithDepth() {
        solidGround();
        fill(20, 10, 20, 20, 19, 20, (byte) 0);
        fill(5, 10, 20, 20, 11, 20, (byte) 0);
        int[] e = solve(ExposureField.BLOCKS_LIGHT);
        int top = e[field.index(20, 19, 20)];
        int bottom = e[field.index(20, 10, 20)];
        int tunnelEnd = e[field.index(5, 10, 20)];
        assertTrue(top < 255 && top > 235, "just under the rim, got " + top);
        assertTrue(bottom < top - 50, "shaft floor is dimmer than its rim, got " + bottom);
        assertTrue(tunnelEnd > 0 && tunnelEnd < bottom - 80, "tunnel end is dimmest, got " + tunnelEnd);
    }

    @Test
    void lightDiesAwayRoundCornersButStraightTunnelsAndDustKeepTheirReach() {
        solidGround();
        // Three down, four along, then two corners
        fill(10, 17, 20, 10, 19, 20, (byte) 0);
        fill(10, 17, 20, 14, 18, 20, (byte) 0);
        fill(14, 17, 20, 14, 18, 23, (byte) 0);
        fill(14, 17, 23, 17, 18, 23, (byte) 0);
        // Same length, dead straight
        fill(30, 7, 20, 30, 19, 20, (byte) 0);
        float bent = light(ExposureField.BLOCKS_LIGHT, 17, 17, 23);
        assertTrue(bent > 0.0f && bent < 0.08f, "only a trace after three corners, got " + bent);
        assertTrue(light(ExposureField.BLOCKS_LIGHT, 30, 7, 20) > 0.35f);
        assertTrue(light(ExposureField.BLOCKS_AIR, 17, 17, 23) > 0.35f);

        fill(10, 19, 20, 10, 19, 20, ROCK);
        assertEquals(0.0f, light(ExposureField.BLOCKS_LIGHT, 17, 17, 23));
    }

    @Test
    void openCavernHasNoFalseCorners() {
        fill(0, 0, 0, SX - 1, SY - 1, SZ - 1, ROCK);
        fill(0, 5, 0, SX - 1, GROUND, SZ - 1, (byte) 0);
        fill(20, GROUND, 20, 20, SY - 1, 20, (byte) 0);
        int[] e = solve(ExposureField.BLOCKS_LIGHT);
        int below = e[field.index(20, 8, 20)];
        int aside = e[field.index(25, 9, 25)];
        assertTrue(below - aside < 40, "in plain view of the hole: below " + below + ", aside " + aside);
    }

    private float light(int mask, int x, int y, int z) {
        return ExposureField.lightFraction(solve(mask)[field.index(x, y, z)] / 255.0f);
    }

    @Test
    void closedHatchSealsTheShaft() {
        solidGround();
        fill(20, 10, 20, 20, 19, 20, (byte) 0);
        fill(20, 19, 20, 20, 19, 20, ROCK);
        int[] e = solve(ExposureField.BLOCKS_LIGHT);
        assertEquals(0, e[field.index(20, 15, 20)]);
    }

    @Test
    void glassRoofPassesLightButNotDust() {
        solidGround();
        fill(20, 10, 20, 20, 19, 20, (byte) 0);
        fill(20, 19, 20, 20, 19, 20, (byte) ExposureField.BLOCKS_AIR);
        assertTrue(solve(ExposureField.BLOCKS_LIGHT)[field.index(20, 15, 20)] > 0);
        assertEquals(0, solve(ExposureField.BLOCKS_AIR)[field.index(20, 15, 20)]);
    }

    @Test
    void lightDoesNotLeakBetweenTouchingWallCorners() {
        fill(0, 0, 0, SX - 1, SY - 1, SZ - 1, ROCK);
        fill(10, 0, 10, 10, SY - 1, 10, (byte) 0);
        fill(11, 0, 11, 11, 10, 11, (byte) 0);
        int[] e = solve(ExposureField.BLOCKS_LIGHT);
        assertTrue(e[field.index(10, SY - 1, 10)] > 0);
        assertEquals(0, e[field.index(11, 5, 11)]);
    }

    @Test
    void cliffFootCountsAsOutdoors() {
        solidGround();
        fill(0, GROUND, 0, 19, SY - 1, SZ - 1, ROCK);
        assertEquals(255, solve(ExposureField.BLOCKS_LIGHT)[field.index(20, GROUND, 20)]);
    }

    @Test
    void hillAboveTheBoxHidesTheSkyButACaveMouthStillLetsLightIn() {
        solidGround();
        fill(0, GROUND, 0, 19, SY - 1, SZ - 1, ROCK);
        fill(8, GROUND, 20, 19, GROUND + 1, 20, (byte) 0);
        for (int z = 0; z < SZ; z++) {
            for (int x = 0; x < 20; x++) {
                covered[x + SX * z] = true;
            }
        }
        int[] e = solve(ExposureField.BLOCKS_LIGHT);
        int mouth = e[field.index(19, GROUND, 20)];
        int deep = e[field.index(8, GROUND, 20)];
        assertTrue(mouth > 235 && deep > 0 && deep < mouth - 70, "mouth " + mouth + ", deep " + deep);
    }
}
