package com.conasg.modernwarfare.core.intercept;

import static com.conasg.modernwarfare.core.intercept.WeaponPriority.ALL;
import static com.conasg.modernwarfare.core.intercept.WeaponPriority.GUNS_FIRST;
import static com.conasg.modernwarfare.core.intercept.WeaponPriority.SMART;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.conasg.modernwarfare.core.intercept.WeaponPriority.Gun;
import com.conasg.modernwarfare.core.math.Vec3;
import java.util.List;
import org.junit.jupiter.api.Test;

class WeaponPriorityTest {

    private static final Vec3 FAR = new Vec3(300, 40, 0);
    private static final Vec3 INBOUND = new Vec3(-20, 0, 0);
    private static final List<Gun> GUN = List.of(new Gun(Vec3.ZERO, 110, false));

    @Test
    void anInboundDroneIsLeftToTheGun() {
        assertTrue(SMART.leaveToGuns(true, FAR, INBOUND, GUN, 0));
        assertTrue(GUNS_FIRST.leaveToGuns(true, FAR, INBOUND, GUN, 0));
        assertFalse(ALL.leaveToGuns(true, FAR, INBOUND, GUN, 0));
    }

    @Test
    void aCruiseMissileGetsAMissileUnlessTheOperatorSaysOtherwise() {
        assertFalse(SMART.leaveToGuns(false, FAR, INBOUND, GUN, 0));
        assertTrue(GUNS_FIRST.leaveToGuns(false, FAR, INBOUND, GUN, 0));
    }

    @Test
    void withoutAGunThatWillReachItAMissileIsFired() {
        assertFalse(SMART.leaveToGuns(true, FAR, INBOUND, List.of(), 0));
        assertFalse(SMART.leaveToGuns(true, FAR, INBOUND.scale(-1), GUN, 0), "leaving");
        assertFalse(SMART.leaveToGuns(true, FAR, Vec3.ZERO, GUN, 0), "hovering out of reach");
        assertFalse(SMART.leaveToGuns(true, FAR, new Vec3(-20, 0, 9), GUN, 0), "passing by");
        assertFalse(SMART.leaveToGuns(true, FAR, new Vec3(-20, -8, 0), GUN, 0), "diving short of the gun");
    }

    @Test
    void aThreatTheGunCannotSeeGetsAMissile() {
        Vec3 near = new Vec3(90, 30, 0);
        assertFalse(SMART.leaveToGuns(true, near, INBOUND, GUN, 0));
        assertTrue(SMART.leaveToGuns(true, near, INBOUND, List.of(new Gun(Vec3.ZERO, 110, true)), 0));
    }

    @Test
    void missilesHelpWithASwarm() {
        assertTrue(SMART.leaveToGuns(true, FAR, INBOUND, GUN, 3));
        assertFalse(SMART.leaveToGuns(true, FAR, INBOUND, GUN, 4));
    }

    @Test
    void survivesSaving() {
        for (WeaponPriority p : WeaponPriority.values()) {
            assertEquals(p, WeaponPriority.byId(p.id()));
            assertEquals(p, p.next().next().next());
        }
        assertEquals(SMART, WeaponPriority.byId(""));
    }
}
