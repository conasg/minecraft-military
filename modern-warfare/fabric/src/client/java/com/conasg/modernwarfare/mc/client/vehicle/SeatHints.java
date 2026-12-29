package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.vehicle.ArmsSpec;
import com.conasg.modernwarfare.core.vehicle.Coach;
import com.conasg.modernwarfare.core.vehicle.SeatTip;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.TurretSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.mc.client.ModernWarfareClient;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.LightLayer;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.stream.Stream;

/**
 * Tells the player at this computer about the few keys that are of use right now, until they know them. {@link SeatTip} says
 * which those are and {@link Coach} which of them still need saying. {@link VehicleKeys} draws them.
 */
final class SeatHints {

    private static final String FILE = "modern_warfare_hints.properties";
    private static final String OFF = "off";
    /** How long after a hit it still counts as under fire, in ticks. */
    private static final int HURTS = 160;
    /** Darker than this, out of 15, one could do with lamps. */
    private static final int DARK = 5;

    private static final Coach COACH = new Coach();
    private static boolean off;

    private static List<Coach.Line> lines = List.of();
    @Nullable
    private static VehicleEntity aboard;
    private static int seat;
    private static boolean arrived;
    private static boolean flew;
    private static double health;
    private static int hurt;

    private SeatHints() {
    }

