package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.mc.ModernWarfare;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityDataRegistry;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.syncher.EntityDataSerializer;

import java.util.Collections;
import java.util.List;

/**
 * Who sits where: one entity id for each seat, or {@link #EMPTY}. The game only keeps a list of passengers in the
 * order they got in, which says nothing about seats.
 */
final class VehicleSeats {

    static final int EMPTY = -1;
    static final EntityDataSerializer<List<Integer>> SERIALIZER =
            EntityDataSerializer.forValueType(ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(64)));

    private VehicleSeats() {
    }

    /** Also carries how badly a vehicle is hurt, which is a list of numbers too. */
    static void register() {
        FabricEntityDataRegistry.register(ModernWarfare.id("vehicle_seats"), SERIALIZER);
    }

    static List<Integer> empty(int count) {
        return Collections.nCopies(count, EMPTY);
    }
}
