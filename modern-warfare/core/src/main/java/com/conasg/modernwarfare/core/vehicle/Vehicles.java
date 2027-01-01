package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sensing.NoseRadar;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The vehicles there are. Numbers here must match the models made by {@code blender/build_*.py}. */
public final class Vehicles {

    /** The share of a blast that gets into the thin cab of a truck. */
    private static final double CAB = 0.5;

    private static final EngineVoice V8 =
            new EngineVoice("utility_truck", 8, 45, 175.0, 0.12, 0.22, 4, 0.66, 0.4, 0.18, 0.3, 0.2, 0.4);

    private static final double TRUCK_TRACK = 1.08;
    private static final double TRUCK_AXLE = 1.62;
    private static final double TRUCK_TYRE = 0.56;

    /** A four-wheel-drive army truck with two seats in the cab and room for four people or chests in its open bed. */
    public static final VehicleSpec UTILITY_TRUCK = new VehicleSpec("utility_truck", 4200,
            new Vec3(0, 0.95, 0.05),
            List.of(new Box(-1.2, 0.62, -2.6, 1.2, 1.45, 2.55), new Box(-1.1, 1.45, -0.75, 1.1, 2.4, 1.0)),
            axles(TRUCK_TRACK, TRUCK_TYRE, 0.42, TRUCK_AXLE, -TRUCK_AXLE),
            new VehicleSpec.Suspension(1.6, 0.5, 0.42, 1.1, 1.6),
            new VehicleSpec.Engine(5.0, 9.0, 22.0, 6.0, 11.0, 5),
            V8,
            new VehicleSpec.Steering(0.62, 11.0, 2.6), 1.25, 1.3,
            new VehicleSpec.Fuel(80, 0.01, 0.12, 1.5),
            List.of(seat(0.5, true), seat(-0.5, false),
                    bench(1, -1.25), bench(-1, -1.25), bench(1, -2.05), bench(-1, -2.05)),
            100, truckParts(),
            List.of(chest(1, -1.33, 2), chest(-1, -1.33, 3), chest(1, -2.13, 4), chest(-1, -2.13, 5)),
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
            new Fittings(lamps(0.80, 1.12, 2.485, 0.137), sideWindows(truckParts(), List.of(0), List.of(1)), Optional.empty(), CAB));

    /** The big slow six, chosen by ear for the LARS-2. The HIMARS has it too. */
    private static final EngineVoice HEAVY_DIESEL =
            new EngineVoice("lars", 6, 27.7, 100.0, 0.16, 0.22, 6, 0.55, 0.0, 0.0, 1.0, 0.15, 0.3);

    private static final double LARS_TRACK = 1.05;
    private static final double[] LARS_AXLES = {2.75, -1.35, -2.75};
    private static final double LARS_TYRE = 0.62;
    private static final String[] LARS_WHEELS = {"front", "middle", "rear"};
    /** From the middle of one tube to the next, across and down. */
    private static final double TUBE_ACROSS = 0.17;
    private static final double TUBE_DOWN = 0.165;
    /** The top three rows of a pack have five tubes; its lower corners are cut off. */
    private static final int[] TUBE_ROWS = {5, 5, 5, 3};

    /**
     * The West German LARS-2: 36 rockets on a six-wheeled lorry. Driver and commander sit in the cab, the gunner
     * between the two packs of tubes.
     */
    public static final VehicleSpec LARS = new VehicleSpec("lars", 17500,
            new Vec3(0, 1.25, -0.1),
            List.of(new Box(-1.25, 0.85, -4.1, 1.25, 1.45, 4.1), new Box(-1.25, 1.45, 2.05, 1.25, 2.95, 4.1),
                    new Box(-1.22, 1.45, 0.55, 1.22, 2.7, 2.05)),
            axles(LARS_TRACK, LARS_TYRE, 0.48, LARS_AXLES),
            new VehicleSpec.Suspension(1.5, 0.55, 0.45, 1.1, 1.7),
            new VehicleSpec.Engine(3.6, 8.0, 20.0, 5.0, 10.0, 6),
            HEAVY_DIESEL,
            new VehicleSpec.Steering(0.66, 9.0, 2.0), 1.25, 1.4,
            new VehicleSpec.Fuel(180, 0.02, 0.25, 2.0),
            List.of(new SeatSpec(new Vec3(0.58, 1.68, 2.9), new Vec3(0.58, 2.58, 3.02), new Vec3(1.85, 0, 2.9), 0, true),
                    new SeatSpec(new Vec3(-0.58, 1.68, 2.9), new Vec3(-0.58, 2.58, 3.02), new Vec3(-1.85, 0, 2.9), 0, false),
                    new SeatSpec(new Vec3(0, 1.85, -2.6), new Vec3(0, 2.75, -2.5), new Vec3(1.85, 0, -2.6), 0, false)),
            220, larsParts(), List.of(),
            Optional.of(new LauncherSpec(new Vec3(0, 1.45, -2.05), new Vec3(0, 0.72, -0.9), tubes(), 3.2, 0, 50,
                    12, 6, 2, true, List.of(new Vec3(0.95, 0.75, -3.9), new Vec3(-0.95, 0.75, -3.9)),
                    Optional.empty())), Optional.empty(), Optional.empty(), Optional.empty(),
            new Fittings(lamps(0.92, 0.98, 4.225, 0.112), sideWindows(larsParts(), List.of(0), List.of(1)), Optional.empty(), CAB));

    private static final double HIMARS_TRACK = 1.02;
    private static final double[] HIMARS_AXLES = {2.25, -1.3, -2.7};
    private static final double HIMARS_TYRE = 0.59;
    /** The middle of a pod in the launcher, from its hinge. */
    private static final Vec3 POD_SEAT = new Vec3(0, 0, 1.56);

    /**
     * The American M142 HIMARS: one pod of six guided rockets, or of one big missile, on a six-wheeled lorry. All three
     * of the crew sit side by side in its armoured cab, and it swaps pods with its own crane.
     */
    public static final VehicleSpec HIMARS = new VehicleSpec("himars", 16250,
            new Vec3(0, 1.2, 0),
            List.of(new Box(-1.2, 0.8, -3.45, 1.2, 1.3, 3.45), new Box(-1.2, 1.3, 1.3, 1.2, 2.95, 3.42),
                    new Box(-1.12, 1.3, 0.9, 1.16, 2.35, 1.3)),
            axles(HIMARS_TRACK, HIMARS_TYRE, 0.45, HIMARS_AXLES),
            new VehicleSpec.Suspension(1.5, 0.55, 0.45, 1.1, 1.7),
            new VehicleSpec.Engine(4.2, 9.0, 23.0, 5.0, 10.5, 6),
            HEAVY_DIESEL,
            new VehicleSpec.Steering(0.66, 9.5, 2.1), 1.25, 1.3,
            new VehicleSpec.Fuel(200, 0.02, 0.24, 2.0),
            List.of(himarsSeat(0.56, 0, new Vec3(1.8, 0, 2.2), true), himarsSeat(0, 0.26, new Vec3(-1.8, 0, 1.2), false),
                    himarsSeat(-0.56, 0, new Vec3(-1.8, 0, 2.2), false)),
            260, himarsParts(), List.of(),
            Optional.of(new LauncherSpec(new Vec3(0, 1.3, -1.75), new Vec3(0, 0.72, -1.15),
                    PodKind.ROCKETS.tubes().stream().map(POD_SEAT::add).toList(), 2 * PodKind.HALF_LENGTH, 0, 60,
                    20, 9, 1, false, List.of(), Optional.of(new CraneSpec(POD_SEAT, 3.9, 4.6, 1.5, 55, 3.2)))),
            Optional.empty(), Optional.empty(), Optional.empty(),
            new Fittings(List.of(lamp(0.825, 1.11, 3.525, 0.075), lamp(-0.825, 1.11, 3.525, 0.075),
                    lamp(0.985, 1.11, 3.525, 0.055), lamp(-0.985, 1.11, 3.525, 0.055)),
                    sideWindows(himarsParts(), List.of(0, 1), List.of(2, 1)), Optional.empty(), CAB));

    private static final double BRADLEY_TRACK = 1.32;
    /** Six road wheels a side, front first. */
    private static final double[] BRADLEY_WHEELS = {1.9, 1.14, 0.38, -0.38, -1.14, -1.9};
    private static final double BRADLEY_WHEEL = 0.36;
    /** Takes a few bullets, or one shell. */
    private static final double ARMOURED_GLASS = 40;
    /** The soldiers' places along each side, front first. */
    private static final double[] BRADLEY_BENCH = {-1.4, -2.05, -2.7};

    /**
     * The American M2 Bradley: a tracked carrier with a driver beside the engine, a gunner and a commander in the turret,
     * and six soldiers in the back behind a ramp.
     */
    public static final VehicleSpec BRADLEY = new VehicleSpec("bradley", 27600,
            new Vec3(0, 1.15, 0),
            List.of(new Box(-1.6, 0.62, -3.1, 1.6, 2.05, 2.1), new Box(-1.6, 0.85, 2.1, 1.6, 1.5, 3.25),
                    new Box(-1.3, 2.05, -1.15, 0.8, 2.85, 1.05)),
            roadWheels(BRADLEY_TRACK, 0.18, BRADLEY_WHEEL, BRADLEY_WHEELS),
            new VehicleSpec.Suspension(1.6, 0.6, 0.42, 1.1, 1.7),
            new VehicleSpec.Engine(4.2, 7.0, 17.8, 5.0, 11.0, 4),
            V8,
            new VehicleSpec.Steering(0, 1, 3.0), 1.3, 1.5,
            new VehicleSpec.Fuel(300, 0.03, 0.40, 2.5),
            List.of(new SeatSpec(new Vec3(0.72, 0.90, 1.3), new Vec3(0.72, 1.80, 1.4), new Vec3(2.15, 0, 1.4), 0, true),
                    new SeatSpec(new Vec3(0.15, 1.58, -0.1), new Vec3(0.15, 2.48, 0), new Vec3(2.15, 0, -0.1), 0, false),
                    new SeatSpec(new Vec3(-0.65, 1.58, -0.1), new Vec3(-0.65, 2.48, 0), new Vec3(-2.15, 0, -0.1), 0, false),
                    troop(1, -1.4), troop(-1, -1.4), troop(1, -2.05), troop(-1, -2.05), troop(1, -2.7), troop(-1, -2.7)),
            600, bradleyParts(), List.of(), Optional.empty(),
            Optional.of(new TrackSpec(BRADLEY_TRACK, 1.15, 14, 0.35, List.of(new TrackSpec.Roller(2.72, 0.84, 0.29),
                    new TrackSpec.Roller(1.25, 0.97, 0.09), new TrackSpec.Roller(-0.4, 0.97, 0.09),
                    new TrackSpec.Roller(-1.6, 0.95, 0.09), new TrackSpec.Roller(-2.68, 0.74, 0.26)), 84, 0.06)),
            Optional.of(new RampSpec(new Vec3(0, 0.56, -3.14), 108, 2.5, 0.81, 1.38,
                    new Box(-0.64, 0.58, -3.14, 0.64, 2.1, -0.98))),
            Optional.of(new TurretSpec(new Vec3(-0.25, 2.05, -0.05), new Vec3(0, 0.42, 0.65), 2.36, new Vec3(0.53, 0.82, 0.70),
                    -9, -6, 59, 60, 60, 1, 2, List.of(1, 2), Map.of(ShellKind.ARMOUR_PIERCING, 75, ShellKind.EXPLOSIVE, 225,
                    ShellKind.BULLET, 800, ShellKind.MISSILE, 2), 6, Optional.empty(), 0.17, new Vec3(-0.17, -0.04, 0.78), 1.6,
                    Optional.of(new TowSpec(new Vec3(1.05, 0.61, 0), new Vec3(0.24, 0.19, 0),
                            List.of(new Vec3(0.12, 0, 0.67), new Vec3(-0.12, 0, 0.67)), 40, 30)), Optional.empty())),
            new Fittings(List.of(lamp(1.185, 1.546, 2.66, 0.065), lamp(-1.335, 1.546, 2.66, 0.065),
                    lamp(1.335, 1.546, 2.66, 0.05), lamp(-1.185, 1.546, 2.66, 0.05)),
                    shutters(), Optional.of(new SmokeSpec(smokeTubes())), 0.02, Optional.of(new Armour(60, 30, 25, 15))));

