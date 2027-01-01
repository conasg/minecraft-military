package com.conasg.modernwarfare.core.gun;

import com.conasg.modernwarfare.core.gun.Attachment.Does;
import com.conasg.modernwarfare.core.gun.Attachment.Place;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.ToDoubleFunction;

/**
 * A gun with what is fitted to it. Everything that attachments change is asked of this, never of the {@link GunKind}, whose
 * numbers are for the gun as it is made.
 *
 * @param parts what is where. A place that is missing has the plain part that every gun comes with, such as its iron sights, or
 *              nothing
 */
public record GunSetup(GunKind kind, Map<Place, Attachment> parts) {

    /** Sights are set for these distances: a red dot, and a scope, which has marks for farther ones. */
    private static final double ZERO = 60;
    /** What scopes can be set to. */
    private static final double[] LONG_ZOOMS = {4, 6, 8, 10};
    private static final double[] SHORT_ZOOMS = {4};
    private static final double[] CAMERA_ZOOMS = {4, 8};
    /** With iron sights and a red dot the eye only looks more closely. */
    private static final double IRON = 1.15;
    private static final double DOT = 1.3;
    /** What the sights of a launcher can be set to, in blocks. */
    private static final double[] RANGES = {50, 100, 150, 200};
    /** How far a scope wanders for somebody standing, in degrees. */
    private static final double WANDERS = 0.17;

    /** How far bullets stray from the hip with a laser on, compared with none. */
    private static final double BY_THE_DOT = 0.55;

    /** What a gun is made with. */
    private static final Map<GunKind, Map<Place, Attachment>> FIRST = Map.of(
            GunKind.ASSAULT_RIFLE, Map.of(Place.SIGHT, Attachment.RED_DOT, Place.LOWER_RAIL, Attachment.FOREGRIP),
            GunKind.MARKSMAN_RIFLE, Map.of(Place.SIGHT, Attachment.LONG_SCOPE, Place.LOWER_RAIL, Attachment.BIPOD),
            GunKind.LIGHT_MACHINE_GUN, Map.of(Place.SIGHT, Attachment.RED_DOT, Place.LOWER_RAIL, Attachment.BIPOD));

    /** Whatever does not fit is left out. */
    public GunSetup {
        Map<Place, Attachment> fitting = new EnumMap<>(Place.class);
        for (Map.Entry<Place, Attachment> part : parts.entrySet()) {
            if (part.getValue() != null && part.getValue().place() == part.getKey() && part.getValue().fits(kind)) {
                fitting.put(part.getKey(), part.getValue());
            }
        }
        Attachment sight = fitting.get(Place.SIGHT);
        if (sight == null || !sight.isScope()) {
            fitting.remove(Place.FRONT);
        }
        parts = Collections.unmodifiableMap(fitting);
    }

    /** As it is made. */
    public static GunSetup of(GunKind kind) {
        return new GunSetup(kind, FIRST.getOrDefault(kind, Map.of()));
    }

    /** What a gun is made with at a place, or null. */
    public static Attachment first(GunKind kind, Place place) {
        return FIRST.getOrDefault(kind, Map.of()).get(place);
    }

    /** Whether anything on it can be changed. */
    public static boolean isOpen(GunKind kind) {
        return FIRST.containsKey(kind);
    }

    /** What its picture is called: what is on top, and whether it is suppressed. The rest is too small to be seen there. */
    public String id() {
        return (sight() == null ? "iron_sights" : sight().id()) + (thermal() ? "_thermal" : "") + (suppressed() ? "_suppressed" : "");
    }

    /** What is at a place, or null. */
    public Attachment at(Place place) {
        return parts.get(place);
    }

    /** Null for its iron sights, and for guns that are as they are. */
    public Attachment sight() {
        return at(Place.SIGHT);
    }

    /** Whether a thermal camera is in front of its scope. */
    public boolean thermal() {
        return at(Place.FRONT) != null;
    }

    public boolean suppressed() {
        return at(Place.MUZZLE) != null;
    }

    public boolean hasBipod() {
        return at(Place.LOWER_RAIL) == Attachment.BIPOD;
    }

    /** Whether something can be fitted as the gun is now. A thermal camera needs a scope behind it. */
    public boolean takes(Attachment attachment) {
        return attachment.fits(kind) && (attachment != Attachment.THERMAL_OPTICS || hasScope());
    }

    /**
     * With something else at a place, or nothing. Without a scope a thermal camera comes off too.
     *
     * @param attachment null to take off what is there
     */
    public GunSetup with(Place place, Attachment attachment) {
        Map<Place, Attachment> then = new EnumMap<>(Place.class);
        then.putAll(parts);
        then.put(place, attachment);
        return new GunSetup(kind, then);
    }

