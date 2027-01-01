package com.conasg.modernwarfare.mc.client.ui.tablet;

import com.conasg.modernwarfare.core.vehicle.Filling;
import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.map.TacticalPoi;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.PodKind;
import com.conasg.modernwarfare.core.vehicle.RocketLauncher.Snag;
import com.conasg.modernwarfare.mc.client.map.ClientMapStore;
import com.conasg.modernwarfare.mc.client.map.StrikeRouteDraft;
import com.conasg.modernwarfare.mc.client.map.TacticalMapRenderer;
import com.conasg.modernwarfare.mc.vehicle.FirePayloads.Ask;
import com.conasg.modernwarfare.mc.vehicle.FirePayloads.Link;
import com.conasg.modernwarfare.mc.vehicle.FirePayloads.Order;
import com.conasg.modernwarfare.mc.vehicle.FirePayloads.Problem;
import com.conasg.modernwarfare.mc.vehicle.FirePayloads.Status;
import com.conasg.modernwarfare.mc.vehicle.FirePayloads.Way;
import com.conasg.modernwarfare.mc.vehicle.FirePayloads.Wheels;
import com.conasg.modernwarfare.mc.vehicle.VehicleLauncher.CraneUse;
import com.conasg.modernwarfare.mc.vehicle.VehicleStrike;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

import static com.conasg.modernengineering.mc.client.display.CrtCanvas.*;

/**
 * Works a rocket launcher, a howitzer or a plane's cruise missiles from the map. Click a target and it says how far that is, how long the rockets take and how
 * widely they will scatter, then turns the launcher that way and fires. The last hits stay marked, so the crew can
 * fire one, see where it fell and move the target before sending the rest.
 */
public final class TabletFireApp implements TabletApp {

    private static final String ZOOM_IN = "fire:zin";
    private static final String ZOOM_OUT = "fire:zout";
    private static final String CENTRE = "fire:ctr";
    private static final String JACKS = "fire:jacks";
    private static final String CRANE = "fire:crane";
    private static final String LAY = "fire:lay";
    private static final String ONE = "fire:one";
    private static final String ALL = "fire:all";
    private static final String STOW = "fire:stow";
    private static final String TOGETHER = "fire:together";
    private static final String ROUND = "fire:round";
    private static final String ROUTE = "fire:route";
    private static final String UNDO = "fire:route_undo";
    private static final String CLEAR = "fire:route_clear";
    private static final int SIDE = 128;
    private static final long ASK_EVERY = 5;
    private static final double CLOSEST = 48;
    private static final double WIDEST = 6000;
    private static final double DRAG = 2.5;

    @Nullable
    private static Status status;
    private static int revision;

    private long lastAsked = -ASK_EVERY;
    private boolean centred;
    private double centreX;
    private double centreZ;
    private double halfSpan = 700;
    private int mapX;
    private int mapY;
    private int mapW;
    private int mapH;
    private double pxPerBlock = 1;
    private boolean pressed;
    private boolean dragged;
    private double pressX;
    private double pressY;
    private double pressCentreX;
    private double pressCentreZ;
    private StrikeRouteDraft route = new StrikeRouteDraft();
    /** Where the pointer has pulled the target, until the plane knows. */
    @Nullable
    private BlockPos pulled;
    private long pulledAt;

    /** The tablet's map, for drawing the way of a plane's cruise missiles on. */
    private final class PlaneChart implements StrikeRouteDraft.Chart {
        private final Status s;

        PlaneChart(Status s) {
            this.s = s;
        }

        @Override
        public int x(double wx, double wz) {
            return (int) Math.round(mapX + mapW * 0.5 + (wx - centreX) * pxPerBlock);
        }

        @Override
        public int y(double wx, double wz) {
            return (int) Math.round(mapY + mapH * 0.5 + (wz - centreZ) * pxPerBlock);
        }

        @Override
        public BlockPos under(int cx, int cy) {
            return new BlockPos((int) Math.round(worldX(cx)), 0, (int) Math.round(worldZ(cy)));
        }

        @Override
        public double scale() {
            return pxPerBlock;
        }

