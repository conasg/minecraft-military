package com.conasg.modernwarfare.core.cctv;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.conasg.modernwarfare.core.cctv.ScreenPlan.Camera;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class ScreenPlanTest {

    private static final Camera GATE = new Camera(1, "Gate", "North");
    private static final Camera ROAD = new Camera(2, "Road", "North");
    private static final Camera SILO = new Camera(3, "Silo", "South");

    private static Map<Long, Camera> byId(Collection<Camera> cameras) {
        return cameras.stream().collect(Collectors.toMap(Camera::id, Function.identity()));
    }

    private static boolean refresh(ScreenPlan plan, Camera... cameras) {
        return plan.refresh(byId(List.of(cameras)), List.of(cameras));
    }

    @Test
    void groupFillsTheScreenAndPicksUpNewCameras() {
        ScreenPlan plan = new ScreenPlan();
        plan.followGroup("North", List.of(ROAD, SILO, GATE));
        assertEquals(2, plan.size());
        assertEquals(GATE, plan.cell(0));
        assertEquals(ROAD, plan.cell(1));

        Camera fence = new Camera(4, "Fence", "North");
        assertTrue(refresh(plan, GATE, ROAD, SILO, fence));
        assertEquals(4, plan.size());
        assertEquals(GATE, plan.cell(0), "cameras already shown do not move");
        assertEquals(fence, plan.cell(2));
        assertFalse(refresh(plan, GATE, ROAD, SILO, fence));
    }

    @Test
    void destroyedCameraKeepsItsCellUntilDismissed() {
        ScreenPlan plan = new ScreenPlan();
        plan.followGroup("North", List.of(GATE, ROAD));
        refresh(plan, ROAD);
        assertEquals(GATE, plan.cell(0));
        plan.clear(0, false);
        refresh(plan, ROAD);
        assertNull(plan.cell(0));
        assertEquals("North", plan.group());
    }

    @Test
    void cameraMovedToAnotherGroupLeaves() {
        ScreenPlan plan = new ScreenPlan();
        plan.followGroup("North", List.of(GATE, ROAD));
        assertTrue(refresh(plan, new Camera(1, "Gate", "South"), ROAD));
        assertNull(plan.cell(0));
        assertEquals(ROAD, plan.cell(1));
    }

    @Test
    void renamingShowsWithoutTouchingTheLayout() {
        ScreenPlan plan = new ScreenPlan();
        plan.setSize(4);
        plan.assign(3, SILO);
        assertTrue(refresh(plan, new Camera(3, "Silo 2", "")));
        assertEquals("Silo 2", plan.cell(3).name());
    }

    @Test
    void pickingACameraByHandStopsFollowingTheGroup() {
        ScreenPlan plan = new ScreenPlan();
        plan.followGroup("North", List.of(GATE, ROAD));
        plan.assign(1, SILO);
        assertEquals("", plan.group());
        refresh(plan, GATE, ROAD, SILO);
        assertEquals(SILO, plan.cell(1));
    }

    @Test
    void aCameraIsShownOnce() {
        ScreenPlan plan = new ScreenPlan();
        plan.setSize(2);
        plan.assign(0, GATE);
        plan.assign(1, GATE);
        assertNull(plan.cell(0));
        assertEquals(GATE, plan.cell(1));
    }

    @Test
    void ignoresCellsOffTheScreenAndOddSizes() {
        ScreenPlan plan = new ScreenPlan();
        plan.assign(5, GATE);
        plan.setSize(7);
        plan.setSize(-1);
        assertEquals(1, plan.size());
        assertTrue(plan.isEmpty());
    }

    @Test
    void aGroupLargerThanTheScreenStopsAtNine() {
        List<Camera> many = new ArrayList<>();
        for (int i = 0; i < 14; i++) {
            many.add(new Camera(i, "Camera " + i, "All"));
        }
        ScreenPlan plan = new ScreenPlan();
        plan.followGroup("All", many);
        assertEquals(9, plan.size());
        assertFalse(plan.refresh(byId(many), many));
    }

    @Test
    void gridFollowsTheShapeOfTheScreen() {
        assertEquals(new ScreenGrid(1, 2), ScreenGrid.of(2, 1.0));
        assertEquals(new ScreenGrid(2, 1), ScreenGrid.of(2, 3.0));
        assertEquals(new ScreenGrid(2, 2), ScreenGrid.of(4, 1.5));
        assertEquals(new ScreenGrid(4, 1), ScreenGrid.of(4, 6.0));
        assertEquals(new ScreenGrid(3, 3), ScreenGrid.of(9, 1.5));
    }

    @Test
    void cellAtFindsTheCellItWasGiven() {
        ScreenGrid grid = new ScreenGrid(3, 2);
        for (int i = 0; i < 6; i++) {
            ScreenGrid.Area a = grid.cell(i);
            assertEquals(i, grid.cellAt((a.x0() + a.x1()) / 2, (a.y0() + a.y1()) / 2));
        }
        assertEquals(-1, grid.cellAt(1.0, 0.5));
    }

    @Test
    void croppingNeverStretches() {
        for (double aspect : new double[] {0.5, 1, 1.5, 16.0 / 9.0, 3, 6}) {
            ScreenGrid.Area a = ScreenGrid.crop(aspect);
            assertEquals(aspect, (a.x1() - a.x0()) * ScreenGrid.PICTURE_ASPECT / (a.y1() - a.y0()), 1e-9);
        }
    }
}
