package com.conasg.modernwarfare.mc.medic;

import com.conasg.modernwarfare.core.medic.Defibrillator;
import com.conasg.modernwarfare.core.medic.LastMoments;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareConfig;
import com.conasg.modernwarfare.mc.ragdoll.Ragdolls;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Whoever would die lies there wounded for a while first. To the game they are still alive, with all they carry. They can do
 * nothing, and nothing more happens to them, until somebody brings them back, their time is up or they give up. What kills for
 * good ({@link #isFinal}) leaves no time.
 */
public final class Wounds {

    /** How long somebody has. Every game is told, and counts for itself. */
    public record Time(long until, int whole) {
        static final StreamCodec<RegistryFriendlyByteBuf, Time> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, Time::until, ByteBufCodecs.VAR_INT, Time::whole, Time::new);

        /** What share is left at this moment of the level's time. */
        public double left(double now) {
            return Math.clamp((until - now) / Math.max(1, whole), 0, 1);
        }
    }

    /** Player to server: no more waiting. */
    public record GiveUp() implements CustomPacketPayload {
        public static final Type<GiveUp> TYPE = new Type<>(ModernWarfare.id("give_up"));
        public static final GiveUp INSTANCE = new GiveUp();
        static final StreamCodec<RegistryFriendlyByteBuf, GiveUp> CODEC = StreamCodec.unit(INSTANCE);

        @Override
        public Type<GiveUp> type() {
            return TYPE;
        }
    }

    private static final TagKey<DamageType> NO_REVIVAL = TagKey.create(Registries.DAMAGE_TYPE, ModernWarfare.id("no_revival"));
    private static final AttachmentType<Time> TIME = AttachmentRegistry.create(ModernWarfare.id("wounded"), b -> b.syncWith(Time.CODEC, AttachmentSyncPredicate.all()));
    /** What struck each of them down, which is what they die of. */
    private static final Map<UUID, DamageSource> CAUSES = new ConcurrentHashMap<>();

    private Wounds() {
    }

    public static void register() {
        PayloadTypeRegistry.serverboundPlay().register(GiveUp.TYPE, GiveUp.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(GiveUp.TYPE, (p, ctx) -> finish(ctx.player(), null));
        ServerLivingEntityEvents.ALLOW_DEATH.register((who, source, amount) -> !(who instanceof ServerPlayer player) || !fell(player, source, amount));
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((who, source, amount) -> {
            if (!is(who)) {
                return true;
            }
            if (isFinal(source, amount)) {
                finish((ServerPlayer) who, source);
            }
            return false;
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
                Time time = time(player);
                if (time != null && !player.gameMode.getGameModeForPlayer().isSurvival()) {
                    revive(player);
                    continue;
                }
                // Somebody who was carried off, into a seat or another world, has nobody to help them there
                if (time != null && (player.level().getGameTime() >= time.until || !Ragdolls.is(player))) {
                    finish(player, null);
                }
            }
        });
        // Leaving the game is no way out
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> finish(handler.player, null));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> CAUSES.clear());
    }

    /** Whether somebody lies there wounded, in any game. */
    public static boolean is(@Nullable Entity who) {
        return who instanceof Player player && player.hasAttached(TIME);
    }

    @Nullable
    public static Time time(Player player) {
        return player.getAttached(TIME);
    }

    /** Whether this leaves nothing to save. */
    private static boolean isFinal(DamageSource source, float amount) {
        return amount >= LastMoments.FATAL || source.is(NO_REVIVAL) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || (source.getDirectEntity() instanceof VehicleEntity && source.is(DamageTypeTags.IS_EXPLOSION));
    }

    /** @return whether they only fell, where they would have died */
    private static boolean fell(ServerPlayer player, DamageSource source, float amount) {
        int ticks = ModernWarfareConfig.woundedSeconds() * 20;
        if (ticks <= 0 || isFinal(source, amount) || hasTotem(player) || (player.getVehicle() instanceof VehicleEntity vehicle && !vehicle.mayLeave())) {
            return false;
        }
        player.stopRiding();
        player.stopSleeping();
        player.stopFallFlying();
        if (!Ragdolls.is(player) && !Ragdolls.canFall(player)) {
            return false;
        }
        player.setHealth(1);
        CAUSES.put(player.getUUID(), source);
        player.setAttached(TIME, new Time(player.level().getGameTime() + ticks, ticks));
        Ragdolls.fell(player);
        return true;
    }

    /** The game's own way out comes first. */
    private static boolean hasTotem(ServerPlayer player) {
        return player.getMainHandItem().has(DataComponents.DEATH_PROTECTION) || player.getOffhandItem().has(DataComponents.DEATH_PROTECTION);
    }

    /** They die of their wounds, or of whatever found them lying there. */
    private static void finish(ServerPlayer player, @Nullable DamageSource by) {
        if (!is(player)) {
            return;
        }
        DamageSource cause = CAUSES.remove(player.getUUID());
        player.removeAttached(TIME);
        if (!player.isAlive()) {
            return;
        }
        DamageSource source = by != null ? by : cause != null ? cause : player.damageSources().generic();
        player.getCombatTracker().recordDamage(source, 1); // it has long forgotten the shot, and would not name who fired it
        player.setHealth(0);
        player.die(source);
    }

    /** Somebody has brought them back. */
    static void revive(ServerPlayer player) {
        CAUSES.remove(player.getUUID());
        player.removeAttached(TIME);
        player.setHealth(Defibrillator.HEALTH);
        player.clearFire();
        player.setAirSupply(player.getMaxAirSupply());
        player.resetFallDistance();
        Ragdolls.wake(player);
    }

    /** The wounded player somebody looks at from close by, in any game, or null. */
    @Nullable
    public static Player aimedAt(Player by) {
        Vec3 eye = by.getEyePosition();
        Vec3 way = by.getLookAngle();
        Player best = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (Player other : by.level().players()) {
            Vec3 to = other.position().add(0, 0.2, 0).subtract(eye);
            double beside = to.subtract(way.scale(Math.max(0, to.dot(way)))).length();
            if (other != by && is(other) && to.length() < Defibrillator.REACH && beside < Defibrillator.BESIDE && beside < nearest) {
                nearest = beside;
                best = other;
            }
        }
        return best;
    }
}