        @Override
        public boolean has(int cx, int cy) {
            return isOnMap(cx, cy);
        }

        @Override
        public Vec3 start() {
            return new Vec3(s.x(), 0, s.z());
        }

        @Override
        @Nullable
        public BlockPos target() {
            return pulled != null ? pulled : s.problem() == Problem.NO_TARGET ? null : s.target();
        }

        @Override
        public void aim(int cx, int cy) {
            if (isOnMap(cx, cy)) {
                pulled = under(cx, cy);
                pulledAt = System.currentTimeMillis();
            }
        }

        @Override
        public MissileConfig flier() {
            return VehicleStrike.MISSILE;
        }

        @Override
        public List<BlockPos> known() {
            return s.route();
        }

        @Override
        public void send(List<BlockPos> corners) {
            ClientPlayNetworking.send(new Way(corners));
        }

        @Override
        public double passes() {
            return VehicleStrike.PASSED;
        }
    }

    /** The launcher has answered. */
    public static void receive(Status answer) {
        if (!answer.equals(status)) {
            status = answer;
            revision++;
        }
    }

    public static void clear() {
        status = null;
        revision++;
    }

    /** Changes whenever there is something new to draw. */
    public static int revision() {
        return revision;
    }

    @Override
    public String id() {
        return "fire";
    }

    @Override
    public String label() {
        return "FIRE";
    }

    @Override
    public int accentColor() {
        return RED;
    }

    @Override
    public String tabTooltip() {
        return "Rockets, Artillery & Cruise Missiles\nPick a target, aim & fire";
    }

    private static void ask(Order order, int x, int z) {
        ClientPlayNetworking.send(new Ask(order, x, z));
    }

    @Override
    public void render(CrtCanvas c, int x, int y, int w, int h, Context ctx) {
        if (ctx.gameTick() - lastAsked >= ASK_EVERY || ctx.gameTick() < lastAsked) {
            lastAsked = ctx.gameTick();
            ask(Order.ASK, 0, 0);
        }
        Status s = status;
        if (s == null || s.link() != Link.OK) {
            boolean paired = s != null && s.link() == Link.OUT_OF_REACH;
            int cx = x + w / 2;
            int cy = y + h / 2;
            c.drawCenteredText(cx, cy - 20, paired ? "NO LINK" : "NOTHING PAIRED", paired ? RED : AMBER, 2);
            c.drawCenteredText(cx, cy + 4, paired ? "YOUR LAUNCHER IS OUT OF REACH" : "SIT IN A ROCKET LAUNCHER, HOWITZER OR PLANE, SET UP A MORTAR,", MUTED, 1);
            c.drawCenteredText(cx, cy + 15, paired ? "GO WITHIN 128 BLOCKS OF IT" : "OR CLICK ONE WITH THE TABLET IN HAND", MUTED, 1);
            centred = false;
            route = new StrikeRouteDraft();
            pulled = null;
            return;
        }
        if (!centred) {
            centred = true;
            centreX = s.x();
            centreZ = s.z();
        }
        mapX = x + 3;
        mapY = y + 3;
        mapW = w - SIDE - 10;
        mapH = h - 6;
        pxPerBlock = Math.min(mapW, mapH) * 0.5 / halfSpan;
        if (s.plane()) {
            keepRoute(s);
        } else if (route.drawing || !route.isEmpty()) {
            route = new StrikeRouteDraft();
        }
        drawMap(c, s, ctx);
        drawSide(c, s, mapX + mapW + 4, mapY, ctx);
    }

    private void keepRoute(Status s) {
        if (pulled != null && !pressed && ((pulled.getX() == s.target().getX() && pulled.getZ() == s.target().getZ())
                || System.currentTimeMillis() - pulledAt > 2000)) {
            pulled = null;
        }
        PlaneChart chart = new PlaneChart(s);
        route.sync(chart);
        if (chart.target() == null) {
            route.drawing = false;
        }
    }

