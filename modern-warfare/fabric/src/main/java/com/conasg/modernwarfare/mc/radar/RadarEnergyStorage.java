package com.conasg.modernwarfare.mc.radar;

import team.reborn.energy.api.base.SimpleEnergyStorage;

/** Receive-only Team Reborn Energy buffer whose internal consumers can drain power and observe mutations. */
public final class RadarEnergyStorage extends SimpleEnergyStorage {

    private static final int MAX_UNFLUSHED_MUTATIONS = 40;

    private final Runnable onChanged;
    private final long changeThreshold;
    private long lastSavedAmount = Long.MIN_VALUE;
    private int unflushedMutations = 0;

    public RadarEnergyStorage(long capacity, long maxInsert, Runnable onChanged) {
        super(capacity, maxInsert, 0);
        this.onChanged = onChanged;
        this.changeThreshold = Math.max(1L, capacity / 50L);
    }

    @Override
    protected void onFinalCommit() {
        notifyIfWarranted();
    }

    public boolean drain(long amount) {
        if (this.amount < amount) {
            return false;
        }
        this.amount -= amount;
        notifyIfWarranted();
        return true;
    }

    private void notifyIfWarranted() {
        long cur = this.amount;
        if (cur == lastSavedAmount) {
            return;
        }
        boolean boundary = cur == 0L || cur == this.capacity
                || lastSavedAmount == 0L || lastSavedAmount == this.capacity;
        boolean bigDelta = lastSavedAmount == Long.MIN_VALUE
                || Math.abs(cur - lastSavedAmount) >= changeThreshold;
        if (boundary || bigDelta || ++unflushedMutations >= MAX_UNFLUSHED_MUTATIONS) {
            lastSavedAmount = cur;
            unflushedMutations = 0;
            onChanged.run();
        }
    }

    public void setStored(long value) {
        this.amount = Math.max(0L, Math.min(capacity, value));
        this.lastSavedAmount = this.amount;
        this.unflushedMutations = 0;
    }

    public int storedInt() {
        return (int) Math.min(Integer.MAX_VALUE, this.amount);
    }
}
