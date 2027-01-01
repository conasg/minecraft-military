package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.vehicle.ArmsSpec;
import com.conasg.modernwarfare.core.vehicle.Coach;
import com.conasg.modernwarfare.core.vehicle.SeatTip;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.FpvController;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Every key that works something in a vehicle. They are listed under the game's own key settings and may be any key at all.
 * Whatever a seat uses belongs to the vehicle for as long as the player sits there: no other key binding on the same key
 * hears of it ({@code KeyMappingMixin}), so that nobody opens their pockets while flying or falls out by sneaking.
 */
public final class VehicleKeys {

    private static final KeyMapping.Category VEHICLES = KeyMapping.Category.register(ModernWarfare.id("vehicles"));
    private static final KeyMapping.Category DRIVING = KeyMapping.Category.register(ModernWarfare.id("driving"));
    private static final KeyMapping.Category HELICOPTER = KeyMapping.Category.register(ModernWarfare.id("helicopter"));
    private static final KeyMapping.Category PLANE = KeyMapping.Category.register(ModernWarfare.id("plane"));
    private static final KeyMapping.Category WEAPONS = KeyMapping.Category.register(ModernWarfare.id("weapons"));

    private static final List<KeyMapping> ALL = new ArrayList<>();

    static final KeyMapping GET_OUT = key("get_out", InputConstants.KEY_F, VEHICLES);
    static final KeyMapping SWITCH_SEAT = key("switch_seat", InputConstants.KEY_Z, VEHICLES);
    static final KeyMapping TAKE_CONTROLS = key("take_controls", InputConstants.KEY_C, VEHICLES);
    static final KeyMapping SHOW_KEYS = key("vehicle_keys", InputConstants.KEY_K, VEHICLES);
    static final KeyMapping LIGHTS = key("vehicle_lights", InputConstants.KEY_H, VEHICLES);
    static final KeyMapping WINDOW = key("vehicle_window", InputConstants.KEY_B, VEHICLES);
    static final KeyMapping JACKS = key("vehicle_jacks", InputConstants.KEY_G, VEHICLES);

    static final KeyMapping FORWARD = key("drive_forward", InputConstants.KEY_W, DRIVING);
    static final KeyMapping BACK = key("drive_back", InputConstants.KEY_S, DRIVING);
    static final KeyMapping LEFT = key("drive_left", InputConstants.KEY_A, DRIVING);
    static final KeyMapping RIGHT = key("drive_right", InputConstants.KEY_D, DRIVING);
    static final KeyMapping HANDBRAKE = key("drive_handbrake", InputConstants.KEY_SPACE, DRIVING);

    static final KeyMapping FLY_FORWARD = key("heli_forward", InputConstants.KEY_W, HELICOPTER);
    static final KeyMapping FLY_BACK = key("heli_back", InputConstants.KEY_S, HELICOPTER);
    static final KeyMapping TURN_LEFT = key("heli_turn_left", InputConstants.KEY_A, HELICOPTER);
    static final KeyMapping TURN_RIGHT = key("heli_turn_right", InputConstants.KEY_D, HELICOPTER);
    static final KeyMapping SLIDE_LEFT = key("heli_slide_left", InputConstants.KEY_Q, HELICOPTER);
    static final KeyMapping SLIDE_RIGHT = key("heli_slide_right", InputConstants.KEY_E, HELICOPTER);
    static final KeyMapping CLIMB = key("heli_climb", InputConstants.KEY_SPACE, HELICOPTER);
    static final KeyMapping SINK = key("heli_sink", InputConstants.KEY_LSHIFT, HELICOPTER);

    static final KeyMapping THROTTLE_UP = key("plane_throttle_up", InputConstants.KEY_W, PLANE);
    static final KeyMapping THROTTLE_DOWN = key("plane_throttle_down", InputConstants.KEY_S, PLANE);
    static final KeyMapping ROLL_LEFT = key("plane_roll_left", InputConstants.KEY_A, PLANE);
    static final KeyMapping ROLL_RIGHT = key("plane_roll_right", InputConstants.KEY_D, PLANE);
    static final KeyMapping WHEEL_BRAKE = key("plane_wheel_brake", InputConstants.KEY_SPACE, PLANE);
    static final KeyMapping GEAR = key("plane_gear", InputConstants.KEY_G, PLANE);
    static final KeyMapping RADAR = key("plane_radar", InputConstants.KEY_B, PLANE);
    static final KeyMapping PLANE_RAMP = key("plane_ramp", InputConstants.KEY_B, PLANE);
    static final KeyMapping LOOK_AROUND = key("plane_look_around", InputConstants.KEY_LALT, PLANE);
    static final KeyMapping EJECT_HOLD = key("plane_eject_hold", InputConstants.KEY_LSHIFT, PLANE);
    static final KeyMapping EJECT = key("plane_eject", InputConstants.KEY_X, PLANE);