    private void drawMap(CrtCanvas c, Status s, Context ctx) {
        c.fillRect(mapX, mapY, mapW, mapH, 0xFF040A07);
        c.setClip(mapX + 1, mapY + 1, mapW - 2, mapH - 2);
        var view = new TacticalMapRenderer.ViewParams(mapX, mapY, mapW, mapH, centreX, centreZ, pxPerBlock, 0,
                ctx.teamId(), ctx.dimId(), ctx.gameTick(), halfSpan < 400, false, true, true, null, true);
        TacticalMapRenderer.renderBaseAndOverlays(c, view, ctx.animTime());

        int lx = (int) Math.round(view.worldToScreenX(s.x(), s.z()));
        int ly = (int) Math.round(view.worldToScreenY(s.x(), s.z()));
        c.drawDashedCircle(lx, ly, px(s.nearest()), GREEN_DIM);
        c.drawDashedCircle(lx, ly, px(s.furthest()), GREEN_DIM);
        if (s.problem() != Problem.NO_TARGET) {
            BlockPos target = pulled != null ? pulled : s.target();
            int tx = (int) Math.round(view.worldToScreenX(target.getX() + 0.5, target.getZ() + 0.5));
            int ty = (int) Math.round(view.worldToScreenY(target.getX() + 0.5, target.getZ() + 0.5));
            int colour = canHit(s) ? AMBER : RED;
            PlaneChart chart = new PlaneChart(s);
            List<TacticalPoi> marks = ClientMapStore.pois(ctx.teamId(), ctx.dimId());
            if (s.plane() && route.shows(chart, marks)) {
                route.draw(c, chart, marks, ctx.hoverX(), ctx.hoverY());
            } else {
                c.drawDashedLine(lx, ly, tx, ty, 3, s.onAim() ? GREEN : GREEN_DIM);
            }
            c.drawCross(tx, ty, 5, colour);
            if (s.scatter() > 0) {
                c.drawCircle(tx, ty, Math.max(3, px(s.scatter())), colour);
            }
        }
        if (s.problem() == Problem.HILL) {
            c.drawTriangle((int) Math.round(view.worldToScreenX(s.hill().getX(), s.hill().getZ())),
                    (int) Math.round(view.worldToScreenY(s.hill().getX(), s.hill().getZ())), 4, RED);
        }
        for (int i = 0; i < s.hits().size(); i++) {
            BlockPos hit = s.hits().get(i);
            int hx = (int) Math.round(view.worldToScreenX(hit.getX() + 0.5, hit.getZ() + 0.5));
            int hy = (int) Math.round(view.worldToScreenY(hit.getX() + 0.5, hit.getZ() + 0.5));
            boolean last = i == s.hits().size() - 1;
            c.drawLine(hx - 2, hy - 2, hx + 2, hy + 2, last ? WHITE : CYAN);
            c.drawLine(hx - 2, hy + 2, hx + 2, hy - 2, last ? WHITE : CYAN);
        }
        // The lorry, and where its tubes point
        c.fillCircle(lx, ly, 3, GREEN);
        c.drawThickLine(lx, ly, lx + (int) Math.round(Math.sin(s.heading()) * 14),
                ly + (int) Math.round(Math.cos(s.heading()) * 14), GREEN);

        int bx = mapX + mapW - 16;
        c.button(ZOOM_IN, bx, mapY + 3, 13, 12, "+", GREEN, false, ctx.isHovered(ZOOM_IN), 1, "Zoom In (Mouse Wheel Up)");
        c.button(ZOOM_OUT, bx - 15, mapY + 3, 13, 12, "-", GREEN, false, ctx.isHovered(ZOOM_OUT), 1,
                "Zoom Out (Mouse Wheel Down)");
        c.button(CENTRE, bx - 45, mapY + 3, 28, 12, "CTR", CYAN, false, ctx.isHovered(CENTRE), 1, "Centre Map on the Vehicle");
        if (s.problem() == Problem.NO_TARGET) {
            c.fillRect(mapX + 4, mapY + 4, 112, 11, 0xCC1A2810);
            c.drawText(mapX + 6, mapY + 6, "CLICK MAP TO AIM", AMBER, 1);
        }
        if (route.drawing) {
            c.fillRect(mapX + 1, mapY + mapH - 12, mapW - 2, 11, 0xCC081418);
            c.drawText(mapX + 4, mapY + mapH - 10, "LMB:ADD OR DRAG POINT  RMB:REMOVE", CYAN, 1);
        }
        c.clearClip();
        c.drawRect(mapX, mapY, mapW, mapH, BORDER_DIM);
    }

