package com.conasg.modernwarfare.core.vehicle;

import java.util.List;
import java.util.Optional;

/**
 * Things the crew switch on, open and fire.
 *
 * @param lamps the main pair first, left then right: those are what lights the road
 */
public record Fittings(List<LampSpec> lamps, List<WindowSpec> windows, Optional<SmokeSpec> smoke) {

    public Fittings {
        lamps = List.copyOf(lamps);
        windows = List.copyOf(windows);
    }
}
