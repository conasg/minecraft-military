package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.sensing.FarSpark;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.flight.FarSparks;
import com.conasg.overpressure.mc.network.RemoteViews;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/** Working a turret, and what everyone nearby sees and hears of its shells. */
public final class ShellPayloads {

    /** How far off a shot can be heard. */
    public static final double HEARD = 400.0;

    private static final StreamCodec<RegistryFriendlyByteBuf, ShellKind> KIND = StreamCodec.of(
            RegistryFriendlyByteBuf::writeEnum, buf -> buf.readEnum(ShellKind.class));

    private ShellPayloads() {
    }

    /**
     * Gunner or commander to server, every tick at the sight, or the crew of an aircraft, all the time. The angles are the
     * game's own.
     *
     * @param beside whether the machine gun beside the cannon should fire. In an aircraft, whether they look through the camera
     */
    public record Aim(float yaw, float pitch, boolean fire, boolean beside, ShellKind kind) implements CustomPacketPayload {
        public static final Type<Aim> TYPE = new Type<>(ModernWarfare.id("turret_aim"));
        static final StreamCodec<RegistryFriendlyByteBuf, Aim> CODEC = StreamCodec.composite(
                ByteBufCodecs.FLOAT, Aim::yaw, ByteBufCodecs.FLOAT, Aim::pitch, ByteBufCodecs.BOOL, Aim::fire,
                ByteBufCodecs.BOOL, Aim::beside, KIND, Aim::kind, Aim::new);

        @Override
        public Type<Aim> type() {
            return TYPE;
        }
    }

    /** Loader to server, every tick that the button is held down. */
    public record Load() implements CustomPacketPayload {
        public static final Type<Load> TYPE = new Type<>(ModernWarfare.id("turret_load"));
        static final StreamCodec<RegistryFriendlyByteBuf, Load> CODEC = StreamCodec.unit(new Load());

        @Override
        public Type<Load> type() {
            return TYPE;
        }
    }

    /** The number of a shell fired in a high arc. It flies as an entity, so only the gun is to be seen and heard. */
    public static final int LOBBED = -1;

    /**
     * Server to everyone near: a shell left a gun.
     *
     * @param quiet whether a suppressor hides the flash and most of the noise
     */
    public record Shot(int id, int vehicle, ShellKind kind, Vec3 muzzle, Vec3 velocity, boolean quiet) implements CustomPacketPayload {
        public static final Type<Shot> TYPE = new Type<>(ModernWarfare.id("shell_shot"));
        static final StreamCodec<RegistryFriendlyByteBuf, Shot> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Shot::id, ByteBufCodecs.VAR_INT, Shot::vehicle, KIND, Shot::kind,
                Vec3.STREAM_CODEC, Shot::muzzle, Vec3.STREAM_CODEC, Shot::velocity, ByteBufCodecs.BOOL, Shot::quiet, Shot::new);

        public Shot(int id, int vehicle, ShellKind kind, Vec3 muzzle, Vec3 velocity) {
            this(id, vehicle, kind, muzzle, velocity, false);
        }

        @Override
        public Type<Shot> type() {
            return TYPE;
        }
    }

    /**
     * Server to everyone near: a shell met something.
     *
     * @param out     which way the surface faces
     * @param block   the state number of the block it struck, or 0
     * @param flesh   whether it struck a creature
     * @param stopped whether that was the end of it
     * @param through whether it got through a vehicle's side
     */
    public record Burst(int id, ShellKind kind, Vec3 at, Vec3 out, int block, boolean flesh, boolean stopped,
                        boolean through)
            implements CustomPacketPayload {
        public static final Type<Burst> TYPE = new Type<>(ModernWarfare.id("shell_burst"));
        static final StreamCodec<RegistryFriendlyByteBuf, Burst> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Burst::id, KIND, Burst::kind, Vec3.STREAM_CODEC, Burst::at,
                Vec3.STREAM_CODEC, Burst::out, ByteBufCodecs.VAR_INT, Burst::block, ByteBufCodecs.BOOL, Burst::flesh,
                ByteBufCodecs.BOOL, Burst::stopped, ByteBufCodecs.BOOL, Burst::through, Burst::new);

        @Override
        public Type<Burst> type() {
            return TYPE;
        }
    }

    public static void tell(ServerLevel level, Vec3 at, CustomPacketPayload what) {
        if (what instanceof Shot shot && !shot.quiet) {
            (shot.id == LOBBED ? Optional.of(FarSpark.MUZZLE) : FarSpark.of(shot.kind, shot.id))
                    .ifPresent(spark -> FarSparks.add(level, spark, at, shot.velocity, HEARD));
        }
        for (ServerPlayer player : level.players()) {
            if (RemoteViews.distanceSq(player, at.x, at.y, at.z) <= HEARD * HEARD
                    && ServerPlayNetworking.canSend(player, what.type())) {
                ServerPlayNetworking.send(player, what);
            }
        }
    }

    static void register() {
        Shells.register();
        FallingTreeEntity.register();
        PayloadTypeRegistry.serverboundPlay().register(Aim.TYPE, Aim.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Load.TYPE, Load.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Shot.TYPE, Shot.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Burst.TYPE, Burst.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Load.TYPE, (p, ctx) -> {
            VehicleTurret turret = ctx.player().getVehicle() instanceof VehicleEntity vehicle ? vehicle.turret() : null;
            if (turret != null) {
                turret.load(ctx.player());
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(Aim.TYPE, (p, ctx) -> {
            if (!(ctx.player().getVehicle() instanceof VehicleEntity vehicle) || !Float.isFinite(p.yaw() + p.pitch())) {
                return;
            }
            if (vehicle.turret() != null) {
                vehicle.turret().hold(ctx.player(), p.yaw(), p.pitch(), p.fire(), p.beside(), p.kind());
            } else if (vehicle.arms() != null) {
                vehicle.arms().hold(ctx.player(), p.yaw(), p.pitch(), p.fire(), p.beside(), p.kind());
            }
        });
    }
}
