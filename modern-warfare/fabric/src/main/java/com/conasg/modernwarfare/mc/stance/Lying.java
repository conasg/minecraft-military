package com.conasg.modernwarfare.mc.stance;

import com.conasg.modernwarfare.core.stance.LyingBody;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.parachute.Parachutes;
import com.conasg.modernwarfare.mc.ragdoll.Ragdolls;
import com.conasg.modernwarfare.mc.vehicle.OnFoot;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Lying on the ground. It is the game's own pose for crawling, which everybody is told of anyway, and which it also takes by
 * itself where the ceiling is low. Here it is taken because somebody wants it: their own game and the server each remember
 * that, and {@code PlayerMixin} puts them down.
 */
public final class Lying {

    /** Kept by every player. */
    public interface Holder {
        boolean modernWarfare$wantsToLie();

        void modernWarfare$wantToLie(boolean wants);
    }

    /** Player to server: lie down, or get up. */
    public record Lie(boolean down) implements CustomPacketPayload {
        public static final Type<Lie> TYPE = new Type<>(ModernWarfare.id("lie_down"));
        static final StreamCodec<RegistryFriendlyByteBuf, Lie> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Lie::down, Lie::new);

        @Override
        public Type<Lie> type() {
            return TYPE;
        }
    }

    private Lying() {
    }

    public static void register() {
        PayloadTypeRegistry.serverboundPlay().register(Lie.TYPE, Lie.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Lie.TYPE, (p, ctx) -> want(ctx.player(), p.down() && isAble(ctx.player())));
        ServerTickEvents.END_SERVER_TICK.register(server -> server.getPlayerList().getPlayers().forEach(Lying::check));
    }

    /** Gets somebody up who can no longer lie where they are. */
    public static void check(Player player) {
        if (wants(player) && !isAble(player)) {
            want(player, false);
        }
    }

    public static boolean wants(Player player) {
        return player instanceof Holder holder && holder.modernWarfare$wantsToLie();
    }

    public static void want(Player player, boolean down) {
        if (player instanceof Holder holder) {
            holder.modernWarfare$wantToLie(down);
        }
        if (down) {
            player.setSprinting(false);
        }
    }

    public static boolean isAble(Player player) {
        return player.isAlive() && !Ragdolls.is(player) && !player.isSpectator() && !player.isPassenger() && !player.isSleeping() && !player.isInWater() && !player.isFallFlying()
                && !player.getAbilities().flying && OnFoot.of(player) == null && Parachutes.of(player) == null;
    }

    /** Whether somebody is down on the ground, by their own wish or under a low ceiling. */
    public static boolean is(Entity who) {
        return who instanceof Player && !Ragdolls.is(who) && who.isVisuallyCrawling() && !who.isPassenger();
    }

    /** What share of the way from one point to another meets somebody who lies there, or infinity. */
    public static double struck(LivingEntity who, Vec3 from, Vec3 to) {
        return LyingBody.struck(Conv.core(who.position()), who.yBodyRot, Conv.core(from), Conv.core(to));
    }

    public static boolean isHead(LivingEntity who, Vec3 where) {
        return LyingBody.isHead(Conv.core(who.position()), who.yBodyRot, Conv.core(where));
    }
}
