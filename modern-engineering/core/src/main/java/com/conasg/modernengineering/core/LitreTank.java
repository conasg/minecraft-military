package com.conasg.modernengineering.core;

/** Something that holds whole litres of diesel. */
public final class LitreTank {

    private final int capacity;
    private int litres;

    public LitreTank(int capacity) {
        this.capacity = capacity;
    }

    public int capacity() {
        return capacity;
    }

    public int litres() {
        return litres;
    }

    public int space() {
        return capacity - litres;
    }

    public void set(int amount) {
        litres = Math.clamp(amount, 0, capacity);
    }

    /** Pours in as much of this as fits, and says how much that was. */
    public int fill(int amount) {
        int taken = Math.clamp(amount, 0, space());
        litres += taken;
        return taken;
    }

    /** Draws off as much of this as there is, and says how much that was. */
    public int draw(int amount) {
        int given = Math.clamp(amount, 0, litres);
        litres -= given;
        return given;
    }
}
