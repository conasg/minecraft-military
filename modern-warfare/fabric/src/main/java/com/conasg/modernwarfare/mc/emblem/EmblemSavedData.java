package com.conasg.modernwarfare.mc.emblem;

import com.conasg.modernwarfare.core.emblem.Emblem;
import com.conasg.modernwarfare.core.emblem.EmblemBook;
import com.conasg.modernwarfare.core.emblem.EmblemKind;
import com.conasg.modernwarfare.core.emblem.Picture;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Saves the {@link EmblemBook} with the world. */
public final class EmblemSavedData extends SavedData {
    public static final Codec<EmblemSavedData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            CompoundTag.CODEC.listOf().optionalFieldOf("Teams", List.of()).forGetter(EmblemSavedData::teams),
            CompoundTag.CODEC.listOf().optionalFieldOf("Pictures", List.of()).forGetter(EmblemSavedData::pictures),
            Codec.STRING.listOf().optionalFieldOf("Banned", List.of()).forGetter(data -> List.copyOf(data.book.banned()))
    ).apply(instance, EmblemSavedData::new));

    private static final SavedDataType<EmblemSavedData> TYPE = new SavedDataType<>(
            ModernWarfare.id("emblems"), EmblemSavedData::new, CODEC, DataFixTypes.LEVEL);

    private final EmblemBook book = new EmblemBook();

    public EmblemSavedData() {
    }

    private EmblemSavedData(List<CompoundTag> teams, List<CompoundTag> pictures, List<String> banned) {
        Map<String, Map<EmblemKind, Emblem>> chosen = new LinkedHashMap<>();
        for (CompoundTag tag : teams) {
            Map<EmblemKind, Emblem> emblems = new EnumMap<>(EmblemKind.class);
            for (EmblemKind kind : EmblemKind.values()) {
                Emblem emblem = Emblem.parse(kind, tag.getStringOr(kind.id(), ""));
                if (emblem != null) {
                    emblems.put(kind, emblem);
                }
            }
            chosen.put(tag.getStringOr("Team", ""), emblems);
        }
        Map<EmblemKind, List<Picture>> sent = new EnumMap<>(EmblemKind.class);
        for (CompoundTag tag : pictures) {
            for (EmblemKind kind : EmblemKind.values()) {
                Picture picture = Picture.of(kind, tag.getByteArray(kind.id()).orElse(null));
                if (picture != null) {
                    sent.computeIfAbsent(kind, k -> new ArrayList<>()).add(picture);
                }
            }
        }
        book.load(chosen, sent, banned);
    }

    public static EmblemSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public EmblemBook book() {
        return book;
    }

    private List<CompoundTag> teams() {
        List<CompoundTag> out = new ArrayList<>();
        book.chosen().forEach((team, emblems) -> {
            CompoundTag tag = new CompoundTag();
            tag.putString("Team", team);
            emblems.forEach((kind, emblem) -> tag.putString(kind.id(), emblem.toText()));
            out.add(tag);
        });
        return out;
    }

    private List<CompoundTag> pictures() {
        List<CompoundTag> out = new ArrayList<>();
        for (EmblemKind kind : EmblemKind.values()) {
            for (Picture picture : book.sent(kind)) {
                CompoundTag tag = new CompoundTag();
                tag.putByteArray(kind.id(), picture.toBytes());
                out.add(tag);
            }
        }
        return out;
    }
}
