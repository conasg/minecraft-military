package com.conasg.modernengineering.api;

import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import team.reborn.energy.api.base.SimpleEnergyStorage;

/**
 * {@link SimpleEnergyStorage} that throttles {@link BlockEntity#setChanged()} calls so steady-state
 * 20 Hz power trickle and consumption do not mark chunks dirty or trigger comparator updates every tick.
 *
 * <p>Marks the owning {@link BlockEntity} dirty immediately on empty/full boundary crossings,
 * when stored energy shifts by at least 2% of capacity, or at most once every 40 ticks (2 seconds).
 */
public class ThrottledEnergyStorage extends SimpleEnergyStorage {

    private static final long MIN_SAVE_INTERVAL_TICKS = 40L;

    private final BlockEntity owner;
    private final Runnable onDirty;
    private final long changeThreshold;
    private long lastSavedAmount = Long.MIN_VALUE;
    private long lastSavedTick = Long.MIN_VALUE;

    public ThrottledEnergyStorage(BlockEntity owner, long capacity, long maxInsert, long maxExtract) {
        this(owner, owner::setChanged, capacity, maxInsert, maxExtract);
    }

    public ThrottledEnergyStorage(BlockEntity owner, Runnable onDirty, long capacity, long maxInsert, long maxExtract) {
        super(capacity, maxInsert, maxExtract);
        this.owner = owner;
        this.onDirty = onDirty;
        this.changeThreshold = Math.max(1L, capacity / 50L);
    }

    @Override
    protected void onFinalCommit() {
        markEnergyChanged();
    }

    /** Records an internal energy mutation and flushes {@link BlockEntity#setChanged()} when warranted. */
    public final void markEnergyChanged() {
        long cur = this.amount;
        if (cur == lastSavedAmount) {
            return;
        }
        boolean boundary = cur == 0L || cur == this.capacity
                || lastSavedAmount == 0L || lastSavedAmount == this.capacity;
        boolean bigDelta = lastSavedAmount == Long.MIN_VALUE
                || Math.abs(cur - lastSavedAmount) >= changeThreshold;
        Level level = owner != null ? owner.getLevel() : null;
        long now = level != null ? level.getGameTime() : Long.MIN_VALUE;
        boolean intervalElapsed = level == null
                || lastSavedTick == Long.MIN_VALUE
                || (now - lastSavedTick) >= MIN_SAVE_INTERVAL_TICKS;
        if (boundary || bigDelta || intervalElapsed) {
            lastSavedAmount = cur;
            lastSavedTick = now;
            onDirty.run();
        }
    }

    /** Restores persisted energy from NBT without triggering an immediate chunk-dirty save. */
    public void setStored(long value) {
        this.amount = Math.max(0L, Math.min(capacity, value));
        this.lastSavedAmount = this.amount;
    }
}
