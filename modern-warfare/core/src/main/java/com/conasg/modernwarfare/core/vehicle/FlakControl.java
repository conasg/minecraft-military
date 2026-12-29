package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Fire-control computer for a radar-guided anti-aircraft turret (Flakpanzer Gepard).
 *
 * <p>Supports three modes:
 * <ul>
 *   <li>{@link Mode#MANUAL} — optical aiming by hand.</li>
 *   <li>{@link Mode#TRACK} — operator designates a radar contact; the computer slews the turret, acquires a tracking
 *       radar lock, and continuously leads the target while the operator controls firing and burst length.</li>
 *   <li>{@link Mode#AUTO} — autonomous air defence; selects the highest-priority non-friendly air contact, acquires
 *       tracking lock, and fires timed bursts while respecting IFF and line of sight.</li>
 * </ul>
 */
public final class FlakControl {

    /** Sentinel for no active target. */
    public static final long NO_TARGET = -1L;
    /** Ticks the tracking radar needs to acquire a solid lock once the turret is pointing near the target (~0.7 s). */
    public static final int LOCK_TICKS = 14;
    /** Ticks after a chaff break before the tracking radar can start re-acquiring lock (1.0 s). */
    public static final int CHAFF_COOLDOWN_TICKS = 20;
    /** Turret must be within this angle of the target before tracking-radar lock-on progresses. */
    private static final double LOCK_CONE = Math.cos(Math.toRadians(12.0));
    /** Turret must be within this angle of the lead point before AUTO opens fire. */
    private static final double AUTO_FIRE_CONE = Math.cos(Math.toRadians(2.0));
    /** Rounds per burst in AUTO mode (~0.7 s at 20 rds/s). */
    public static final int AUTO_BURST_ROUNDS = 14;
    /** Pause between bursts in AUTO mode (0.5 s) so shells can land before spending more ammo. */
    public static final int AUTO_PAUSE_TICKS = 10;
    /** Hysteresis factor favouring the already-tracked target in AUTO so the turret does not jitter. */
    private static final double STICKY_BONUS = 0.75;

    /** Operating mode of the fire-control computer. */
    public enum Mode {
        MANUAL,
        TRACK,
        AUTO;

        public Mode next() {
            Mode[] all = values();
            return all[(ordinal() + 1) % all.length];
        }
    }

    /** Burst limiter for operator-triggered fire in {@link Mode#TRACK}. */
    public enum Burst {
        SHORT(12),
        LONG(24),
        CONT(0);

        private final int rounds;

        Burst(int rounds) {
            this.rounds = rounds;
        }

        /** Rounds per trigger pull, or 0 for continuous fire while held. */
        public int rounds() {
            return rounds;
        }

        public Burst next() {
            Burst[] all = values();
            return all[(ordinal() + 1) % all.length];
        }
    }

    /** Current state shown on the cockpit panels, sight HUD, and PPI radar scope. */
    public enum Status {
        OFF,
        NO_FLAK,
        SEARCHING,
        SLEWING,
        LOCKING,
        OUT_OF_RANGE,
        HOLD_FIRE,
        BLOCKED,
        IN_RANGE
    }

    /**
     * What the fire-control computer wants the turret to do this tick.
     *
     * @param slaved       whether the computer is steering the turret (instead of manual mouse input)
     * @param aimDirection world-space unit direction to lay the guns, or null when not slaved
     * @param targetRange  distance to the active target in blocks, or {@link FlakAim#CROSS} when unlocked
     * @param fire         whether the guns should fire this tick
     * @param targetId     active target entity ID, or {@link #NO_TARGET}
     * @param hardLock     whether the front tracking radar has a solid lock on {@code targetId}
     */
    public record Output(boolean slaved, Vec3 aimDirection, double targetRange, boolean fire, long targetId, boolean hardLock) {
        public static final Output IDLE = new Output(false, null, FlakAim.CROSS, false, NO_TARGET, false);
    }

    private Mode mode = Mode.MANUAL;
    private Burst burst = Burst.SHORT;
    private Status status = Status.OFF;
    private long targetId = NO_TARGET;
    private int lockTicks;
    private int chaffCooldown;
    private int burstRemaining;
    private int autoPause;
    private boolean triggerWasDown;

    public Mode mode() {
        return mode;
    }

    public Burst burst() {
        return burst;
    }

    public Status status() {
        return status;
    }

    public long targetId() {
        return targetId;
    }

    public int lockTicks() {
        return lockTicks;
    }

    public boolean isLocked() {
        return targetId != NO_TARGET && lockTicks >= LOCK_TICKS;
    }

    public double lockProgress() {
        return Math.clamp((double) lockTicks / LOCK_TICKS, 0.0, 1.0);
    }

    public void setMode(Mode next) {
        if (next == mode) {
            return;
        }
        mode = next;
        burstRemaining = 0;
        autoPause = 0;
        if (mode == Mode.MANUAL) {
            clearTarget();
            status = Status.OFF;
        } else if (mode == Mode.AUTO) {
            // Keep existing target if valid, otherwise AUTO will pick one on the next step
            triggerWasDown = false;
        }
    }

    public Mode cycleMode() {
        setMode(mode.next());
        return mode;
    }

    public void setBurst(Burst next) {
        burst = next;
        burstRemaining = 0;
    }

    public Burst cycleBurst() {
        setBurst(burst.next());
        return burst;
    }

    /** Designates a specific radar contact (e.g. clicked on the PPI scope). Passing {@link #NO_TARGET} drops lock. */
    public void designate(long id) {
        if (id < 0) {
            clearTarget();
            return;
        }
        if (mode == Mode.MANUAL) {
            mode = Mode.TRACK;
        }
        if (targetId != id) {
            targetId = id;
            lockTicks = 0;
            burstRemaining = 0;
            autoPause = 0;
        }
    }

    /**
     * Operator pressed the lock/cycle key from the sight.
     *
     * <p>If unlocked (or in {@link Mode#MANUAL}), locks the hostile nearest the crosshair (falling back to the nearest
     * radar contact) and enters {@link Mode#TRACK}. If already locked, cycles to the next radar contact, or drops lock
     * if no other contact exists.
     */
    public long lockOrCycle(Vec3 muzzle, Vec3 look, List<FlakAim.Target> hostiles) {
        if (hostiles.isEmpty()) {
            clearTarget();
            return NO_TARGET;
        }
        if (mode == Mode.MANUAL || targetId == NO_TARGET) {
            FlakAim.Target chosen = FlakAim.wanted(ShellKind.FLAK, muzzle, look, hostiles)
                    .or(() -> nearestToLook(muzzle, look, hostiles))
                    .orElse(hostiles.getFirst());
            mode = Mode.TRACK;
            designate(chosen.id());
            return targetId;
        }
        List<FlakAim.Target> sorted = hostiles.stream().sorted(Comparator.comparingLong(FlakAim.Target::id)).toList();
        int idx = -1;
        for (int i = 0; i < sorted.size(); i++) {
            if (sorted.get(i).id() == targetId) {
                idx = i;
                break;
            }
        }
        if (sorted.size() == 1 && idx == 0) {
            clearTarget();
            return NO_TARGET;
        }
        FlakAim.Target next = sorted.get((idx + 1) % sorted.size());
        designate(next.id());
        return targetId;
    }

    /** Breaks tracking-radar lock (e.g. target deployed chaff). */
    public void breakLock() {
        lockTicks = 0;
        burstRemaining = 0;
        chaffCooldown = CHAFF_COOLDOWN_TICKS;
    }

    public void clearTarget() {
        targetId = NO_TARGET;
        lockTicks = 0;
        burstRemaining = 0;
        autoPause = 0;
    }

    /** Syncs client-side display state from the server. */
    public void sync(Mode mode, Burst burst, Status status, long targetId, int lockTicks) {
        this.mode = mode;
        this.burst = burst;
        this.status = status;
        this.targetId = targetId;
        this.lockTicks = Math.clamp(lockTicks, 0, LOCK_TICKS);
    }

    /**
     * Advances the fire-control computer by one tick (1/20 s).
     *
     * @param radarReady      whether the search radar is on and its mast is raised
     * @param hasFlak         whether at least one HE flak round remains
     * @param muzzle          world position of the turret sight/pivot
     * @param turretDir       current world-space unit vector the guns point along
     * @param hostiles        non-friendly air contacts seen by the search radar
     * @param friends         friendly air contacts seen by the search radar
     * @param lineClear       tests whether the line of sight to a target position is clear of terrain
     * @param operatorTrigger whether the gunner or commander is pulling the trigger this tick
     */
    public Output step(boolean radarReady, boolean hasFlak, Vec3 muzzle, Vec3 turretDir,
                       List<FlakAim.Target> hostiles, List<FlakAim.Target> friends,
                       Predicate<Vec3> lineClear, boolean operatorTrigger) {
        boolean risingEdge = operatorTrigger && !triggerWasDown;
        triggerWasDown = operatorTrigger;

        if (chaffCooldown > 0) {
            chaffCooldown--;
        }

        if (mode == Mode.MANUAL || !radarReady) {
            status = Status.OFF;
            lockTicks = 0;
            burstRemaining = 0;
            if (mode == Mode.MANUAL) {
                targetId = NO_TARGET;
            }
            return Output.IDLE;
        }

        if (!hasFlak) {
            status = Status.NO_FLAK;
            burstRemaining = 0;
            // Still allow slewing/tracking in TRACK so the operator sees the target, or idle in AUTO
            if (mode == Mode.AUTO) {
                clearTarget();
                return Output.IDLE;
            }
        }

        FlakAim.Target active = resolveTarget(muzzle, hostiles, friends, lineClear);
        if (active == null) {
            targetId = NO_TARGET;
            lockTicks = 0;
            burstRemaining = 0;
            status = hasFlak ? Status.SEARCHING : Status.NO_FLAK;
            return Output.IDLE;
        }

        Vec3 toTarget = active.at().sub(muzzle);
        double range = toTarget.length();
        Vec3 aim = FlakAim.lead(ShellKind.FLAK, muzzle, active).way();

        // Tracking radar acquires lock once the turret is slewed within its front dish cone
        boolean inCone = range > 1e-3 && (turretDir.dot(toTarget.scale(1.0 / range)) >= LOCK_CONE || turretDir.dot(aim) >= LOCK_CONE);
        if (chaffCooldown > 0) {
            lockTicks = 0;
        } else if (inCone) {
            lockTicks = Math.min(LOCK_TICKS, lockTicks + 1);
        } else {
            lockTicks = Math.max(0, lockTicks - 2);
        }

        boolean locked = lockTicks >= LOCK_TICKS;
        boolean inRange = range >= 1.0 && range <= FlakAim.REACH;
        boolean endangersFriend = FlakAim.endangers(ShellKind.FLAK, muzzle, aim, friends)
                || FlakAim.endangers(ShellKind.FLAK, muzzle, turretDir, friends);
        boolean clear = lineClear.test(active.at());

        if (!hasFlak) {
            status = Status.NO_FLAK;
        } else if (!inCone) {
            status = Status.SLEWING;
        } else if (!locked) {
            status = Status.LOCKING;
        } else if (!inRange) {
            status = Status.OUT_OF_RANGE;
        } else if (endangersFriend) {
            status = Status.HOLD_FIRE;
        } else if (!clear) {
            status = Status.BLOCKED;
        } else {
            status = Status.IN_RANGE;
        }

        boolean fire = false;
        if (status == Status.IN_RANGE) {
            if (mode == Mode.TRACK) {
                fire = stepTrackFire(operatorTrigger, risingEdge);
            } else if (mode == Mode.AUTO) {
                boolean onLead = turretDir.dot(aim) >= AUTO_FIRE_CONE;
                fire = stepAutoFire(onLead);
            }
        } else {
            burstRemaining = 0;
        }

        return new Output(true, aim, range, fire, active.id(), locked);
    }

    private boolean stepTrackFire(boolean held, boolean risingEdge) {
        if (burst == Burst.CONT) {
            burstRemaining = 0;
            return held;
        }
        if (risingEdge && burstRemaining == 0) {
            burstRemaining = burst.rounds();
        }
        if (burstRemaining > 0) {
            burstRemaining--;
            return true;
        }
        return false;
    }

    private boolean stepAutoFire(boolean onLead) {
        if (!onLead) {
            return false;
        }
        if (burstRemaining > 0) {
            burstRemaining--;
            if (burstRemaining == 0) {
                autoPause = AUTO_PAUSE_TICKS;
            }
            return true;
        }
        if (autoPause > 0) {
            autoPause--;
            return false;
        }
        burstRemaining = AUTO_BURST_ROUNDS - 1;
        return true;
    }

    private FlakAim.Target resolveTarget(Vec3 muzzle, List<FlakAim.Target> hostiles,
                                         List<FlakAim.Target> friends, Predicate<Vec3> lineClear) {
        if (mode == Mode.TRACK) {
            if (targetId == NO_TARGET) {
                return null;
            }
            for (FlakAim.Target one : hostiles) {
                if (one.id() == targetId) {
                    return one;
                }
            }
            return null;
        }
        // AUTO mode: pick the highest-priority engageable air threat within reach
        FlakAim.Target best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        for (FlakAim.Target one : hostiles) {
            double dist = one.at().sub(muzzle).length();
            if (dist < 1.0 || dist > FlakAim.REACH) {
                continue;
            }
            Vec3 lead = FlakAim.lead(ShellKind.FLAK, muzzle, one).way();
            if (FlakAim.endangers(ShellKind.FLAK, muzzle, lead, friends) || !lineClear.test(one.at())) {
                continue;
            }
            double score = urgency(muzzle, one, dist);
            if (one.id() == targetId) {
                score *= STICKY_BONUS;
            }
            if (score < bestScore) {
                bestScore = score;
                best = one;
            }
        }
        if (best != null && best.id() != targetId) {
            targetId = best.id();
            lockTicks = 0;
            burstRemaining = 0;
            autoPause = 0;
        }
        return best;
    }

    /** Lower score = higher priority. Fast-closing threats (missiles, attack drones) outrank distant receding ones. */
    private static double urgency(Vec3 muzzle, FlakAim.Target target, double dist) {
        Vec3 toTurret = muzzle.sub(target.at()).scale(1.0 / dist);
        double closing = target.moving().dot(toTurret);
        return closing > 5.0 ? dist / closing : dist / 15.0;
    }

    private static Optional<FlakAim.Target> nearestToLook(Vec3 muzzle, Vec3 look, List<FlakAim.Target> hostiles) {
        FlakAim.Target best = null;
        double most = -2.0;
        for (FlakAim.Target one : hostiles) {
            Vec3 to = one.at().sub(muzzle);
            double away = to.length();
            if (away < 1.0) {
                continue;
            }
            double dot = to.dot(look) / away;
            if (dot > most) {
                most = dot;
                best = one;
            }
        }
        return Optional.ofNullable(best);
    }
}
