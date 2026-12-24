package com.conasg.modernwarfare.core.vehicle;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EngineRunnerTest {

    static List<VehicleSpec> vehicles() {
        return List.of(Vehicles.UTILITY_TRUCK, Vehicles.LARS, Vehicles.HIMARS, Vehicles.BRADLEY);
    }

    private static void run(EngineRunner engine, double speed, double throttle, int ticks) {
        for (int i = 0; i < ticks; i++) {
            engine.tick(true, speed, throttle);
        }
    }

    @ParameterizedTest
    @MethodSource("vehicles")
    void changesUpThroughEveryGearAndBackDown(VehicleSpec spec) {
        EngineRunner engine = new EngineRunner(spec);
        run(engine, 0, 0, 100);
        assertEquals(1, engine.gear());
        assertEquals(spec.voice().idleSpeed(), engine.firing(), 0.5);
        double quiet = engine.loudness();
        for (double v = 0; v < spec.engine().topSpeed(); v += 0.05) {
            int before = engine.gear();
            engine.tick(true, v, 1);
            assertTrue(engine.gear() - before == 0 || engine.gear() - before == 1, "skipped a gear");
        }
        assertEquals(spec.voice().gears(), engine.gear());
        run(engine, spec.engine().topSpeed(), 1, 200);
        assertEquals(spec.voice().topSpeed(), engine.firing(), 1);
        assertTrue(engine.loudness() > quiet * 1.4 && engine.loudness() <= 1);
        run(engine, 0, 0, 200);
        assertEquals(1, engine.gear());
    }

    @Test
    void losesPowerDuringAChange() {
        EngineRunner engine = new EngineRunner(Vehicles.UTILITY_TRUCK);
        run(engine, 5, 1, 60);
        int gear = engine.gear();
        double pulling = engine.power();
        double revs = engine.firing();
        run(engine, 9, 1, 6);
        assertTrue(engine.gear() > gear && engine.power() < pulling * 0.5, "power " + engine.power());
        run(engine, 9, 1, 40);
        assertTrue(engine.power() > 0.95 && engine.firing() < revs * 1.5);
    }

    @Test
    void brakingIsNotAccelerating() {
        EngineRunner engine = new EngineRunner(Vehicles.LARS);
        run(engine, 10, -1, 40);
        assertEquals(0, engine.power(), 1e-6);
        run(engine, -4, -1, 40);
        assertEquals(1, engine.power(), 1e-3);
    }

    @Test
    void diesAwayWhenSwitchedOff() {
        EngineRunner engine = new EngineRunner(Vehicles.LARS);
        run(engine, 0, 0, 100);
        for (int i = 0; i < 60; i++) {
            engine.tick(false, 0, 0);
        }
        assertEquals(0, engine.loudness());
    }

    @ParameterizedTest
    @MethodSource("vehicles")
    void recordingsAreNeverStretchedFar(VehicleSpec spec) {
        List<EngineLayer> layers = spec.voice().layers();
        for (double speed = spec.voice().idleSpeed(); speed <= spec.voice().topSpeed(); speed += 0.5) {
            double power = 0;
            for (EngineLayer layer : layers) {
                double gain = layer.gain(speed);
                power += gain * gain;
                assertTrue(gain < 0.06 || (layer.pitch(speed) > 0.5 && layer.pitch(speed) < 2));
            }
            assertEquals(1, power, 1e-6, "loudness at " + speed);
        }
    }

    @ParameterizedTest
    @MethodSource("vehicles")
    void hasTheNumbersItsRecordingsWereMadeWith(VehicleSpec spec) throws IOException {
        Path at = Path.of("").toAbsolutePath();
        while (!Files.exists(at.resolve("settings.gradle.kts"))) {
            at = at.getParent();
        }
        String json = Files.readString(at.resolve("modern-warfare/blender/engines/" + spec.voice().recordings() + ".json"));
        EngineVoice v = spec.voice();
        assertEquals(new EngineVoice(spec.voice().recordings(), (int) number(json, "cylinders"), number(json, "idleSpeed"), number(json, "topSpeed"),
                number(json, "flywheel"), number(json, "pullAway"), (int) number(json, "gears"), number(json, "shiftDrop"),
                number(json, "shiftTime"), number(json, "shiftGap"), number(json, "pedalEase"), number(json, "revVolume"),
                number(json, "pedalVolume")), v);
    }

    private static double number(String json, String key) {
        Matcher found = Pattern.compile("\"" + key + "\": ([-0-9.]+)").matcher(json);
        assertTrue(found.find(), key);
        return Double.parseDouble(found.group(1));
    }
}