    private int px(double blocks) {
        return (int) Math.round(blocks * pxPerBlock);
    }

    private static boolean canHit(Status s) {
        return s.problem() == Problem.NONE || s.problem() == Problem.HILL;
    }

    private void drawSide(CrtCanvas c, Status s, int x, int y, Context ctx) {
        c.fillRect(x, y, SIDE, mapH, BG_PANEL);
        c.drawRect(x, y, SIDE, mapH, BORDER_DIM);
        int px = x + 6;
        int pw = SIDE - 12;
        int py = y + 6;
        if (s.wheels() != null) {
            drawMortar(c, s, s.wheels(), px, py, pw, y + mapH, ctx);
            return;
        }
        Filling round = s.round();
        if (round != null) {
            c.button(ROUND, px, py - 3, 84, 13, round.name(), round == Filling.EXPLOSIVE ? GREEN : AMBER, false, ctx.isHovered(ROUND), 1,
                    s.howitzer() ? "Click to change shells: explosive, incendiary,\nmines, smoke, illumination" : "Click to change between explosive,\nincendiary and mine rockets");
        }
        c.drawText(px, py, s.plane() ? "CRUISE MISSILES" : round != null ? "" : s.pod() == null ? s.name() : s.pod() == PodKind.MISSILE ? "ATACMS" : s.pod() == PodKind.TUNGSTEN ? "TUNGSTEN AIRBURST" : "GUIDED ROCKETS", GREEN, 1);
        c.drawRightText(px + pw, py, s.rockets() + "/" + s.tubes(), s.rockets() > 0 ? WHITE : RED, 1);
        py += 11;
        c.drawBar(px, py, pw, 5, s.tubes() == 0 ? 0 : (float) s.rockets() / s.tubes(), AMBER, BG_DARK, BORDER_DIM);
        py += 13;
        boolean aimed = s.problem() != Problem.NO_TARGET;
        py = line(c, px, pw, py, "TARGET", aimed ? s.target().getX() + ", " + s.target().getZ() : "-");
        py = line(c, px, pw, py, "RANGE", s.range() > 0 ? Math.round(s.range()) + " m" : "-");
        py = line(c, px, pw, py, "FLIGHT", s.seconds() > 0 ? Math.round(s.seconds()) + " s" : "-");
        boolean inDanger = false;
        if (s.plane() && aimed) {
            StrikeRouteDraft.Summary way = route.summary(new PlaneChart(s), ClientMapStore.pois(ctx.teamId(), ctx.dimId()));
            inDanger = way.inDanger();
            py = line(c, px, pw, py, "WAY", way.length() + " m");
        }
        if (!s.plane()) {
            py = line(c, px, pw, py, "SPREAD", s.scatter() > 0 ? Math.round(s.scatter()) + " m" : "-");
        }
        py += 3;
        c.drawHLine(px, py, pw, BORDER_DIM);
        py += 6;
        String[] says = says(s);
        c.drawText(px, py, says[0], colour(s), 1);
        c.drawText(px, py + 10, says[1], MUTED, 1);
        if (inDanger) {
            c.drawText(px, py + 24, "AIR DEFENCE ON WAY", RED, 1);
        }

        int by = y + mapH - 88;
        if (s.plane()) {
            drawRouteButtons(c, px, by + 18, pw, aimed, ctx);
            boolean clear = s.snag() == Snag.NONE;
            c.button(ONE, px, by + 38, pw, 20, "LAUNCH", clear ? RED : MUTED, false, ctx.isHovered(ONE), 1,
                    "Launch one at the target, along\nthe route if there is one");
            c.button(STOW, px, by + 62, pw, 15, "FORGET TARGET", aimed ? GREEN : MUTED, false, ctx.isHovered(STOW), 1,
                    "Then a cruise missile goes to\nthe place you look at instead");
            return;
        }
        boolean ready = s.howitzer() ? s.snag() == Snag.NONE || s.snag() == Snag.LOADING : s.snag() == Snag.NONE;
        if (s.howitzer()) {
            boolean able = canHit(s) && s.atOnce() > 1 && (ready || s.snag() == Snag.OFF_AIM);
            c.button(TOGETHER, px, by, pw, 15, s.atOnce() > 1 ? s.atOnce() + " LAND AT ONCE" : "LAND AT ONCE", able ? AMBER : MUTED, false,
                    ctx.isHovered(TOGETHER), 1, "Each shell takes a lower, quicker arc\nthan the last, so that they all land\ntogether. Loaders make it more");
        } else if (s.usesPods()) {
            boolean idle = s.crane() == CraneUse.NONE;
            c.button(CRANE, px, by, pw, 15, craneLabel(s.crane()), idle ? MUTED : CYAN, s.crane() == CraneUse.BUSY,
                    ctx.isHovered(CRANE), 1, "Put a full pod on the ground within\n5 blocks of the launcher, beside\nor behind the truck");
        } else if (s.hasJacks()) {
            boolean down = s.jacksWanted();
            String jacks = s.jacks() > 0 && s.jacks() < 1 ? "JACKS MOVING" : down ? "RAISE JACKS" : "LOWER JACKS";
            c.button(JACKS, px, by, pw, 15, jacks, CYAN, down, ctx.isHovered(JACKS), 1,
                    "It fires only with its jacks down,\nand drives only with them up");
        }
        by += 19;
        c.button(LAY, px, by, pw, 15, s.laying() ? "TURNING..." : s.onAim() ? "ON TARGET" : "TURN TO TARGET",
                canHit(s) ? GREEN : MUTED, s.onAim(), ctx.isHovered(LAY), 1, s.howitzer() ? "Point the gun at the target" : "Point the launcher at the target");
        by += 19;
        int half = (pw - 4) / 2;
        c.button(ONE, px, by, half, 20, "FIRE 1", ready ? AMBER : MUTED, false, ctx.isHovered(ONE), 1,
                s.howitzer() ? "One shell" : "One rocket, to see where it lands");
        c.button(ALL, px + half + 4, by, pw - half - 4, 20, s.firing() ? "STOP" : s.howitzer() ? "NON-STOP" : "FIRE ALL", ready || s.firing() ? RED : MUTED,
                s.firing(), ctx.isHovered(ALL), 1, s.firing() ? "Stop firing" : s.howitzer() ? "Fires until you press STOP" : s.usesPods() ? "Everything in the pod" : "Every rocket, two a second");
        by += 24;
        c.button(STOW, px, by, pw, 15, "STOW FOR THE ROAD", GREEN, false, ctx.isHovered(STOW), 1,
                s.howitzer() ? "Lay the gun flat, facing forwards" : "Lay the tubes flat, facing forwards");
    }

