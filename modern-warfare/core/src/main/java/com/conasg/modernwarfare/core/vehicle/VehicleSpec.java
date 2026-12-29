package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.IntPredicate;

/**
 * Everything that makes one kind of vehicle different from another. Vehicle space has +Z forward, +X to the left
 * and +Y up, with the origin on the ground below its middle. Lengths are blocks, masses kilograms.
 *
 * @param balance the centre of mass
 * @param hull    boxes that bump into things
 * @param voice   how its engine sounds
 * @param fuel    its tank
 * @param health  how much damage makes it a wreck
 * @param parts   what can break by itself
 * @param cargo   where chests can go
 * @param launcher the rocket launcher on its back, if it has one
 * @param tracks   if it has those, its wheels are the road wheels inside them
 * @param ramp     the door at its back, if it folds down
 * @param turret   the turret with a gun on its roof, if it has one
 * @param fittings its lamps, windows that open and smoke grenades
 * @param rotor    what lifts it, if it is a helicopter
 * @param arms     what an aircraft fights with
 * @param wing     what lifts it, if it is a plane
 * @param boat     what floats it, if it goes on water. It then has no wheels
 * @param fan      what lifts it, if it stands on its tail and flies itself. It has no wheels and no seats
 */
public record VehicleSpec(String id, double mass, Vec3 balance, List<Box> hull, List<WheelSpec> wheels,
                          Suspension suspension, Engine engine, EngineVoice voice, Steering steering, double grip, double wading, Fuel fuel,
                          List<SeatSpec> seats, double health, List<PartSpec> parts,
                          List<CargoSpec> cargo, Optional<LauncherSpec> launcher, Optional<TrackSpec> tracks,
                          Optional<RampSpec> ramp, Optional<TurretSpec> turret, Fittings fittings, Optional<RotorSpec> rotor, Optional<ArmsSpec> arms,
                          Optional<WingSpec> wing, Optional<BoatSpec> boat, Optional<FanSpec> fan) {

    /** One that stays on the ground. */
    public VehicleSpec(String id, double mass, Vec3 balance, List<Box> hull, List<WheelSpec> wheels, Suspension suspension,
                       Engine engine, EngineVoice voice, Steering steering, double grip, double wading, Fuel fuel,
                       List<SeatSpec> seats, double health, List<PartSpec> parts, List<CargoSpec> cargo,
                       Optional<LauncherSpec> launcher, Optional<TrackSpec> tracks, Optional<RampSpec> ramp,
                       Optional<TurretSpec> turret, Fittings fittings) {
        this(id, mass, balance, hull, wheels, suspension, engine, voice, steering, grip, wading, fuel, seats, health, parts,
                cargo, launcher, tracks, ramp, turret, fittings, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
    }

    /** One that flies. */
    public VehicleSpec(String id, double mass, Vec3 balance, List<Box> hull, List<WheelSpec> wheels, Suspension suspension,
                       Engine engine, EngineVoice voice, Steering steering, double grip, double wading, Fuel fuel,
                       List<SeatSpec> seats, double health, List<PartSpec> parts, List<CargoSpec> cargo,
                       Optional<LauncherSpec> launcher, Optional<TrackSpec> tracks, Optional<RampSpec> ramp,
                       Optional<TurretSpec> turret, Fittings fittings, Optional<RotorSpec> rotor, Optional<ArmsSpec> arms,
                       Optional<WingSpec> wing) {
        this(id, mass, balance, hull, wheels, suspension, engine, voice, steering, grip, wading, fuel, seats, health, parts,
                cargo, launcher, tracks, ramp, turret, fittings, rotor, arms, wing, Optional.empty(), Optional.empty());
    }

    /** One that floats. */
    public VehicleSpec(String id, double mass, Vec3 balance, List<Box> hull, Engine engine, EngineVoice voice, Steering steering,
                       Fuel fuel, List<SeatSpec> seats, double health, List<PartSpec> parts, Fittings fittings, BoatSpec boat) {
        this(id, mass, balance, hull, List.of(), new Suspension(1, 1, 0, 0, 1), engine, voice, steering, 1, 1, fuel, seats, health,
                parts, List.of(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), fittings, Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.of(boat), Optional.empty());
    }

    /** One that stands on its tail and has nobody aboard. */
    public VehicleSpec(String id, double mass, Vec3 balance, List<Box> hull, Engine engine, EngineVoice voice, Fuel fuel,
                       double health, List<PartSpec> parts, Fittings fittings, FanSpec fan) {
        this(id, mass, balance, hull, List.of(), new Suspension(1, 1, 0, 0, 1), engine, voice, new Steering(1, 1, 1), 1, 1, fuel, List.of(), health,
                parts, List.of(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), fittings, Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(fan));
    }

    /**
     * @param bounce  how often the body would bob on its springs, per second: low is soft
     * @param damping 0 bobs for ever, 1 does not bob at all
     * @param travel  how far a wheel moves between hanging free and fully pressed in
     * @param climb   the tallest ledge the wheels ride up
     * @param reach   how far ahead a wheel starts to rise for a ledge. Longer is smoother and less exact
     */
    public record Suspension(double bounce, double damping, double travel, double climb, double reach) {
    }

    /**
     * @param pull     acceleration from rest
     * @param power    how much of that is left at speed: pull falls off above this speed
     * @param topSpeed forwards, blocks per second
     * @param reverse  top speed backwards
     * @param brakes   deceleration
     * @param gears    forward gears, for how much it burns
     */
    public record Engine(double pull, double power, double topSpeed, double reverse, double brakes, int gears) {
    }

    /**
     * @param angle  the most the wheels turn, radians
     * @param steady speed at which half of that is left
     * @param rate   full locks per second
     */
    public record Steering(double angle, double steady, double rate) {
    }

    /**
     * Amounts are litres, rates litres per second.
     *
     * @param litres  a full tank
     * @param idle    burnt with the engine ticking over
     * @param flatOut burnt with the pedal down at high revs
     * @param leak    lost through a hole
     */
    public record Fuel(double litres, double idle, double flatOut, double leak) {
    }

    public VehicleSpec {
        hull = List.copyOf(hull);
        wheels = List.copyOf(wheels);
        seats = List.copyOf(seats);
        parts = List.copyOf(parts);
        cargo = List.copyOf(cargo);
    }

    /** Whether it can leave the ground. */
    public boolean flies() {
        return rotor.isPresent() || wing.isPresent() || fan.isPresent();
    }

    /** Heavy enough to push a tree over. */
    private static final double FELLS_TREES = 40_000;

    /** Whether trees give way to it, where they stop anything lighter. */
    public boolean fellsTrees() {
        return mass >= FELLS_TREES && !flies();
    }

    /** Whether its crew sit on ejection seats. Out of a plane with a hold they jump. */
    public boolean ejects() {
        return wing.isPresent() && !seats.isEmpty() && ramp.isEmpty();
    }

    /**
     * Which cargo place someone is looking at, if the hull is not in the way, or -1.
     *
     * @param from where they look from, in the vehicle's space
     */
    public int cargoAt(Vec3 from, Vec3 toward) {
        int best = -1;
        double nearest = Double.POSITIVE_INFINITY;
        for (Box b : hull) {
            if (!b.contains(from)) { // somebody inside sees no hull
                nearest = Math.min(nearest, b.enteredAt(from, toward));
            }
        }
        for (int i = 0; i < cargo.size(); i++) {
            double at = cargo.get(i).box().enteredAt(from, toward);
            if (at < nearest) {
                nearest = at;
                best = i;
            }
        }
        return best;
    }

    /** What its turret turns about, or the turntable of a launcher that takes its gunner along. */
    public Optional<Vec3> swivel() {
        return turret.map(TurretSpec::ring).or(() -> launcher.filter(LauncherSpec::gunnerTurns).map(LauncherSpec::turntable));
    }

    /** One box around the whole hull. */
    public Box bounds() {
        return around(hull);
    }

    /** One box around everything that can be hit, wheels included. */
    public Box outline() {
        List<Box> all = new ArrayList<>(hull);
        parts.forEach(part -> all.add(part.box()));
        return around(all);
    }

    /** The room it needs to stand in and be used: its outline, and the circle its blades make. */
    public Box room() {
        Box b = outline();
        List<Box> all = new ArrayList<>(List.of(b));
        rotor.ifPresent(r -> r.hubs().forEach(hub -> all.add(new Box(hub.x() - r.radius(), b.minY(), hub.z() - r.radius(),
                hub.x() + r.radius(), hub.y() + 0.5, hub.z() + r.radius()))));
        return around(all);
    }

    private static Box around(List<Box> boxes) {
        double[] lo = {1e9, 1e9, 1e9};
        double[] hi = {-1e9, -1e9, -1e9};
        for (Box b : boxes) {
            lo[0] = Math.min(lo[0], b.minX());
            lo[1] = Math.min(lo[1], b.minY());
            lo[2] = Math.min(lo[2], b.minZ());
            hi[0] = Math.max(hi[0], b.maxX());
            hi[1] = Math.max(hi[1], b.maxY());
            hi[2] = Math.max(hi[2], b.maxZ());
        }
        return new Box(lo[0], lo[1], lo[2], hi[0], hi[1], hi[2]);
    }

    /**
     * Where someone goes when they change seat. From the wheel it is the gunner's seat first, so that one person can
     * stop and shoot; otherwise the next one down that is free, or up in a
     * boat, where the navigator sits beside the helm. Where a gun is loaded by hand, or has a radar
     * with a screen of its own, it goes all the way round, so that somebody alone gets to every seat. Where there are guns at
     * the doors, it goes from the controls to each of those, and leaves out the seats for passengers.
     *
     * @return the seat, or -1 if there is none
     */
    public int seatAfter(int from, IntPredicate free) {
        List<ArmsSpec.DoorGun> doors = arms.map(ArmsSpec::doors).orElse(List.of());
        if (!doors.isEmpty() || ramp.filter(RampSpec::whole).isPresent()) {
            return crewSeatAfter(from, doors, free);
        }
        int gunner = turret.map(TurretSpec::gunner).or(() -> launcher.map(LauncherSpec::gunner)).orElse(from);
        if (seats.get(from).drives() && gunner != from && free.test(gunner)) {
            return gunner;
        }
        boolean round = turret.filter(t -> t.loader().isPresent() || t.radar().isPresent()).isPresent();
        int start = round && from == gunner ? seats.size() : from;
        int last = -1;
        for (int i = 1; i <= seats.size(); i++) {
            int to = Math.floorMod(boat.isPresent() ? from + i : start - i, seats.size());
            if (to != from && free.test(to)) {
                if (!round || to != gunner) {
                    return to;
                }
                last = to; // only if every other seat is taken
            }
        }
        return last;
    }

    /** Whether there are controls at more than one seat. */
    public boolean hasCopilot() {
        return seats.stream().filter(SeatSpec::drives).count() > 1;
    }

    /** The controls, the guns, and then whatever else there is up front. */
    private int crewSeatAfter(int from, List<ArmsSpec.DoorGun> doors, IntPredicate free) {
        List<Integer> round = new ArrayList<>(List.of(0));
        doors.forEach(door -> round.add(door.seat()));
        for (int i = 1; i < seats.size(); i++) {
            SeatSpec seat = seats.get(i);
            if (!round.contains(i) && ramp.filter(r -> r.leadsTo(seat)).isEmpty()) {
                round.add(i);
            }
        }
        int at = round.indexOf(from);
        for (int i = 1; i <= round.size(); i++) {
            int to = round.get((at + i) % round.size());
            if (to != from && free.test(to)) {
                return to;
            }
        }
        return -1;
    }

    /** Whether a part turns with the turret. */
    public boolean isOnTurret(PartSpec part) {
        if (turret.isEmpty() || part.kind() == PartSpec.Kind.TURRET) {
            return turret.isPresent();
        }
        WindowSpec window = window(part);
        return window != null && turret.orElseThrow().carries(window.seats().getFirst());
    }

    /** The window that a pane of glass belongs to, or null if it cannot be opened or covered. */
    public WindowSpec window(PartSpec part) {
        if (part.kind() == PartSpec.Kind.WINDOW) {
            for (WindowSpec window : fittings.windows()) {
                if (window.panes().contains(part.box())) {
                    return window;
                }
            }
        }
        return null;
    }

    /** Where a place would be if the turret, and it with it, had not turned this far. */
    Vec3 unswung(Vec3 place, double turn) {
        return turn == 0 ? place : turret.orElseThrow().swing(place, -turn);
    }
}
