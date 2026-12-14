package com.conasg.modernwarfare.mc.monitor;

import com.conasg.modernwarfare.mc.DroneType;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** Synced telemetry row for a drone within radio range of a command-post monitor. */
public record DroneTrack(
        int entityId,
        DroneType droneType,
        int x,
        int y,
        int z,
        float battery,
        float signal,
        boolean hasPayload,
        boolean friendly,
        String pilotName
) {

    public static final Codec<DroneTrack> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.fieldOf("Id").forGetter(DroneTrack::entityId),
            Codec.STRING.xmap(DroneTrack::parseType, Enum::name).fieldOf("Type").forGetter(DroneTrack::droneType),
            Codec.INT.fieldOf("X").forGetter(DroneTrack::x),
            Codec.INT.fieldOf("Y").forGetter(DroneTrack::y),
            Codec.INT.fieldOf("Z").forGetter(DroneTrack::z),
            Codec.FLOAT.fieldOf("Bat").forGetter(DroneTrack::battery),
            Codec.FLOAT.fieldOf("Sig").forGetter(DroneTrack::signal),
            Codec.BOOL.optionalFieldOf("Pay", false).forGetter(DroneTrack::hasPayload),
            Codec.BOOL.optionalFieldOf("Fri", false).forGetter(DroneTrack::friendly),
            Codec.STRING.optionalFieldOf("Pilot", "").forGetter(DroneTrack::pilotName)
    ).apply(instance, DroneTrack::new));

    private static DroneType parseType(String name) {
        try {
            return DroneType.valueOf(name);
        } catch (IllegalArgumentException ignored) {
            return DroneType.SURVEILLANCE;
        }
    }

    public boolean inUse() {
        return pilotName != null && !pilotName.isEmpty();
    }
}
