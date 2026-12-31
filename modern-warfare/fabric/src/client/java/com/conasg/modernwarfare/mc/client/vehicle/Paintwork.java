package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.vehicle.VehiclePaint;
import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;

import java.util.EnumMap;
import java.util.Map;

/** The paint on one kind of vehicle, shared by all its meshes. Say what the next one drawn wears before drawing it. */
final class Paintwork {

    private final Map<VehiclePaint, RenderType> coats = new EnumMap<>(VehiclePaint.class);
    private RenderType coat;

    Paintwork(String vehicle) {
        for (VehiclePaint paint : VehiclePaint.values()) {
            coats.put(paint, RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/" + paint.texture(vehicle) + ".png")));
        }
        coat = coats.get(VehiclePaint.FACTORY);
    }

    void wear(VehiclePaint paint) {
        coat = coats.get(paint);
    }

    RenderType coat() {
        return coat;
    }
}