    static final KeyMapping CHANGE_WEAPON = key("turret_shells", InputConstants.KEY_R, WEAPONS);
    static final KeyMapping THERMAL = key("turret_thermal", InputConstants.KEY_C, WEAPONS);
    static final KeyMapping TURRET_RADAR = key("turret_radar", InputConstants.KEY_G, WEAPONS);
    static final KeyMapping FLAK_MODE = key("flak_mode", InputConstants.KEY_M, WEAPONS);
    static final KeyMapping FLAK_LOCK = key("flak_lock", InputConstants.KEY_T, WEAPONS);
    static final KeyMapping SMOKE = key("vehicle_smoke", InputConstants.KEY_N, WEAPONS);
    static final KeyMapping DECOYS = key("vehicle_decoys", InputConstants.KEY_N, WEAPONS);
    static final KeyMapping AIM_UP = key("launcher_up", InputConstants.KEY_W, WEAPONS);
    static final KeyMapping AIM_DOWN = key("launcher_down", InputConstants.KEY_S, WEAPONS);
    static final KeyMapping AIM_LEFT = key("launcher_left", InputConstants.KEY_A, WEAPONS);
    static final KeyMapping AIM_RIGHT = key("launcher_right", InputConstants.KEY_D, WEAPONS);
    static final KeyMapping SECOND_TRIGGER = key("second_trigger", InputConstants.KEY_SPACE, WEAPONS);

    /** Which of them somebody may have at the same time, by kind of seat. */
    private static final List<List<KeyMapping>> SEATS = List.of(
            List.of(GET_OUT, SWITCH_SEAT, SHOW_KEYS, LIGHTS, WINDOW, JACKS, FORWARD, BACK, LEFT, RIGHT, HANDBRAKE, SMOKE),
            List.of(GET_OUT, SWITCH_SEAT, SHOW_KEYS, LIGHTS, FLY_FORWARD, FLY_BACK, TURN_LEFT, TURN_RIGHT, SLIDE_LEFT, SLIDE_RIGHT, CLIMB, SINK, CHANGE_WEAPON, THERMAL, DECOYS, JACKS),
            List.of(GET_OUT, SWITCH_SEAT, SHOW_KEYS, LIGHTS, DECOYS, JACKS, PLANE_RAMP, TAKE_CONTROLS),
            List.of(GET_OUT, SHOW_KEYS, LIGHTS, THROTTLE_UP, THROTTLE_DOWN, ROLL_LEFT, ROLL_RIGHT, WHEEL_BRAKE, GEAR, RADAR, LOOK_AROUND, EJECT_HOLD, EJECT, CHANGE_WEAPON, THERMAL, DECOYS),
            List.of(GET_OUT, SWITCH_SEAT, SHOW_KEYS, LIGHTS, THROTTLE_UP, THROTTLE_DOWN, ROLL_LEFT, ROLL_RIGHT, WHEEL_BRAKE, GEAR, PLANE_RAMP, LOOK_AROUND),
            List.of(GET_OUT, SWITCH_SEAT, SHOW_KEYS, WINDOW, JACKS, CHANGE_WEAPON, THERMAL, SMOKE, AIM_UP, AIM_DOWN, AIM_LEFT, AIM_RIGHT, SECOND_TRIGGER),
            List.of(GET_OUT, SWITCH_SEAT, SHOW_KEYS, WINDOW, CHANGE_WEAPON, THERMAL, TURRET_RADAR, FLAK_MODE, FLAK_LOCK, SMOKE));

    private static final int LINE = 10;
    /** More lines than this go into two columns, so that the list stays below the middle of the screen. */
    private static final int LONG = 8;
    private static final int MARGIN = 6;
    private static final int GAP = 14;
    private static final int HOTBAR = 186;
    private static final int HOTBAR_TALL = 24;
    private static final float COMES_UP = 10;
    private static final int KEY = 0xFFFFD24A;
    private static final int PLAIN = 0xFFE6E6E6;
    private static final int DONE = 0xFF7DFF8C;

    private static List<KeyMapping> active = List.of();
    private static boolean shown;

    private VehicleKeys() {
    }

