package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.PanelSpec.Dial;
import com.conasg.modernwarfare.core.vehicle.PanelSpec.Job;
import com.conasg.modernwarfare.core.vehicle.PanelSpec.Light;
import com.conasg.modernwarfare.core.vehicle.PanelSpec.Reading;
import com.conasg.modernwarfare.core.vehicle.PanelSpec.Screen;
import com.conasg.modernwarfare.core.vehicle.PanelSpec.Shape;
import com.conasg.modernwarfare.core.vehicle.PanelSpec.Switch;
import com.conasg.modernwarfare.core.vehicle.PanelSpec.Telltale;
import com.conasg.modernwarfare.core.vehicle.PanelSpec.View;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The control panels inside a vehicle. They are listed in {@code cockpits/<vehicle>.txt}, which the script that makes the
 * vehicle's model reads too, so what is painted and what works are always in the same place.
 */
public record Cockpit(List<PanelSpec> panels, List<Lever> levers) {

    /** How far somebody can reach, and how squarely they must look at a switch, both in blocks. */
    private static final double REACH = 1.7;
    private static final double NEAR = 0.045;

    private static final Map<String, Optional<Cockpit>> KNOWN = new ConcurrentHashMap<>();

    public Cockpit {
        panels = List.copyOf(panels);
        levers = List.copyOf(levers);
    }

    /** Something that a hand or foot moves, and what it follows. */
    public enum Moves { GEAR, THROTTLE, BRAKE, GRIPS, BREECH, PARKING, COLLECTIVE, THRUST }

    /** What it is fixed to. On the gun, places are measured from what the gun tips about. */
    public enum Mount { HULL, TURRET, GUN }

    public record Lever(Moves what, Mount mount, Vec3 at) {
    }

    /** A switch somebody looks at, and the panel it is on. */
    public record Seen(PanelSpec panel, Switch which) {
    }

    /** A screen somebody looks at, and the panel it is on. */
    public record SeenScreen(PanelSpec panel, Screen which) {
    }

    /** The panels of a vehicle, if it has any that work. */
    public static Optional<Cockpit> of(VehicleSpec spec) {
        return KNOWN.computeIfAbsent(spec.id(), Cockpit::load);
    }

