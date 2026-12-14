package com.conasg.modernwarfare.core.motion;

import com.conasg.modernwarfare.core.GuidanceCommand;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.MissileState;

/**
 * Realises a guidance command as actual movement under physical limits. This is the
 * seam the whole motion decision hinges on: guidance never knows which implementation
 * is in use.
 *
 * <ul>
 *   <li>{@code ScriptedMotionModel} (v1) integrates velocity directly with limits applied.</li>
 *   <li>{@code SableMotionModel} (later) would apply forces to a Sable rigid body — same
 *       interface, swapped in behind it. (See design note D2; note Sable's Polyform
 *       Shield licence before shipping that path.)</li>
 * </ul>
 */
@FunctionalInterface
public interface MotionModel {

    /**
     * Advance one integration step.
     *
     * @param current the state at the start of the step
     * @param command guidance intent (desired direction + throttle)
     * @param config  the missile's tunables
     * @param dt      step duration in seconds (a substep; callers run several per tick)
     * @return the state at the end of the step
     */
    MissileState integrate(MissileState current, GuidanceCommand command, MissileConfig config, double dt);
}