    private static final double LEOPARD_TRACK = 1.39;
    /** Seven road wheels a side, front first. */
    private static final double[] LEOPARD_WHEELS = {2.36, 1.54, 0.72, -0.10, -0.92, -1.74, -2.56};
    private static final double LEOPARD_WHEEL = 0.41;
    /** The turret, facing forwards, with the ammunition behind it. */
    private static final Box LEOPARD_TURRET = new Box(-1.38, 1.80, -1.95, 1.38, 2.94, 1.95);
    /** From the middle of the commander's cupola to its periscopes. */
    private static final double CUPOLA = 0.31;
    private static final Vec3 LEOPARD_COMMANDER = new Vec3(-0.55, 2.76, -0.15);

    /**
     * The German Leopard 2A4: a tank with a 120 mm gun. The driver sits low in the front of the hull. The gunner has the
     * commander behind them on the right of the turret, and the loader is on the left, with the ammunition.
     */
    public static final VehicleSpec LEOPARD = new VehicleSpec("leopard", 55150,
            new Vec3(0, 1.05, 0),
            List.of(new Box(-1.8, 0.62, -3.85, 1.8, 1.80, 2.4), new Box(-1.8, 0.85, 2.4, 1.8, 1.42, 3.85), LEOPARD_TURRET),
            roadWheels(LEOPARD_TRACK, 0.22, LEOPARD_WHEEL, LEOPARD_WHEELS),
            new VehicleSpec.Suspension(1.5, 0.6, 0.45, 1.1, 1.7),
            new VehicleSpec.Engine(5.0, 7.0, 20.0, 8.5, 12.0, 4),
            V8,
            new VehicleSpec.Steering(0, 1, 3.0), 1.3, 1.2,
            new VehicleSpec.Fuel(1200, 0.08, 1.0, 5.0),
            List.of(new SeatSpec(new Vec3(-0.55, 0.60, 1.95), new Vec3(-0.55, 1.50, 2.05), new Vec3(-2.4, 0, 2.05), 0, true),
                    new SeatSpec(new Vec3(-0.55, 1.36, 0.70), new Vec3(-0.55, 2.26, 0.80), new Vec3(-2.4, 0, 0.8), 0, false),
                    new SeatSpec(LEOPARD_COMMANDER.sub(new Vec3(0, 0.90, 0.10)), LEOPARD_COMMANDER, new Vec3(-2.4, 0, -0.3), 0, false),
                    new SeatSpec(new Vec3(0.66, 1.36, 0.05), new Vec3(0.66, 2.26, 0.10), new Vec3(2.4, 0, 0.1), 50, false)),
            1200, leopardParts(), List.of(), Optional.empty(),
            Optional.of(new TrackSpec(LEOPARD_TRACK, 0.95, 16, 0.35, List.of(new TrackSpec.Roller(3.16, 0.74, 0.28),
                    new TrackSpec.Roller(1.95, 1.02, 0.08), new TrackSpec.Roller(0.31, 1.02, 0.08),
                    new TrackSpec.Roller(-1.33, 1.02, 0.08), new TrackSpec.Roller(-3.30, 0.74, 0.31)), 82, 0.06)),
            Optional.empty(),
            Optional.of(new TurretSpec(new Vec3(0, 1.80, 0.35), new Vec3(0, 0.42, 1.25), 4.25, new Vec3(-0.68, 0.98, 1.05),
                    -9, -3, 20, 40, 20, 1, 2, List.of(1, 2, 3), Map.of(ShellKind.HEAT, 20, ShellKind.SABOT, 22, ShellKind.BULLET, 1000),
                    0, Optional.of(new LoaderSpec(List.of(3), 170, 80, new Vec3(0.30, 0.24, -1.00), new Vec3(0, 0, -0.75))), 0.36,
                    new Vec3(0.24, 0.02, 0.62), 1.2, Optional.empty(), Optional.empty())),
            new Fittings(List.of(lamp(1.30, 1.50, 3.36, 0.085), lamp(-1.30, 1.50, 3.36, 0.085)),
                    leopardShutters(), Optional.of(new SmokeSpec(leopardSmoke())), 0.01, Optional.of(new Armour(600, 80, 45, 40))));

    private static final double PZH_TRACK = 1.39;
    /** Seven road wheels a side, front first. */
    private static final double[] PZH_WHEELS = {2.40, 1.58, 0.76, -0.06, -0.88, -1.70, -2.52};
    private static final double PZH_WHEEL = 0.41;
    /** The turret, facing forwards. It sits over the back of the hull. */
    private static final Box PZH_TURRET = new Box(-1.62, 1.80, -3.80, 1.62, 3.36, 0.75);
    private static final Vec3 PZH_COMMANDER = new Vec3(-0.70, 3.10, -1.95);
    /** The gun reaches 2,600 blocks. The real one reaches 30 to 40 km. */
    private static final ArtillerySpec PZH_GUN = new ArtillerySpec(160, 150, 20, 64, 2.0, 0.005);

    /**
     * The Panzerhaubitze 2000: a 155 mm howitzer on tracks. The engine is at the front with the driver to its right,
     * which leaves the back for a big turret. The gunner has the commander behind them on the right, and two loaders
     * stand on the left.
     */
    public static final VehicleSpec PZH = new VehicleSpec("pzh", 55300,
            new Vec3(0, 1.10, 0),
            List.of(new Box(-1.78, 0.62, -3.96, 1.78, 1.80, 2.4), new Box(-1.78, 0.85, 2.4, 1.78, 1.42, 3.96), PZH_TURRET),
            roadWheels(PZH_TRACK, 0.22, PZH_WHEEL, PZH_WHEELS),
            new VehicleSpec.Suspension(1.5, 0.6, 0.45, 1.1, 1.7),
            new VehicleSpec.Engine(3.8, 7.0, 16.7, 6.5, 11.0, 4),
            V8,
            new VehicleSpec.Steering(0, 1, 3.0), 1.3, 1.2,
            new VehicleSpec.Fuel(1000, 0.06, 0.8, 4.0),
            List.of(new SeatSpec(new Vec3(-0.55, 0.60, 1.95), new Vec3(-0.55, 1.50, 2.05), new Vec3(-2.4, 0, 2.05), 0, true),
                    new SeatSpec(new Vec3(-0.60, 1.52, -0.95), new Vec3(-0.60, 2.42, -0.85), new Vec3(-2.4, 0, -0.85), 0, false),
                    new SeatSpec(PZH_COMMANDER.sub(new Vec3(0, 0.90, 0.10)), PZH_COMMANDER, new Vec3(-2.4, 0, -2.0), 0, false),
                    new SeatSpec(new Vec3(0.66, 1.52, -1.05), new Vec3(0.66, 2.42, -1.00), new Vec3(2.4, 0, -1.0), 50, false),
                    new SeatSpec(new Vec3(0.62, 1.52, -1.98), new Vec3(0.62, 2.42, -1.93), new Vec3(2.4, 0, -2.1), 70, false)),
            800, pzhParts(), List.of(), Optional.empty(),
            Optional.of(new TrackSpec(PZH_TRACK, 0.95, 16, 0.35, List.of(new TrackSpec.Roller(3.24, 0.78, 0.31),
                    new TrackSpec.Roller(1.99, 1.02, 0.08), new TrackSpec.Roller(0.35, 1.02, 0.08),
                    new TrackSpec.Roller(-1.29, 1.02, 0.08), new TrackSpec.Roller(-3.24, 0.74, 0.28)), 82, 0.06)),
            Optional.empty(),
            Optional.of(new TurretSpec(new Vec3(0, 1.80, -1.45), new Vec3(0, 0.60, 1.60), 7.55, new Vec3(-0.70, 1.32, 1.20),
                    -2.5, -2.5, 65, 18, 12, 1, 2, List.of(1, 2, 3, 4), Map.of(ShellKind.HOWITZER, 48, ShellKind.THERMITE, 12, ShellKind.MINES, 12,
                            ShellKind.SMOKE, 12, ShellKind.ILLUMINATION, 12),
                    0, Optional.of(new LoaderSpec(List.of(3, 4), 120, 60, new Vec3(0.34, 0.10, -0.75), new Vec3(0, 0, -0.85))), 0.45,
                    Vec3.ZERO, 1, Optional.empty(), Optional.of(PZH_GUN))),
            new Fittings(List.of(lamp(1.30, 1.50, 3.36, 0.085), lamp(-1.30, 1.50, 3.36, 0.085)),
                    pzhShutters(), Optional.of(new SmokeSpec(pzhSmoke())), 0.02, Optional.of(new Armour(35, 25, 20, 15))));