    private static KeyMapping key(String name, int code, KeyMapping.Category category) {
        KeyMapping made = new KeyMapping("key.modern_warfare." + name, InputConstants.Type.KEYBOARD, code, category);
        ALL.add(made);
        return made;
    }

    static void register() {
        ALL.forEach(KeyMappingHelper::registerKeyMapping);
        SeatHints.register();
    }

    /** 1, -1 or 0 if neither or both are down. */
    static int axis(KeyMapping plus, KeyMapping minus) {
        return (plus.isDown() ? 1 : 0) - (minus.isDown() ? 1 : 0);
    }

    /** Whether it has been pressed since the last time somebody asked. */
    static boolean pressed(KeyMapping key) {
        boolean pressed = drain(key);
        if (pressed && active.contains(key)) {
            SeatHints.used(key);
        }
        return pressed;
    }

    private static boolean drain(KeyMapping key) {
        boolean pressed = false;
        while (key.consumeClick()) {
            pressed = true;
        }
        return pressed;
    }

    static Component name(KeyMapping key) {
        return key.getTranslatedKeyMessage();
    }

    /** The same, but shorter for the mouse, whose buttons the game calls "Left Button" and "Right Button". */
    private static Component button(KeyMapping key) {
        return key.matches(InputConstants.Type.MOUSE.getOrCreate(InputConstants.MOUSE_BUTTON_LEFT)) ? Component.translatable("gui.modern_warfare.keys.left_click")
                : key.matches(InputConstants.Type.MOUSE.getOrCreate(InputConstants.MOUSE_BUTTON_RIGHT)) ? Component.translatable("gui.modern_warfare.keys.right_click") : name(key);
    }

    static Component eject() {
        return Component.translatable("gui.modern_warfare.keys.both", name(EJECT_HOLD), name(EJECT));
    }

    /** The bindings of the player's seat that sit on this key. If there are any, no others are to hear of it. */
    public static List<KeyMapping> claiming(InputConstants.Key key) {
        return active.isEmpty() ? List.of() : active.stream().filter(k -> k.matches(key)).toList();
    }

    /** Whether two bindings may well sit on the same key, as nobody ever has both. The game would show them in red. */
    public static boolean areApart(KeyMapping one, KeyMapping other) {
        boolean ours = ALL.contains(one);
        if (!ours && !ALL.contains(other)) {
            return false;
        }
        return ours != ALL.contains(other) || SEATS.stream().noneMatch(seat -> seat.contains(one) && seat.contains(other));
    }

    /** After the game has asked the keyboard which keys are down: lets go of those that the seat keeps from others. */
    public static void hush() {
        if (active.isEmpty()) {
            return;
        }
        for (KeyMapping other : Minecraft.getInstance().options.keyMappings) {
            if (!active.contains(other) && active.stream().anyMatch(k -> k.saveString().equals(other.saveString()))) {
                other.setDown(false);
            }
        }
    }