    private void drawRouteButtons(CrtCanvas c, int x, int y, int w, boolean aimed, Context ctx) {
        boolean drawing = route.drawing;
        int third = (w - 6) / 3;
        c.button(ROUTE, x, y, drawing ? third : w, 15, drawing ? "DONE" : route.isEmpty() ? "DRAW ROUTE" : "EDIT ROUTE",
                aimed ? CYAN : MUTED, drawing, ctx.isHovered(ROUTE), 1, "Put points on the map for the\nmissile to fly through");
        if (drawing) {
            c.button(UNDO, x + third + 3, y, third, 15, "UNDO", route.canUndo() ? GREEN : MUTED, false, ctx.isHovered(UNDO), 1);
            c.button(CLEAR, x + 2 * third + 6, y, w - 2 * third - 6, 15, "CLEAR", route.isEmpty() ? MUTED : RED, false, ctx.isHovered(CLEAR), 1);
        }
    }

    /** It has no motors, so there is nothing to press: only what the player at its sight has to do. */
    private static void drawMortar(CrtCanvas c, Status s, Wheels wheels, int px, int top, int pw, int bottom, Context ctx) {
        boolean aimed = s.problem() != Problem.NO_TARGET;
        boolean good = s.problem() == Problem.NONE;
        c.drawText(px, top, "MORTAR", GREEN, 1);
        int py = top + 16;
        py = line(c, px, pw, py, "TARGET", aimed ? s.target().getX() + ", " + s.target().getZ() : "-");
        py = line(c, px, pw, py, "RANGE", aimed ? Math.round(s.range()) + " m" : "-");
        py = line(c, px, pw, py, "FLIGHT", good ? Math.round(s.seconds()) + " s" : "-");
        py = line(c, px, pw, py, "SPREAD", good ? Math.round(s.scatter()) + " m" : "-");
        py += 3;
        c.drawHLine(px, py, pw, BORDER_DIM);
        py += 6;
        if (!good || !wheels.reaches()) {
            String[] says = switch (s.problem()) {
                case NO_TARGET -> new String[] {"NO TARGET", "CLICK THE MAP"};
                case TOO_NEAR -> new String[] {"TOO NEAR", "BACK OFF TO " + Math.round(s.nearest()) + " m"};
                case NONE -> new String[] {"FACES ELSEWHERE", "PICK UP, FACE TARGET"};
                default -> new String[] {"TOO FAR", "GO WITHIN " + Math.round(s.furthest()) + " m"};
            };
            c.drawText(px, py, says[0], aimed ? RED : AMBER, 1);
            c.drawText(px, py + 10, says[1], MUTED, 1);
        } else {
            double turn = Math.round(wheels.turn() * 10) / 10.0;
            boolean turned = Math.abs(turn) < 0.5;
            boolean set = Math.abs(wheels.dial() - wheels.distance()) < 1.5;
            c.drawText(px, py, wheels.isSet() ? "ON TARGET" : "SET AT THE SIGHT", wheels.isSet() ? GREEN : AMBER, 1);
            py = line(c, px, pw, py + 12, "TURN", turned ? "OK" : Math.abs(turn) + (turn > 0 ? " LEFT" : " RIGHT"));
            line(c, px, pw, py, "DISTANCE", set ? "OK" : Math.round(wheels.dial()) + "");
        }
        c.button(STOW, px, bottom - 26, pw, 15, "FORGET TARGET", aimed ? GREEN : MUTED, false, ctx.isHovered(STOW), 1,
                "Then the sight counts from the\nmortar, not from the target");
    }