    private static final double GEPARD_TRACK = 1.35;
    /** Seven road wheels a side, front first. The gap behind the third is a little wider. */
    private static final double[] GEPARD_WHEELS = {2.02, 1.32, 0.62, -0.16, -0.86, -1.56, -2.26};
    private static final double GEPARD_WHEEL = 0.39;
    /** The turret with a gun on either side of it, facing forwards. */
    private static final Box GEPARD_TURRET = new Box(-1.50, 1.80, -1.45, 1.50, 2.92, 1.70);

    /**
     * The German Flakpanzer Gepard: an anti-aircraft tank on the hull of the Leopard 1, with a pair of 35 mm guns and
     * a search radar of its own. The gunner and the commander sit side by side between the guns.
     */
    public static final VehicleSpec GEPARD = new VehicleSpec("gepard", 47300,
            new Vec3(0, 1.10, 0),
            List.of(new Box(-1.65, 0.60, -3.42, 1.65, 1.80, 2.25), new Box(-1.65, 0.85, 2.25, 1.65, 1.40, 3.42), GEPARD_TURRET),
            roadWheels(GEPARD_TRACK, 0.20, GEPARD_WHEEL, GEPARD_WHEELS),
            new VehicleSpec.Suspension(1.5, 0.6, 0.45, 1.1, 1.7),
            new VehicleSpec.Engine(4.6, 7.0, 18.0, 7.6, 12.0, 4),
            V8,
            new VehicleSpec.Steering(0, 1, 3.0), 1.3, 1.2,
            new VehicleSpec.Fuel(985, 0.07, 0.9, 4.5),
            List.of(new SeatSpec(new Vec3(-0.55, 0.60, 1.75), new Vec3(-0.55, 1.50, 1.85), new Vec3(-2.3, 0, 1.85), 0, true),
                    new SeatSpec(new Vec3(-0.36, 1.42, -0.05), new Vec3(-0.36, 2.32, 0.05), new Vec3(-2.3, 0, 0), 0, false),
                    new SeatSpec(new Vec3(0.36, 1.42, -0.05), new Vec3(0.36, 2.32, 0.05), new Vec3(2.3, 0, 0), 0, false)),
            700, gepardParts(), List.of(), Optional.empty(),
            Optional.of(new TrackSpec(GEPARD_TRACK, 1.0, 16, 0.35, List.of(new TrackSpec.Roller(2.74, 0.79, 0.27),
                    new TrackSpec.Roller(1.67, 0.98, 0.07), new TrackSpec.Roller(0.24, 0.98, 0.07),
                    new TrackSpec.Roller(-1.22, 0.98, 0.07), new TrackSpec.Roller(-2.84, 0.75, 0.27)), 84, 0.06)),
            Optional.empty(),
            Optional.of(new TurretSpec(new Vec3(0, 1.80, 0.25), new Vec3(0, 0.66, -0.70), 4.50, new Vec3(-0.40, 1.24, 0.42),
                    -10, -5, 85, 90, 56, 1, 2, List.of(1, 2), Map.of(ShellKind.FLAK, 640, ShellKind.FLAK_PIERCING, 40),
                    1, Optional.empty(), 0.10, Vec3.ZERO, 1, Optional.empty(), Optional.empty(), 1.22,
                    Optional.of(new SearchRadar(new Vec3(0, 1.02, -1.30), 0.75, new NoseRadar.Spec(500, 180))))),
            new Fittings(List.of(lamp(0.98, 1.44, 2.99, 0.08), lamp(-0.98, 1.44, 2.99, 0.08)),
                    gepardShutters(), Optional.of(new SmokeSpec(gepardSmoke())), 0.02, Optional.of(new Armour(70, 35, 25, 15))));

    private static final EngineVoice TURBINES =
            new EngineVoice("apache", 4, 12.0, 24.0, 0.05, 1.0, 1, 1.0, 0.0, 0.0, 0.2, 0.2, 0.3);

    /**
     * The American AH-64D Apache, a two-seat attack helicopter. The pilot sits behind the gunner and higher up. It
     * stands on two wheels under the wings and one under the tail.
     */
    public static final VehicleSpec APACHE = new VehicleSpec("apache", 7270,
            new Vec3(0, 1.75, 0.05),
            List.of(new Box(-0.95, 0.95, -2.4, 0.95, 1.75, 2.9), new Box(-0.5, 0.95, 2.9, 0.5, 1.75, 4.4),
                    new Box(-0.5, 1.75, 0.9, 0.5, 2.75, 3.5), new Box(-1.2, 1.75, -2.2, 1.2, 2.9, 0.9),
                    new Box(-0.35, 1.35, -9.6, 0.35, 2.15, -2.4), new Box(-0.12, 2.15, -9.9, 0.12, 3.5, -8.7),
                    new Box(-2.6, 1.5, -0.7, 2.6, 1.75, 0.35), new Box(-0.25, 2.9, -0.25, 0.25, 3.7, 0.25)),
            List.of(new WheelSpec(new Vec3(1.02, 0.20, 1.3), 0.36, 0, 0, 0.441), new WheelSpec(new Vec3(-1.02, 0.20, 1.3), 0.36, 0, 0, 0.441),
                    new WheelSpec(new Vec3(0, 0.07, -9.3), 0.23, 0, 0, 0.118)),
            new VehicleSpec.Suspension(1.7, 0.7, 0.42, 0.6, 1.2),
            new VehicleSpec.Engine(0, 1, 45.0, 14.0, 9.0, 1),
            TURBINES,
            new VehicleSpec.Steering(0, 1, 4.0), 1.1, 1.4,
            new VehicleSpec.Fuel(500, 0.12, 0.75, 2.5),
            List.of(new SeatSpec(new Vec3(0, 1.60, 1.35), new Vec3(0, 2.50, 1.45), new Vec3(-1.9, 0, 1.9), 0, true),
                    new SeatSpec(new Vec3(0, 1.12, 2.75), new Vec3(0, 2.02, 2.85), new Vec3(-1.9, 0, 3.0), 0, false)),
            240, apacheParts(), List.of(),
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
            new Fittings(List.of(lamp(0.13, 0.96, 3.62, 0.08), lamp(-0.13, 0.96, 3.62, 0.08)), List.of(), Optional.empty(), 0.35, Optional.empty(),
                    List.of(Beacon.left(new Vec3(2.62, 1.66, -0.18)), Beacon.right(new Vec3(-2.62, 1.66, -0.18)), Beacon.tail(new Vec3(0, 2.4, -10.0)),
                            Beacon.flashing(new Vec3(0, 3.55, -9.3)))),
            Optional.of(new RotorSpec(new Vec3(0, 3.75, 0), 7.3, new Vec3(0.32, 3.15, -9.35), 1.4, 14.0, 9.0, 1.3,
                    Math.toRadians(24), 1.55, 8.0, 4.8)),
            Optional.of(new ArmsSpec(Optional.of(new ArmsSpec.Gun(new Vec3(0, 0.80, 2.62), 1.46, 86, -60, -14, 11, 130, 2)),
                    Optional.of(new ArmsSpec.Pods(List.of(new Vec3(2.25, 0.96, -0.18), new Vec3(-2.25, 0.96, -0.18)), 0.86, 20, 3.5, 3)),
                    Map.of(ShellKind.HUNTER, new ArmsSpec.Rails(apacheMissiles(), 14)), new Vec3(0, 1.20, 4.85), 1,
                    Map.of(ShellKind.CHAIN_GUN, 300, ShellKind.ROCKET, 38, ShellKind.HUNTER, 8), 8, Optional.empty())), Optional.empty());

    /**
     * The Swedish JAS 39C Gripen, a small single-seat fighter with one engine, made to fly from short strips of road.
     */
    public static final VehicleSpec GRIPEN = new VehicleSpec("gripen", 8500,
            new Vec3(0, 1.75, 0),
            List.of(new Box(-1.0, 1.2, -5.6, 1.0, 2.4, 3.0), new Box(-0.5, 1.3, 3.0, 0.5, 2.3, 6.0),
                    new Box(-0.2, 1.55, 6.0, 0.2, 1.95, 7.4), new Box(-0.4, 2.3, 2.7, 0.4, 3.0, 5.2),
                    new Box(-4.2, 1.90, -4.2, 4.2, 2.05, -1.8), new Box(-2.6, 1.90, -1.8, 2.6, 2.05, 0.3),
                    new Box(-0.08, 2.4, -6.3, 0.08, 4.4, -3.8), new Box(-0.55, 1.3, -6.6, 0.55, 2.3, -5.6)),
            List.of(new WheelSpec(new Vec3(0, 0.082, 4.5), 0.24, 1, 0, 0.135), new WheelSpec(new Vec3(1.2, 0.172, -0.7), 0.33, 0, 0, 0.4325),
                    new WheelSpec(new Vec3(-1.2, 0.172, -0.7), 0.33, 0, 0, 0.4325)),
            new VehicleSpec.Suspension(1.7, 0.7, 0.42, 0.6, 1.2),
            new VehicleSpec.Engine(0, 1, 78.0, 2.0, 9.0, 1),
            TURBINES,
            new VehicleSpec.Steering(0.9, 5, 3.0), 1.2, 1.4,
            new VehicleSpec.Fuel(900, 0.12, 3.2, 4.0),
            List.of(new SeatSpec(new Vec3(0, 1.75, 3.90), new Vec3(0, 2.65, 4.00), new Vec3(1.9, 0, 4.0), 0, true)),
            220, gripenParts(), List.of(),
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
            new Fittings(lamps(0.10, 0.95, 4.63, 0.07), List.of(), Optional.empty(), 0.35, Optional.empty(),
                    List.of(Beacon.left(new Vec3(4.36, 1.96, -2.6)), Beacon.right(new Vec3(-4.36, 1.96, -2.6)), Beacon.tail(new Vec3(0, 4.35, -6.3)),
                            Beacon.strobe(new Vec3(0, 4.48, -5.6)), Beacon.flashing(new Vec3(0, 1.12, -1.4)))),
            Optional.empty(), Optional.of(new ArmsSpec(Optional.of(new ArmsSpec.Gun(new Vec3(0.40, 1.13, 1.70), 1.70, 3, -3, -3, 3, 60, 1)),
                    Optional.empty(), gripenStores(), new Vec3(0, 1.28, 5.75), -1,
                    Map.of(ShellKind.SEEKER, 4, ShellKind.HARM, 2, ShellKind.CRUISE, 2, ShellKind.BOMB, 4, ShellKind.FIGHTER_GUN, 120), 8,
                    Optional.of(new NoseRadar.Spec(600, 60)))),
            Optional.of(new WingSpec(20, Math.toRadians(24), 4.0, 7.5, 13.0, 0.00212, 3.2, 5.0, 2.2, false)));

