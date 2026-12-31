package com.conasg.modernwarfare.mc.emblem;

import com.conasg.modernwarfare.core.emblem.Emblem;
import com.conasg.modernwarfare.core.emblem.EmblemBook;
import com.conasg.modernwarfare.core.emblem.EmblemKind;
import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;

/** What goes to and fro about flags and symbols. */
public final class EmblemPayloads {
    private static final int FINGERPRINT = 32;
    private static final int TITLE = 64;

    private EmblemPayloads() {
    }

    /** The flag and symbol of a team, as {@link Emblem#toText()}. */
    public record Look(String team, String flag, String symbol) {
        public String of(EmblemKind kind) {
            return kind == EmblemKind.FLAG ? flag : symbol;
        }
    }

    /** What every team looks like, and what the server has to offer. */
    public record Looks(boolean ownAllowed, List<Look> teams, List<EmblemBook.Offer> offers) implements CustomPacketPayload {
        public static final Type<Looks> TYPE = new Type<>(ModernWarfare.id("emblem_looks"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Looks> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeBoolean(p.ownAllowed);
            buf.writeVarInt(p.teams.size());
            for (Look look : p.teams) {
                buf.writeUtf(look.team);
                buf.writeUtf(look.flag);
                buf.writeUtf(look.symbol);
            }
            buf.writeVarInt(p.offers.size());
            for (EmblemBook.Offer offer : p.offers) {
                buf.writeEnum(offer.kind());
                buf.writeUtf(offer.title(), TITLE);
                buf.writeUtf(offer.fingerprint(), FINGERPRINT);
            }
        }, buf -> {
            boolean ownAllowed = buf.readBoolean();
            List<Look> teams = new ArrayList<>();
            for (int left = buf.readVarInt(); left > 0; left--) {
                teams.add(new Look(buf.readUtf(), buf.readUtf(), buf.readUtf()));
            }
            List<EmblemBook.Offer> offers = new ArrayList<>();
            for (int left = buf.readVarInt(); left > 0; left--) {
                offers.add(new EmblemBook.Offer(buf.readEnum(EmblemKind.class), buf.readUtf(TITLE), buf.readUtf(FINGERPRINT)));
            }
            return new Looks(ownAllowed, teams, offers);
        });

        @Override
        public Type<Looks> type() {
            return TYPE;
        }
    }

    /** A game asks for a picture that it does not know yet. */
    public record Ask(EmblemKind kind, String fingerprint) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(ModernWarfare.id("emblem_ask"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Ask> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeEnum(p.kind);
            buf.writeUtf(p.fingerprint, FINGERPRINT);
        }, buf -> new Ask(buf.readEnum(EmblemKind.class), buf.readUtf(FINGERPRINT)));

        @Override
        public Type<Ask> type() {
            return TYPE;
        }
    }

    /** The answer. */
    public record Dots(EmblemKind kind, String fingerprint, byte[] bytes) implements CustomPacketPayload {
        public static final Type<Dots> TYPE = new Type<>(ModernWarfare.id("emblem_dots"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Dots> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeEnum(p.kind);
            buf.writeUtf(p.fingerprint, FINGERPRINT);
            buf.writeByteArray(p.bytes);
        }, buf -> {
            EmblemKind kind = buf.readEnum(EmblemKind.class);
            return new Dots(kind, buf.readUtf(FINGERPRINT), readBytes(buf, kind));
        });

        @Override
        public Type<Dots> type() {
            return TYPE;
        }
    }

    /** The General picks a design, or a picture the server offers. */
    public record Choose(EmblemKind kind, String emblem) implements CustomPacketPayload {
        public static final Type<Choose> TYPE = new Type<>(ModernWarfare.id("emblem_choose"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Choose> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeEnum(p.kind);
            buf.writeUtf(p.emblem, Emblem.LONGEST);
        }, buf -> new Choose(buf.readEnum(EmblemKind.class), buf.readUtf(Emblem.LONGEST)));

        @Override
        public Type<Choose> type() {
            return TYPE;
        }
    }

    /** The General sends a picture of their own. */
    public record Send(EmblemKind kind, byte[] bytes) implements CustomPacketPayload {
        public static final Type<Send> TYPE = new Type<>(ModernWarfare.id("emblem_send"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Send> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeEnum(p.kind);
            buf.writeByteArray(p.bytes);
        }, buf -> {
            EmblemKind kind = buf.readEnum(EmblemKind.class);
            return new Send(kind, readBytes(buf, kind));
        });

        @Override
        public Type<Send> type() {
            return TYPE;
        }
    }

    private static byte[] readBytes(FriendlyByteBuf buf, EmblemKind kind) {
        return buf.readByteArray(kind.bytes());
    }
}