    private static String craneLabel(CraneUse use) {
        return switch (use) {
            case NONE -> "NO POD IN REACH";
            case LOAD -> "LOAD THE POD";
            case SWAP -> "SWAP PODS";
            case PUT_DOWN -> "PUT THE POD DOWN";
            case BUSY -> "STOP THE CRANE";
        };
    }

    private static int line(CrtCanvas c, int x, int w, int y, String name, String value) {
        c.drawText(x, y, name, GREEN_MID, 1);
        c.drawRightText(x + w, y, value, WHITE, 1);
        return y + 11;
    }

    private static int colour(Status s) {
        return !canHit(s) ? s.problem() == Problem.NO_TARGET ? AMBER : RED
                : s.problem() == Problem.HILL ? RED : s.snag() == Snag.NONE && s.onAim() ? GREEN : AMBER;
    }

    /** What stands in the way, and what to do about it. */
    private static String[] says(Status s) {
        if (s.plane()) {
            return s.rockets() == 0 ? new String[] {"NONE LEFT", "LAND AND LOAD SOME"} : switch (s.problem()) {
                case NO_TARGET -> new String[] {"NO TARGET", "CLICK THE MAP"};
                case TOO_NEAR -> new String[] {"TOO NEAR", "IT NEEDS " + Math.round(s.nearest()) + " m"};
                case TOO_FAR -> new String[] {"TOO FAR", s.range() > s.furthest() ? "GO WITHIN " + Math.round(s.furthest()) + " m" : "SHORTEN THE ROUTE"};
                default -> s.snag() == Snag.DRIVING ? new String[] {"ON THE GROUND", "TAKE OFF FIRST"}
                        : new String[] {"READY", "LAUNCH IT FROM HERE"};
            };
        }
        if (s.snag() == Snag.CRANE) {
            return new String[] {"CRANE WORKING", "STAND CLEAR"};
        }
        if (s.usesPods() && s.snag() == Snag.EMPTY) {
            return new String[] {"NO ROCKETS", "LOAD A FULL POD"};
        }
        if (s.firing()) {
            return new String[] {"FIRING", s.howitzer() ? "KEEP LOADING" : "STAND CLEAR"};
        }
        return switch (s.problem()) {
            case NO_TARGET -> new String[] {"NO TARGET", "CLICK THE MAP"};
            case TOO_NEAR -> new String[] {"TOO NEAR", "BACK OFF TO " + Math.round(s.nearest()) + " m"};
            case TOO_FAR -> new String[] {"TOO FAR", "GO WITHIN " + Math.round(s.furthest()) + " m"};
            case TILTED -> new String[] {"TILTED TOO FAR", "PARK ON FLATTER LAND"};
            case CAB -> new String[] {"OWN CAB IN THE WAY", "TURN THE TRUCK"};
            case HILL -> new String[] {"HILL IN THE WAY", "SHOWN ON THE MAP"};
            case NONE -> switch (s.snag()) {
                case BROKEN -> new String[] {"LAUNCHER BROKEN", "MEND IT"};
                case EMPTY -> s.howitzer() ? new String[] {"NO SHELLS", "CLICK IT WITH SHELLS"} : new String[] {"NO ROCKETS", "LOAD THE TUBES"};
                case UNMANNED -> new String[] {"NOBODY TO LOAD", "SIT IN THE TURRET"};
                case AT_SIGHT -> new String[] {"GUNNER AT SIGHT", "LEAVE THE SIGHT"};
                case LOADING -> new String[] {"LOADING", "FIRES WHEN READY"};
                case JACKS_UP -> new String[] {"JACKS ARE UP", "LOWER THEM"};
                case MOVING -> new String[] {"TURNING", "WAIT"};
                case DRIVING -> new String[] {s.howitzer() ? "STOP DRIVING" : "STOP THE TRUCK", "TO FIRE"};
                case HITS_TRUCK, NONE, CRANE, NO_TARGET, OFF_AIM -> s.onAim() ? new String[] {"READY", s.howitzer() ? "GUN IS LOADED" : s.usesPods() ? "GUIDED ALL THE WAY" : "TRY ONE ROCKET FIRST"}
                        : new String[] {"NOT ON TARGET", "TURN TO TARGET"};
            };
        };
    }

