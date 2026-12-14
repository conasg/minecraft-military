package com.conasg.modernwarfare.mc.radar;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.ArrayList;
import java.util.List;

/** A radar contact synced from the radar block entity to nearby clients for the scope and list. */
public record ScopeBlip(long id, float dx, float dz, float vx, float vz, float confidence,
                        boolean engaged, boolean interceptor, boolean friendly) {

    public static final Codec<ScopeBlip> CODEC = RecordCodecBuilder.create(instance ->
            instance.group(
                    Codec.LONG.fieldOf("id").forGetter(ScopeBlip::id),
                    Codec.FLOAT.fieldOf("dx").forGetter(ScopeBlip::dx),
                    Codec.FLOAT.fieldOf("dz").forGetter(ScopeBlip::dz),
                    Codec.FLOAT.fieldOf("vx").forGetter(ScopeBlip::vx),
                    Codec.FLOAT.fieldOf("vz").forGetter(ScopeBlip::vz),
                    Codec.FLOAT.fieldOf("c").forGetter(ScopeBlip::confidence),
                    Codec.BOOL.optionalFieldOf("e", false).forGetter(ScopeBlip::engaged),
                    Codec.BOOL.optionalFieldOf("i", false).forGetter(ScopeBlip::interceptor),
                    Codec.BOOL.optionalFieldOf("f", false).forGetter(ScopeBlip::friendly)
            ).apply(instance, ScopeBlip::new));

    public static void saveAll(ValueOutput out, String key, List<ScopeBlip> blips) {
        out.store(key, CODEC.listOf(), blips);
    }

    public static List<ScopeBlip> loadAll(ValueInput in, String key) {
        return new ArrayList<>(in.read(key, CODEC.listOf()).orElse(List.of()));
    }
}