    /**
     * The CH-47F Chinook, which Britain and Germany fly: a helicopter that carries twenty soldiers or their stores. The pilot
     * sits on the right. Two machine guns look out behind the cockpit and a third over the ramp. From the ramp to the cockpit
     * it is all one room, high enough to stand in.
     */
    public static final VehicleSpec CHINOOK = new VehicleSpec("chinook", 14500,
            new Vec3(0, 1.9, -0.4),
            List.of(new Box(-1.35, 0.45, -4.70, 1.35, 2.95, 6.10), new Box(-1.05, 0.65, 6.10, 1.05, 2.45, 7.70),
                    new Box(-1.20, 2.62, -7.60, 1.20, 3.05, -4.70), new Box(-1.88, 0.50, -4.60, 1.88, 1.35, 3.30),
                    new Box(-0.50, 2.95, 4.50, 0.50, 4.25, 6.80), new Box(-0.42, 3.05, -7.75, 0.42, 5.15, -4.30),
                    new Box(-1.60, 2.80, -6.60, 1.60, 3.70, -4.20)),
            List.of(new WheelSpec(new Vec3(1.55, 0.26, 2.10), 0.42, 0, 0, 0.3077), new WheelSpec(new Vec3(-1.55, 0.26, 2.10), 0.42, 0, 0, 0.3077),
                    new WheelSpec(new Vec3(1.55, 0.20, -4.40), 0.36, 0, 0, 0.1923), new WheelSpec(new Vec3(-1.55, 0.20, -4.40), 0.36, 0, 0, 0.1923)),
            new VehicleSpec.Suspension(1.7, 0.7, 0.42, 0.6, 1.2),
            new VehicleSpec.Engine(0, 1, 47.0, 12.0, 9.0, 1),
            TURBINES,
            new VehicleSpec.Steering(0, 1, 4.0), 1.1, 1.4,
            new VehicleSpec.Fuel(1000, 0.25, 1.5, 3.0),
            chinookSeats(),
            420, chinookParts(), chinookCargo(),
            Optional.empty(), Optional.empty(),
            Optional.of(new RampSpec(new Vec3(0, 0.73, -4.72), 54, 50.4, 4.0, 1.02, 2.94,
                    new Box(-0.75, 0.75, -4.72, 0.75, 2.72, 5.25), true, Optional.empty(), Optional.empty())),
            Optional.empty(),
            new Fittings(List.of(lamp(0.42, 0.62, 6.72, 0.09), lamp(-0.42, 0.62, 6.72, 0.09)), List.of(), Optional.empty(), 0.35, Optional.empty(),
                    List.of(Beacon.left(new Vec3(1.93, 1.10, 1.0)), Beacon.right(new Vec3(-1.93, 1.10, 1.0)), Beacon.tail(new Vec3(0, 3.4, -7.95)),
                            Beacon.flashing(new Vec3(0, 0.40, 0.6)))),
            Optional.of(new RotorSpec(new Vec3(0, 4.60, 5.92), 9.14, new Vec3(0, 5.55, -5.93), 9.14, 12.0, 8.5, 0.95,
                    Math.toRadians(20), 1.7, 12.0, 3.75, 3, true)),
            Optional.of(new ArmsSpec(Optional.empty(), Optional.empty(), Map.of(), new Vec3(0, 1.30, 7.75), -1,
                    Map.of(ShellKind.BULLET, 1800), 12, Optional.empty(),
                    List.of(new ArmsSpec.DoorGun(2, new ArmsSpec.Gun(new Vec3(1.40, 1.62, 4.12), 0.86, 48, -45, -20, 12, 240, 2), 90, false),
                            new ArmsSpec.DoorGun(3, new ArmsSpec.Gun(new Vec3(-1.40, 1.62, 4.12), 0.86, 48, -45, -20, 12, 240, 2), -90, false),
                            new ArmsSpec.DoorGun(4, new ArmsSpec.Gun(new Vec3(0.62, 1.55, -4.55), 0.86, 50, -60, -8, 12, 240, 2), 180, true)))),
            Optional.empty());

    /** Half the span of the A400M, and how high its wing sits. */
    private static final double ATLAS_SPAN = 17.0;

    /**
     * The Airbus A400M, which carries troops and vehicles for Germany, Britain, France, Spain and others. Four propellers pull
     * it off short, rough strips. Outside it is four fifths of its real size, as the airfields people build are small. The
     * hold is as wide as the walls allow, so that a vehicle up to the size of the Bradley fits.
     */
    public static final VehicleSpec A400M = new VehicleSpec("a400m", 76500,
            new Vec3(0, 3.2, 0.92),
            List.of(new Box(-2.25, 0.90, -8.0, 2.25, 5.40, 12.5), new Box(-1.70, 1.30, 12.5, 1.70, 4.60, 15.5),
                    new Box(-0.90, 1.70, 15.5, 0.90, 3.40, 17.4), new Box(-1.90, 2.70, -13.0, 1.90, 5.30, -8.0),
                    new Box(-0.90, 3.80, -18.0, 0.90, 5.20, -13.0), new Box(-ATLAS_SPAN, 5.20, -0.8, ATLAS_SPAN, 5.60, 2.9),
                    new Box(-3.00, 0.50, -3.6, 3.00, 2.10, 3.6), new Box(-0.20, 5.20, -18.0, 0.20, 11.60, -13.6),
                    new Box(-5.20, 11.40, -18.4, 5.20, 11.75, -15.8)),
            atlasWheels(),
            new VehicleSpec.Suspension(1.7, 0.7, 0.42, 0.6, 1.2),
            new VehicleSpec.Engine(0, 1, 52.0, 2.0, 7.0, 1),
            TURBINES,
            new VehicleSpec.Steering(0.9, 5, 3.0), 1.2, 1.4,
            new VehicleSpec.Fuel(4000, 0.5, 5.0, 4.0),
            atlasSeats(),
            900, atlasParts(), List.of(),
            Optional.empty(), Optional.empty(),
            Optional.of(new RampSpec(new Vec3(0, 1.10, -8.0), 61.4, 43.1, 5.0, 1.70, 4.40, new Box(-1.8, 1.15, -8.0, 1.8, 4.45, 9.2), true,
                    Optional.of(new RampSpec.CrewDoor(new Box(1.72, 1.15, 8.25, 2.30, 3.15, 9.15), 3.0)),
                    Optional.of(new RampSpec.Upstairs(0.75, 9.275, 10.775, new Box(-1.5, 2.45, 11.4, 1.5, 4.85, 12.85))))),
            Optional.empty(),
            new Fittings(List.of(), List.of(), Optional.empty(), 0.35, Optional.empty(),
                    List.of(Beacon.left(new Vec3(ATLAS_SPAN + 0.05, 5.4, 0.3)), Beacon.right(new Vec3(-ATLAS_SPAN - 0.05, 5.4, 0.3)),
                            Beacon.tail(new Vec3(0, 4.6, -18.1)), Beacon.strobe(new Vec3(0, 11.85, -17.0)), Beacon.flashing(new Vec3(0, 0.82, 1.0)))),
            Optional.empty(), Optional.empty(),
            Optional.of(new WingSpec(15, Math.toRadians(16), 1.5, 7.0, 7.0, 0.0029, 0.65, 6.0, 3.0, true)));

    /** The two pilots, then twelve seats along each wall of the hold, left and right in turn. */
    private static List<SeatSpec> atlasSeats() {
        List<SeatSpec> seats = new ArrayList<>(List.of(
                new SeatSpec(new Vec3(0.70, 3.05, 13.30), new Vec3(0.70, 3.95, 13.42), new Vec3(3.6, 0, 11.0), 0, true),
                new SeatSpec(new Vec3(-0.70, 3.05, 13.30), new Vec3(-0.70, 3.95, 13.42), new Vec3(-3.6, 0, 11.0), 0, true)));
        for (int row = 0; row < 12; row++) {
            for (int side = 1; side >= -1; side -= 2) {
                double z = 7.8 - row * 0.68;
                seats.add(new SeatSpec(new Vec3(side * 1.50, 1.58, z), new Vec3(side * 1.40, 2.46, z), new Vec3(side * 0.8, 0, -13.0), side * 90, false));
            }
        }
        return seats;
    }

    private static List<WheelSpec> atlasWheels() {
        List<WheelSpec> wheels = new ArrayList<>(List.of(new WheelSpec(new Vec3(0, 0.292, 11.5), 0.45, 1, 0, 0.08)));
        for (int row = 0; row < 3; row++) {
            for (int side = 1; side >= -1; side -= 2) {
                wheels.add(new WheelSpec(new Vec3(side * 2.45, 0.392, 1.6 - 1.6 * row), 0.55, 0, 0, 0.92 / 6));
            }
        }
        return wheels;
    }

    private static List<PartSpec> atlasParts() {
        List<PartSpec> parts = new ArrayList<>();
        String[] engines = {"left_outer", "left_inner", "right_inner", "right_outer"};
        double[] across = {10.4, 5.6, -5.6, -10.4};
        for (int i = 0; i < 4; i++) {
            parts.add(new PartSpec("engine_" + engines[i], PartSpec.Kind.ENGINE, new Box(across[i] - 0.6, 4.3, 0.6, across[i] + 0.6, 5.5, 5.2), 70));
        }
        parts.add(new PartSpec("fuel_tank_left", PartSpec.Kind.FUEL_TANK, new Box(2.4, 5.2, -0.4, 9.0, 5.6, 2.4), 80));
        parts.add(new PartSpec("fuel_tank_right", PartSpec.Kind.FUEL_TANK, new Box(-9.0, 5.2, -0.4, -2.4, 5.6, 2.4), 80));
        parts.add(new PartSpec("wing_left", PartSpec.Kind.WING, new Box(2.4, 5.15, -0.8, ATLAS_SPAN, 5.65, 2.9), 160, 0));
        parts.add(new PartSpec("wing_right", PartSpec.Kind.WING, new Box(-ATLAS_SPAN, 5.15, -0.8, -2.4, 5.65, 2.9), 160, 1));
        List<WheelSpec> wheels = atlasWheels();
        for (int i = 0; i < wheels.size(); i++) {
            WheelSpec wheel = wheels.get(i);
            double r = wheel.radius();
            double x = wheel.hub().x();
            double z = wheel.hub().z();
            parts.add(new PartSpec("wheel_" + i, PartSpec.Kind.WHEEL, new Box(x - 0.3, 0, z - r, x + 0.3, 2 * r, z + r), 30, i));
        }
        parts.add(window("windscreen_left", 0.05, 1.55, 3.75, 4.66, 14.15, 15.50));
        parts.add(window("windscreen_right", -1.55, -0.05, 3.75, 4.66, 14.15, 15.50));
        parts.add(window("window_left", 1.22, 2.06, 3.75, 4.62, 13.30, 15.00));
        parts.add(window("window_right", -2.06, -1.22, 3.75, 4.62, 13.30, 15.00));
        return parts;
    }