    @Override
    public boolean handleHit(String hit, double canvasX, double canvasY, Context ctx) {
        Status s = status;
        if (s == null || s.link() != Link.OK) {
            return false;
        }
        switch (hit) {
            case ZOOM_IN -> zoom(0.65);
            case ZOOM_OUT -> zoom(1.54);
            case CENTRE -> {
                centreX = s.x();
                centreZ = s.z();
            }
            case JACKS -> ask(s.jacksWanted() ? Order.JACKS_UP : Order.JACKS_DOWN, 0, 0);
            case CRANE -> ask(Order.CRANE, 0, 0);
            case LAY -> ask(Order.LAY, 0, 0);
            case ONE -> ask(Order.FIRE_ONE, 0, 0);
            case ALL -> ask(s.firing() ? Order.STOP : Order.FIRE_ALL, 0, 0);
            case STOW -> ask(Order.STOW, 0, 0);
            case TOGETHER -> ask(Order.FIRE_TOGETHER, 0, 0);
            case ROUND -> ask(Order.CHANGE_ROUND, 0, 0);
            case ROUTE -> route.drawing = !route.drawing && s.problem() != Problem.NO_TARGET;
            case UNDO -> route.undo(new PlaneChart(s));
            case CLEAR -> route.clear(new PlaneChart(s));
            default -> {
                if (route.drawing) {
                    return false; // a mark on the map does not get in the way of drawing
                }
                return hit.startsWith(TacticalMapRenderer.POI_HIT_PREFIX) && aimAtPoi(hit, ctx);
            }
        }
        return true;
    }

