package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.sensing.Track;
import com.conasg.modernwarfare.core.vehicle.Threat;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.RadarBlockEntity;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.radar.ActiveRadars;
import com.conasg.modernwarfare.mc.radar.Emitters;
import com.conasg.modernwarfare.mc.radar.Iff;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What an aircraft's own sensors know of anything that is after it. Missiles and sights report themselves with
 * {@link #note} every tick, and are forgotten soon after they stop. The crew are told.
 */
public final class ThreatWatch {

    private static final int KEEPS = 3;
    private static final int LOOKS_FOR_RADARS = 10;
    /** A plane can see somebody with its radar and hold them in its sight at once. */
    private static final long BESIDE_LOCK = 1L << 40;

    private final VehicleEntity vehicle;
    private final Map<Long, Seen> seen = new HashMap<>();
    private boolean told;

    private record Seen(Threat threat, int until) {
    }

    ThreatWatch(VehicleEntity vehicle) {
        this.vehicle = vehicle;
    }

    /** Server to the crew, every tick while there is anything, and once when there no longer is. */
    public record Threats(List<Threat> all) implements CustomPacketPayload {
        public static final Type<Threats> TYPE = new Type<>(ModernWarfare.id("threats"));
        private static final StreamCodec<RegistryFriendlyByteBuf, Threat> ONE = StreamCodec.of((buf, threat) -> {
            buf.writeEnum(threat.kind());
            Vec3.STREAM_CODEC.encode(buf, Conv.mc(threat.position()));
            Vec3.STREAM_CODEC.encode(buf, Conv.mc(threat.velocity()));
        }, buf -> new Threat(buf.readEnum(Threat.Kind.class), Conv.core(Vec3.STREAM_CODEC.decode(buf)),
                Conv.core(Vec3.STREAM_CODEC.decode(buf))));
        static final StreamCodec<RegistryFriendlyByteBuf, Threats> CODEC =
                ONE.apply(ByteBufCodecs.list()).map(Threats::new, Threats::all);

        @Override
        public Type<Threats> type() {
            return TYPE;
        }
    }

    static void register() {
        PayloadTypeRegistry.clientboundPlay().register(Threats.TYPE, Threats.CODEC);
    }

    /** @param velocity blocks per second */
    public void note(Threat.Kind kind, Entity from, Vec3 velocity) {
        note(kind, from.getId(), from.position(), velocity, KEEPS);
    }

    private void note(Threat.Kind kind, long id, Vec3 at, Vec3 velocity, int keeps) {
        seen.put(id, new Seen(new Threat(kind, Conv.core(at), Conv.core(velocity)), vehicle.tickCount + keeps));
    }

    public List<Threat> all() {
        return seen.values().stream().map(Seen::threat).toList();
    }

    /** The one to worry about most, or null. */
    @Nullable
    public Threat worst(VehicleState state) {
        return all().stream().max(Comparator.comparingInt((Threat one) -> one.kind().ordinal()).thenComparingDouble(one -> -one.seconds(state.position(), state.velocity()))).orElse(null);
    }

    void tick(ServerLevel level) {
        if (vehicle.isWorthShootingDown() && vehicle.tickCount % LOOKS_FOR_RADARS == 0) {
            for (RadarBlockEntity radar : ActiveRadars.allIn(level)) {
                if (!radar.isFriendly(vehicle.getId()) && sees(radar)) {
                    note(Threat.Kind.RADAR, Emitters.idOf(radar.getBlockPos()), Vec3.atCenterOf(radar.getBlockPos()),
                            Vec3.ZERO, LOOKS_FOR_RADARS + KEEPS);
                }
            }
            for (AirSensors other : AirSensors.switchedOn(level)) {
                VehicleEntity plane = other.vehicle();
                if (plane != vehicle && other.sees(vehicle) && !Iff.isFriendly(AirSensors.teamOf(plane), vehicle)) {
                    note(Threat.Kind.RADAR, plane.getId() | BESIDE_LOCK, plane.position(), Conv.mc(plane.state().velocity()), LOOKS_FOR_RADARS + KEEPS);
                }
            }
        }
        seen.values().removeIf(one -> one.until < vehicle.tickCount);
        if (seen.isEmpty() && !told) {
            return;
        }
        told = !seen.isEmpty();
        Threats news = new Threats(all());
        for (Entity aboard : vehicle.getPassengers()) {
            if (aboard instanceof ServerPlayer player && ServerPlayNetworking.canSend(player, Threats.TYPE)) {
                ServerPlayNetworking.send(player, news);
            }
        }
    }

    private boolean sees(RadarBlockEntity radar) {
        for (Track track : radar.tracks()) {
            if (track.id() == vehicle.getId()) {
                return true;
            }
        }
        return false;
    }
}
