package com.conasg.modernwarfare.mc.launch;

import com.conasg.modernwarfare.mc.inventory.WarfareMagazine;

/** A block entity that throws rounds straight up out of its block. */
public interface LaunchTube {

    WarfareMagazine magazine();

    TubeDoors doors();
}
