package com.conasg.modernwarfare.mc.radar;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sensing.RadarEars;
import com.conasg.modernwarfare.mc.RadarBlockEntity;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Somebody else's radar that an installation hears. One listening radar only knows the direction, but two that stand well
 * apart know the place.
 *
 * @param fromX  where it was heard, seen from the screen
 * @param toX    where it is, seen from the screen, or if that is not known, one block in its direction from there
 * @param placed which of the two that is
 * @param flies  whether it is in a plane
 */
public record HeardBlip(long id, float fromX, float fromZ, float toX, float toZ, boolean placed, boolean flies, boolean friendly) {

    public static final Codec<HeardBlip> CODEC = RecordCodecBuilder.create(in -> in.group(
            Codec.LONG.fieldOf("id").forGetter(HeardBlip::id),
            Codec.FLOAT.fieldOf("fx").forGetter(HeardBlip::fromX), Codec.FLOAT.fieldOf("fz").forGetter(HeardBlip::fromZ),
            Codec.FLOAT.fieldOf("tx").forGetter(HeardBlip::toX), Codec.FLOAT.fieldOf("tz").forGetter(HeardBlip::toZ),
            Codec.BOOL.optionalFieldOf("placed", false).forGetter(HeardBlip::placed),
            Codec.BOOL.optionalFieldOf("flies", false).forGetter(HeardBlip::flies),
            Codec.BOOL.optionalFieldOf("friendly", false).forGetter(HeardBlip::friendly)
    ).apply(in, HeardBlip::new));

    /** What all of an installation's radars hear together, leaving out those that stand on its own side and what they see anyway. */
    static List<HeardBlip> of(BlockPos screen, List<RadarBlockEntity> radars, Set<Long> seen) {
        Set<Long> own = new HashSet<>();
        Map<Long, List<Vec3>> ears = new LinkedHashMap<>();
        Map<Long, Emitters.Emitter> sources = new LinkedHashMap<>();
        radars.forEach(radar -> own.add(Emitters.idOf(radar.getBlockPos())));
        String code = radars.isEmpty() ? "" : radars.getFirst().iffCode();
        for (RadarBlockEntity radar : radars) {
            for (Emitters.Emitter one : radar.audible()) {
                if (!own.contains(one.id()) && !seen.contains(one.id()) && (one.vehicle() != null || !one.isFriendlyTo(code))) {
                    sources.put(one.id(), one);
                    ears.computeIfAbsent(one.id(), id -> new ArrayList<>()).add(RadarMemory.dish(radar.getBlockPos()));
                }
            }
        }
        List<HeardBlip> out = new ArrayList<>();
        sources.forEach((id, one) -> {
            List<Vec3> all = ears.get(id);
            Vec3 at = one.emission().position();
            Vec3 first = all.getFirst();
            boolean placed = all.stream().anyMatch(other -> RadarEars.crosses(first, other, at));
            Vec3 to = placed ? at : first.add(at.sub(first).horizontalUnit());
            double x = screen.getX() + 0.5;
            double z = screen.getZ() + 0.5;
            out.add(new HeardBlip(id, (float) (first.x() - x), (float) (first.z() - z), (float) (to.x() - x), (float) (to.z() - z),
                    placed, one.vehicle() != null && one.vehicle().spec().flies(), one.isFriendlyTo(code)));
        });
        return out;
    }
}
