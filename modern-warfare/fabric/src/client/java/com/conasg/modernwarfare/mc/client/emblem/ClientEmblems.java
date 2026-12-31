package com.conasg.modernwarfare.mc.client.emblem;

import com.conasg.modernwarfare.core.emblem.Emblem;
import com.conasg.modernwarfare.core.emblem.EmblemBook;
import com.conasg.modernwarfare.core.emblem.EmblemKind;
import com.conasg.modernwarfare.core.emblem.Picture;
import com.conasg.modernwarfare.mc.emblem.EmblemPayloads;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What this game knows of the flags and symbols of all teams. Asks for a picture when something first wants to show it. */
public final class ClientEmblems {
    /** The server leaves questions unanswered when there are too many at once. */
    private static final long ASK_AGAIN_MS = 3000;

    private static final Map<String, Map<EmblemKind, Emblem>> LOOKS = new HashMap<>();
    private static final Map<String, Picture> PICTURES = new HashMap<>();
    private static final Map<String, Long> ASKED = new HashMap<>();
    private static List<EmblemBook.Offer> offers = List.of();
    private static boolean ownAllowed;
    private static int revision;

    private ClientEmblems() {
    }

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(EmblemPayloads.Looks.TYPE, (payload, ctx) -> ctx.client().execute(() -> {
            LOOKS.clear();
            for (EmblemPayloads.Look look : payload.teams()) {
                Map<EmblemKind, Emblem> emblems = LOOKS.computeIfAbsent(look.team(), t -> new EnumMap<>(EmblemKind.class));
                for (EmblemKind kind : EmblemKind.values()) {
                    Emblem emblem = Emblem.parse(kind, look.of(kind));
                    if (emblem != null) {
                        emblems.put(kind, emblem);
                    }
                }
            }
            offers = List.copyOf(payload.offers());
            ownAllowed = payload.ownAllowed();
            revision++;
        }));
        ClientPlayNetworking.registerGlobalReceiver(EmblemPayloads.Dots.TYPE, (payload, ctx) -> ctx.client().execute(() -> {
            Picture picture = Picture.of(payload.kind(), payload.bytes());
            if (picture != null) {
                remember(payload.fingerprint(), picture);
            }
        }));
    }

    public static void clear() {
        LOOKS.clear();
        PICTURES.clear();
        ASKED.clear();
        offers = List.of();
        ownAllowed = false;
        revision++;
    }

    public static void remember(String fingerprint, Picture picture) {
        PICTURES.put(fingerprint, picture);
        ASKED.remove(fingerprint);
        revision++;
    }

    /** Goes up whenever something may look different. */
    public static int revision() {
        return revision;
    }

    /** Whether the server lets teams use pictures of their own. */
    public static boolean isOwnAllowed() {
        return ownAllowed;
    }

    /** The pictures that the server offers. */
    public static List<EmblemBook.Offer> offers(EmblemKind kind) {
        return offers.stream().filter(offer -> offer.kind() == kind).toList();
    }

    public static boolean isOffered(String fingerprint) {
        return offers.stream().anyMatch(offer -> offer.fingerprint().equals(fingerprint));
    }

    /** Null as long as the server has not told. */
    @Nullable
    public static Emblem of(String team, EmblemKind kind) {
        return LOOKS.getOrDefault(team, Map.of()).get(kind);
    }

    /** Null while a picture is on its way. */
    @Nullable
    public static Picture picture(EmblemKind kind, @Nullable Emblem emblem) {
        return switch (emblem) {
            case null -> null;
            case Emblem.Design design -> design.paint();
            case Emblem.Own own -> {
                Picture known = PICTURES.get(own.fingerprint());
                long now = System.currentTimeMillis();
                if (known == null && now - ASKED.getOrDefault(own.fingerprint(), 0L) > ASK_AGAIN_MS) {
                    ASKED.put(own.fingerprint(), now);
                    ClientPlayNetworking.send(new EmblemPayloads.Ask(kind, own.fingerprint()));
                }
                yield known;
            }
        };
    }
}
