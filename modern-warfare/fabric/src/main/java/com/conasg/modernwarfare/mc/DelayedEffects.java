package com.conasg.modernwarfare.mc;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Server-tick scheduler for staged impact effects (e.g. bunker buster multi-tick penetration). */
public final class DelayedEffects {

    private static final class Pending {
        int ticksLeft;
        final Runnable action;

        Pending(int ticksLeft, Runnable action) {
            this.ticksLeft = ticksLeft;
            this.action = action;
        }
    }

    private static final List<Pending> PENDING = new ArrayList<>();

    private DelayedEffects() {
    }

    public static void registerEvents() {
        ServerTickEvents.END_SERVER_TICK.register(server -> tick());
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> PENDING.clear());
    }

    /** Run {@code action} on the server thread after {@code delayTicks} ticks (0 = next tick). */
    public static void schedule(int delayTicks, Runnable action) {
        PENDING.add(new Pending(Math.max(0, delayTicks), action));
    }

    private static void tick() {
        if (PENDING.isEmpty()) {
            return;
        }
        List<Runnable> due = new ArrayList<>();
        for (Iterator<Pending> it = PENDING.iterator(); it.hasNext(); ) {
            Pending p = it.next();
            if (--p.ticksLeft < 0) {
                it.remove();
                due.add(p.action);
            }
        }
        due.forEach(Runnable::run);
    }
}
