package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.ModernWarfare;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.InteractionResult;

/** What drivers tell the server, and what the server tells everyone else. */
public final class VehiclePayloads {

    private VehiclePayloads() {
    }

    /** Driver to server, every tick: where my vehicle has got to. */
    public record Drive(int vehicle, VehicleState state) implements CustomPacketPayload {
        public static final Type<Drive> TYPE = new Type<>(ModernWarfare.id("vehicle_drive"));
        static final StreamCodec<RegistryFriendlyByteBuf, Drive> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeVarInt(p.vehicle);
                    write(buf, p.state);
                },
                buf -> new Drive(buf.readVarInt(), read(buf)));

        @Override
        public Type<Drive> type() {
            return TYPE;
        }
    }

    /**
     * Server to everyone watching.
     *
     * @param jump whether to go there at once, driver included, instead of gliding
     */
    public record Move(int vehicle, VehicleState state, boolean jump) implements CustomPacketPayload {
        public static final Type<Move> TYPE = new Type<>(ModernWarfare.id("vehicle_move"));
        static final StreamCodec<RegistryFriendlyByteBuf, Move> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeVarInt(p.vehicle);
                    write(buf, p.state);
                    buf.writeBoolean(p.jump);
                },
                buf -> new Move(buf.readVarInt(), read(buf), buf.readBoolean()));

        @Override
        public Type<Move> type() {
            return TYPE;
        }
    }

    /** Server to driver, whose game runs the physics: something shoved you. {@code at} is in the vehicle's space. */
    public record Push(int vehicle, Vec3 impulse, Vec3 at) implements CustomPacketPayload {
        public static final Type<Push> TYPE = new Type<>(ModernWarfare.id("vehicle_push"));
        static final StreamCodec<RegistryFriendlyByteBuf, Push> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeVarInt(p.vehicle);
                    for (double v : new double[] {p.impulse.x(), p.impulse.y(), p.impulse.z(), p.at.x(), p.at.y(), p.at.z()}) {
                        buf.writeFloat((float) v);
                    }
                },
                buf -> new Push(buf.readVarInt(), new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat()),
                        new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat())));

        @Override
        public Type<Push> type() {
            return TYPE;
        }
    }

    /** Occupant to server: move me to the next free seat. */
    public record SwitchSeat() implements CustomPacketPayload {
        public static final Type<SwitchSeat> TYPE = new Type<>(ModernWarfare.id("vehicle_switch_seat"));
        static final StreamCodec<RegistryFriendlyByteBuf, SwitchSeat> CODEC = StreamCodec.unit(new SwitchSeat());

        @Override
        public Type<SwitchSeat> type() {
            return TYPE;
        }
    }

    public static void register() {
        VehicleSeats.register();
        // Someone sitting inside is often what the crosshair finds first. Reach past them to the vehicle.
        UseEntityCallback.EVENT.register((player, level, hand, target, hit) ->
                target.getVehicle() instanceof VehicleEntity vehicle && !player.isPassenger()
                        ? vehicle.interact(player, hand, vehicle.position()) : InteractionResult.PASS);
        PayloadTypeRegistry.serverboundPlay().register(Drive.TYPE, Drive.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(SwitchSeat.TYPE, SwitchSeat.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Move.TYPE, Move.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Push.TYPE, Push.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Drive.TYPE, (payload, ctx) -> {
            if (ctx.player().getVehicle() instanceof VehicleEntity vehicle && vehicle.getId() == payload.vehicle()) {
                vehicle.driveTo(ctx.player(), payload.state());
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(SwitchSeat.TYPE, (payload, ctx) -> {
            if (ctx.player().getVehicle() instanceof VehicleEntity vehicle) {
                vehicle.nextSeat(ctx.player());
            }
        });
    }

    private static void write(RegistryFriendlyByteBuf buf, VehicleState s) {
        buf.writeDouble(s.position().x());
        buf.writeDouble(s.position().y());
        buf.writeDouble(s.position().z());
        for (double v : new double[] {s.rotation().x(), s.rotation().y(), s.rotation().z(), s.rotation().w(),
                s.velocity().x(), s.velocity().y(), s.velocity().z(), s.spin().x(), s.spin().y(), s.spin().z(),
                s.steer(), s.throttle()}) {
            buf.writeFloat((float) v);
        }
    }

    private static VehicleState read(RegistryFriendlyByteBuf buf) {
        Vec3 position = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        Quat rotation = new Quat(buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat());
        Vec3 velocity = new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat());
        Vec3 spin = new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat());
        return new VehicleState(position, rotation, velocity, spin, buf.readFloat(), buf.readFloat());
    }
}