    /** Works out whose keys they are now. Call it before anything asks for one. */
    static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        VehicleEntity vehicle = player != null && !FpvController.active() && player.getVehicle() instanceof VehicleEntity ridden ? ridden : null;
        int seat = vehicle == null || player == null ? -1 : vehicle.seatOf(player);
        List<KeyMapping> now = vehicle == null || seat < 0 ? List.of() : of(vehicle, seat);
        if (!now.equals(active)) {
            boolean satDown = active.isEmpty();
            active = now;
            // A key held since before belonged to something else. Held on, it now belongs to whoever has it from here
            KeyMapping.releaseAll();
            ALL.forEach(VehicleKeys::drain);
            if (mc.gui.screen() == null) {
                KeyMapping.setAll();
            }
            shown = shown && !now.isEmpty();
            if (satDown && player != null) {
                // In place of the game's own, which says that sneaking does it
                player.sendOverlayMessage(Component.translatable("message.modern_warfare.vehicle.sat_down", name(GET_OUT), name(SHOW_KEYS)));
            }
        }
        if (pressed(SHOW_KEYS) && !active.isEmpty()) {
            shown = !shown;
        }
        SeatHints.tick(mc, active);
    }

    private static List<KeyMapping> of(VehicleEntity vehicle, int seat) {
        VehicleSpec spec = vehicle.spec();
        List<KeyMapping> keys = new ArrayList<>();
        boolean upFront = spec.seats().get(seat).drives();
        boolean drives = vehicle.hasControls(seat);
        if (drives && spec.wing().isPresent()) {
            keys.addAll(List.of(THROTTLE_UP, THROTTLE_DOWN, ROLL_LEFT, ROLL_RIGHT, WHEEL_BRAKE, GEAR));
            if (spec.arms().flatMap(ArmsSpec::radar).isPresent()) {
                keys.add(RADAR);
            }
            keys.add(LOOK_AROUND);
            if (spec.ejects()) {
                keys.addAll(List.of(EJECT_HOLD, EJECT));
            }
        } else if (drives && spec.rotor().isPresent()) {
            keys.addAll(List.of(FLY_FORWARD, FLY_BACK, TURN_LEFT, TURN_RIGHT, SLIDE_LEFT, SLIDE_RIGHT, CLIMB, SINK));
        } else if (drives && spec.boat().isPresent()) {
            keys.addAll(List.of(FORWARD, BACK, LEFT, RIGHT));
        } else if (drives) {
            keys.addAll(List.of(FORWARD, BACK, LEFT, RIGHT, HANDBRAKE));
        }
        var turret = vehicle.turret();
        boolean sight = turret != null && turret.hasSight(seat);
        ArmsSpec arms = vehicle.spec().arms().orElse(null);
        if (arms != null) {
            if (arms.doors().isEmpty()) {
                keys.addAll(List.of(CHANGE_WEAPON, THERMAL));
            }
            if (vehicle.isCrew(seat)) {
                keys.add(DECOYS);
            }
        } else if (sight) {
            keys.addAll(List.of(CHANGE_WEAPON, THERMAL));
            if (turret.spec().room(ShellKind.BULLET) > 0) {
                keys.add(SECOND_TRIGGER);
            }
            if (turret.spec().radar().isPresent()) {
                keys.addAll(List.of(TURRET_RADAR, FLAK_MODE, FLAK_LOCK));
            }
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (vehicle.launcher() != null && !drives && player != null && vehicle.isGunner(player)) {
            keys.addAll(List.of(AIM_UP, AIM_DOWN, AIM_LEFT, AIM_RIGHT, SECOND_TRIGGER));
            if (choosesRockets(vehicle, player)) {
                keys.add(CHANGE_WEAPON);
            }
        }
        if (vehicle.launcher() != null || (spec.ramp().isPresent() && !(upFront && spec.wing().isPresent()))) {
            keys.add(JACKS);
        } else if (spec.ramp().isPresent()) {
            keys.add(PLANE_RAMP);
        }
        if (upFront && !drives) {
            keys.add(TAKE_CONTROLS);
        }
        if (upFront && !spec.fittings().lamps().isEmpty()) {
            keys.add(LIGHTS);
        }
        if (!spec.fittings().windows().isEmpty()) {
            keys.add(WINDOW);
        }
        if (vehicle.arms() == null && spec.fittings().smoke().isPresent()) {
            keys.add(SMOKE);
        }
        if (spec.seats().size() > 1) {
            keys.add(SWITCH_SEAT);
        }
        keys.addAll(List.of(GET_OUT, SHOW_KEYS));
        return List.copyOf(keys);
    }

    /** Keys that belong together, which the list shows on one line. */
    private static final List<List<KeyMapping>> TOGETHER = List.of(List.of(FORWARD, BACK), List.of(LEFT, RIGHT), List.of(FLY_FORWARD, FLY_BACK),
            List.of(TURN_LEFT, TURN_RIGHT), List.of(SLIDE_LEFT, SLIDE_RIGHT), List.of(CLIMB, SINK), List.of(THROTTLE_UP, THROTTLE_DOWN),
            List.of(ROLL_LEFT, ROLL_RIGHT), List.of(EJECT_HOLD, EJECT), List.of(AIM_UP, AIM_DOWN), List.of(AIM_LEFT, AIM_RIGHT));

    private record Line(Component keys, Component what, float strength, boolean done) {
        private Line(Component keys, Component what) {
            this(keys, what, 1, false);
        }
    }

    /** Whether they work a launcher whose tubes may hold different rockets. */
    static boolean choosesRockets(VehicleEntity vehicle, LocalPlayer player) {
        var launcher = vehicle.launcher();
        return launcher != null && launcher.rack().crane() == null && vehicle.isGunner(player);
    }

    private static List<Line> all(Minecraft mc) {
        List<Line> lines = new ArrayList<>();
        for (KeyMapping key : active) {
            List<KeyMapping> pair = TOGETHER.stream().filter(p -> p.contains(key)).findFirst().orElse(List.of(key));
            if (pair.getFirst() == key) {
                Component keys = pair.size() == 1 ? name(key) : key == EJECT_HOLD ? eject() : Component.translatable("gui.modern_warfare.keys.either", name(key), name(pair.get(1)));
                lines.add(new Line(keys, Component.translatable(key.getName() + ".short")));
            }
        }
        VehicleEntity ridden = mc.player != null && mc.player.getVehicle() instanceof VehicleEntity one ? one : null;
        if (ridden != null && ridden.spec().arms().filter(a -> a.doorOf(ridden.seatOf(mc.player)) >= 0).isPresent()) {
            lines.addAll(0, List.of(new Line(button(mc.options.keyAttack), Component.translatable("gui.modern_warfare.keys.fire")),
                    new Line(button(mc.options.keyUse), Component.translatable("gui.modern_warfare.keys.lean_in"))));
        } else if (active.contains(CHANGE_WEAPON) && (ridden == null || ridden.launcher() == null)) {
            // With a weapon in hand, the mouse belongs to it
            lines.addAll(0, List.of(new Line(button(mc.options.keyAttack), Component.translatable("gui.modern_warfare.keys.fire")),
                    new Line(button(mc.options.keyUse), Component.translatable("gui.modern_warfare.keys.sight")),
                    new Line(Component.translatable("gui.modern_warfare.keys.wheel"), SeatHints.what(SeatTip.ZOOM))));
        }
        return lines;
    }

    /** The few that are of use now. They come up slowly and turn green when their key has been pressed. */
    private static List<Line> some() {
        List<Line> lines = new ArrayList<>();
        for (Coach.Line one : SeatHints.lines()) {
            List<KeyMapping> keys = SeatHints.keys(one.tip());
            Component label = one.tip() == SeatTip.EJECT ? eject()
                    : keys.isEmpty() ? Component.translatable(one.tip() == SeatTip.ZOOM ? "gui.modern_warfare.keys.wheel" : "gui.modern_warfare.keys.mouse")
                    : ComponentUtils.formatList(keys, Component.literal(" "), VehicleKeys::button);
            lines.add(new Line(label, SeatHints.what(one.tip()), Math.min(1, one.shown() / COMES_UP), one.done()));
        }
        return lines;
    }

    static boolean isListed() {
        return !active.isEmpty() && shown;
    }

    /** Bottom left, beside the hotbar and below the chat: every key of this seat if asked for, else the few of use now. */
    public static void draw(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (active.isEmpty() || mc.gui.screen() != null) {
            return;
        }
        List<Line> lines = shown ? all(mc) : some();
        if (lines.isEmpty()) {
            return;
        }
        int rows = lines.size() > LONG ? (lines.size() + 1) / 2 : lines.size();
        List<Line> first = lines.subList(0, rows);
        List<Line> second = lines.subList(rows, lines.size());
        int middle = MARGIN + width(mc, first) + GAP;
        int right = second.isEmpty() ? middle - GAP + 4 : middle + width(mc, second) + 4;
        // Beside the hotbar if there is room for it there, else above
        boolean above = !GunnerSight.isOn() && right > (g.guiWidth() - HOTBAR) / 2;
        int bottom = g.guiHeight() - 4 - (above ? HOTBAR_TALL : 0);
        int top = bottom - LINE * rows;
        float strongest = (float) lines.stream().mapToDouble(l -> l.strength).max().orElse(1);
        g.fill(MARGIN - 4, top - 3, right, bottom, faded(shown || above ? 0xE8000000 : 0x90000000, strongest)); // up there the chat may be behind it
        drawColumn(g, mc, first, MARGIN, top);
        drawColumn(g, mc, second, middle, top);
    }

    private static int keysWidth(Minecraft mc, List<Line> lines) {
        return lines.stream().mapToInt(l -> mc.font.width(l.keys)).max().orElse(0) + 8;
    }

    private static int width(Minecraft mc, List<Line> lines) {
        return keysWidth(mc, lines) + lines.stream().mapToInt(l -> mc.font.width(l.what)).max().orElse(0);
    }

    private static void drawColumn(GuiGraphicsExtractor g, Minecraft mc, List<Line> lines, int x, int top) {
        int across = x + keysWidth(mc, lines);
        int y = top;
        for (Line line : lines) {
            g.text(mc.font, line.keys, x, y, faded(line.done ? DONE : KEY, line.strength));
            g.text(mc.font, line.what, across, y, faded(line.done ? DONE : PLAIN, line.strength));
            y += LINE;
        }
    }

    private static int faded(int colour, float strength) {
        return (Math.max(8, Math.round((colour >>> 24) * strength)) << 24) | (colour & 0xFFFFFF);
    }
}
