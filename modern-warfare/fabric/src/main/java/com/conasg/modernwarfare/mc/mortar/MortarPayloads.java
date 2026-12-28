package com.conasg.modernwarfare.mc.mortar;

import com.conasg.modernwarfare.mc.ModernWarfare;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;

/** Turning a mortar's wheels, and what everyone nearby sees and hears of its shots. */
public final class MortarPayloads {

    private MortarPayloads() {
    }

    /** From the player at the sight, every tick. Above 0 is to the left, and further. */
    public record Crank(int mortar, int left, int further, boolean leave) implements CustomPacketPayload {
        public static final Type<Crank> TYPE = new Type<>(ModernWarfare.id("mortar_crank"));
        static final StreamCodec<RegistryFriendlyByteBuf, Crank> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Crank::mortar, ByteBufCodecs.VAR_INT, Crank::left, ByteBufCodecs.VAR_INT, Crank::further,
                ByteBufCodecs.BOOL, Crank::leave, Crank::new);

        @Override
        public Type<Crank> type() {
            return TYPE;
        }
    }

    /** Server to everyone near: a round left the tube. */
    public record Shot(Vec3 muzzle, Vec3 way) implements CustomPacketPayload {
        public static final Type<Shot> TYPE = new Type<>(ModernWarfare.id("mortar_shot"));
        static final StreamCodec<RegistryFriendlyByteBuf, Shot> CODEC = StreamCodec.composite(
                Vec3.STREAM_CODEC, Shot::muzzle, Vec3.STREAM_CODEC, Shot::way, Shot::new);

        @Override
        public Type<Shot> type() {
            return TYPE;
        }
    }

    public static void register() {
        PayloadTypeRegistry.serverboundPlay().register(Crank.TYPE, Crank.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Shot.TYPE, Shot.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Crank.TYPE, (p, ctx) -> {
            if (ctx.player().level().getEntity(p.mortar()) instanceof MortarEntity mortar) {
                mortar.hold(ctx.player(), p.left(), p.further(), p.leave());
            }
        });
    }
}
