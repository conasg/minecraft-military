package com.conasg.overpressure.mc.api;

import com.conasg.overpressure.core.spec.BlastSpec;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

/**
 * Public Fabric events published by Overpressure for clean inter-mod integration
 * (EMP electronics disruption, claim/protection vetoes, fallout hooks, etc.)
 * with zero reverse dependencies.
 */
public final class OverpressureEvents {

    /** Categorizes the kind of world block modification Overpressure is about to perform. */
    public enum BlastModificationKind {
        CRATER_EXCAVATE,
        CRATER_FLOOR_ALTER,
        CRATER_RIM_PLACE,
        FRAGILE_SHATTER,
        SURFACE_SCORCH,
        WATER_EVAPORATE,
        TREE_DAMAGE,
        FIRE_IGNITE,
        FALLOUT_DEPOSIT
    }

    @FunctionalInterface
    public interface EmpPulseListener {
        void onEmpPulse(EmpPulse pulse);
    }

    @FunctionalInterface
    public interface BlockModificationGuard {
        /**
         * Invoked on the server thread before Overpressure mutates a world block.
         * Return {@code false} to veto the change (for example, inside a claimed chunk,
         * spawn protection zone, or admin-protected region).
         *
         * @param level target server level
         * @param pos   target block position
         * @param spec  originating blast specification, or {@code null} for standalone fallout drift
         * @param kind  category of block modification
         * @return {@code true} to allow the modification, {@code false} to veto it
         */
        boolean allowBlockModification(
                ServerLevel level, BlockPos pos, @Nullable BlastSpec spec, BlastModificationKind kind);
    }

    /**
     * Fired on the server thread whenever a nuclear or EMP detonation emits an electromagnetic pulse.
     * High-altitude nuclear airbursts produce massive-radius EMP pulses with zero ground cratering.
     */
    public static final Event<EmpPulseListener> EMP_PULSE = EventFactory.createArrayBacked(
            EmpPulseListener.class,
            listeners -> pulse -> {
                for (EmpPulseListener listener : listeners) {
                    listener.onEmpPulse(pulse);
                }
            }
    );

    /**
     * Veto hook fired before Overpressure modifies any block in the world (crater carving,
     * fragile shattering, scorching, rim placement, tree felling, fire ignition, or fallout ash).
     * Short-circuits on the first listener returning {@code false}.
     */
    public static final Event<BlockModificationGuard> BLOCK_MODIFICATION = EventFactory.createArrayBacked(
            BlockModificationGuard.class,
            listeners -> (level, pos, spec, kind) -> {
                for (BlockModificationGuard listener : listeners) {
                    if (!listener.allowBlockModification(level, pos, spec, kind)) {
                        return false;
                    }
                }
                return true;
            }
    );

    /** Convenience helper for checking whether all registered claim/protection guards allow mutating {@code pos}. */
    public static boolean canModifyBlock(
            ServerLevel level, BlockPos pos, @Nullable BlastSpec spec, BlastModificationKind kind) {
        return BLOCK_MODIFICATION.invoker().allowBlockModification(level, pos, spec, kind);
    }

    private OverpressureEvents() {}
}
