package com.conasg.modernwarfare.core.vehicle;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class VehiclePaintTest {

    @Test
    void namesLeadBackToThePaint() {
        for (VehiclePaint paint : VehiclePaint.values()) {
            assertEquals(paint, VehiclePaint.byId(paint.id()));
            assertEquals(paint, VehiclePaint.of(paint.ordinal()));
        }
    }

    @Test
    void anythingUnknownIsAsTheFactoryMadeIt() {
        assertEquals(VehiclePaint.FACTORY, VehiclePaint.byId("zebra"));
        assertEquals(VehiclePaint.FACTORY, VehiclePaint.of(-1));
        assertEquals(VehiclePaint.FACTORY, VehiclePaint.of(99));
        assertEquals("leopard", VehiclePaint.FACTORY.texture("leopard"));
        assertEquals("leopard_arctic", VehiclePaint.ARCTIC.texture("leopard"));
    }
}
