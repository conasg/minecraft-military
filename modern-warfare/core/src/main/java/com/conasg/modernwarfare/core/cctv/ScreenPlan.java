package com.conasg.modernwarfare.core.cctv;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Which camera each cell of a CCTV screen shows. Cells are either picked one by one, or the screen follows
 * a group: every camera in the group gets a cell, and new ones appear by themselves.
 *
 * <p>A camera that stops existing keeps its cell, so the operator sees that the feed was lost.
 */
public final class ScreenPlan {

    /** How many cells a screen can be split into. */
    public static final List<Integer> SIZES = List.of(1, 2, 4, 6, 9);
    public static final int MAX_CELLS = 9;

    public record Camera(long id, String name, String group) {
    }

    private static final Comparator<Camera> BY_NAME =
            Comparator.comparing(Camera::name, String.CASE_INSENSITIVE_ORDER).thenComparingLong(Camera::id);

    private final Camera[] cells = new Camera[MAX_CELLS];
    private int size = 1;
    private String group = "";

    public int size() {
        return size;
    }

    /** The group being followed, or empty when cells are picked by hand. */
    public String group() {
        return group;
    }

    /** The camera in a cell, or null when the cell is empty or not on the screen. */
    public Camera cell(int index) {
        return index >= 0 && index < size ? cells[index] : null;
    }

    public boolean isEmpty() {
        return Arrays.stream(cells).allMatch(Objects::isNull);
    }

    public void setSize(int wanted) {
        if (SIZES.contains(wanted)) {
            group = "";
            size = wanted;
            Arrays.fill(cells, size, MAX_CELLS, null);
        }
    }

    /** Puts a camera in a cell, taking it out of any other cell. */
    public void assign(int index, Camera camera) {
        if (index < 0 || index >= size) {
            return;
        }
        group = "";
        for (int i = 0; i < MAX_CELLS; i++) {
            if (cells[i] != null && cells[i].id() == camera.id()) {
                cells[i] = null;
            }
        }
        cells[index] = camera;
    }

    /**
     * Empties a cell. A screen following a group carries on doing so if the camera no longer exists;
     * removing one that does means the operator wants something other than the whole group.
     */
    public void clear(int index, boolean cameraExists) {
        if (cell(index) != null) {
            cells[index] = null;
            if (cameraExists) {
                group = "";
            }
        }
    }

    public void followGroup(String name, Collection<Camera> available) {
        if (name.isEmpty()) {
            return;
        }
        Arrays.fill(cells, null);
        group = name;
        size = 1;
        addNewMembers(available);
    }

    /**
     * Takes in renamed, regrouped and new cameras.
     *
     * @param existing  every camera there is, by id
     * @param available those this screen can reach
     * @return whether anything on the screen changed
     */
    public boolean refresh(Map<Long, Camera> existing, Collection<Camera> available) {
        Camera[] before = cells.clone();
        int sizeBefore = size;
        for (int i = 0; i < size; i++) {
            Camera now = cells[i] == null ? null : existing.get(cells[i].id());
            if (now != null) {
                cells[i] = group.isEmpty() || now.group().equals(group) ? now : null;
            }
        }
        if (!group.isEmpty()) {
            addNewMembers(available);
        }
        return sizeBefore != size || !Arrays.equals(before, cells);
    }

    private void addNewMembers(Collection<Camera> available) {
        Set<Long> shown = new HashSet<>();
        for (Camera c : cells) {
            if (c != null) {
                shown.add(c.id());
            }
        }
        List<Camera> fresh = new ArrayList<>();
        for (Camera c : available) {
            if (c.group().equals(group) && !shown.contains(c.id())) {
                fresh.add(c);
            }
        }
        fresh.sort(BY_NAME);
        for (Camera c : fresh) {
            int free = firstFree();
            if (free < 0) {
                break;
            }
            cells[free] = c;
        }
        int last = 0;
        for (int i = 0; i < MAX_CELLS; i++) {
            if (cells[i] != null) {
                last = i + 1;
            }
        }
        int needed = last;
        size = SIZES.stream().filter(s -> s >= needed).findFirst().orElse(MAX_CELLS);
    }

    private int firstFree() {
        for (int i = 0; i < MAX_CELLS; i++) {
            if (cells[i] == null) {
                return i;
            }
        }
        return -1;
    }

    /** Restores a saved plan. */
    public void restore(int savedSize, String savedGroup, Map<Integer, Camera> savedCells) {
        size = SIZES.contains(savedSize) ? savedSize : 1;
        group = savedGroup;
        for (int i = 0; i < MAX_CELLS; i++) {
            cells[i] = i < size ? savedCells.get(i) : null;
        }
    }

    public void copyFrom(ScreenPlan other) {
        size = other.size;
        group = other.group;
        System.arraycopy(other.cells, 0, cells, 0, MAX_CELLS);
    }
}
