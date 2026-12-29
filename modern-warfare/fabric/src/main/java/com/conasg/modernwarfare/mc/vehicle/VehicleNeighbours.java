package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.vehicle.DriverInput;
import com.conasg.modernwarfare.core.vehicle.Encounters;
import com.conasg.modernwarfare.core.vehicle.Ground;
import com.conasg.modernwarfare.core.vehicle.VehicleBody;

import java.util.List;

/** Finds the other vehicles one may run into. {@link Encounters} does the rest. */
final class VehicleNeighbours {

    private static final double REACH = 1.0;
    private static final double MOVING = 0.06;

    private final VehicleEntity vehicle;
    private final Encounters encounters = new Encounters();

    VehicleNeighbours(VehicleEntity vehicle) {
        this.vehicle = vehicle;
    }

    private List<VehicleEntity> near() {
        return vehicle.level().getEntitiesOfClass(VehicleEntity.class, vehicle.getBoundingBox().inflate(REACH),
                other -> other != vehicle && !other.isRemoved() && !VehicleHold.areOneInTheOther(vehicle, other));
    }

    boolean isAnyClose() {
        return !near().isEmpty();
    }

    boolean isAnyMovingClose() {
        return near().stream().anyMatch(other -> other.state().velocity().length() > MOVING
                || other.lastVelocity().length() > MOVING);
    }

    void tick(VehicleBody body, DriverInput input, Ground ground) {
        encounters.tick(body, input, ground, near().stream().map(other -> new Encounters.Other(
                other.getId(), other.spec(), other.state(), other.lastVelocity())).toList());
        if (!vehicle.spec().flies()) {
            vehicle.hold.guide(body);
        }
    }
}