    /** How far apart the seats along the walls of the Chinook are. Must match the model. */
    private static final double CHINOOK_ROW = 0.68;

    private static List<SeatSpec> chinookSeats() {
        List<SeatSpec> seats = new ArrayList<>(List.of(
                new SeatSpec(new Vec3(-0.56, 1.30, 5.80), new Vec3(-0.56, 2.20, 5.92), new Vec3(-2.3, 0, 4.9), 0, true),
                new SeatSpec(new Vec3(0.56, 1.30, 5.80), new Vec3(0.56, 2.20, 5.92), new Vec3(2.3, 0, 4.9), 0, true),
                new SeatSpec(new Vec3(0.62, 1.20, 4.12), new Vec3(0.70, 2.08, 4.12), new Vec3(2.3, 0, 4.1), -90, false),
                new SeatSpec(new Vec3(-0.62, 1.20, 4.12), new Vec3(-0.70, 2.08, 4.12), new Vec3(-2.3, 0, 4.1), 90, false),
                new SeatSpec(new Vec3(0.62, 1.16, -3.92), new Vec3(0.62, 2.02, -4.00), new Vec3(0.5, 0, -8.2), 180, false)));
        for (int row = 0; row < 10; row++) {
            for (int side = 1; side >= -1; side -= 2) {
                double z = chinookRow(row);
                seats.add(new SeatSpec(new Vec3(side * 0.90, 1.14, z), new Vec3(side * 0.80, 2.02, z), new Vec3(side * 0.5, 0, -8.2), side * 90, false));
            }
        }
        return seats;
    }

    private static double chinookRow(int row) {
        return 3.05 - row * CHINOOK_ROW;
    }