    /** All that is on it multiplied together, compared with the gun as it is made. */
    private double share(ToDoubleFunction<Does> what) {
        double share = 1;
        for (Attachment part : parts.values()) {
            share *= what.applyAsDouble(part.does());
        }
        for (Attachment part : FIRST.getOrDefault(kind, Map.of()).values()) {
            share /= what.applyAsDouble(part.does());
        }
        return share;
    }

    /** How many rounds go into it. */
    public int magazine() {
        Attachment magazine = at(Place.MAGAZINE);
        return magazine == null ? kind.magazine() : magazine.rounds();
    }

    /** As in {@link GunKind#reloadTicks}. */
    public int reloadTicks(boolean empty) {
        return (int) Math.round(kind.reloadTicks(empty) * share(Does::reload));
    }

    /** What is heard at this moment of a reload, or null. */
    public ReloadStep stepAt(int tick, boolean empty) {
        return kind.stepAt(tick, empty, share(Does::reload));
    }

    /** How far up it kicks with each shot. */
    public double kick() {
        return kind.kick() * share(Does::kick);
    }

    /** How far to either side it may kick. */
    public double sway() {
        return kind.sway() * share(Does::kick);
    }

    /** How much of the kick is left with this support. */
    public double unsteady(Support support) {
        return kind.unsteady(support) * (support == Support.RESTED ? share(Does::rested) : 1);
    }

    /** How much of the straying of an aimed gun is left, compared with one as it is made that stands nowhere. */
    public double strays(Support support) {
        return unsteady(support) * share(Does::strays);
    }

    /** How much of the straying from the hip is left. A laser only helps while it is on. */
    public double hip(boolean shines) {
        return shines && at(Place.SIDE_RAIL) == Attachment.LASER ? BY_THE_DOT : 1;
    }

    /**
     * As in {@link GunKind#spread}. From the hip only the arms count, and a laser.
     *
     * @param shines whether what is on its side rail is on
     */
    public double spread(boolean isAimed, double speed, Support support, boolean inAir, boolean shines) {
        return spread(isAimed, speed, support, inAir) * (isAimed ? 1 : hip(shines));
    }

    /** As in {@link GunKind#spread}. From the hip only the arms count. */
    public double spread(boolean isAimed, double speed, Support support, boolean inAir) {
        return kind.spread(isAimed, speed, support, inAir) * (isAimed ? strays(support) / kind.unsteady(support) : 1);
    }

    /** Whether its owner looks through a scope. */
    public boolean hasScope() {
        return sight() != null && sight().isScope();
    }

    public boolean hasRedDot() {
        return sight() == Attachment.RED_DOT || kind.jams();
    }

    /** Whether the eye is right behind it while aiming and sees nothing else. */
    public boolean fillsTheEye() {
        return hasScope() || kind.hasThermalCamera();
    }

    /** Ticks until the sight is at the eye. Parts of one count too. */
    public double aimTicks() {
        double ticks = kind.aimTicks();
        for (Attachment part : parts.values()) {
            ticks += part.does().slows();
        }
        for (Attachment part : FIRST.getOrDefault(kind, Map.of()).values()) {
            ticks -= part.does().slows();
        }
        return ticks;
    }

    private double[] zooms() {
        return sight() == Attachment.LONG_SCOPE ? LONG_ZOOMS : hasScope() ? SHORT_ZOOMS : CAMERA_ZOOMS;
    }

    /** How many settings its sight has: how much a scope magnifies, or how far away the target is. */
    public int settings() {
        return fillsTheEye() ? zooms().length : kind.isThrownAway() ? RANGES.length : 1;
    }

    /** For which distance the sight is set, in blocks. */
    public double range(int setting) {
        return hasScope() ? GunKind.SCOPE_ZERO : kind.isThrownAway() ? RANGES[Math.clamp(setting, 0, RANGES.length - 1)] : ZERO;
    }

    /** How much larger things look at one of these settings. */
    public double zoom(int setting) {
        if (fillsTheEye()) {
            return zooms()[Math.clamp(setting, 0, zooms().length - 1)];
        }
        return !isOpen(kind) ? kind.magnification() : hasRedDot() ? DOT : IRON;
    }

    /** How far what it points at wanders to either side, in degrees. Too little to notice without a scope. */
    public double wanders(Support support) {
        return hasScope() ? WANDERS * strays(support) : 0;
    }

    /** How much higher than the line of sight it points, so that the bullet comes down on that line. */
    public double raise(int setting) {
        return kind.locksOn() || kind.jams() ? 0 : Math.toDegrees(kind.round().raiseFor(range(setting), 0));
    }
}