    /** A marked place makes a target of its own. */
    private static boolean aimAtPoi(String hit, Context ctx) {
        String id = hit.substring(TacticalMapRenderer.POI_HIT_PREFIX.length());
        for (TacticalPoi poi : ClientMapStore.pois(ctx.teamId(), ctx.dimId())) {
            if (Objects.equals(poi.id().toString(), id)) {
                ask(Order.TARGET, poi.x(), poi.z());
                return true;
            }
        }
        return false;
    }

    private void zoom(double by) {
        halfSpan = Math.clamp(halfSpan * by, CLOSEST, WIDEST);
    }

    private boolean isOnMap(double x, double y) {
        return x >= mapX && x < mapX + mapW && y >= mapY && y < mapY + mapH;
    }

    private double worldX(double canvasX) {
        return centreX + (canvasX - (mapX + mapW * 0.5)) / pxPerBlock;
    }

    private double worldZ(double canvasY) {
        return centreZ + (canvasY - (mapY + mapH * 0.5)) / pxPerBlock;
    }

    @Override
    public boolean onBodyClick(double canvasX, double canvasY, int button, Context ctx) {
        Status s = status;
        if (s == null || s.link() != Link.OK || !isOnMap(canvasX, canvasY)) {
            return false;
        }
        if (route.drawing && button == InputConstants.MOUSE_BUTTON_RIGHT
                && route.remove(new PlaneChart(s), (int) canvasX, (int) canvasY)) {
            ctx.playClick().run();
            return true;
        }
        if (button != InputConstants.MOUSE_BUTTON_LEFT) {
            return false;
        }
        if (route.drawing) {
            pressed = true;
            route.press(new PlaneChart(s), (int) canvasX, (int) canvasY);
            ctx.playClick().run();
            return true;
        }
        pressed = true;
        dragged = false;
        pressX = canvasX;
        pressY = canvasY;
        pressCentreX = centreX;
        pressCentreZ = centreZ;
        return true;
    }

    @Override
    public boolean onMouseDragged(double canvasX, double canvasY, double dx, double dy, Context ctx) {
        if (!pressed) {
            return false;
        }
        Status s = status;
        if (route.drawing && s != null) {
            route.drag(new PlaneChart(s), (int) canvasX, (int) canvasY);
            return true;
        }
        dragged |= Math.hypot(canvasX - pressX, canvasY - pressY) >= DRAG;
        if (dragged) {
            centreX = pressCentreX - (canvasX - pressX) / pxPerBlock;
            centreZ = pressCentreZ - (canvasY - pressY) / pxPerBlock;
        }
        return true;
    }

    /** Letting go without having moved the map picks the target. */
    @Override
    public boolean onMouseReleased(Context ctx) {
        if (!pressed) {
            return false;
        }
        pressed = false;
        Status s = status;
        if (route.drawing && s != null) {
            if (route.release(new PlaneChart(s)) && pulled != null) {
                pulledAt = System.currentTimeMillis();
                ask(Order.TARGET, pulled.getX(), pulled.getZ());
            }
            return true;
        }
        if (!dragged) {
            ask(Order.TARGET, (int) Math.floor(worldX(pressX)), (int) Math.floor(worldZ(pressY)));
            ctx.playClick().run();
        }
        return true;
    }

    @Override
    public boolean onMouseScrolled(double canvasX, double canvasY, double scroll, Context ctx) {
        if (scroll == 0 || !isOnMap(canvasX, canvasY)) {
            return false;
        }
        double x = worldX(canvasX);
        double z = worldZ(canvasY);
        zoom(scroll > 0 ? 0.8 : 1.25);
        pxPerBlock = Math.min(mapW, mapH) * 0.5 / halfSpan;
        centreX += x - worldX(canvasX);
        centreZ += z - worldZ(canvasY);
        return true;
    }
}
