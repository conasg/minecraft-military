package com.conasg.modernwarfare.core.intercept;

import com.conasg.modernwarfare.core.MissileConfig;

/** How the interceptor rockets fly. */
public final class InterceptorProfiles {

    /**
     * The anti-aircraft rocket. Its motor burns for a few seconds and then it coasts, slowing down and
     * losing its grip on the air, and every hard turn costs it more speed. It hits nearly anything that
     * flies straight, out to about 650 blocks. A fast aircraft that turns hard at the right moment can
     * throw it off, and the further it has come the easier that is.
     */
    public static final MissileConfig ANTI_AIR = MissileConfig.builder()
            .gravity(20).maxThrustAccel(110).dragCoeff(0.010) // top speed ~105 blocks/s
            .burnTime(3.5).coastDragCoeff(0.0015)
            .maxLateralG(8).aeroTurnCoeff(0.02)               // full grip only above ~90 blocks/s
            .turnDrag(0.4).seekerLag(0.6)
            .ejectSpeed(20).ignitionDelay(3).clearanceHeight(100).tipOverTime(1.6) // thrown clear, slows, then lights
            .hitRadius(3.5).maxFlightTime(30).minWorldY(-64)
            .build();

    private InterceptorProfiles() {
    }
}
