package com.conasg.modernengineering.core;

/**
 * State of one end of a cable: either {@code PINNED} to a block face or {@code FREE} (dangling loose).
 */
public record CableEndpoint(
        boolean pinned,
        BlockCoord anchorBlock,
        Vec3d pinPoint,
        Vec3d pinNormal
) {

    public static CableEndpoint pinned(BlockCoord anchorBlock, Vec3d pinPoint, Vec3d pinNormal) {
        Vec3d n = pinNormal.lengthSq() > 1.0e-9 ? pinNormal.normalized() : Vec3d.UP;
        return new CableEndpoint(true, anchorBlock, pinPoint, n);
    }

    public static CableEndpoint free() {
        return new CableEndpoint(false, null, null, null);
    }
}
