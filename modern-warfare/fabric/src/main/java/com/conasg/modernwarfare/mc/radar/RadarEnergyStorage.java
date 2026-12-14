package com.conasg.modernwarfare.mc.radar;

import team.reborn.energy.api.base.SimpleEnergyStorage;

/** Receive-only Team Reborn Energy buffer whose internal consumers can drain power and observe mutations. */
public final class RadarEnergyStorage extends SimpleEnergyStorage {

    private final Runnable onChanged;

    public RadarEnergyStorage(long capacity, long maxInsert, Runnable onChanged) {
        super(capacity, maxInsert, 0);
        this.onChanged = onChanged;
    }

    @Override
    protected void onFinalCommit() {
        onChanged.run();
    }

    public boolean drain(long amount) {
        if (this.amount < amount) {
            return false;
        }
        this.amount -= amount;
        onChanged.run();
        return true;
    }

    public void setStored(long value) {
        this.amount = Math.max(0L, Math.min(capacity, value));
    }

    public int storedInt() {
        return (int) Math.min(Integer.MAX_VALUE, this.amount);
    }
}
