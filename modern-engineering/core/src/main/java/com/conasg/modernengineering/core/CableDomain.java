package com.conasg.modernengineering.core;

/**
 * The two physical wiring domains:
 * <ul>
 *   <li>{@link #POWER}: electrical power distribution (power lines and heavy field cables).</li>
 *   <li>{@link #DATA}: logical telemetry/control network (radars, cameras, sensors, consoles).</li>
 * </ul>
 */
public enum CableDomain {
    POWER,
    DATA
}
