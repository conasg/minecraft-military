package com.conasg.modernwarfare.core.vehicle;

import java.util.List;
import java.util.Optional;

/**
 * Things the crew switch on, open and fire.
 *
 * @param lamps   the main pair first, left then right: those are what lights the road
 * @param muffled the share of an explosion that those inside feel with everything shut
 * @param armour  what small shells and blasts have to get through, or empty for thin bodywork
 */
public record Fittings(List<LampSpec> lamps, List<WindowSpec> windows, Optional<SmokeSpec> smoke, double muffled,
                       Optional<Armour> armour) {

    public Fittings {
        lamps = List.copyOf(lamps);
        windows = List.copyOf(windows);
    }

    public Fittings(List<LampSpec> lamps, List<WindowSpec> windows, Optional<SmokeSpec> smoke, double muffled) {
        this(lamps, windows, smoke, muffled, Optional.empty());
    }

    /** Whether the sides are thick enough to keep small shells away from the people inside. */
    public boolean armoured() {
        return armour.isPresent();
    }
}
