package com.conasg.overpressure.mc.api;

/** For an entity that gives off radiation, such as a vehicle carrying uranium. Lead shielding is up to the entity. */
public interface RadiationSource {

    /** What it gives off, in microsieverts per hour. */
    float radiationUSvH();
}