    private static Optional<Cockpit> load(String vehicle) {
        try (InputStream in = Cockpit.class.getResourceAsStream("/cockpits/" + vehicle + ".txt")) {
            return in == null ? Optional.empty() : Optional.of(read(new String(in.readAllBytes(), StandardCharsets.UTF_8)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Reads such a file. Its first lines say what each kind of line means. */
    static Cockpit read(String text) {
        List<PanelSpec> panels = new ArrayList<>();
        List<Lever> levers = new ArrayList<>();
        for (String line : text.lines().map(String::strip).filter(l -> !l.isEmpty() && l.charAt(0) != '#').toList()) {
            String[] w = line.split("\\s+");
            if (w[0].equals("panel")) {
                panels.add(panel(w));
                continue;
            } else if (w[0].equals("lever")) {
                levers.add(new Lever(Moves.valueOf(w[1]), Mount.valueOf(w[2].toUpperCase(Locale.ROOT)), new Vec3(at(w, 3), at(w, 4), at(w, 5))));
                continue;
            }
            PanelSpec on = panels.getLast();
            panels.set(panels.size() - 1, switch (w[0]) {
                case "screen" -> with(on, new Screen(View.valueOf(w[1]), at(w, 2), at(w, 3), at(w, 4), at(w, 5)));
                case "dial" -> with(on, new Dial(Reading.valueOf(w[1]), at(w, 2), at(w, 3), at(w, 4)));
                case "light" -> with(on, new Light(Telltale.valueOf(w[1]), at(w, 2), at(w, 3)));
                case "switch" -> with(on, new Switch(Job.valueOf(w[1]), Shape.valueOf(w[2]), at(w, 3), at(w, 4)));
                default -> throw new IllegalArgumentException("not a line of a cockpit: " + line);
            });
        }
        return new Cockpit(panels, levers);
    }

    private static double at(String[] words, int which) {
        return Double.parseDouble(words[which]);
    }

    private static PanelSpec panel(String[] words) {
        Map<String, String> settings = new HashMap<>();
        for (int i = 3; i < words.length; i++) {
            int equals = words[i].indexOf('=');
            settings.put(words[i].substring(0, equals), words[i].substring(equals + 1));
        }
        double[] at = numbers(settings.get("at"));
        double[] size = numbers(settings.get("size"));
        List<Integer> seats = new ArrayList<>();
        for (double seat : numbers(settings.get("seats"))) {
            seats.add((int) seat);
        }
        return new PanelSpec(words[1], seats, words[2].equals("turret"), new Vec3(at[0], at[1], at[2]),
                Double.parseDouble(settings.get("yaw")), Double.parseDouble(settings.get("tilt")), size[0], size[1],
                List.of(), List.of(), List.of(), List.of());
    }

    private static double[] numbers(String list) {
        String[] parts = list.split(",", -1);
        double[] out = new double[parts.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = Double.parseDouble(parts[i]);
        }
        return out;
    }

    private static PanelSpec with(PanelSpec p, Record thing) {
        return new PanelSpec(p.id(), p.seats(), p.onTurret(), p.at(), p.yaw(), p.tilt(), p.width(), p.height(),
                more(p.screens(), Screen.class, thing), more(p.dials(), Dial.class, thing),
                more(p.lights(), Light.class, thing), more(p.switches(), Switch.class, thing));
    }

    private static <T> List<T> more(List<T> list, Class<T> kind, Record thing) {
        if (!kind.isInstance(thing)) {
            return list;
        }
        List<T> longer = new ArrayList<>(list);
        longer.add(kind.cast(thing));
        return longer;
    }

    /**
     * The switch that somebody looks at from their seat, if any.
     *
     * @param swivel what the turret turns about, if there is one: {@link VehicleSpec#swivel}
     * @param turn   how far it has turned, in degrees
     * @param eyes   where their eyes are, in the vehicle's space
     * @param toward which way they look, in the vehicle's space and one block long
     */
    public Optional<Seen> lookedAt(int seat, Optional<Vec3> swivel, double turn, Vec3 eyes, Vec3 toward) {
        Seen best = null;
        double least = NEAR;
        for (PanelSpec panel : panels) {
            if (!panel.seats().contains(seat)) {
                continue;
            }
            // It is simplest to turn the person back instead of the panel
            boolean swings = panel.onTurret() && swivel.isPresent();
            Vec3 from = swings ? swivel.get().add(TurretSpec.turned(eyes.sub(swivel.get()), -turn)) : eyes;
            Vec3 way = swings ? TurretSpec.turned(toward, -turn) : toward;
            for (Switch each : panel.switches()) {
                Vec3 there = panel.place(each.x(), each.y()).sub(from);
                double along = there.dot(way);
                double aside = there.sub(way.scale(along)).length();
                if (along > 0 && along < REACH && aside < least) {
                    least = aside;
                    best = new Seen(panel, each);
                }
            }
        }
        return Optional.ofNullable(best);
    }

    /**
     * The screen that somebody looks at from their seat, if any.
     */
    public Optional<SeenScreen> lookedAtScreen(int seat, Optional<Vec3> swivel, double turn, Vec3 eyes, Vec3 toward) {
        SeenScreen best = null;
        double least = REACH;
        for (PanelSpec panel : panels) {
            if (!panel.seats().contains(seat)) {
                continue;
            }
            boolean swings = panel.onTurret() && swivel.isPresent();
            Vec3 from = swings ? swivel.get().add(TurretSpec.turned(eyes.sub(swivel.get()), -turn)) : eyes;
            Vec3 way = swings ? TurretSpec.turned(toward, -turn) : toward;
            Vec3 normal = panel.facing();
            double denom = way.dot(normal);
            if (denom >= -1e-4) {
                continue;
            }
            for (Screen each : panel.screens()) {
                Vec3 center = panel.place(each.x(), each.y());
                double t = center.sub(from).dot(normal) / denom;
                if (t <= 0 || t >= least) {
                    continue;
                }
                Vec3 hit = from.add(way.scale(t)).sub(center);
                Vec3 right = TurretSpec.turned(new Vec3(-1, 0, 0), panel.yaw());
                double lean = Math.toRadians(panel.tilt());
                Vec3 up = TurretSpec.turned(new Vec3(0, Math.cos(lean), Math.sin(lean)), panel.yaw());
                if (Math.abs(hit.dot(right)) <= each.width() / 2 && Math.abs(hit.dot(up)) <= each.height() / 2) {
                    least = t;
                    best = new SeenScreen(panel, each);
                }
            }
        }
        return Optional.ofNullable(best);
    }
}
