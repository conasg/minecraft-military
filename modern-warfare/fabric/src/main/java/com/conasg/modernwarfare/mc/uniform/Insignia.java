package com.conasg.modernwarfare.mc.uniform;

import com.conasg.modernwarfare.core.team.TeamRank;
import com.conasg.modernwarfare.core.team.TeamRecord;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.comms.TacticalRadioItem;
import com.conasg.modernwarfare.mc.parachute.Parachutes;
import com.conasg.modernwarfare.mc.team.TeamManager;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

/**
 * What anybody can see on somebody's uniform. The server tells everybody near them, so nothing belongs in here that is not
 * worn on the outside.
 *
 * @param team   whose flag is on the shoulders, or empty for somebody who plays alone and shows only their radio and parachute
 * @param colour of the tape
 * @param radio  whether they carry one
 * @param parachute whether they have one on their back
 */
public record Insignia(String team, int colour, TeamRank rank, boolean radio, boolean parachute) {
    private static final int EVERY = 10;

    private static final StreamCodec<RegistryFriendlyByteBuf, Insignia> CODEC = StreamCodec.of(
            (buf, value) -> {
                buf.writeUtf(value.team);
                buf.writeInt(value.colour);
                buf.writeEnum(value.rank);
                buf.writeBoolean(value.radio);
                buf.writeBoolean(value.parachute);
            },
            buf -> new Insignia(buf.readUtf(), buf.readInt(), buf.readEnum(TeamRank.class), buf.readBoolean(), buf.readBoolean()));

    /** For bodies, which stay when a world is closed. */
    private static final Codec<Insignia> SAVED = RecordCodecBuilder.create(i -> i.group(Codec.STRING.fieldOf("team").forGetter(Insignia::team),
            Codec.INT.fieldOf("colour").forGetter(Insignia::colour),
            Codec.STRING.xmap(TeamRank::valueOf, TeamRank::name).fieldOf("rank").forGetter(Insignia::rank),
            Codec.BOOL.fieldOf("radio").forGetter(Insignia::radio),
            Codec.BOOL.fieldOf("parachute").forGetter(Insignia::parachute)).apply(i, Insignia::new));

    private static final AttachmentType<Insignia> WORN = AttachmentRegistry.create(ModernWarfare.id("insignia"),
            b -> b.persistent(SAVED).syncWith(CODEC, AttachmentSyncPredicate.all()));

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % EVERY == 0) {
                server.getPlayerList().getPlayers().forEach(Insignia::update);
            }
        });
    }

    public boolean isInTeam() {
        return !team.isEmpty();
    }

    /** Null as long as the server has not told. */
    @Nullable
    public static Insignia of(Entity who) {
        return who.getAttached(WORN);
    }

    /** A body wears what its owner did. */
    public static void copy(Entity from, Entity to) {
        to.setAttached(WORN, of(from));
    }

    /** Somebody took something off a body, or not. */
    public static void wears(Entity body, boolean radio, boolean parachute) {
        Insignia was = of(body);
        if (was != null && (was.radio != radio || was.parachute != parachute)) {
            body.setAttached(WORN, new Insignia(was.team, was.colour, was.rank, radio, parachute));
        }
    }

    /** Tells others only of a change. */
    public static void update(ServerPlayer player) {
        TeamRecord team = TeamManager.teamOf(player.level(), player.getUUID()).orElse(null);
        TeamRank rank = team == null ? null : team.rankOf(player.getUUID());
        boolean radio = !TacticalRadioItem.findAccessibleRadio(player).isEmpty();
        boolean parachute = Parachutes.isWorn(player);
        Insignia now = team == null || team.solo() || rank == null ? new Insignia("", 0, TeamRank.PRIVATE, radio, parachute)
                : new Insignia(team.id(), team.color().argb(), rank, radio, parachute);
        if (!now.equals(of(player))) {
            player.setAttached(WORN, now);
        }
    }
}
