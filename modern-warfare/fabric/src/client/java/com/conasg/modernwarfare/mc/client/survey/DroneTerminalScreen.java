package com.conasg.modernwarfare.mc.client.survey;

import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernengineering.core.ui.TacticalTheme;
import com.conasg.modernengineering.mc.client.display.CrtGuiPrimitives;
import com.conasg.modernwarfare.core.cctv.CameraView;
import com.conasg.modernwarfare.core.map.TacticalPoi;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.survey.Route;
import com.conasg.modernwarfare.core.survey.RoutePlan;
import com.conasg.modernwarfare.core.survey.Sighting;
import com.conasg.modernwarfare.core.survey.SurveyPilot;
import com.conasg.modernwarfare.core.vehicle.FanSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.ClientTeamState;
import com.conasg.modernwarfare.mc.client.cctv.CameraFeeds;
import com.conasg.modernwarfare.mc.client.cctv.StaticNoise;
import com.conasg.modernwarfare.mc.client.map.ClientMapStore;
import com.conasg.modernwarfare.mc.client.map.TacticalMapRenderer;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.map.PoiActionPayload;
import com.conasg.modernwarfare.mc.survey.DroneTerminalBlockEntity;
import com.conasg.modernwarfare.mc.survey.SurveyPayloads;
import com.conasg.modernwarfare.mc.survey.SurveyPayloads.Act;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import static com.conasg.modernengineering.mc.client.display.CrtCanvas.*;

/**
 * Working at a Recon Drone Monitor. On the map somebody clicks or draws where the drone should go and sees at once the line it will
 * fly, how long that takes and whether the fuel lasts. Through the camera they see what it sees, and can fly it.
 */
public final class DroneTerminalScreen extends Screen {

    private static final Identifier PICTURE = ModernWarfare.id("dynamic/drone_terminal");
    private static final int CANVAS_W = 560;
    private static final int CANVAS_H = 340;
    private static final int SIDE = 142;
    private static final int TOP = 15;
    /** The small map in the corner of the camera's picture. */
    private static final int INSET_W = 132;
    private static final int INSET_H = 96;
    private static final long REDRAWS_AFTER = 50;
    private static final int STAYS_EVERY = 5;
    private static final int ANSWER_TICKS = 80;
    /** How far the pointer moves, in canvas pixels, before a click becomes a drag. */
    private static final double DRAG = 3;
    private static final double ZOOM_PER_NOTCH = 0.84;
    private static final int LIVE = 0xFFE8EEE8;

    private enum Key { LEFT, RIGHT, UP, DOWN }

    private enum Drag { NONE, MAP, POINT, PEN, LOOK }

    private static final VehicleSpec SPEC = Vehicles.VBAT;
    private static final FanSpec FAN = SPEC.fan().orElseThrow();

    private final BlockPos terminal;
    private SurveyPayloads.Shows shows;
    private final RouteDraft draft = new RouteDraft();
    private final RouteMap map = new RouteMap();
    private RoutePlan plan = RoutePlan.of(draft.route(), Vec3.ZERO, SPEC);
    private int pad;
    /** Whether the map shows what somebody is working on, and not what the drone is flying. */
    private boolean planning = true;
    private boolean placed;
    @Nullable
    private UUID chosen;
    private String answer = "";
    private int answeredFor;

    private boolean looking;
    private boolean hovers;
    private boolean steered;
    private boolean wantsControl;
    private final EnumSet<Key> held = EnumSet.noneOf(Key.class);
    private double zoomTo = 60;
    private long zoomedAt;
    private double lookX;
    private double lookY;

    private Drag drag = Drag.NONE;
    private int dragged = -1;
    private double fromX;
    private double fromY;
    /** What the picture showed when the button went down: the drone flies on before it comes up. */
    @Nullable
    private CameraView clicked;
    private boolean moved;
    private final List<Vec3> pen = new ArrayList<>();

    @Nullable
    private DynamicTexture texture;
    private CrtCanvas canvas;
    private long drawnAt;
    private String hovered = "";
    private int age;
    // Where the canvas lies on the screen
    private int left;
    private int top;
    private int wide = 1;
    private int tall = 1;

    public DroneTerminalScreen(SurveyPayloads.Shows opens) {
        super(Component.translatable("block.modern_warfare.drone_terminal"));
        terminal = opens.terminal();
        shows = opens;
        for (int i = opens.pads().size() - 1; i >= 0; i--) {
            pad = opens.pads().get(i).drone().isPresent() ? i : pad;
        }
        SurveyPayloads.Drone drone = drone();
        Optional<Route> flying = drone == null ? Optional.empty() : drone.route();
        flying.or(opens::last).ifPresent(draft::load);
        planning = drone == null || !drone.isAway();
        replan();
    }