    /** Each seat along the walls folds up to make room for a chest. */
    private static List<CargoSpec> chinookCargo() {
        List<CargoSpec> places = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            double x = i % 2 == 0 ? 0.80 : -0.80;
            double z = chinookRow(i / 2);
            places.add(new CargoSpec(new Box(x - 0.33, 0.76, z - 0.33, x + 0.33, 1.42, z + 0.33), 5 + i));
        }
        return places;
    }

    private static List<PartSpec> chinookParts() {
        List<PartSpec> parts = new ArrayList<>(List.of(
                new PartSpec("engine_left", PartSpec.Kind.ENGINE, new Box(0.70, 2.85, -6.5, 1.60, 3.70, -4.2), 40),
                new PartSpec("engine_right", PartSpec.Kind.ENGINE, new Box(-1.60, 2.85, -6.5, -0.70, 3.70, -4.2), 40),
                new PartSpec("fuel_tank_left", PartSpec.Kind.FUEL_TANK, new Box(1.35, 0.55, -2.4, 1.88, 1.30, 2.4), 40),
                new PartSpec("fuel_tank_right", PartSpec.Kind.FUEL_TANK, new Box(-1.88, 0.55, -2.4, -1.35, 1.30, 2.4), 40),
                new PartSpec("rotor", PartSpec.Kind.ROTOR, new Box(-0.5, 4.20, 5.42, 0.5, 4.85, 6.42), 45),
                new PartSpec("rotor_rear", PartSpec.Kind.ROTOR, new Box(-0.5, 5.15, -6.43, 0.5, 5.80, -5.43), 45),
                new PartSpec("wheel_front_left", PartSpec.Kind.WHEEL, new Box(1.38, 0, 1.68, 1.72, 0.84, 2.52), 22, 0),
                new PartSpec("wheel_front_right", PartSpec.Kind.WHEEL, new Box(-1.72, 0, 1.68, -1.38, 0.84, 2.52), 22, 1),
                new PartSpec("wheel_rear_left", PartSpec.Kind.WHEEL, new Box(1.42, 0, -4.76, 1.68, 0.72, -4.04), 18, 2),
                new PartSpec("wheel_rear_right", PartSpec.Kind.WHEEL, new Box(-1.68, 0, -4.76, -1.42, 0.72, -4.04), 18, 3),
                window("windscreen_left", 0.04, 0.82, 1.80, 2.56, 6.55, 7.38), window("windscreen_right", -0.82, -0.04, 1.80, 2.56, 6.55, 7.38),
                window("window_left", 0.80, 1.24, 1.80, 2.52, 5.50, 7.10), window("window_right", -1.24, -0.80, 1.80, 2.52, 5.50, 7.10)));
        for (int i = 0; i < 4; i++) {
            double z = 2.55 - i * 1.95;
            parts.add(window("cabin_left_" + (i + 1), 1.33, 1.37, 1.92, 2.32, z - 0.20, z + 0.20));
            parts.add(window("cabin_right_" + (i + 1), -1.37, -1.33, 1.92, 2.32, z - 0.20, z + 0.20));
        }
        return parts;
    }

    private Vehicles() {
    }

    /** Left and right in turn, so that the load stays balanced. The outermost go last, as they weigh least. */
    private static Map<ShellKind, ArmsSpec.Rails> gripenStores() {
        return Map.of(
                ShellKind.SEEKER, new ArmsSpec.Rails(pairs(new Vec3(4.31, 1.93, -3.10), new Vec3(2.40, 1.50, -2.10)), 14),
                ShellKind.HARM, new ArmsSpec.Rails(pairs(new Vec3(3.05, 1.48, -2.50)), 20),
                ShellKind.CRUISE, new ArmsSpec.Rails(pairs(new Vec3(1.72, 1.42, -1.90)), 30),
                ShellKind.BOMB, new ArmsSpec.Rails(pairs(new Vec3(0.30, 0.93, -2.60), new Vec3(0.30, 0.93, 0.90)), 5));
    }

    private static List<Vec3> pairs(Vec3... left) {
        List<Vec3> places = new ArrayList<>();
        for (Vec3 one : left) {
            places.add(one);
            places.add(new Vec3(-one.x(), one.y(), one.z()));
        }
        return places;
    }

    /** Four under each wing in two rows, the bottom row the first to go. */
    private static List<Vec3> apacheMissiles() {
        List<Vec3> places = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            int side = i % 2 == 0 ? 1 : -1;
            places.add(new Vec3(side * (1.45 + (i / 2 % 2 == 0 ? -0.17 : 0.17)), i < 4 ? 1.02 : 0.70, -0.15));
        }
        return places;
    }

    private static LampSpec lamp(double x, double y, double z, double radius) {
        return new LampSpec(new Vec3(x, y, z), radius);
    }

    private static List<LampSpec> lamps(double x, double y, double z, double radius) {
        return List.of(lamp(x, y, z, radius), lamp(-x, y, z, radius));
    }

    /** The glass in the two cab doors. */
    private static List<WindowSpec> sideWindows(List<PartSpec> parts, List<Integer> left, List<Integer> right) {
        List<WindowSpec> windows = new ArrayList<>();
        for (PartSpec part : parts) {
            if (part.id().equals("window_left") || part.id().equals("window_right")) {
                windows.add(new WindowSpec(part.id(), List.of(part.box()), part.id().equals("window_left") ? left : right, false));
            }
        }
        return windows;
    }

    /** The Bradley's crew and soldiers look out of narrow periscopes too, each at the height of the eyes behind it. */
    private static List<WindowSpec> shutters() {
        List<WindowSpec> windows = new ArrayList<>(List.of(
                new WindowSpec("driver", List.of(new Box(0.26, 1.73, 1.67, 1.18, 1.86, 1.70)), List.of(0), true),
                new WindowSpec("gunner", List.of(new Box(0.00, 2.42, 0.42, 0.30, 2.53, 0.45),
                        new Box(0.47, 2.42, -0.16, 0.50, 2.53, 0.16)), List.of(1, 2), true),
                new WindowSpec("commander", List.of(new Box(-0.80, 2.42, 0.42, -0.50, 2.53, 0.45),
                        new Box(-1.00, 2.42, -0.16, -0.97, 2.53, 0.16)), List.of(2, 1), true)));
        for (int i = 0; i < 6; i++) {
            double x = i % 2 == 0 ? 1.265 : -1.265;
            double z = BRADLEY_BENCH[i / 2];
            List<Integer> seats = new ArrayList<>(List.of(3 + i));
            for (int other = 3; other < 9; other++) {
                if (other != 3 + i) {
                    seats.add(other);
                }
            }
            windows.add(new WindowSpec("troop_" + (i + 1), List.of(new Box(x - 0.015, 1.72, z - 0.20, x + 0.015, 1.88, z + 0.20)),
                    seats, true));
        }
        return windows;
    }

    /** Four on each cheek of the turret, fanned out so that their smoke makes a wall. */
    private static List<SmokeSpec.Tube> smokeTubes() {
        List<SmokeSpec.Tube> tubes = new ArrayList<>();
        for (int side = 1; side >= -1; side -= 2) {
            for (int i = 0; i < 4; i++) {
                int across = i / 2;
                double yaw = Math.toRadians(side * (8 + 14 * i));
                double up = Math.toRadians(28);
                Vec3 way = new Vec3(Math.sin(yaw) * Math.cos(up), Math.sin(up), Math.cos(yaw) * Math.cos(up));
                tubes.add(new SmokeSpec.Tube(new Vec3(-0.25 + side * (0.66 + 0.11 * across), 2.15 + 0.11 * (i % 2),
                        0.93 - 0.12 * across).add(way.scale(0.25)), way));
            }
        }
        return tubes;
    }

    private static List<WheelSpec> roadWheels(double apart, double hub, double radius, double... along) {
        List<WheelSpec> wheels = new ArrayList<>();
        for (double z : along) {
            for (int side = 1; side >= -1; side -= 2) {
                wheels.add(new WheelSpec(new Vec3(side * apart, hub, z), radius, 0, 1.0 / (2 * along.length)));
            }
        }
        return wheels;
    }

    /** A place on a bench in the back, facing the other side. They all leave by the ramp. */
    private static SeatSpec troop(int side, double z) {
        return new SeatSpec(new Vec3(side * 0.86, 0.92, z), new Vec3(side * 0.74, 1.80, z),
                new Vec3(side * 0.5, 0, -4.1), side * 90, false);
    }

    private static List<PartSpec> bradleyParts() {
        List<PartSpec> parts = new ArrayList<>(List.of(
                new PartSpec("engine", PartSpec.Kind.ENGINE, new Box(-1.05, 0.65, 1.2, 0.05, 1.7, 2.8), 110),
                new PartSpec("fuel_tank", PartSpec.Kind.FUEL_TANK, new Box(-0.6, 0.62, -0.7, 0.6, 0.95, 0.6), 80),
                new PartSpec("turret", PartSpec.Kind.TURRET, new Box(-1.3, 2.05, -1.15, 0.8, 2.85, 1.05), 160)));
        for (int side = 0; side < 2; side++) {
            double x = side == 0 ? BRADLEY_TRACK : -BRADLEY_TRACK;
            parts.add(new PartSpec(side == 0 ? "track_left" : "track_right", PartSpec.Kind.TRACK,
                    new Box(x - 0.27, 0, -3.0, x + 0.27, 1.1, 3.05), 90, side));
        }
        for (WindowSpec window : shutters()) {
            for (int i = 0; i < window.panes().size(); i++) {
                parts.add(new PartSpec("glass_" + window.id() + (i > 0 ? "_side" : ""), PartSpec.Kind.WINDOW,
                        window.panes().get(i), ARMOURED_GLASS));
            }
        }
        return parts;
    }

    /** Steel plates over the narrow periscopes, each at the height of the eyes behind it, that a Leopard's crew look out of. The commander sees all round. */
    private static List<WindowSpec> leopardShutters() {
        return List.of(
                new WindowSpec("driver", List.of(new Box(-0.98, 1.43, 2.45, -0.12, 1.55, 2.48)), List.of(0), true),
                new WindowSpec("gunner", List.of(new Box(-0.70, 2.20, 1.42, -0.40, 2.31, 1.45)), List.of(1, 2), true),
                cupola(LEOPARD_COMMANDER, 0.15, 2.70, 2.80),
                new WindowSpec("loader", List.of(new Box(1.12, 2.20, -0.05, 1.15, 2.31, 0.25)), List.of(3), true));
    }

    /** The commander's four periscopes, one to each side. {@code half} is half their width. */
    private static WindowSpec cupola(Vec3 eyes, double half, double low, double high) {
        double x = eyes.x();
        double z = eyes.z();
        return new WindowSpec("commander", List.of(
                new Box(x - half, low, z + CUPOLA - 0.03, x + half, high, z + CUPOLA),
                new Box(x - CUPOLA, low, z - half, x - CUPOLA + 0.03, high, z + half),
                new Box(x + CUPOLA - 0.03, low, z - half, x + CUPOLA, high, z + half),
                new Box(x - half, low, z - CUPOLA, x + half, high, z - CUPOLA + 0.03)), List.of(2, 1), true);
    }

    /** Eight on each side of the turret, in two rows, fanned out over the front. */
    private static List<SmokeSpec.Tube> leopardSmoke() {
        List<SmokeSpec.Tube> tubes = new ArrayList<>();
        for (int side = 1; side >= -1; side -= 2) {
            for (int i = 0; i < 8; i++) {
                int back = i / 2;
                double yaw = Math.toRadians(side * (6 + 7 * i));
                double up = Math.toRadians(28);
                Vec3 way = new Vec3(Math.sin(yaw) * Math.cos(up), Math.sin(up), Math.cos(yaw) * Math.cos(up));
                tubes.add(new SmokeSpec.Tube(new Vec3(side * 1.46, 2.16 + 0.16 * (i % 2), -0.55 - 0.15 * back).add(way.scale(0.25)), way));
            }
        }
        return tubes;
    }

    private static List<PartSpec> leopardParts() {
        List<PartSpec> parts = new ArrayList<>(List.of(
                new PartSpec("engine", PartSpec.Kind.ENGINE, new Box(-1.0, 0.65, -3.6, 1.0, 1.7, -1.5), 220),
                new PartSpec("fuel_tank", PartSpec.Kind.FUEL_TANK, new Box(1.1, 1.22, -2.4, 1.7, 1.75, -1.0), 140),
                new PartSpec("turret", PartSpec.Kind.TURRET, LEOPARD_TURRET, 340)));
        for (int side = 0; side < 2; side++) {
            double x = side == 0 ? LEOPARD_TRACK : -LEOPARD_TRACK;
            parts.add(new PartSpec(side == 0 ? "track_left" : "track_right", PartSpec.Kind.TRACK,
                    new Box(x - 0.32, 0, -3.65, x + 0.32, 1.12, 3.5), 160, side));
        }
        parts.addAll(panes(leopardShutters()));
        return parts;
    }

    /** The armoured glass behind each shutter. */
    private static List<PartSpec> panes(List<WindowSpec> shutters) {
        List<PartSpec> panes = new ArrayList<>();
        for (WindowSpec window : shutters) {
            for (int i = 0; i < window.panes().size(); i++) {
                panes.add(new PartSpec("glass_" + window.id() + (i > 0 ? "_" + (i + 1) : ""), PartSpec.Kind.WINDOW,
                        window.panes().get(i), ARMOURED_GLASS));
            }
        }
        return panes;
    }

    private static List<PartSpec> pzhParts() {
        List<PartSpec> parts = new ArrayList<>(List.of(
                new PartSpec("engine", PartSpec.Kind.ENGINE, new Box(0.05, 0.65, 1.0, 1.0, 1.7, 3.2), 180),
                new PartSpec("fuel_tank", PartSpec.Kind.FUEL_TANK, new Box(1.1, 1.22, -0.4, 1.7, 1.75, 1.0), 120),
                new PartSpec("turret", PartSpec.Kind.TURRET, PZH_TURRET, 260)));
        for (int side = 0; side < 2; side++) {
            double x = side == 0 ? PZH_TRACK : -PZH_TRACK;
            parts.add(new PartSpec(side == 0 ? "track_left" : "track_right", PartSpec.Kind.TRACK,
                    new Box(x - 0.32, 0, -3.6, x + 0.32, 1.12, 3.6), 160, side));
        }
        parts.addAll(panes(pzhShutters()));
        return parts;
    }

    private static List<WindowSpec> pzhShutters() {
        List<WindowSpec> windows = new ArrayList<>(List.of(
                new WindowSpec("driver", List.of(new Box(-0.98, 1.43, 2.45, -0.12, 1.55, 2.48)), List.of(0), true),
                new WindowSpec("gunner", List.of(new Box(-0.80, 2.36, -0.08, -0.42, 2.47, -0.05)), List.of(1, 2), true),
                cupola(PZH_COMMANDER, 0.15, 3.05, 3.16)));
        for (int i = 0; i < 2; i++) {
            double z = i == 0 ? -0.90 : -1.90;
            windows.add(new WindowSpec(i == 0 ? "loader" : "loader_b", List.of(new Box(1.32, 2.36, z - 0.20, 1.35, 2.47, z + 0.20)),
                    List.of(3 + i, 4 - i), true));
        }
        return windows;
    }

    /** Four on each side of the turret's front. */
    private static List<SmokeSpec.Tube> pzhSmoke() {
        List<SmokeSpec.Tube> tubes = new ArrayList<>();
        for (int side = 1; side >= -1; side -= 2) {
            for (int i = 0; i < 4; i++) {
                double yaw = Math.toRadians(side * (8 + 14 * i));
                double up = Math.toRadians(28);
                Vec3 way = new Vec3(Math.sin(yaw) * Math.cos(up), Math.sin(up), Math.cos(yaw) * Math.cos(up));
                tubes.add(new SmokeSpec.Tube(new Vec3(side * (1.22 + 0.10 * i), 2.62, 0.62 - 0.12 * i).add(way.scale(0.25)), way));
            }
        }
        return tubes;
    }

    private static List<PartSpec> gepardParts() {
        List<PartSpec> parts = new ArrayList<>(List.of(
                new PartSpec("engine", PartSpec.Kind.ENGINE, new Box(-1.0, 0.65, -3.2, 1.0, 1.7, -1.1), 180),
                new PartSpec("fuel_tank", PartSpec.Kind.FUEL_TANK, new Box(1.1, 1.22, -2.0, 1.6, 1.75, -0.6), 120),
                new PartSpec("turret", PartSpec.Kind.TURRET, GEPARD_TURRET, 200)));
        for (int side = 0; side < 2; side++) {
            double x = side == 0 ? GEPARD_TRACK : -GEPARD_TRACK;
            parts.add(new PartSpec(side == 0 ? "track_left" : "track_right", PartSpec.Kind.TRACK,
                    new Box(x - 0.28, 0, -3.15, x + 0.28, 1.10, 3.05), 140, side));
        }
        parts.addAll(panes(gepardShutters()));
        return parts;
    }

    private static List<WindowSpec> gepardShutters() {
        return List.of(
                new WindowSpec("driver", List.of(new Box(-0.98, 1.43, 2.25, -0.12, 1.55, 2.28)), List.of(0), true),
                new WindowSpec("gunner", List.of(new Box(-0.52, 2.27, 0.69, -0.20, 2.38, 0.72)), List.of(1, 2), true),
                new WindowSpec("commander", List.of(new Box(0.20, 2.27, 0.69, 0.52, 2.38, 0.72)), List.of(2, 1), true));
    }

    /** Four in a row under each gun. */
    private static List<SmokeSpec.Tube> gepardSmoke() {
        List<SmokeSpec.Tube> tubes = new ArrayList<>();
        for (int side = 1; side >= -1; side -= 2) {
            for (int i = 0; i < 4; i++) {
                double yaw = Math.toRadians(side * (8 + 14 * i));
                double up = Math.toRadians(40);
                Vec3 way = new Vec3(Math.sin(yaw) * Math.cos(up), Math.sin(up), Math.cos(yaw) * Math.cos(up));
                tubes.add(new SmokeSpec.Tube(new Vec3(side * 1.30, 2.02, 0.62 - 0.16 * i).add(way.scale(0.20)), way));
            }
        }
        return tubes;
    }

    private static SeatSpec seat(double x, boolean drives) {
        return new SeatSpec(new Vec3(x, 0.95, -0.15), new Vec3(x, 1.88, -0.02), new Vec3(Math.signum(x) * 1.75, 0, 0.1),
                0, drives);
    }

    /** A place on a bench along one side of the bed, facing the other side. */
    private static SeatSpec bench(int side, double z) {
        return new SeatSpec(new Vec3(side * 0.93, 1.66, z), new Vec3(side * 0.8, 2.59, z),
                new Vec3(side * 1.75, 0, z), side * 90, false);
    }

    /** A chest in the bed takes up the place on the bench beside it. */
    private static CargoSpec chest(int side, double z, int seat) {
        double x = side * 0.5;
        return new CargoSpec(new Box(x - 0.39, 1.46, z - 0.39, x + 0.39, 2.24, z + 0.39), seat);
    }

    private static List<PartSpec> truckParts() {
        List<PartSpec> parts = new ArrayList<>(List.of(
                new PartSpec("engine", PartSpec.Kind.ENGINE, new Box(-0.6, 0.76, 1.1, 0.6, 1.5, 2.4), 30),
                new PartSpec("fuel_tank", PartSpec.Kind.FUEL_TANK, new Box(-1.2, 0.55, -1.0, -0.72, 0.95, -0.3), 25)));
        String[] wheels = {"front_left", "front_right", "rear_left", "rear_right"};
        for (int i = 0; i < wheels.length; i++) {
            double x = (i % 2 == 0 ? 1 : -1) * TRUCK_TRACK;
            double z = i < 2 ? TRUCK_AXLE : -TRUCK_AXLE;
            parts.add(new PartSpec("wheel_" + wheels[i], PartSpec.Kind.WHEEL,
                    new Box(x - 0.17, 0, z - TRUCK_TYRE, x + 0.17, 2 * TRUCK_TYRE, z + TRUCK_TYRE), 14, i));
        }
        parts.add(window("windscreen_left", 0.04, 1.05, 1.6, 2.19, 0.875, 0.965));
        parts.add(window("windscreen_right", -1.05, -0.04, 1.6, 2.19, 0.875, 0.965));
        parts.add(window("window_rear", -0.98, 0.98, 1.62, 2.1, -0.8, -0.8));
        parts.add(window("window_left", 1.14, 1.14, 1.55, 2.19, -0.64, 0.91));
        parts.add(window("window_right", -1.14, -1.14, 1.55, 2.19, -0.64, 0.91));
        return parts;
    }

    /** Left pack, right pack, left pack: from the top row down, so the load stays even. */
    private static List<Vec3> tubes() {
        List<Vec3> tubes = new ArrayList<>();
        for (int row = 0; row < TUBE_ROWS.length; row++) {
            for (int i = 0; i < TUBE_ROWS[row]; i++) {
                double across = 0.81 + ((TUBE_ROWS[row] - 1) / 2.0 - i) * TUBE_ACROSS;
                double up = (1.5 - row) * TUBE_DOWN;
                tubes.add(new Vec3(across, up, 2.5));
                tubes.add(new Vec3(-across, up, 2.5));
            }
        }
        return tubes;
    }

    private static List<PartSpec> apacheParts() {
        return List.of(
                new PartSpec("engine_left", PartSpec.Kind.ENGINE, new Box(0.55, 1.95, -2.1, 1.2, 2.75, 0.5), 30),
                new PartSpec("engine_right", PartSpec.Kind.ENGINE, new Box(-1.2, 1.95, -2.1, -0.55, 2.75, 0.5), 30),
                new PartSpec("fuel_tank", PartSpec.Kind.FUEL_TANK, new Box(-0.6, 0.95, -1.9, 0.6, 1.6, 0.4), 32),
                new PartSpec("rotor", PartSpec.Kind.ROTOR, new Box(-0.45, 3.35, -0.45, 0.45, 3.95, 0.45), 34),
                new PartSpec("tail_rotor", PartSpec.Kind.TAIL_ROTOR, new Box(0.12, 2.6, -9.9, 0.5, 3.7, -8.8), 28),
                new PartSpec("wheel_left", PartSpec.Kind.WHEEL, new Box(0.9, 0, 0.94, 1.14, 0.72, 1.66), 18, 0),
                new PartSpec("wheel_right", PartSpec.Kind.WHEEL, new Box(-1.14, 0, 0.94, -0.9, 0.72, 1.66), 18, 1),
                new PartSpec("wheel_tail", PartSpec.Kind.WHEEL, new Box(-0.1, 0, -9.53, 0.1, 0.46, -9.07), 14, 2),
                window("windscreen", -0.44, 0.44, 1.90, 2.36, 3.05, 3.52),
                window("pilot_screen", -0.42, 0.42, 2.46, 2.78, 2.02, 2.28),
                window("gunner_left", 0.46, 0.50, 1.90, 2.36, 2.34, 3.40),
                window("gunner_right", -0.50, -0.46, 1.90, 2.36, 2.34, 3.40),
                window("pilot_left", 0.46, 0.50, 1.90, 2.78, 1.02, 2.20),
                window("pilot_right", -0.50, -0.46, 1.90, 2.78, 1.02, 2.20),
                window("roof_gunner", -0.40, 0.40, 2.40, 2.44, 2.36, 2.98),
                window("roof_pilot", -0.40, 0.40, 2.82, 2.86, 1.02, 1.94));
    }

    /** Two big diesel outboards, heard through the water that their exhaust goes out into. */
    private static final EngineVoice OUTBOARDS =
            new EngineVoice("rib", 8, 48, 230.0, 0.14, 0.42, 1, 1.0, 0.0, 0.0, 0.35, 0.25, 0.35);

    /** The rows of seats, front first. */
    private static final double[] RIB_ROWS = {0.6, -0.35, -1.3, -2.2};
    private static final double RIB_SEAT = 0.42;

    /** A rigid inflatable boat: a hard bottom between two tubes full of air, with a console and eight seats. */
    public static final VehicleSpec RIB = new VehicleSpec("rib", 2600,
            new Vec3(0, 0.75, -0.62),
            List.of(new Box(-0.5, 0, -2.9, 0.5, 0.5, 2.2), new Box(0.73, 0.42, -3.0, 1.27, 0.99, 2.3), new Box(-1.27, 0.42, -3.0, -0.73, 0.99, 2.3),
                    new Box(-0.85, 0.55, 2.2, 0.85, 1.05, 3.3), new Box(-0.72, 0.3, -2.9, 0.72, 0.5, 2.2), new Box(-0.62, 0.5, 1.15, 0.62, 1.55, 1.75)),
            new VehicleSpec.Engine(6.5, 8.5, 20.0, 4.0, 6.0, 1),
            OUTBOARDS,
            new VehicleSpec.Steering(0.55, 40.0, 2.4),
            new VehicleSpec.Fuel(150, 0.012, 0.16, 1.5),
            ribSeats(),
            70, ribParts(),
            new Fittings(lamps(0.40, 1.42, 1.80, 0.065), List.of(), Optional.empty(), 1.0, Optional.empty(),
                    List.of(Beacon.left(new Vec3(0.80, 2.20, -2.62)), Beacon.right(new Vec3(-0.80, 2.20, -2.62)), Beacon.tail(new Vec3(0, 2.62, -2.66)))),
            new BoatSpec(-2.9, 3.3, 0.62, 0.20, 1.0, 0.32, 0.62, 0.40, new Vec3(0, -0.12, -3.35), 1.1, Math.toRadians(4)));

    /** One cylinder pair behind a fan: a high, steady drone. */
    private static final EngineVoice SMALL_TWIN = new EngineVoice("vbat", 2, 60, 210, 0.2, 0.6, 1, 1, 0, 0, 0.35, 0.3, 0.3);

    /** A tail-sitting surveillance drone. It stands on the ring round its fan, and nobody rides in it. */
    public static final VehicleSpec VBAT = new VehicleSpec("vbat", 75,
            new Vec3(0, 1.45, 0),
            List.of(new Box(-0.50, 0, -0.50, 0.50, 0.42, 0.50), new Box(-0.22, 0.42, -0.22, 0.22, 2.30, 0.24), new Box(-0.17, 2.30, -0.17, 0.17, 3.45, 0.17),
                    new Box(-1.90, 1.05, -0.06, 1.90, 1.50, 0.06)),
            new VehicleSpec.Engine(0, 1, 26.0, 0, 0, 1),
            SMALL_TWIN,
            new VehicleSpec.Fuel(12, 0.004, 0.110, 0.2),
            16, List.of(
                    new PartSpec("fan", PartSpec.Kind.ROTOR, new Box(-0.50, 0, -0.50, 0.50, 0.42, 0.50), 12),
                    new PartSpec("engine", PartSpec.Kind.ENGINE, new Box(-0.20, 0.45, -0.20, 0.20, 0.95, 0.24), 10),
                    new PartSpec("fuel_tank", PartSpec.Kind.FUEL_TANK, new Box(-0.20, 1.0, -0.20, 0.20, 1.6, 0.22), 10),
                    new PartSpec("wing_left", PartSpec.Kind.WING, new Box(0.25, 1.05, -0.07, 1.90, 1.50, 0.07), 9),
                    new PartSpec("wing_right", PartSpec.Kind.WING, new Box(-1.90, 1.05, -0.07, -0.25, 1.50, 0.07), 9)),
            new Fittings(List.of(), List.of(), Optional.empty(), 1.0, Optional.empty(),
                    List.of(Beacon.left(new Vec3(1.90, 1.20, 0)), Beacon.right(new Vec3(-1.90, 1.20, 0)), Beacon.strobe(new Vec3(0, 1.60, -0.24)))),
            new FanSpec(1.7, 13, 22, Math.toRadians(28), 13, 0.006, 3.0));

    private static final EngineVoice PISTON = new EngineVoice("tb2", 4, 60, 340, 0.2, 0.6, 1, 1, 0, 0, 0.35, 0.3, 0.3);

    /** A drone with long wings and a propeller at its back, flown from a screen. It carries four small bombs. */
    public static final VehicleSpec TB2 = new VehicleSpec("tb2", 650,
            new Vec3(0, 1.15, 0),
            List.of(new Box(-0.35, 0.75, -1.6, 0.35, 1.5, 2.9), new Box(-4.8, 1.30, -0.65, 4.8, 1.46, 0.35),
                    new Box(-1.22, 1.24, -3.6, -1.02, 1.44, -0.6), new Box(1.02, 1.24, -3.6, 1.22, 1.44, -0.6),
                    new Box(-1.15, 1.40, -3.65, 1.15, 2.30, -3.15)),
            List.of(new WheelSpec(new Vec3(0, 0.042, 1.75), 0.20, 1, 0, 0.255), new WheelSpec(new Vec3(0.80, 0.082, -0.6), 0.24, 0, 0, 0.3725),
                    new WheelSpec(new Vec3(-0.80, 0.082, -0.6), 0.24, 0, 0, 0.3725)),
            new VehicleSpec.Suspension(1.7, 0.7, 0.42, 0.6, 1.2),
            new VehicleSpec.Engine(0, 1, 38.0, 1.0, 7.0, 1),
            PISTON,
            new VehicleSpec.Steering(0.7, 5, 3.0), 1.2, 1.0,
            new VehicleSpec.Fuel(60, 0.004, 0.16, 0.6),
            List.of(),
            60, List.of(
                    new PartSpec("engine", PartSpec.Kind.ENGINE, new Box(-0.30, 0.85, -1.6, 0.30, 1.45, -0.7), 18),
                    new PartSpec("fuel_tank", PartSpec.Kind.FUEL_TANK, new Box(-0.30, 0.85, -0.6, 0.30, 1.4, 0.8), 18),
                    new PartSpec("wing_left", PartSpec.Kind.WING, new Box(0.40, 1.28, -0.65, 4.8, 1.48, 0.35), 16, 0),
                    new PartSpec("wing_right", PartSpec.Kind.WING, new Box(-4.8, 1.28, -0.65, -0.40, 1.48, 0.35), 16, 1),
                    new PartSpec("wheel_nose", PartSpec.Kind.WHEEL, new Box(-0.10, 0, 1.55, 0.10, 0.40, 1.95), 8, 0),
                    new PartSpec("wheel_left", PartSpec.Kind.WHEEL, new Box(0.72, 0, -0.84, 0.88, 0.48, -0.36), 9, 1),
                    new PartSpec("wheel_right", PartSpec.Kind.WHEEL, new Box(-0.88, 0, -0.84, -0.72, 0.48, -0.36), 9, 2)),
            List.of(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
            new Fittings(List.of(), List.of(), Optional.empty(), 1.0, Optional.empty(),
                    List.of(Beacon.left(new Vec3(4.84, 1.38, 0)), Beacon.right(new Vec3(-4.84, 1.38, 0)), Beacon.tail(new Vec3(0, 2.34, -3.6)), Beacon.strobe(new Vec3(0, 1.56, 0.4)))),
            Optional.empty(), Optional.of(new ArmsSpec(Optional.empty(), Optional.empty(),
                    Map.of(ShellKind.GUIDED_BOMB, new ArmsSpec.Rails(pairs(new Vec3(1.62, 1.12, -0.05), new Vec3(2.40, 1.12, -0.05)), 30)),
                    new Vec3(0, 0.60, 2.42), -1, Map.of(ShellKind.GUIDED_BOMB, 4), 0, Optional.empty())),
            Optional.of(new WingSpec(14, Math.toRadians(16), 1.6, 7.5, 7.5, 0.0016, 1.3, 1.5, 2.0, false)));

    private static List<SeatSpec> ribSeats() {
        List<SeatSpec> seats = new ArrayList<>();
        for (double z : RIB_ROWS) {
            for (int side = 1; side >= -1; side -= 2) {
                seats.add(new SeatSpec(new Vec3(side * RIB_SEAT, 1.12, z), new Vec3(side * RIB_SEAT, 2.02, z + 0.1), new Vec3(side * 1.75, 0.3, z), 0, seats.isEmpty()));
            }
        }
        return seats;
    }

    private static List<PartSpec> ribParts() {
        return List.of(
                new PartSpec("engine_left", PartSpec.Kind.ENGINE, new Box(0.12, 0.45, -3.62, 0.56, 1.50, -2.98), 32),
                new PartSpec("engine_right", PartSpec.Kind.ENGINE, new Box(-0.56, 0.45, -3.62, -0.12, 1.50, -2.98), 32),
                new PartSpec("fuel_tank", PartSpec.Kind.FUEL_TANK, new Box(-0.40, 0.15, -1.6, 0.40, 0.48, 0.2), 28),
                new PartSpec("tube_left", PartSpec.Kind.TUBE, new Box(0.73, 0.45, -3.0, 1.27, 0.99, 2.4), 22, 0),
                new PartSpec("tube_right", PartSpec.Kind.TUBE, new Box(-1.27, 0.45, -3.0, -0.73, 0.99, 2.4), 22, 1),
                window("windscreen", -0.60, 0.60, 1.55, 1.84, 1.46, 1.59));
    }

    private static List<PartSpec> gripenParts() {
        return List.of(
                new PartSpec("engine", PartSpec.Kind.ENGINE, new Box(-0.55, 1.3, -6.2, 0.55, 2.3, -2.6), 45),
                new PartSpec("fuel_tank", PartSpec.Kind.FUEL_TANK, new Box(-0.7, 1.4, -1.8, 0.7, 2.3, 2.2), 38),
                new PartSpec("wing_left", PartSpec.Kind.WING, new Box(1.0, 1.85, -4.2, 4.2, 2.10, 0.6), 48, 0),
                new PartSpec("wing_right", PartSpec.Kind.WING, new Box(-4.2, 1.85, -4.2, -1.0, 2.10, 0.6), 48, 1),
                new PartSpec("wheel_nose", PartSpec.Kind.WHEEL, new Box(-0.18, 0, 4.26, 0.18, 0.48, 4.74), 14, 0),
                new PartSpec("wheel_left", PartSpec.Kind.WHEEL, new Box(1.06, 0, -1.03, 1.34, 0.66, -0.37), 18, 1),
                new PartSpec("wheel_right", PartSpec.Kind.WHEEL, new Box(-1.34, 0, -1.03, -1.06, 0.66, -0.37), 18, 2),
                window("windscreen", -0.42, 0.42, 2.32, 2.88, 4.24, 5.35),
                window("screen_left", 0.33, 0.49, 2.32, 2.88, 4.24, 5.27),
                window("screen_right", -0.49, -0.33, 2.32, 2.88, 4.24, 5.27),
                window("canopy_left", 0.33, 0.50, 2.32, 2.93, 2.90, 4.20),
                window("canopy_right", -0.50, -0.33, 2.32, 2.93, 2.90, 4.20),
                window("canopy_top", -0.32, 0.32, 2.92, 2.98, 2.90, 4.20));
    }

    private static List<PartSpec> larsParts() {
        List<PartSpec> parts = new ArrayList<>(List.of(
                new PartSpec("engine", PartSpec.Kind.ENGINE, new Box(-0.5, 0.8, 0.9, 0.5, 1.7, 2.0), 45),
                new PartSpec("fuel_tank", PartSpec.Kind.FUEL_TANK, new Box(0.7, 0.62, 0.1, 1.24, 1.12, 1.2), 30),
                new PartSpec("launcher", PartSpec.Kind.LAUNCHER, new Box(-0.6, 1.45, -2.95, 0.6, 2.0, -1.4), 50)));
        for (int i = 0; i < 6; i++) {
            double x = (i % 2 == 0 ? 1 : -1) * LARS_TRACK;
            double z = LARS_AXLES[i / 2];
            parts.add(new PartSpec("wheel_" + LARS_WHEELS[i / 2] + (i % 2 == 0 ? "_left" : "_right"), PartSpec.Kind.WHEEL,
                    new Box(x - 0.2, 0, z - LARS_TYRE, x + 0.2, 2 * LARS_TYRE, z + LARS_TYRE), 18, i));
        }
        parts.add(window("windscreen_left", 0.04, 1.12, 2.1, 2.72, 4.0, 4.09));
        parts.add(window("windscreen_right", -1.12, -0.04, 2.1, 2.72, 4.0, 4.09));
        parts.add(window("window_left", 1.21, 1.21, 2.1, 2.72, 2.75, 3.75));
        parts.add(window("window_right", -1.21, -1.21, 2.1, 2.72, 2.75, 3.75));
        return parts;
    }

    /**
     * The cab leans in above the crease, so the crew sit low and close together, and the one in the middle further back.
     */
    private static SeatSpec himarsSeat(double x, double back, Vec3 exit, boolean drives) {
        return new SeatSpec(new Vec3(x, 1.41, 2.2 - back), new Vec3(x * 1.1, 2.45, 2.32 - back / 2), exit, 0, drives);
    }

    private static List<PartSpec> himarsParts() {
        List<PartSpec> parts = new ArrayList<>(List.of(
                new PartSpec("engine", PartSpec.Kind.ENGINE, new Box(-0.5, 0.7, 1.5, 0.5, 1.3, 2.9), 45),
                new PartSpec("fuel_tank", PartSpec.Kind.FUEL_TANK, new Box(0.66, 0.5, -0.1, 1.19, 1.06, 1.02), 30),
                new PartSpec("launcher", PartSpec.Kind.LAUNCHER, new Box(-1.2, 1.5, -3.4, 1.2, 2.55, 0.75), 70)));
        for (int i = 0; i < 6; i++) {
            double x = (i % 2 == 0 ? 1 : -1) * HIMARS_TRACK;
            double z = HIMARS_AXLES[i / 2];
            parts.add(new PartSpec("wheel_" + LARS_WHEELS[i / 2] + (i % 2 == 0 ? "_left" : "_right"), PartSpec.Kind.WHEEL,
                    new Box(x - 0.2, 0, z - HIMARS_TYRE, x + 0.2, 2 * HIMARS_TYRE, z + HIMARS_TYRE), 22, i));
        }
        parts.add(window("windscreen_left", 0.12, 0.98, 2.18, 2.7, 2.95, 3.40, BULLETPROOF));
        parts.add(window("windscreen_right", -0.98, -0.12, 2.18, 2.7, 2.95, 3.40, BULLETPROOF));
        parts.add(window("window_left", 1.12, 1.12, 2.18, 2.64, 2.0, 2.62, BULLETPROOF));
        parts.add(window("window_right", -1.12, -1.12, 2.18, 2.64, 2.0, 2.62, BULLETPROOF));
        return parts;
    }

    private static final double GLASS = 5;
    private static final double BULLETPROOF = 16;

    private static PartSpec window(String id, double x0, double x1, double y0, double y1, double z0, double z1) {
        return window(id, x0, x1, y0, y1, z0, z1, GLASS);
    }

    private static PartSpec window(String id, double x0, double x1, double y0, double y1, double z0, double z1,
                                   double toughness) {
        return new PartSpec(id, PartSpec.Kind.WINDOW, new Box(x0, y0, z0, x1, y1, z1), toughness);
    }

    /** Pairs of driven wheels, front axle first. The front one steers. */
    private static List<WheelSpec> axles(double track, double radius, double hubHeight, double... along) {
        List<WheelSpec> wheels = new ArrayList<>();
        for (int i = 0; i < along.length; i++) {
            for (int side = 1; side >= -1; side -= 2) {
                wheels.add(new WheelSpec(new Vec3(side * track, hubHeight, along[i]), radius, i == 0 ? 1 : 0,
                        1.0 / (2 * along.length)));
            }
        }
        return wheels;
    }
}
