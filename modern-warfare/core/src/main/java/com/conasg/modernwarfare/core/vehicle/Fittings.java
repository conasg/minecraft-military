package com.conasg.modernwarfare.core.vehicle;

import java.util.List;
import java.util.Optional;

/**
 * Things the crew switch on, open and fire.
 *
 * @param lamps   the main pair first, left then right: those are what lights the road
 * @param muffled the share of an explosion that those inside feel with everything shut
 * @param beacons an aircraft's lamps for being seen, which come on with the others
 * @param armour  what small shells and blasts have to get through, or empty for thin bodywork
 */
public record Fittings(List<LampSpec> lamps, List<WindowSpec> windows, Optional<SmokeSpec> smoke, double muffled,
                       Optional<Armour> armour, List<Beacon> beacons) {

    public Fittings {
        lamps = List.copyOf(lamps);
        windows = List.copyOf(windows);
        beacons = List.copyOf(beacons);
    }

    public Fittings(List<LampSpec> lamps, List<WindowSpec> windows, Optional<SmokeSpec> smoke, double muffled) {
        this(lamps, windows, smoke, muffled, Optional.empty(), List.of());
    }

    public Fittings(List<LampSpec> lamps, List<WindowSpec> windows, Optional<SmokeSpec> smoke, double muffled, Optional<Armour> armour) {
        this(lamps, windows, smoke, muffled, armour, List.of());
    }

    /** Whether the sides are thick enough to keep small shells away from the people inside. */
    public boolean armoured() {
        return armour.isPresent();
    }
}
