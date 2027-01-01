package com.conasg.modernwarfare.mc.stance;

import com.conasg.modernwarfare.core.stance.Dive;
import com.conasg.modernwarfare.core.stance.LyingBody;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.parachute.Parachutes;
import com.conasg.modernwarfare.mc.ragdoll.Ragdolls;
import com.conasg.modernwarfare.mc.vehicle.OnFoot;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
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

        int modernWarfare$dive();

        void modernWarfare$setDive(int ticks);
    }

    /** Player to server: lie down, diving or not, or get up. */
    public record Lie(boolean down, boolean dives) implements CustomPacketPayload {
        public static final Type<Lie> TYPE = new Type<>(ModernWarfare.id("lie_down"));
        static final StreamCodec<RegistryFriendlyByteBuf, Lie> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Lie::down, ByteBufCodecs.BOOL, Lie::dives, Lie::new);

        @Override
        public Type<Lie> type() {
            return TYPE;
        }
    }

    /** On somebody who dives, for everybody else who sees them. */
    private static final AttachmentType<Boolean> DIVES = AttachmentRegistry.create(ModernWarfare.id("dives"),
            b -> b.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.allButTarget()));
    /** Ticks for which they slide after landing, and the longest a dive can last, off a cliff. */
    private static final int SLIDES = 6;
    private static final int LONGEST = 200;

    private Lying() {
    }

    public static void register() {
        PayloadTypeRegistry.serverboundPlay().register(Lie.TYPE, Lie.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Lie.TYPE, (p, ctx) -> {
            boolean down = p.down() && isAble(ctx.player());
            boolean dives = down && p.dives() && !wants(ctx.player()) && !ctx.player().isCrouching();
            want(ctx.player(), down);
            if (dives) {
                dive(ctx.player());
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> server.getPlayerList().getPlayers().forEach(player -> {
            check(player);
            follow(player);
        }));
    }

    /** Gets somebody up who can no longer lie where they are. */
    public static void check(Player player) {
        if (wants(player) && !isAble(player)) {
            want(player, false);
        }
    }

    /** Somebody throws themself down. From now on they are as low as somebody who lies there, and pass under what that one would. */
    public static void dive(Player player) {
        want(player, true);
        setDive(player, 1);
        player.setPose(Pose.SWIMMING);
        if (!player.level().isClientSide()) {
            player.setAttached(DIVES, true);
        }
    }

    public static boolean isDiving(Player player) {
        return diveOf(player) > 0 || player.getAttachedOrElse(DIVES, false);
    }

    /** Ticks since the dive began, or 0. Only for the server and the player's own game. */
    public static int diveOf(Player player) {
        return player instanceof Holder holder ? holder.modernWarfare$dive() : 0;
    }

    public static void setDive(Player player, int ticks) {
        if (player instanceof Holder holder) {
            holder.modernWarfare$setDive(ticks);
        }
    }

    /** The server's side of a dive: when they hit the ground, and when it is over. */
    private static void follow(ServerPlayer player) {
        int dive = diveOf(player);
        if (dive <= 0) {
            return;
        }
        // Counted from the ground again once they have landed, above all that a flight can take
        boolean landed = dive > LONGEST;
        if (!wants(player) || dive == LONGEST || dive >= LONGEST + SLIDES) {
            setDive(player, 0);
            player.removeAttached(DIVES);
        } else if (!landed && dive > Dive.LEAVES + 1 && player.onGround()) {
            land(player);
            setDive(player, LONGEST + 1);
        } else {
            setDive(player, dive + 1);
        }
    }

    private static void land(ServerPlayer player) {
        BlockState ground = player.getBlockStateOn();
        if (ground.isAir()) {
            return;
        }
        SoundType sound = ground.getSoundType();
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound.getFallSound(), SoundSource.PLAYERS, 0.7f * sound.getVolume(), 0.8f * sound.getPitch());
        player.level().sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), player.getX(), player.getY() + 0.1, player.getZ(), 14, 0.35, 0.05, 0.35, 0.05);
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
