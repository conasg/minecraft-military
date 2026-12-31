package com.conasg.modernwarfare.core.emblem;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Which team has which flag and symbol, and the pictures for that. Players' own pictures are kept only while a team uses
 * them. The server's own ones come from its folder, are open to every team, and stay allowed when the others are not.
 */
public final class EmblemBook {

    /** A picture that the server offers to every team. */
    public record Offer(EmblemKind kind, String title, String fingerprint) {
    }

    private record Stored(EmblemKind kind, Picture picture) {
    }

    private final Map<String, Map<EmblemKind, Emblem>> chosen = new LinkedHashMap<>();
    private final Map<String, Stored> sent = new LinkedHashMap<>();
    private final Map<String, Stored> offered = new LinkedHashMap<>();
    private final Map<String, Offer> offers = new LinkedHashMap<>();
    private final Set<String> banned = new LinkedHashSet<>();
    private boolean ownAllowed = true;

    public void allowOwn(boolean allowed) {
        ownAllowed = allowed;
    }

    public boolean isOwnAllowed() {
        return ownAllowed;
    }

    /** Replaces what the server offers. */
    public void offer(Map<Offer, Picture> pictures) {
        offered.clear();
        offers.clear();
        pictures.forEach((offer, picture) -> {
            offers.put(offer.fingerprint(), offer);
            offered.put(offer.fingerprint(), new Stored(offer.kind(), picture));
        });
    }

    public List<Offer> offers() {
        return List.copyOf(offers.values());
    }

    /** What a team shows. Never null, and never something that is not allowed any more. */
    public Emblem shown(String team, EmblemKind kind, int teamColour) {
        Emblem emblem = chosen.getOrDefault(team, Map.of()).get(kind);
        return emblem != null && isAllowed(kind, emblem) ? emblem : Emblem.standard(kind, teamColour);
    }

    private boolean isAllowed(EmblemKind kind, Emblem emblem) {
        if (!(emblem instanceof Emblem.Own own)) {
            return true;
        }
        Stored offer = offered.get(own.fingerprint());
        if (offer != null) {
            return offer.kind == kind;
        }
        Stored stored = sent.get(own.fingerprint());
        return ownAllowed && stored != null && stored.kind == kind && !banned.contains(own.fingerprint());
    }

    /** @return whether the team may have it. A picture has to be the server's, or this team's already. */
    public boolean choose(String team, EmblemKind kind, Emblem emblem) {
        if (emblem == null || !isAllowed(kind, emblem)) {
            return false;
        }
        boolean open = !(emblem instanceof Emblem.Own own) || offered.containsKey(own.fingerprint());
        if (!open && !emblem.equals(chosen.getOrDefault(team, Map.of()).get(kind))) {
            return false;
        }
        set(team, kind, emblem);
        return true;
    }

    /** Takes a player's own picture and makes it their team's. @return what is wrong with it, or null */
    public String send(String team, EmblemKind kind, byte[] bytes) {
        if (!ownAllowed) {
            return "This server does not allow your own pictures";
        }
        Picture picture = Picture.of(kind, bytes);
        if (picture == null) {
            return "That is not a picture";
        }
        String fingerprint = picture.fingerprint();
        if (banned.contains(fingerprint)) {
            return "That picture is not allowed on this server";
        }
        if (!offered.containsKey(fingerprint)) {
            sent.put(fingerprint, new Stored(kind, picture));
        }
        set(team, kind, new Emblem.Own(fingerprint));
        return null;
    }

    private void set(String team, EmblemKind kind, Emblem emblem) {
        chosen.computeIfAbsent(team, t -> new EnumMap<>(EmblemKind.class)).put(kind, emblem);
        tidy();
    }

    /** Takes the flag and symbol from a team. Pictures somebody sent may not come back. @return whether it had any */
    public boolean takeAway(String team) {
        Map<EmblemKind, Emblem> had = chosen.remove(team);
        if (had == null) {
            return false;
        }
        for (Emblem emblem : had.values()) {
            if (emblem instanceof Emblem.Own own && !offered.containsKey(own.fingerprint())) {
                banned.add(own.fingerprint());
                chosen.values().forEach(others -> others.values().remove(own));
            }
        }
        tidy();
        return true;
    }

    /** Forgets teams that are no more. @return whether there were any */
    public boolean keepOnly(Collection<String> teams) {
        boolean gone = chosen.keySet().retainAll(new HashSet<>(teams));
        if (gone) {
            tidy();
        }
        return gone;
    }

    private void tidy() {
        Set<String> used = new HashSet<>();
        for (Map<EmblemKind, Emblem> team : chosen.values()) {
            for (Emblem emblem : team.values()) {
                if (emblem instanceof Emblem.Own own) {
                    used.add(own.fingerprint());
                }
            }
        }
        sent.keySet().retainAll(used);
    }

    /** Null if there is none, or it may not be shown. */
    public Picture picture(EmblemKind kind, String fingerprint) {
        if (!isAllowed(kind, new Emblem.Own(fingerprint))) {
            return null;
        }
        Stored stored = offered.getOrDefault(fingerprint, sent.get(fingerprint));
        return stored.picture;
    }

    // --- Saving --------------------------------------------------------------------------------

    public Map<String, Map<EmblemKind, Emblem>> chosen() {
        return Collections.unmodifiableMap(chosen);
    }

    /** The pictures players sent, of one kind. */
    public List<Picture> sent(EmblemKind kind) {
        return sent.values().stream().filter(stored -> stored.kind == kind).map(Stored::picture).toList();
    }

    public Set<String> banned() {
        return Collections.unmodifiableSet(banned);
    }

    public void load(Map<String, Map<EmblemKind, Emblem>> teams, Map<EmblemKind, List<Picture>> pictures, Collection<String> bans) {
        chosen.clear();
        teams.forEach((team, emblems) -> chosen.put(team, emblems.isEmpty() ? new EnumMap<>(EmblemKind.class) : new EnumMap<>(emblems)));
        sent.clear();
        pictures.forEach((kind, all) -> all.forEach(one -> sent.put(one.fingerprint(), new Stored(kind, one))));
        banned.clear();
        banned.addAll(bans);
        tidy();
    }
}
