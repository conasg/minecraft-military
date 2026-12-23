package com.conasg.modernwarfare.core.vehicle;

/**
 * A place for a chest or barrel.
 *
 * @param box  where the chest goes, in the vehicle's space
 * @param seat the seat that has to be empty for it, or -1
 */
public record CargoSpec(Box box, int seat) {
}
