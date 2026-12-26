package com.conasg.modernwarfare.core.sensing;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Listens for other radars. One listener in one spot only knows the direction. Once a radar has been heard from two places
 * that lie well apart, the two directions cross where it stands.
 */
public final class RadarEars {

    /** The two directions must be at least this far apart to cross well. */
    private static final double CROSSES = Math.cos(Math.toRadians(7));
    /** A direction is no use any more once the radar itself has moved this far. */
    private static final double MOVED = 12;
    /** A place to have listened from is only worth remembering this far from the last. */
    private static final double APART = 8;
    private static final int LINES = 24;
    /** How long a direction is kept after the radar was last heard, in seconds, and the place of one that stands still. */
    private static final double KEEPS_WAY = 2.5;
    private static final double KEEPS_PLACE = 900;

    /** Where it was heard from, and where the radar was then. */
    private record Line(Vec3 ear, Vec3 source) {
    }

    /**
     * @param way   which way it is, one block long
     * @param place where it is, once that is known
     * @param quiet whether it has fallen silent since
     */
    public record Heard(long id, Vec3 way, Optional<Vec3> place, boolean quiet) {
    }

    private static final class Source {
        final List<Line> lines = new ArrayList<>();
        Vec3 way = new Vec3(0, 0, 1);
        Optional<Vec3> place = Optional.empty();
        boolean stands;
        double last;
    }

    private final Map<Long, Source> sources = new HashMap<>();

    /** @param stands whether it is something that stays where it is */
    public void hear(long id, Vec3 ear, Vec3 at, boolean stands, double now) {
        Source source = sources.computeIfAbsent(id, i -> new Source());
        source.last = now;
        source.stands = stands;
        source.way = at.sub(ear).normalize();
        source.lines.removeIf(line -> line.source.sub(at).length() > MOVED);
        boolean crosses = source.lines.stream().anyMatch(line -> crosses(line.ear, ear, at));
        // A thing that stands still is where it is; one that flies must be crossed again and again
        source.place = crosses || (stands && source.place.isPresent()) ? Optional.of(at) : Optional.empty();
        if (source.lines.isEmpty() || source.lines.getLast().ear.sub(ear).length() > APART) {
            source.lines.add(new Line(ear, at));
            if (source.lines.size() > LINES) {
                source.lines.remove(1); // the first one lies furthest back, which makes it the most useful
            }
        }
    }

    /** What is heard now, and what was found before. */
    public List<Heard> heard(Vec3 ear, double now) {
        sources.values().removeIf(s -> now - s.last > (s.stands && s.place.isPresent() ? KEEPS_PLACE : KEEPS_WAY));
        List<Heard> out = new ArrayList<>();
        sources.forEach((id, s) -> out.add(new Heard(id, s.place.map(p -> p.sub(ear).normalize()).orElse(s.way), s.place, now - s.last > KEEPS_WAY)));
        return out;
    }

    public void forget(long id) {
        sources.remove(id);
    }

    /** Whether two listeners hear a radar from far enough apart to tell where it is. */
    public static boolean crosses(Vec3 one, Vec3 other, Vec3 at) {
        Vec3 a = one.sub(at);
        Vec3 b = other.sub(at);
        double both = a.length() * b.length();
        return both > 1e-6 && Math.abs(a.dot(b)) / both < CROSSES;
    }
}
