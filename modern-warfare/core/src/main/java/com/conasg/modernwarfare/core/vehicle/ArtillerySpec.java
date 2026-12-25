package com.conasg.modernwarfare.core.vehicle;

/**
 * What lets a turret's gun throw shells in a high arc at something far out of sight. The charge behind each shell is
 * whatever the distance needs, as real crews do by adding or leaving out bags of powder.
 *
 * @param fastest  blocks per second with the biggest charge, which decides how far it reaches
 * @param nearest  anything closer has to be shot at through the sight
 * @param flattest the lowest arc it uses, in degrees
 * @param steepest the highest
 * @param scatter  shells land within this many blocks of where they are aimed, at no distance at all
 * @param drift    and this many more for each block of the way
 */
public record ArtillerySpec(double fastest, double nearest, double flattest, double steepest, double scatter, double drift) {

    /** How far off shells may land at this range. */
    public double scatterAt(double range) {
        return scatter + drift * range;
    }

    /** How far it reaches to something as high as itself. */
    public double furthest() {
        return fastest * fastest / ShellKind.GRAVITY;
    }
}