    static void register() {
        load();
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> dispatcher.register(ClientCommands.literal("vehicle_hints")
                .then(ClientCommands.literal("on").executes(c -> turn(c.getSource()::sendFeedback, false)))
                .then(ClientCommands.literal("off").executes(c -> turn(c.getSource()::sendFeedback, true)))
                .then(ClientCommands.literal("reset").executes(c -> {
                    COACH.forget();
                    return turn(c.getSource()::sendFeedback, false);
                }))));
    }

    private static int turn(java.util.function.Consumer<Component> answer, boolean toOff) {
        off = toOff;
        save();
        answer.accept(Component.translatable(toOff ? "message.modern_warfare.hints.off" : "message.modern_warfare.hints.on"));
        return 1;
    }

    static List<Coach.Line> lines() {
        return lines;
    }

    /** What stands behind a tip. None at all means the mouse. */
    static List<KeyMapping> keys(SeatTip tip) {
        var options = Minecraft.getInstance().options;
        return switch (tip) {
            case GET_OUT -> List.of(VehicleKeys.GET_OUT);
            case THROTTLE -> List.of(VehicleKeys.THROTTLE_UP);
            case LOOK, ZOOM -> List.of();
            case BRAKES -> List.of(VehicleKeys.WHEEL_BRAKE);
            case WHEELS_UP -> List.of(VehicleKeys.GEAR);
            case CLIMB -> List.of(VehicleKeys.CLIMB);
            case FLY -> List.of(VehicleKeys.FLY_FORWARD, VehicleKeys.FLY_BACK);
            case TURN -> List.of(VehicleKeys.TURN_LEFT, VehicleKeys.TURN_RIGHT);
            case SINK -> List.of(VehicleKeys.SINK);
            case DRIVE -> List.of(VehicleKeys.FORWARD, VehicleKeys.LEFT, VehicleKeys.BACK, VehicleKeys.RIGHT);
            case SIGHT -> List.of(options.keyUse);
            case FIRE -> List.of(options.keyAttack);
            case CHANGE_WEAPON -> List.of(VehicleKeys.CHANGE_WEAPON);
            case SECOND_TRIGGER, FIRE_LAUNCHER -> List.of(VehicleKeys.SECOND_TRIGGER);
            case JACKS -> List.of(VehicleKeys.JACKS);
            case RAMP -> List.of(aboard != null && seat >= 0 && aboard.spec().wing().isPresent() && aboard.spec().seats().get(seat).drives() ? VehicleKeys.PLANE_RAMP : VehicleKeys.JACKS);
            case AIM_LAUNCHER -> List.of(VehicleKeys.AIM_UP, VehicleKeys.AIM_LEFT, VehicleKeys.AIM_DOWN, VehicleKeys.AIM_RIGHT);
            case TABLET -> List.of(ModernWarfareClient.TACTICAL_WORKSPACE_KEY);
            case LIGHTS -> List.of(VehicleKeys.LIGHTS);
            case SMOKE -> List.of(VehicleKeys.SMOKE);
            case THERMAL -> List.of(VehicleKeys.THERMAL);
            case SLIDE -> List.of(VehicleKeys.SLIDE_LEFT, VehicleKeys.SLIDE_RIGHT);
            case HANDBRAKE -> List.of(VehicleKeys.HANDBRAKE);
            case LOOK_AROUND -> List.of(VehicleKeys.LOOK_AROUND);
            case RADAR -> List.of(aboard != null && aboard.turret() != null ? VehicleKeys.TURRET_RADAR : VehicleKeys.RADAR);
            case DECOYS -> List.of(VehicleKeys.DECOYS);
            case SEAT -> List.of(VehicleKeys.SWITCH_SEAT);
            case WINDOW -> List.of(VehicleKeys.WINDOW);
            case TAKE_CONTROLS -> List.of(VehicleKeys.TAKE_CONTROLS);
            case EJECT -> List.of(VehicleKeys.EJECT_HOLD, VehicleKeys.EJECT);
        };
    }

    static Component what(SeatTip tip) {
        return Component.translatable("gui.modern_warfare.tip." + tip.name().toLowerCase(Locale.ROOT));
    }

    /** They have pressed this key, however briefly. */
    static void used(KeyMapping key) {
        for (SeatTip tip : SeatTip.values()) {
            // Pressing only one of the two keys of the ejection seat does nothing
            if (tip != SeatTip.EJECT && isInUse(tip) && keys(tip).contains(key)) {
                COACH.used(tip);
            }
        }
    }

    /** The sight has been opened or closed. */
    static void toggled() {
        COACH.used(SeatTip.SIGHT);
    }

    /** The zoom has been changed with the wheel. */
    static void zoomed() {
        COACH.used(SeatTip.ZOOM);
    }

    /** One key can stand for two things, of which only one is there. */
    private static boolean isInUse(SeatTip tip) {
        return switch (tip) {
            case JACKS, FIRE_LAUNCHER, AIM_LAUNCHER -> aboard != null && aboard.launcher() != null;
            case RAMP, SECOND_TRIGGER -> aboard != null && aboard.launcher() == null;
            case FIRE -> AirSight.isArmed() || GunnerSight.isOn();
            case SIGHT -> false; // it says so itself
            default -> true;
        };
    }

    /** After {@link VehicleKeys} has worked out whose keys they are. */
    static void tick(Minecraft mc, List<KeyMapping> active) {
        LocalPlayer player = mc.player;
        if (player == null || active.isEmpty() || !(player.getVehicle() instanceof VehicleEntity vehicle) || vehicle.damage().isWreck()) {
            aboard = null;
            COACH.tick(List.of(), true);
            lines = List.of();
            keep();
            return;
        }
        int now = Math.max(0, vehicle.seatOf(player));
        double left = vehicle.damage().health();
        if (vehicle != aboard || seat != now) {
            aboard = vehicle;
            seat = now;
            arrived = false;
            flew = vehicle.isFlying();
            health = left;
            hurt = 0;
        }
        arrived |= vehicle.isFlying() || vehicle.state().velocity().length() > 3;
        if (!flew && vehicle.isFlying()) {
            COACH.used(SeatTip.LOOK);
        }
        flew = vehicle.isFlying();
        hurt = left < health - 1e-3 ? HURTS : Math.max(0, hurt - 1);
        health = left;
        if (mc.gui.screen() == null) {
            active.stream().filter(KeyMapping::isDown).forEach(SeatHints::used);
            Stream.of(mc.options.keyAttack, mc.options.keyUse, ModernWarfareClient.TACTICAL_WORKSPACE_KEY).filter(KeyMapping::isDown).forEach(SeatHints::used);
        }
        boolean quiet = off || VehicleKeys.isListed() || mc.gui.screen() != null || ThreatHud.worst(vehicle.state()) != null;
        lines = COACH.tick(SeatTip.of(situation(player, vehicle)), quiet);
    }

    private static SeatTip.Now situation(LocalPlayer player, VehicleEntity vehicle) {
        VehicleSpec spec = vehicle.spec();
        boolean drives = vehicle.hasControls(seat);
        var state = vehicle.state();
        boolean flying = vehicle.isFlying();
        SeatTip.Kind kind = spec.wing().isPresent() ? SeatTip.Kind.PLANE : spec.rotor().isPresent() ? SeatTip.Kind.HELICOPTER : spec.boat().isPresent() ? SeatTip.Kind.BOAT : SeatTip.Kind.GROUND;
        boolean ready = vehicle.isRunning() && (!spec.flies() || vehicle.rotorSpeed() > (kind == SeatTip.Kind.PLANE ? 0.22 : 0.8));
        boolean night = player.level().getSkyDarken() > 15 - DARK
                || Math.max(player.level().getBrightness(LightLayer.SKY, player.blockPosition()) - player.level().getSkyDarken(),
                player.level().getBrightness(LightLayer.BLOCK, player.blockPosition())) < DARK;
        boolean dark = drives && night && !vehicle.isLit() && !spec.fittings().lamps().isEmpty();
        var turret = vehicle.turret();
        SeatTip.Sight sight = GunnerSight.isOn() ? GunnerSight.isWatching() ? SeatTip.Sight.WATCHING : SeatTip.Sight.OPEN
                : turret != null && !turret.isBroken() && turret.hasSight(seat) ? SeatTip.Sight.CLOSED : SeatTip.Sight.NONE;
        SeatTip.Launcher launcher = vehicle.launcher() == null || !vehicle.isGunner(player) ? SeatTip.Launcher.NONE
                : vehicle.isBraced() ? SeatTip.Launcher.JACKS_DOWN : SeatTip.Launcher.JACKS_UP;
        boolean silent = (spec.arms().flatMap(ArmsSpec::radar).isPresent() || spec.turret().flatMap(TurretSpec::radar).isPresent()) && !SensorHud.isOn(vehicle.getId());
        return new SeatTip.Now(kind, drives, ready, flying, spec.wing().map(w -> state.velocity().length() > w.slowest() * 1.05).orElse(false), arrived,
                state.velocity().length(), !spec.flies() ? 0 : FlightHud.height(vehicle), state.throttle(), kind == SeatTip.Kind.PLANE && vehicle.wantsWheels(),
                dark, hurt > 0, new SeatTip.Weapons(vehicle.spec().arms().filter(a -> a.doors().isEmpty()).isPresent(), sight, launcher,
                turret != null && turret.spec().room(ShellKind.BULLET) > 0, vehicle.arms() == null && vehicle.fireControl() != null && vehicle.isGunner(player)),
                new SeatTip.Extras(spec.ramp().isPresent(), spec.seats().size() > 1, !spec.fittings().windows().isEmpty(), vehicle.smokeGrenades() > 0, silent, night, spec.seats().get(seat).drives() && !drives));
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve(FILE);
    }

    private static void load() {
        if (Files.isRegularFile(file())) {
            Properties kept = new Properties();
            try (InputStream in = Files.newInputStream(file())) {
                kept.load(in);
                off = Boolean.parseBoolean(kept.getProperty(OFF));
                for (SeatTip tip : SeatTip.values()) {
                    COACH.recall(tip, kept.getProperty(tip.name().toLowerCase(Locale.ROOT), "0,0"));
                }
            } catch (IOException | IllegalArgumentException _) {
                // Then they are told again
            }
        }
        COACH.hasLearnt();
    }

    /** Getting out is a good time to write down what they have learnt. */
    private static void keep() {
        if (COACH.hasLearnt()) {
            save();
        }
    }

    private static void save() {
        Properties kept = new Properties();
        kept.setProperty(OFF, Boolean.toString(off));
        for (SeatTip tip : SeatTip.values()) {
            kept.setProperty(tip.name().toLowerCase(Locale.ROOT), COACH.remember(tip));
        }
        try {
            Files.createDirectories(FabricLoader.getInstance().getConfigDir());
            try (OutputStream out = Files.newOutputStream(file())) {
                kept.store(out, "Which vehicle keys the player has used and been shown: uses, showings");
            }
        } catch (IOException _) {
            // Then they are told again
        }
    }
}
