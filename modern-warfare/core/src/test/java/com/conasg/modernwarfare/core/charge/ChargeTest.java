package com.conasg.modernwarfare.core.charge;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.PartSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleDamage;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChargeTest {

    private static final double RADIUS = ChargeKind.ANTI_TANK_MINE.radius();

    private static VehicleState at(Vec3 position, double speed) {
        return new VehicleState(position, Quat.IDENTITY, new Vec3(0, 0, speed), Vec3.ZERO, 0, 0);
    }

    @Test
    void everyWheelSetsAMineOff() {
        for (VehicleSpec spec : List.of(Vehicles.UTILITY_TRUCK, Vehicles.LARS, Vehicles.HIMARS, Vehicles.BRADLEY, Vehicles.LEOPARD, Vehicles.PZH, Vehicles.GEPARD, Vehicles.GRIPEN)) {
            for (int i = 0; i < spec.wheels().size(); i++) {
                Vec3 hub = spec.wheels().get(i).hub();
                assertEquals(i, Tread.over(spec, at(Vec3.ZERO, 0), new Vec3(hub.x(), 0, hub.z()), RADIUS, 0.05), spec.id() + " wheel " + i);
            }
            assertEquals(-1, Tread.over(spec, at(Vec3.ZERO, 0), Vec3.ZERO, 0.1, 0.05), spec.id() + " straddles it");
            assertEquals(-1, Tread.over(spec, at(new Vec3(0, 3, 0), 0), spec.wheels().getFirst().hub().withY(0), RADIUS, 0.05), "in the air");
        }
    }

    @Test
    void noSpeedSkipsAMine() {
        VehicleSpec truck = Vehicles.UTILITY_TRUCK;
        Vec3 mine = truck.wheels().getFirst().hub().withY(0).add(0, 0, 40);
        for (double speed : new double[]{3, 17, 33, 61}) {
            boolean over = false;
            for (int tick = 0; tick < 400 && !over; tick++) {
                over = Tread.over(truck, at(new Vec3(0, 0, tick * speed / 20), speed), mine, 0.1, 0.05) >= 0;
            }
            assertTrue(over, "at " + speed);
        }
    }

    @Test
    void aTrackTouchesTheGroundBetweenItsWheels() {
        VehicleSpec tank = Vehicles.LEOPARD;
        double between = (tank.wheels().get(0).hub().z() + tank.wheels().get(2).hub().z()) / 2;
        assertTrue(Tread.over(tank, at(Vec3.ZERO, 0), new Vec3(tank.wheels().getFirst().hub().x(), 0, between), 0.05, 0.05) >= 0);
    }

    @Test
    void aMineStopsATankAndRuinsATruck() {
        VehicleDamage tank = new VehicleDamage(Vehicles.LEOPARD);
        tank.mine(2, true);
        assertTrue(tank.isBroken(part(Vehicles.LEOPARD, "track_left")) && !tank.isBroken(part(Vehicles.LEOPARD, "track_right")));
        assertTrue(tank.health() > 0.5 && tank.health() < 0.85, "tank " + tank.health());
        VehicleDamage truck = new VehicleDamage(Vehicles.UTILITY_TRUCK);
        truck.mine(0, true);
        assertTrue(truck.health() < 0.3 && !truck.isWreck(), "truck " + truck.health());
        assertEquals(1, truck.flatWheels() & 1);
        VehicleDamage stepped = new VehicleDamage(Vehicles.LEOPARD);
        stepped.mine(2, false);
        assertEquals(0, stepped.flatWheels(), "a small one does nothing to a track");
        VehicleDamage flat = new VehicleDamage(Vehicles.UTILITY_TRUCK);
        flat.mine(1, false);
        assertEquals(2, flat.flatWheels());
        assertTrue(flat.health() > 0.9);
    }

    @Test
    void twoChargesFinishATank() {
        VehicleSpec spec = Vehicles.LEOPARD;
        VehicleDamage tank = new VehicleDamage(spec);
        Vec3 side = new Vec3(spec.bounds().maxX(), 1.2, 0);
        tank.breach(side);
        assertTrue(tank.health() < 0.7 && tank.health() > 0.3, "after one " + tank.health());
        tank.breach(side);
        assertTrue(tank.health() < 0.15, "after two " + tank.health());
        VehicleDamage truck = new VehicleDamage(Vehicles.UTILITY_TRUCK);
        truck.breach(new Vec3(0.5, 1, 2));
        assertTrue(truck.isBurning());
    }

    private static int part(VehicleSpec spec, String id) {
        return spec.parts().indexOf(spec.parts().stream().filter(part -> part.id().equals(id)).map(PartSpec.class::cast).findFirst().orElseThrow());
    }

    @Test
    void aBuriedMineStillShowsALittle() {
        int depth = 0;
        for (int i = 0; i < 9; i++) {
            depth = Burial.dig(depth, false);
        }
        assertEquals(Burial.DEEPEST, depth);
        for (ChargeKind kind : ChargeKind.values()) {
            double shows = kind.height() - Burial.sunk(kind, depth);
            assertTrue(kind.isMine() ? shows > 0.01 && shows < 0.05 : shows == kind.height(), kind + " " + shows);
        }
        assertEquals(0, Burial.dig(0, true));
    }

    @Test
    void aClaymoreHitsOnlyWhatIsInFrontOfIt() {
        Vec3 from = new Vec3(0, 0.2, 0);
        Vec3 ahead = new Vec3(0, 0, 1);
        assertTrue(BallFan.damage(from, ahead, new Vec3(0, 1, 6)) >= 20);
        assertTrue(BallFan.damage(from, ahead, new Vec3(3, 1, 6)) >= 20);
        assertEquals(0, BallFan.damage(from, ahead, new Vec3(6, 1, 6)), "beside the fan");
        assertEquals(0, BallFan.damage(from, ahead, new Vec3(0, 1, -2)), "behind it");
        assertEquals(0, BallFan.damage(from, ahead, new Vec3(0, 9, 6)), "over it");
        double far = BallFan.damage(from, ahead, new Vec3(0, 1, 20));
        assertTrue(far > 2 && far < 15, "far off " + far);
        assertEquals(0, BallFan.damage(from, ahead, new Vec3(0, 1, 30)));
        assertFalse(ChargeKind.CLAYMORE.isMine());
    }

    @Test
    void smallMinesSetOffTheNextBlockAndNoFurther() {
        assertTrue(ChargeKind.ANTI_PERSONNEL_MINE.setsOff(1));
        assertFalse(ChargeKind.ANTI_PERSONNEL_MINE.setsOff(2));
        assertFalse(ChargeKind.ANTI_TANK_MINE.setsOff(1), "its blast does that by itself");
    }
}
