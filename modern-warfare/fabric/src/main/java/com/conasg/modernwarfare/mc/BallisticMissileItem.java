package com.conasg.modernwarfare.mc;

import com.conasg.modernwarfare.core.warhead.Warhead;

import java.util.function.Supplier;

/**
 * A loadable ballistic-missile round. Same warhead-carrying contract as the cruise rounds (the
 * item IS the warhead choice), but a distinct type so each tube only takes its own ammunition:
 * the ballistic tube accepts only these, the cruise tube rejects them.
 */
public class BallisticMissileItem extends CruiseMissileItem {

    public BallisticMissileItem(Properties properties, Supplier<Warhead> warheadFactory) {
        super(properties, warheadFactory);
    }
}
