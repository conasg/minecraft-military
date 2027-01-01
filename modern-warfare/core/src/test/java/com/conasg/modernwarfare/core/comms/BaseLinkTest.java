package com.conasg.modernwarfare.core.comms;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BaseLinkTest {

    private static final double SHORT = CommsNode.NodeKind.SHORT_ANTENNA.defaultRange();
    private static final double LONG = CommsNode.NodeKind.LONG_ANTENNA.defaultRange();
    private static final double DISH = Double.POSITIVE_INFINITY;

    private static CommsMesh.Endpoint tablet(double away, double overburden, double jamming) {
        return new CommsMesh.Endpoint(new Vec3(away, 64, 0), CommsMesh.HANDHELD_DIRECT_RANGE, overburden, jamming, 0);
    }

    private static List<BaseLink.Base> base(double range) {
        return List.of(new BaseLink.Base(new Vec3(0, 64, 0), true, List.of(new BaseLink.Antenna(new Vec3(0, 64, 0), range, 0, 0))));
    }

    private static CommsNode relay(double away) {
        return new CommsNode("r" + away, "t", new Vec3(away, 64, 0), CommsNode.NodeKind.FIELD_RELAY, CommsNode.NodeKind.FIELD_RELAY.defaultRange(), 0, true, 0, 0, Set.of());
    }

    private static BaseLink.State state(CommsMesh.Endpoint tablet, List<BaseLink.Base> bases, CommsNode... relays) {
        return BaseLink.find(tablet, bases, List.of(relays)).state();
    }

    @Test
    void saysWhatIsMissing() {
        BaseLink.Base dark = new BaseLink.Base(Vec3.ZERO, false, base(LONG).getFirst().antennas());
        BaseLink.Base bare = new BaseLink.Base(Vec3.ZERO, true, List.of());
        assertEquals(BaseLink.State.NO_BASE, state(tablet(5, 0, 0), List.of()));
        assertEquals(BaseLink.State.NO_POWER, state(tablet(5, 0, 0), List.of(dark)));
        assertEquals(BaseLink.State.NO_ANTENNA, state(tablet(5, 0, 0), List.of(bare)));
        assertEquals(BaseLink.State.NO_ANTENNA, state(tablet(5, 0, 0), List.of(dark, bare)));
        assertEquals(BaseLink.State.TOO_FAR, state(tablet(2000, 0, 0), base(LONG)));
        assertEquals(BaseLink.State.BLOCKED, state(tablet(100, 40, 0), base(LONG)));
        assertEquals(BaseLink.State.JAMMED, state(tablet(100, 0, 1), base(LONG)));
        assertEquals(BaseLink.State.LINKED, state(tablet(100, 0, 0), base(LONG)));
    }

    @Test
    void theAntennaDecidesHowFarItReaches() {
        for (double range : new double[] {SHORT, LONG}) {
            double reach = BaseLink.reach(range);
            assertEquals(BaseLink.State.LINKED, state(tablet(reach - 5, 0, 0), base(range)));
            assertEquals(BaseLink.State.TOO_FAR, state(tablet(reach + 10, 0, 0), base(range)));
        }
        assertEquals(BaseLink.State.LINKED, state(tablet(50_000, 0, 0), base(DISH)));
        assertTrue(BaseLink.reach(LONG) > 2.5 * BaseLink.reach(SHORT));
    }

    @Test
    void aRelayCarriesItFurtherButNeedsABase() {
        assertEquals(BaseLink.State.NO_BASE, state(tablet(10, 0, 0), List.of(), relay(0)));
        assertEquals(BaseLink.State.TOO_FAR, state(tablet(1100, 0, 0), base(LONG)));
        assertEquals(BaseLink.State.LINKED, state(tablet(1100, 0, 0), base(LONG), relay(700)));
        assertEquals(BaseLink.State.TOO_FAR, state(tablet(1100, 0, 0), base(SHORT), relay(1000)), "the relay itself must reach the base");
    }

    @Test
    void itWorksInTheBunkerRoundTheStation() {
        assertEquals(BaseLink.State.LINKED, state(tablet(20, 40, 0), base(LONG)));
        assertEquals(BaseLink.State.BLOCKED, state(tablet(60, 40, 0), base(LONG)));
    }

    @Test
    void aDishStandsUpToJammersBest() {
        assertEquals(BaseLink.State.JAMMED, state(tablet(50, 0, 1), base(LONG)));
        assertEquals(BaseLink.State.LINKED, state(tablet(50, 0, 1), base(DISH)));
    }
}