    /** The server has news. */
    public static void receive(SurveyPayloads.Shows news) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(news.terminal()) instanceof DroneTerminalBlockEntity wall) {
            wall.hear(news);
        }
        if (news.opens()) {
            mc.gui.setScreen(new DroneTerminalScreen(news));
        } else if (mc.gui.screen() instanceof DroneTerminalScreen screen && screen.terminal.equals(news.terminal())) {
            screen.take(news);
        }
    }

    private void take(SurveyPayloads.Shows news) {
        SurveyPayloads.Drone before = drone();
        shows = news;
        pad = Math.clamp(pad, 0, Math.max(0, news.pads().size() - 1));
        if (!news.answer().isEmpty()) {
            answer = news.answer();
            answeredFor = ANSWER_TICKS;
            if (answer.equals("launched") || answer.equals("changed")) {
                planning = false;
            }
        }
        SurveyPayloads.Drone now = drone();
        if (now != null && !now.isAway()) {
            planning = true;
        }
        if ((before == null) != (now == null) || (now != null && !now.home().equals(before.home()))) {
            replan();
        }
        if (looking && (now == null || !now.isAway())) {
            stopLooking();
        }
        if (wantsControl && now != null && isMine(now)) {
            wantsControl = false;
        }
    }

    // --- What is going on ----------------------------------------------------------------------

    @Nullable
    private SurveyPayloads.Pad pad() {
        return shows.pads().isEmpty() ? null : shows.pads().get(Math.min(pad, shows.pads().size() - 1));
    }

    @Nullable
    private SurveyPayloads.Drone drone() {
        SurveyPayloads.Pad here = pad();
        return here == null ? null : here.drone().orElse(null);
    }

    private boolean isMine(SurveyPayloads.Drone drone) {
        return minecraft != null && minecraft.player != null && drone.operator().equals(minecraft.player.getScoreboardName());
    }

    private Vec3 home() {
        SurveyPayloads.Drone drone = drone();
        SurveyPayloads.Pad here = pad();
        return drone != null ? Conv.core(drone.home()) : here != null ? Conv.core(net.minecraft.world.phys.Vec3.atCenterOf(here.at())) : Conv.core(net.minecraft.world.phys.Vec3.atCenterOf(terminal));
    }

    private void replan() {
        plan = RoutePlan.of(draft.route(), home(), SPEC);
        drawnAt = 0;
    }

    /** What the route on the map would still take from where the drone is now. */
    private double needs() {
        SurveyPayloads.Drone drone = drone();
        return drone != null && drone.isAway() ? plan.left(Conv.core(drone.at()), SPEC) : plan.litres();
    }

    private double tank() {
        SurveyPayloads.Drone drone = drone();
        SurveyPayloads.Pad here = pad();
        // One that is standing on its pad fills up before it goes
        return drone == null ? SPEC.fuel().litres() : drone.isAway() || here == null ? drone.litres() : Math.min(SPEC.fuel().litres(), drone.litres() + here.diesel());
    }

    private RoutePlan.Fuel fuel() {
        return RoutePlan.judge(needs(), tank(), SPEC.fuel().litres());
    }

    private static int colour(RoutePlan.Fuel fuel) {
        return switch (fuel) {
            case ENOUGH -> GREEN;
            case INTO_RESERVE -> AMBER;
            case TOO_FAR -> RED;
        };
    }

    private void send(Act act, double a, double b, double c) {
        send(act, a, b, c, null);
    }

    private void send(Act act, double a, double b, double c, @Nullable CameraView seen) {
        SurveyPayloads.Pad here = pad();
        ClientPlayNetworking.send(new SurveyPayloads.Order(terminal, here == null ? terminal : here.at(), act, (float) a, (float) b, (float) c, Optional.empty(),
                Optional.ofNullable(seen).map(view -> Conv.mc(view.pos()))));
    }

    private void send(Act act) {
        send(act, 0, 0, 0);
    }

    // --- Life ----------------------------------------------------------------------------------

    @Override
    protected void init() {
        if (texture == null) {
            NativeImage image = new NativeImage(CANVAS_W, CANVAS_H, false);
            texture = new DynamicTexture(() -> "Drone terminal", image);
            Minecraft.getInstance().getTextureManager().register(PICTURE, texture);
            canvas = new CrtCanvas(image);
        }
        double scale = Math.min((width - 12.0) / CANVAS_W, (height - 12.0) / CANVAS_H);
        wide = Math.max(1, (int) (CANVAS_W * scale));
        tall = Math.max(1, (int) (CANVAS_H * scale));
        left = (width - wide) / 2;
        top = (height - tall) / 2;
        layMap();
        if (!placed) {
            placed = true;
            map.centre(home());
            if (plan.length() > 0) {
                map.fit(plan.line());
            }
        }
        drawnAt = 0;
    }

    private void layMap() {
        map.x = looking ? 0 : 4;
        map.y = looking ? 0 : TOP + 3;
        map.w = looking ? INSET_W : CANVAS_W - SIDE - 11;
        map.h = looking ? INSET_H : CANVAS_H - TOP - 7;
    }

    @Override
    public void removed() {
        send(Act.CLOSE);
        if (texture != null) {
            Minecraft.getInstance().getTextureManager().release(PICTURE);
            texture = null;
        }
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        age++;
        answeredFor = Math.max(0, answeredFor - 1);
        if (age % STAYS_EVERY == 0) {
            send(Act.STAY, looking ? 1 : 0, 0, 0);
        }
        if (looking) {
            steer();
        }
    }

    // --- Flying it -----------------------------------------------------------------------------

    private void steer() {
        SurveyPayloads.Drone drone = drone();
        if (minecraft != null && !minecraft.isWindowActive()) {
            held.clear();
        }
        boolean busy = !held.isEmpty();
        if (drone != null && isMine(drone) && (busy || steered || age % STAYS_EVERY == 0)) {
            send(Act.STEER, axis(Key.LEFT, Key.RIGHT), axis(Key.UP, Key.DOWN), hovers ? 1 : 0);
        }
        steered = busy;
        CameraView view = drone == null ? null : CameraFeeds.viewOf(drone.camera());
        if (view != null && (lookX != 0 || lookY != 0)) {
            send(Act.LOOK, view.yawDeg() + lookX, view.pitchDeg() + lookY, 0);
            lookX = 0;
            lookY = 0;
        }
    }

    private double axis(Key more, Key less) {
        return (held.contains(more) ? 1 : 0) - (held.contains(less) ? 1 : 0);
    }

    private void takeOver() {
        SurveyPayloads.Drone drone = drone();
        if (drone != null && !isMine(drone) && drone.operator().isEmpty() && !wantsControl) {
            wantsControl = true;
            hovers = false;
            send(Act.TAKE);
        }
    }

    private void letGo() {
        wantsControl = false;
        send(Act.LET_GO);
    }

    private void startLooking() {
        SurveyPayloads.Drone drone = drone();
        if (drone != null && drone.isAway()) {
            looking = true;
            held.clear();
            layMap();
            send(Act.STAY, 1, 0, 0);
            drawnAt = 0;
        }
    }

    private void stopLooking() {
        looking = false;
        held.clear();
        letGo();
        layMap();
        map.centre(home());
        if (plan.length() > 0) {
            map.fit(plan.line());
        }
        drawnAt = 0;
    }

    // --- Drawing -------------------------------------------------------------------------------

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0xA0040806);
    }

    private double toCanvasX(double x) {
        return (x - left) / wide * CANVAS_W;
    }

    private double toCanvasY(double y) {
        return (y - top) / tall * CANVAS_H;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        DynamicTexture shown = texture;
        if (shown == null) {
            return;
        }
        int cx = (int) toCanvasX(mouseX);
        int cy = (int) toCanvasY(mouseY);
        String over = canvas.hitTest(cx, cy);
        over = over == null ? "" : over;
        long now = System.currentTimeMillis();
        if (now - drawnAt > REDRAWS_AFTER || !over.equals(hovered)) {
            hovered = over;
            drawnAt = now;
            canvas.beginFrame(0xFF000000);
            if (looking) {
                drawInset(canvas, partialTick);
            } else {
                drawPlanner(canvas, cx, cy, partialTick);
            }
            canvas.flushToImage();
            shown.upload();
        }
        if (looking) {
            drawCamera(g, mouseX, mouseY);
        } else {
            g.fill(left - 3, top - 3, left + wide + 3, top + tall + 3, 0xFF2B3128);
            g.fill(left - 1, top - 1, left + wide + 1, top + tall + 1, 0xFF0A0D0B);
            g.blit(RenderPipelines.GUI_TEXTURED, PICTURE, left, top, 0f, 0f, wide, tall, CANVAS_W, CANVAS_H, CANVAS_W, CANVAS_H);
            String tip = canvas.tooltipAt(cx, cy);
            if (tip != null && drag == Drag.NONE) {
                CrtGuiPrimitives.drawTooltip(g, font, mouseX, mouseY, width, height, tip);
            }
        }
    }

    private long now() {
        return minecraft != null && minecraft.level != null ? minecraft.level.getGameTime() : 0;
    }

    private String dimension() {
        return minecraft != null && minecraft.level != null ? minecraft.level.dimension().identifier().toString() : "";
    }

    private void drawMap(CrtCanvas c, int pointed, float partialTick) {
        c.setClip(map.x + 1, map.y + 1, map.w - 2, map.h - 2);
        double clock = now() + partialTick;
        map.land(c, ClientTeamState.teamId(), dimension(), now(), clock, chosen, !looking);
        SurveyPayloads.Drone drone = drone();
        boolean away = drone != null && drone.isAway();
        if (planning) {
            if (away && drone.route().isPresent()) {
                map.line(c, RoutePlan.of(drone.route().get(), home(), SPEC), GREEN_DIM, drone.along(), 0);
            }
            map.line(c, plan, colour(fuel()), 0, clock);
            map.points(c, draft.route(), pointed);
            map.drawn(c, pen);
        } else if (away && drone.route().isPresent()) {
            map.line(c, RoutePlan.of(drone.route().get(), home(), SPEC), GREEN, drone.finished() ? Double.MAX_VALUE : drone.along(), clock);
        }
        Vec3 home = home();
        map.home(c, home.x(), home.z());
        if (away) {
            map.drone(c, drone);
        }
        c.clearClip();
        c.drawRect(map.x, map.y, map.w, map.h, BORDER_DIM);
    }

    private void drawInset(CrtCanvas c, float partialTick) {
        SurveyPayloads.Drone drone = drone();
        if (drone != null) {
            map.centre(Conv.core(drone.at()));
        }
        drawMap(c, -1, partialTick);
    }

    private void drawPlanner(CrtCanvas c, int cx, int cy, float partialTick) {
        c.fillRect(0, 0, CANVAS_W, CANVAS_H, BG_DARK);
        c.fillRect(0, 0, CANVAS_W, TOP, BG_HEADER);
        c.drawText(6, 4, "RECON DRONES", GREEN, 1);
        int tab = 110;
        for (int i = 0; i < shows.pads().size(); i++) {
            c.button("pad:" + i, tab, 1, 58, 12, cut(shows.pads().get(i).name(), 9), CYAN, i == pad, ("pad:" + i).equals(hovered), 1, "This pad's drone");
            tab += 62;
        }
        c.button("close", CANVAS_W - 40, 1, 36, 12, "CLOSE", GREEN, false, "close".equals(hovered), 1);
        SurveyPayloads.Pad here = pad();
        drawMap(c, planning && map.has(cx, cy) ? map.pointAt(draft.points(), cx, cy) : -1, partialTick);
        int bx = map.x + map.w - 16;
        c.button("in", bx, map.y + 3, 13, 12, "+", GREEN, false, "in".equals(hovered), 1, "Closer (mouse wheel)");
        c.button("out", bx - 15, map.y + 3, 13, 12, "-", GREEN, false, "out".equals(hovered), 1, "Further (mouse wheel)");
        c.button("all", bx - 45, map.y + 3, 28, 12, "ALL", CYAN, false, "all".equals(hovered), 1, "Show the whole route");
        if (planning && here != null) {
            String hint = draft.points().isEmpty() ? "CLICK THE MAP OR DRAW ON IT" : dragHint();
            c.fillRect(map.x + 4, map.y + map.h - 14, hint.length() * 6 + 6, 11, 0xCC0A1612);
            c.drawText(map.x + 7, map.y + map.h - 12, hint, AMBER, 1);
        }
        drawSide(c, here, map.x + map.w + 3, TOP + 3);
    }

    private static String dragHint() {
        return "DRAG POINTS   RIGHT CLICK: DELETE   RIGHT DRAG: MOVE THE MAP";
    }

    private static String cut(String text, int most) {
        return text.length() > most ? text.substring(0, most) : text;
    }

    private void drawSide(CrtCanvas c, @Nullable SurveyPayloads.Pad here, int x, int y) {
        int h = map.h;
        c.fillRect(x, y, SIDE, h, BG_PANEL);
        c.drawRect(x, y, SIDE, h, BORDER_DIM);
        int px = x + 6;
        int pw = SIDE - 12;
        int py = y + 6;
        if (here == null) {
            c.drawText(px, py, "NO PAD", AMBER, 1);
            c.drawText(px, py + 14, "CABLE A LANDING PAD", MUTED, 1);
            c.drawText(px, py + 24, "TO THIS SCREEN", MUTED, 1);
            return;
        }
        SurveyPayloads.Drone drone = here.drone().orElse(null);
        c.drawText(px, py, status(here, drone), statusColour(here, drone), 1);
        py += 12;
        if (drone != null) {
            float full = (float) SPEC.fuel().litres();
            c.drawBar(px, py, pw, 7, drone.litres() / full, drone.litres() / full < RoutePlan.RESERVE * 1.5 ? RED : GREEN, BG_DARK, BORDER_DIM);
            c.drawText(px, py + 10, "FUEL", GREEN_MID, 1);
            c.drawRightText(px + pw, py + 10, String.format(Locale.ROOT, "%.1f / %.0f L", drone.litres(), full), WHITE, 1);
            py += 21;
            if (drone.isAway()) {
                py = row(c, px, pw, py, "SIGNAL", drone.signal() > 0 ? drone.signal() + "%" : "LOST " + drone.ago() + " s", drone.signal() > 0 ? WHITE : AMBER);
                py = row(c, px, pw, py, "FOUND", Integer.toString(drone.found()), WHITE);
            } else {
                py = row(c, px, pw, py, "PAD TANK", Math.round(here.diesel()) + " L", here.diesel() < 1 ? AMBER : WHITE);
            }
        } else {
            c.drawText(px, py, here.bereaved() ? "CONTACT LOST" : "PLACE DRONE ON PAD", MUTED, 1);
            py += 12;
        }
        py += 2;
        c.drawHLine(px, py, pw, BORDER_DIM);
        py += 5;
        TacticalPoi mark = chosenMark();
        if (mark != null) {
            drawMark(c, mark, px, pw, py);
        } else if (planning) {
            drawPlan(c, px, pw, py);
        } else if (drone != null) {
            c.button("replan", px, py + 2, pw, 16, "CHANGE THE ROUTE", CYAN, false, "replan".equals(hovered), 1, "Plan a new route. The current one\nstays active until you send it");
        }
        drawOrders(c, drone, px, pw, y + h);
    }

    public static int row(CrtCanvas c, int x, int w, int y, String name, String value, int colour) {
        c.drawText(x, y, name, GREEN_MID, 1);
        c.drawRightText(x + w, y, value, colour, 1);
        return y + 11;
    }

    static String status(SurveyPayloads.Pad here, @Nullable SurveyPayloads.Drone drone) {
        if (drone == null) {
            return here.bereaved() ? "DRONE LOST" : "NO DRONE";
        }
        return drone.signal() == 0 ? "NO SIGNAL" : switch (drone.phase()) {
            case STANDING -> "READY";
            case RISING -> "TAKING OFF";
            case ROUTE -> "ON ROUTE";
            case CIRCLING -> "HOLDING";
            case STEERED -> cut(drone.operator(), 12) + " FLIES IT";
            case HOMING -> "RETURNING";
            case LANDING -> "LANDING";
        };
    }

    static int statusColour(SurveyPayloads.Pad here, @Nullable SurveyPayloads.Drone drone) {
        return drone == null ? here.bereaved() ? RED : AMBER : drone.signal() == 0 ? AMBER : drone.phase() == SurveyPilot.Phase.STEERED ? CYAN : GREEN;
    }

    private void drawPlan(CrtCanvas c, int px, int pw, int py) {
        Route route = draft.route();
        int half = (pw - 3) / 2;
        String[] names = {"THERE & BACK", "ROUND", "SEARCH AREA", "WATCH SPOT"};
        String[] tips = {"Along the points, then home", "Round and round the points", "Up and down inside the points,\nuntil it has seen everything", "Goes there and circles the last point,\nwith the camera on it"};
        for (Route.Shape shape : Route.Shape.values()) {
            int i = shape.ordinal();
            String id = "shape:" + i;
            c.button(id, px + (i % 2) * (half + 3), py + (i / 2) * 16, half, 13, cut(new String[] {"PATH", "ROUND", "SEARCH", "WATCH"}[i], 8), GREEN, route.shape() == shape, id.equals(hovered), 1, names[i] + "\n" + tips[i]);
        }
        py += 35;
        boolean laps = route.shape() == Route.Shape.LOOP || route.shape() == Route.Shape.WATCH;
        c.drawText(px, py + 3, route.shape() == Route.Shape.WATCH ? "MINUTES" : "LAPS", laps ? GREEN_MID : MUTED, 1);
        if (laps) {
            c.button("less", px + pw - 56, py, 15, 13, "-", GREEN, false, "less".equals(hovered), 1);
            c.drawCenteredText(px + pw - 28, py + 3, Integer.toString(route.laps()), WHITE, 1);
            c.button("more", px + pw - 15, py, 15, 13, "+", GREEN, false, "more".equals(hovered), 1);
        } else {
            c.drawRightText(px + pw, py + 3, "-", MUTED, 1);
        }
        py += 17;
        int third = (pw - 6) / 3;
        String[] heights = {"45 blocks above the land. It sees\nless, and is harder to find", "90 blocks above the land. It sees\nmore, and so do their radars",
                "200 blocks above the land. Best for\nwatching strikes from out of reach"};
        for (Route.Height height : Route.Height.values()) {
            String id = "height:" + height.ordinal();
            c.button(id, px + height.ordinal() * (third + 3), py, third, 13, height.name(), CYAN, route.height() == height, id.equals(hovered), 1, heights[height.ordinal()]);
        }
        py += 19;
        if (route.isFinished()) {
            RoutePlan.Fuel fuel = fuel();
            double seconds = plan.seconds(FAN);
            py = row(c, px, pw, py, "LENGTH", String.format(Locale.ROOT, "%.1f km", plan.length() / 1000), WHITE);
            py = row(c, px, pw, py, "TIME", String.format(Locale.ROOT, "%d:%02d", (int) seconds / 60, (int) seconds % 60), WHITE);
            py = row(c, px, pw, py, "TAKES", String.format(Locale.ROOT, "%.1f L", needs()), colour(fuel));
            if (fuel != RoutePlan.Fuel.ENOUGH) {
                c.drawText(px, py + 1, fuel == RoutePlan.Fuel.TOO_FAR ? "TOO FAR TO COME BACK" : "LEAVES NO RESERVE", colour(fuel), 1);
                c.button("trim", px, py + 12, pw, 13, "SHORTEN TO FIT", AMBER, false, "trim".equals(hovered), 1, "Takes away laps or points until\nthe fuel lasts");
            }
        } else {
            int more = route.shape().least() - route.points().size();
            c.drawText(px, py, more + (more == 1 ? " MORE POINT" : " MORE POINTS"), AMBER, 1);
        }
    }

    private void drawMark(CrtCanvas c, TacticalPoi mark, int px, int pw, int py) {
        boolean open = Sighting.isOpen(mark);
        c.drawText(px, py, mark.title(), mark.priority().argb(), 1);
        long ago = Math.max(0, ClientMapStore.latestServerTick() - mark.createdAtTick()) / 20;
        py = row(c, px, pw, py + 13, "AT", mark.x() + ", " + mark.z(), WHITE);
        if (Sighting.FROM.equals(mark.ownerName())) {
            py = row(c, px, pw, py, "SEEN", ago < 60 ? ago + " s AGO" : ago / 60 + " min AGO", Sighting.isStale(mark, ClientMapStore.latestServerTick()) ? AMBER : WHITE);
        }
        if (open) {
            c.drawText(px, py + 2, "ROUGHLY, WITHIN " + Sighting.ROUGH, MUTED, 1);
            c.drawText(px, py + 12, "LOOK CLOSER TO BE SURE", MUTED, 1);
            py += 24;
            c.button("confirm", px, py, pw, 14, "CONFIRM HOSTILE", RED, false, "confirm".equals(hovered), 1, "Marks it for the whole team");
            py += 17;
        }
        c.button("delete", px, py + 2, pw, 14, "DELETE THE MARK", MUTED, false, "delete".equals(hovered), 1, open ? "Not marked again on this flight" : null);
        c.button("back", px, py + 19, pw, 14, "BACK", GREEN, false, "back".equals(hovered), 1);
    }

    private void drawOrders(CrtCanvas c, @Nullable SurveyPayloads.Drone drone, int px, int pw, int bottom) {
        int by = bottom - 24;
        boolean away = drone != null && drone.isAway();
        if (!answer.isEmpty() && answeredFor > 0) {
            String[] says = answerText(answer);
            c.fillRect(px - 3, bottom - 96, pw + 6, 23, BG_DARK);
            c.drawText(px, bottom - 94, says[0], says[2].equals("bad") ? RED : GREEN, 1);
            c.drawText(px, bottom - 84, says[1], MUTED, 1);
        }
        int half = (pw - 3) / 2;
        if (planning) {
            c.button("undo", px, by - 19, half, 13, "UNDO", draft.canUndo() ? CYAN : MUTED, false, "undo".equals(hovered), 1);
            c.button("clear", px + half + 3, by - 19, half, 13, "CLEAR", draft.points().isEmpty() ? MUTED : CYAN, false, "clear".equals(hovered), 1);
            boolean can = drone != null && draft.route().isFinished() && fuel() != RoutePlan.Fuel.TOO_FAR && (!away || drone.signal() > 0);
            c.button("fly", px, by, pw, 20, away ? "UPDATE ROUTE" : "TAKE OFF", can ? colour(fuel()) : MUTED, false, "fly".equals(hovered), 1, can ? null : "Needs a drone on the pad and\na route that the fuel lasts for");
        }
        if (away) {
            boolean linked = drone.signal() > 0;
            int cy = planning ? by - 53 : by - 19;
            c.button("camera", px, cy, half, 16, "CAMERA", linked ? CYAN : MUTED, false, "camera".equals(hovered), 1, "Live camera and manual control");
            c.button("recall", px + half + 3, cy, half, 16, "RECALL", linked ? AMBER : MUTED, drone.phase() == SurveyPilot.Phase.HOMING, "recall".equals(hovered), 1, "Cancel the route and return");
            if (planning) {
                c.button("keep", px, cy + 18, pw, 13, "KEEP THE OLD ROUTE", GREEN, false, "keep".equals(hovered), 1);
            }
        }
    }

    /** In two short lines, and whether it is good news. */
    private static String[] answerText(String what) {
        return switch (what) {
            case "launched" -> new String[] {"LAUNCHED", "RETURNS TO THIS PAD", "good"};
            case "changed" -> new String[] {"NEW ROUTE SENT", "CHANGING COURSE", "good"};
            case "recalled" -> new String[] {"RETURNING", "", "good"};
            case "marked" -> new String[] {"MARKED", "SHARED WITH TEAM", "good"};
            case "nothing_there" -> new String[] {"NOTHING THERE", "AIM AT THE GROUND", "bad"};
            case "covered" -> new String[] {"PAD OBSTRUCTED", "CLEAR THE SKY ABOVE", "bad"};
            case "too_far" -> new String[] {"NOT ENOUGH FUEL", "SHORTEN THE ROUTE", "bad"};
            case "too_many" -> new String[] {"FLIGHT LIMIT REACHED", "LAND ANOTHER DRONE", "bad"};
            case "broken" -> new String[] {"DRONE DAMAGED", "REPAIR WITH A WRENCH", "bad"};
            case "in_use" -> new String[] {"IN USE", "ANOTHER OPERATOR HAS IT", "bad"};
            default -> new String[] {"NO LINK", "DRONE OUT OF CONTACT", "bad"};
        };
    }

    @Nullable
    private TacticalPoi chosenMark() {
        if (chosen == null) {
            return null;
        }
        for (TacticalPoi poi : ClientMapStore.pois(ClientTeamState.teamId(), dimension())) {
            if (poi.id().equals(chosen)) {
                return poi;
            }
        }
        return null;
    }

    // --- The camera's picture ------------------------------------------------------------------

    private record Box(int x, int y, int w, int h) {
        boolean has(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private Box picture() {
        int w = Math.min(width - 12, (int) ((height - 38) * 16.0 / 9.0));
        int h = (int) (w * 9.0 / 16.0);
        return new Box((width - w) / 2, (height - 26 - h) / 2, w, h);
    }

    private Box cameraButton(int index) {
        Box b = picture();
        int w = (b.w - 4 * 4) / 5;
        return new Box(b.x + index * (w + 4), b.y + b.h + 4, w, 16);
    }

    private void label(GuiGraphicsExtractor g, String text, int x, int y, int colour) {
        g.fill(x - 2, y - 2, x + font.width(text) + 2, y + 9, 0x90000000);
        g.text(font, text, x, y, colour, false);
    }

    private static String say(String key, Object... with) {
        return Component.translatable("screen.modern_warfare.drone_terminal." + key, with).getString();
    }

    private void drawCamera(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        SurveyPayloads.Drone drone = drone();
        Box b = picture();
        g.fill(b.x - 2, b.y - 2, b.x + b.w + 2, b.y + b.h + 2, 0xFF0A0D0B);
        Identifier live = drone == null || drone.signal() == 0 ? null : CameraFeeds.pictureFrom(drone.camera());
        if (drone == null) {
            return;
        }
        if (live == null) {
            StaticNoise.Patch p = StaticNoise.patch(0, 16.0 / 9.0);
            g.blit(StaticNoise.sheet(), b.x, b.y, b.x + b.w, b.y + b.h, p.u0(), p.u1(), p.v0(), p.v1());
            String none = say(drone.signal() == 0 ? "no_link" : "tuning");
            label(g, none, b.x + (b.w - font.width(none)) / 2, b.y + b.h / 2 - 4, LIVE);
        } else {
            g.blit(live, b.x, b.y, b.x + b.w, b.y + b.h, 0f, 1f, 1f, 0f);
        }
        int cx = b.x + b.w / 2;
        int cy = b.y + b.h / 2;
        for (int side = -1; side <= 1; side += 2) {
            g.fill(cx + side * 11 - 5, cy, cx + side * 11 + 6, cy + 1, 0xC0E8EEE8);
            g.fill(cx, cy + side * 11 - 5, cx + 1, cy + side * 11 + 6, 0xC0E8EEE8);
        }
        drawReadings(g, b, drone);
        boolean mine = isMine(drone);
        String[] keys = {mine ? "let_go" : "take", "hover", "mark", "thermal", "map"};
        CameraView view = CameraFeeds.viewOf(drone.camera());
        for (int i = 0; i < keys.length; i++) {
            Box k = cameraButton(i);
            var style = (i == 0 && mine) || (i == 1 && mine && hovers) || (i == 3 && CameraFeeds.isThermal(drone.camera()))
                    ? TacticalTheme.KeyStyle.GREEN_LIT : TacticalTheme.KeyStyle.DARK;
            CrtGuiPrimitives.drawHardwareButton(g, font, k.x, k.y, k.w, k.h, say(keys[i]), mouseX, mouseY, style, 0);
        }
        if (view != null) {
            double zoom = Math.tan(Math.toRadians(30)) / Math.tan(Math.toRadians(view.fovDeg() / 2));
            String text = String.format(Locale.ROOT, "%.1fx", zoom);
            label(g, text, cx + 24, cy + 14, LIVE);
        }
        // The map in the corner, a little see-through at its edge
        int iw = Math.max(90, b.w / 5);
        int ih = iw * INSET_H / INSET_W;
        g.blit(RenderPipelines.GUI_TEXTURED, PICTURE, b.x + b.w - iw - 5, b.y + b.h - ih - 5, 0f, 0f, iw, ih, INSET_W, INSET_H, CANVAS_W, CANVAS_H);
    }

    private void drawReadings(GuiGraphicsExtractor g, Box b, SurveyPayloads.Drone drone) {
        int x = b.x + 6;
        int y = b.y + 6;
        label(g, status(shows.pads().get(Math.min(pad, shows.pads().size() - 1)), drone), x, y, drone.signal() == 0 ? CrtGuiPrimitives.AMBER : LIVE);
        label(g, say("height", Math.round(drone.at().y)), x, y + 13, LIVE);
        label(g, say("speed", Math.round(drone.speed())), x, y + 26, LIVE);
        String fuel = say("fuel", String.format(Locale.ROOT, "%.1f", drone.litres()));
        label(g, fuel, b.x + b.w - font.width(fuel) - 6, y, drone.litres() < SPEC.fuel().litres() * 0.2 ? 0xFFFF6A50 : LIVE);
        String signal = say("signal", drone.signal());
        label(g, signal, b.x + b.w - font.width(signal) - 6, y + 13, drone.signal() < 25 ? 0xFFFFB040 : LIVE);
        drone.watched().ifPresent(at -> {
            String where = say("spot", Math.round(at.x), Math.round(at.y), Math.round(at.z), Math.round(at.distanceTo(drone.at())));
            label(g, where, b.x + (b.w - font.width(where)) / 2, y, LIVE);
        });
        String[] help = isMine(drone) ? new String[] {"help_turn", "help_climb", "help_stop", "help_look"} : new String[] {"help_look", "help_zoom", "help_ahead", "help_take"};
        int hy = b.y + b.h - 6 - help.length * 12;
        for (String line : help) {
            label(g, say(line), x, hy, 0xFFB8C4BC);
            hy += 12;
        }
        if (answeredFor > 0 && !answer.isEmpty()) {
            String[] says = answerText(answer);
            String text = says[1].isEmpty() ? says[0] : says[0] + " - " + says[1];
            label(g, text, b.x + (b.w - font.width(text)) / 2, b.y + b.h / 2 + 34, says[2].equals("bad") ? 0xFFFF8060 : 0xFF80FFA0);
        }
    }

    // --- Mouse ---------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (looking) {
            return cameraClicked(event);
        }
        double cx = toCanvasX(event.x());
        double cy = toCanvasY(event.y());
        boolean leftButton = event.button() == InputConstants.MOUSE_BUTTON_LEFT;
        String hit = canvas == null ? null : canvas.hitTest((int) cx, (int) cy);
        if (leftButton && hit != null) {
            press(hit);
            click();
            return true;
        }
        if (!map.has(cx, cy)) {
            return super.mouseClicked(event, doubleClick);
        }
        chosen = null;
        fromX = cx;
        fromY = cy;
        moved = false;
        dragged = planning ? map.pointAt(draft.points(), cx, cy) : -1;
        if (!leftButton) {
            drag = Drag.MAP;
        } else if (dragged >= 0) {
            draft.remember();
            drag = Drag.POINT;
        } else {
            drag = planning ? Drag.PEN : Drag.MAP;
            pen.clear();
        }
        return true;
    }

    private void click() {
        if (minecraft != null && minecraft.player != null) {
            minecraft.player.playSound(com.conasg.modernwarfare.mc.ModernWarfareSounds.CONSOLE_CLICK, 0.22f, 1.45f);
        }
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (looking) {
            if (drag != Drag.LOOK) {
                return false;
            }
            moved |= Math.hypot(event.x() - fromX, event.y() - fromY) > DRAG;
            SurveyPayloads.Drone drone = drone();
            CameraView view = drone == null ? null : CameraFeeds.viewOf(drone.camera());
            if (view != null && moved) {
                double perPixel = view.fovDeg() / picture().h;
                lookX -= dragX * perPixel / Math.max(0.2, Math.cos(Math.toRadians(view.pitchDeg())));
                lookY -= dragY * perPixel;
            }
            return true;
        }
        double cx = toCanvasX(event.x());
        double cy = toCanvasY(event.y());
        moved |= Math.hypot(cx - fromX, cy - fromY) >= DRAG;
        if (drag == Drag.NONE || !moved) {
            return drag != Drag.NONE;
        }
        switch (drag) {
            case MAP -> map.pan(dragX / wide * CANVAS_W, dragY / tall * CANVAS_H);
            case POINT -> {
                draft.move(dragged, map.world(cx, cy));
                replan();
            }
            case PEN -> {
                if (pen.isEmpty()) {
                    pen.add(map.world(fromX, fromY));
                }
                Vec3 at = map.world(cx, cy);
                if (pen.getLast().distance(at) * map.scale() >= 2) {
                    pen.add(at);
                }
            }
            default -> {
            }
        }
        drawnAt = 0;
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        Drag was = drag;
        drag = Drag.NONE;
        if (was == Drag.NONE) {
            return super.mouseReleased(event);
        }
        double cx = toCanvasX(event.x());
        double cy = toCanvasY(event.y());
        switch (was) {
            case LOOK -> {
                if (!moved) {
                    pointAt(fromX, fromY);
                }
            }
            case PEN -> {
                if (moved && pen.size() > 2) {
                    draft.draw(pen, Math.max(8, 4 / map.scale()));
                } else {
                    Vec3 at = map.world(cx, cy);
                    int side = map.sideAt(draft.route(), cx, cy);
                    draft.remember();
                    if (side >= 0) {
                        draft.insert(side, at);
                    } else {
                        draft.add(at);
                    }
                    click();
                }
                pen.clear();
            }
            case MAP -> {
                if (!moved && planning && dragged >= 0 && dragged < draft.points().size()) {
                    draft.remove(dragged);
                    click();
                }
            }
            default -> {
            }
        }
        replan();
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double across, double down) {
        if (looking) {
            SurveyPayloads.Drone drone = drone();
            CameraView view = drone == null ? null : CameraFeeds.viewOf(drone.camera());
            if (view != null) {
                long now = System.nanoTime();
                zoomTo = now - zoomedAt > 700_000_000L ? view.fovDeg() : zoomTo;
                zoomedAt = now;
                zoomTo = Math.clamp(zoomTo * Math.pow(ZOOM_PER_NOTCH, Math.clamp(down, -3.0, 3.0)), 3.0, 60.0);
                send(Act.ZOOM, zoomTo, 0, 0);
            }
            return true;
        }
        double cx = toCanvasX(mouseX);
        double cy = toCanvasY(mouseY);
        if (down != 0 && map.has(cx, cy)) {
            map.zoom(down > 0 ? 0.8 : 1.25, cx, cy);
            drawnAt = 0;
        }
        return true;
    }

    /** Turns the camera to a place in its picture. */
    private void pointAt(double mx, double my) {
        SurveyPayloads.Drone drone = drone();
        CameraView view = clicked != null || drone == null ? clicked : CameraFeeds.viewOf(drone.camera());
        Box b = picture();
        if (view != null && b.has(mx, my)) {
            double[] there = view.directionAt((mx - b.x) / b.w, (my - b.y) / b.h);
            send(Act.LOOK, there[0], there[1], 0, view);
        }
    }

    private boolean cameraClicked(MouseButtonEvent event) {
        double mx = event.x();
        double my = event.y();
        SurveyPayloads.Drone drone = drone();
        for (int i = 0; i < 5; i++) {
            if (cameraButton(i).has(mx, my) && drone != null) {
                cameraPressed(i, drone);
                click();
                return true;
            }
        }
        if (picture().has(mx, my)) {
            drag = Drag.LOOK;
            moved = false;
            fromX = mx;
            fromY = my;
            clicked = drone == null ? null : CameraFeeds.viewNow(drone.camera());
        }
        return true;
    }

    private void cameraPressed(int button, SurveyPayloads.Drone drone) {
        switch (button) {
            case 0 -> {
                if (isMine(drone)) {
                    letGo();
                } else {
                    takeOver();
                }
            }
            case 1 -> hover();
            case 2 -> send(Act.MARK);
            case 3 -> send(Act.THERMAL);
            default -> stopLooking();
        }
    }

    private void hover() {
        SurveyPayloads.Drone drone = drone();
        if (drone != null && isMine(drone)) {
            hovers = !hovers;
        } else {
            takeOver();
            hovers = true;
        }
        steered = true;
    }

    private void press(String hit) {
        if (hit.startsWith("pad:")) {
            pad = Integer.parseInt(hit.substring(4));
            SurveyPayloads.Drone drone = drone();
            planning = drone == null || !drone.isAway();
            replan();
            return;
        }
        if (hit.startsWith("shape:")) {
            draft.shape(Route.Shape.values()[Integer.parseInt(hit.substring(6))]);
            replan();
            return;
        }
        if (hit.startsWith(TacticalMapRenderer.POI_HIT_PREFIX)) {
            chosen = UUID.fromString(hit.substring(TacticalMapRenderer.POI_HIT_PREFIX.length()));
            return;
        }
        SurveyPayloads.Pad here = pad();
        TacticalPoi mark = chosenMark();
        switch (hit) {
            case "close" -> onClose();
            case "in" -> map.zoom(0.65, map.x + map.w / 2.0, map.y + map.h / 2.0);
            case "out" -> map.zoom(1.54, map.x + map.w / 2.0, map.y + map.h / 2.0);
            case "all" -> {
                map.centre(home());
                if (plan.length() > 0) {
                    map.fit(plan.line());
                }
            }
            case "less" -> draft.laps(draft.route().laps() - 1);
            case "more" -> draft.laps(draft.route().laps() + 1);
            case "height:0", "height:1", "height:2" -> draft.height(Route.Height.values()[hit.charAt(7) - '0']);
            case "undo" -> draft.undo();
            case "clear" -> draft.clear();
            case "trim" -> {
                draft.remember();
                draft.load(RoutePlan.trimmed(draft.route(), home(), SPEC, tank()));
            }
            case "replan" -> planning = true;
            case "keep" -> {
                planning = false;
                SurveyPayloads.Drone drone = drone();
                if (drone != null) {
                    drone.route().ifPresent(draft::load);
                }
            }
            case "camera" -> startLooking();
            case "recall" -> send(Act.RECALL);
            case "fly" -> {
                if (here != null && here.drone().isPresent() && draft.route().isFinished() && fuel() != RoutePlan.Fuel.TOO_FAR) {
                    ClientPlayNetworking.send(new SurveyPayloads.Order(terminal, here.at(), Act.FLY, 0, 0, 0, Optional.of(draft.route()), Optional.empty()));
                }
            }
            case "confirm" -> {
                if (mark != null) {
                    ClientPlayNetworking.send(new PoiActionPayload(PoiActionPayload.ACTION_UPSERT, ClientTeamState.teamId(), mark.id(), mark.title().replace("? ", ""), mark.x(), mark.z(),
                            TacticalPoi.Priority.HIGH_HOSTILE.id(), mark.category().id(), mark.notes()));
                }
            }
            case "delete" -> {
                if (mark != null) {
                    ClientPlayNetworking.send(new PoiActionPayload(PoiActionPayload.ACTION_DELETE, ClientTeamState.teamId(), mark.id(), mark.title(), mark.x(), mark.z(),
                            mark.priority().id(), mark.category().id(), mark.notes()));
                    chosen = null;
                }
            }
            case "back" -> chosen = null;
            default -> {
            }
        }
        replan();
    }

    // --- Keys ----------------------------------------------------------------------------------

    @Nullable
    private Key keyFor(KeyEvent event) {
        Options keys = Minecraft.getInstance().options;
        return keys.keyLeft.matches(event) ? Key.LEFT : keys.keyRight.matches(event) ? Key.RIGHT : keys.keyUp.matches(event) ? Key.UP : keys.keyDown.matches(event) ? Key.DOWN : null;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (!looking) {
            if (planning && event.key() == InputConstants.KEY_Z && event.hasControlDownWithQuirk()) {
                draft.undo();
                replan();
                return true;
            }
            if (Minecraft.getInstance().options.keyInventory.matches(event)) {
                onClose();
                return true;
            }
            return super.keyPressed(event);
        }
        Key key = keyFor(event);
        int step = 6;
        if (event.key() == InputConstants.KEY_ESCAPE) {
            stopLooking();
        } else if (key != null) {
            takeOver();
            held.add(key);
        } else if (Minecraft.getInstance().options.keyJump.matches(event)) {
            hover();
        } else {
            switch (event.key()) {
                case InputConstants.KEY_T -> send(Act.THERMAL);
                case InputConstants.KEY_M -> send(Act.MARK);
                case InputConstants.KEY_F -> send(Act.AHEAD);
                case InputConstants.KEY_LEFT -> lookX -= step;
                case InputConstants.KEY_RIGHT -> lookX += step;
                case InputConstants.KEY_UP -> lookY -= step;
                case InputConstants.KEY_DOWN -> lookY += step;
                default -> {
                }
            }
        }
        return true;
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        Key key = keyFor(event);
        return (key != null && held.remove(key)) || super.keyReleased(event);
    }
}
