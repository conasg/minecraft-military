package com.conasg.modernwarfare.mc.client.strike;

import com.conasg.modernengineering.core.ui.TacticalTheme;
import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernengineering.mc.client.display.CrtGuiPrimitives;
import com.conasg.modernwarfare.core.cctv.CameraView;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.strike.StrikePilot;
import com.conasg.modernwarfare.core.vehicle.Threat;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.client.cctv.CameraFeeds;
import com.conasg.modernwarfare.mc.client.cctv.StaticNoise;
import com.conasg.modernwarfare.mc.client.survey.DroneTerminalScreen;
import com.conasg.modernwarfare.mc.client.survey.RouteMap;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.strike.StrikeMonitorBlockEntity;
import com.conasg.modernwarfare.mc.strike.StrikePayloads;
import com.conasg.modernwarfare.mc.strike.StrikePayloads.Act;
import com.conasg.modernwarfare.mc.strike.StrikePayloads.View;
import com.conasg.modernwarfare.mc.survey.SurveyPayloads;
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
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static com.conasg.modernengineering.mc.client.display.CrtCanvas.AMBER;
import static com.conasg.modernengineering.mc.client.display.CrtCanvas.BG_DARK;
import static com.conasg.modernengineering.mc.client.display.CrtCanvas.BG_HEADER;
import static com.conasg.modernengineering.mc.client.display.CrtCanvas.BG_PANEL;
import static com.conasg.modernengineering.mc.client.display.CrtCanvas.BORDER_DIM;
import static com.conasg.modernengineering.mc.client.display.CrtCanvas.CYAN;
import static com.conasg.modernengineering.mc.client.display.CrtCanvas.GREEN;
import static com.conasg.modernengineering.mc.client.display.CrtCanvas.GREEN_MID;
import static com.conasg.modernengineering.mc.client.display.CrtCanvas.MUTED;
import static com.conasg.modernengineering.mc.client.display.CrtCanvas.RED;
import static com.conasg.modernengineering.mc.client.display.CrtCanvas.WHITE;

/**
 * Working at a Combat Drone Monitor. It opens on a map with the team's drones. From there somebody flies one, through the
 * camera in its nose or the one under it, or only works the camera and the bombs while somebody else flies.
 */
public final class StrikeScreen extends Screen {

    private static final Identifier PICTURE = ModernWarfare.id("dynamic/combat_drones");
    private static final int CANVAS_W = 560;
    private static final int CANVAS_H = 340;
    private static final int SIDE = 142;
    private static final int TOP = 15;
    private static final int INSET_W = 132;
    private static final int INSET_H = 96;
    private static final long REDRAWS_AFTER = 50;
    private static final int STAYS_EVERY = 5;
    private static final int ANSWER_TICKS = 70;
    private static final double DRAG = 3;
    private static final double ZOOM_PER_NOTCH = 0.84;
    private static final int GOOD = 0xFF80FFA0;
    private static final int BAD = 0xFFFF8060;
    private static final int WAITS = 0xFFFFB040;
    private static final int HELP = 0xFFB8C4BC;

    private enum Key { LEFT, RIGHT, UP, DOWN }

    private final BlockPos monitor;
    private StrikePayloads.Shows shows;
    private final RouteMap map = new RouteMap();
    private int chosen;
    private View view = View.MAP;
    private String answer = "";
    private int answeredFor;

    /** Full power and cruising speed, or else the brakes and landing speed. */
    private boolean fast;
    private boolean flies;
    private boolean steered;
    private boolean jumpHeld;
    private final EnumSet<Key> held = EnumSet.noneOf(Key.class);
    private double zoomTo = 60;
    private long zoomedAt;
    private double lookX;
    private double lookY;
    private boolean dragging;
    private boolean moved;
    private double fromX;
    private double fromY;
    /** What the picture showed when the button went down: the drone flies on before it comes up. */
    @Nullable
    private CameraView clicked;
    private int beeps;
    private boolean warned;

    @Nullable
    private DynamicTexture texture;
    private CrtCanvas canvas;
    private long drawnAt;
    private String hovered = "";
    private int age;
    private int left;
    private int top;
    private int wide = 1;
    private int tall = 1;

    public StrikeScreen(StrikePayloads.Shows opens) {
        super(Component.translatable("block.modern_warfare.combat_drone_monitor"));
        monitor = opens.monitor();
        shows = opens;
        chosen = opens.drones().isEmpty() ? -1 : opens.drones().getFirst().id();
    }

    /** The server has news. */
    public static void receive(StrikePayloads.Shows news) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(news.monitor()) instanceof StrikeMonitorBlockEntity wall) {
            wall.hear(news);
        }
        if (news.opens()) {
            mc.gui.setScreen(new StrikeScreen(news));
        } else if (mc.gui.screen() instanceof StrikeScreen screen && screen.monitor.equals(news.monitor())) {
            screen.take(news);
        }
    }

    private void take(StrikePayloads.Shows news) {
        shows = news;
        if (!news.answer().isEmpty()) {
            answer = news.answer();
            answeredFor = ANSWER_TICKS;
        }
        StrikePayloads.Drone now = drone();
        if (now == null) {
            if (view != View.MAP) {
                answer = "lost";
                answeredFor = ANSWER_TICKS * 2;
                stopLooking();
            }
            chosen = news.drones().isEmpty() ? -1 : news.drones().getFirst().id();
            return;
        }
        boolean mine = isPilot(now);
        if (mine && !flies) {
            fast = now.flying();
        }
        flies = mine;
    }

    @Nullable
    private StrikePayloads.Drone drone() {
        return shows.drones().stream().filter(one -> one.id() == chosen).findFirst().orElse(null);
    }

    private boolean isMe(String name) {
        return minecraft != null && minecraft.player != null && name.equals(minecraft.player.getScoreboardName());
    }

    private boolean isPilot(StrikePayloads.Drone drone) {
        return isMe(drone.pilot());
    }

    private boolean aims(StrikePayloads.Drone drone) {
        return isMe(drone.gunner()) || (drone.gunner().isEmpty() && isPilot(drone));
    }

    private BlockPos feed(StrikePayloads.Drone drone) {
        return view == View.NOSE ? SurveyPayloads.noseOf(drone.id()) : SurveyPayloads.cameraOf(drone.id());
    }

    private void send(Act act, double a, double b, double c) {
        send(act, a, b, c, null);
    }

    private void send(Act act, double a, double b, double c, @Nullable CameraView seen) {
        ClientPlayNetworking.send(new StrikePayloads.Order(monitor, chosen, act, (float) a, (float) b, (float) c, Optional.ofNullable(seen).map(view -> Conv.mc(view.pos()))));
    }

    private void send(Act act) {
        send(act, 0, 0, 0);
    }

    private void stay() {
        send(Act.STAY, view.ordinal(), 0, 0);
    }

    // --- Life ----------------------------------------------------------------------------------

    @Override
    protected void init() {
        if (texture == null) {
            NativeImage image = new NativeImage(CANVAS_W, CANVAS_H, false);
            texture = new DynamicTexture(() -> "Combat drones", image);
            Minecraft.getInstance().getTextureManager().register(PICTURE, texture);
            canvas = new CrtCanvas(image);
            stay();
        }
        double scale = Math.min((width - 12.0) / CANVAS_W, (height - 12.0) / CANVAS_H);
        wide = Math.max(1, (int) (CANVAS_W * scale));
        tall = Math.max(1, (int) (CANVAS_H * scale));
        left = (width - wide) / 2;
        top = (height - tall) / 2;
        layMap();
    }

    private void layMap() {
        boolean looking = view != View.MAP;
        map.x = looking ? 0 : 4;
        map.y = looking ? 0 : TOP + 3;
        map.w = looking ? INSET_W : CANVAS_W - SIDE - 11;
        map.h = looking ? INSET_H : CANVAS_H - TOP - 7;
        if (!looking) {
            StrikeWallPicture.fit(map, shows);
        }
        drawnAt = 0;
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
            stay();
        }
        StrikePayloads.Drone drone = drone();
        if (view != View.MAP && drone != null) {
            steer(drone);
            warn(drone);
        }
    }

    // --- Flying it -----------------------------------------------------------------------------

    private void steer(StrikePayloads.Drone drone) {
        if (minecraft != null && !minecraft.isWindowActive()) {
            held.clear();
        }
        boolean busy = !held.isEmpty();
        if (isPilot(drone) && (busy || steered || age % STAYS_EVERY == 0)) {
            send(Act.STEER, axis(Key.LEFT, Key.RIGHT), axis(Key.UP, Key.DOWN), fast ? 1 : 0);
        }
        steered = busy;
        CameraView now = CameraFeeds.viewOf(feed(drone));
        if (view == View.CAMERA && now != null && (lookX != 0 || lookY != 0)) {
            send(Act.LOOK, now.yawDeg() + lookX, now.pitchDeg() + lookY, 0);
            lookX = 0;
            lookY = 0;
        }
    }

    /** Beeps for a missile, faster as it gets near. */
    private void warn(StrikePayloads.Drone drone) {
        Threat.Kind kind = drone.signal() == 0 ? null : drone.threat().orElse(null);
        beeps--;
        if (kind == null) {
            warned = false;
        } else if (kind == Threat.Kind.RADAR) {
            if (!warned) {
                play(ModernWarfareSounds.WARNING_RADAR);
            }
            warned = true;
        } else if (beeps <= 0) {
            play(kind == Threat.Kind.LOCK ? ModernWarfareSounds.WARNING_LOCK : ModernWarfareSounds.WARNING_MISSILE);
            beeps = kind == Threat.Kind.LOCK ? 20 : Threat.beepTicks(drone.seconds());
        }
    }

    private void play(net.minecraft.sounds.SoundEvent sound) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, 1.0f, 0.5f));
    }

    private double axis(Key more, Key less) {
        return (held.contains(more) ? 1 : 0) - (held.contains(less) ? 1 : 0);
    }

    private void look(View from, Act as) {
        if (chosen >= 0) {
            view = from;
            held.clear();
            answer = "";
            layMap();
            stay();
            send(as);
        }
    }

    private void switchView() {
        view = view == View.NOSE ? View.CAMERA : View.NOSE;
        dragging = false;
        stay();
    }

    private void stopLooking() {
        view = View.MAP;
        held.clear();
        dragging = false;
        send(Act.LET_GO);
        stay();
        layMap();
    }

    private void switchSpeed(StrikePayloads.Drone drone) {
        if (isPilot(drone)) {
            fast = !fast;
            steered = true;
        }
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
        if (shown == null || minecraft == null || minecraft.level == null) {
            return;
        }
        String over = view != View.MAP ? "" : canvas.hitTest((int) toCanvasX(mouseX), (int) toCanvasY(mouseY));
        over = over == null ? "" : over;
        long now = System.currentTimeMillis();
        if (now - drawnAt > REDRAWS_AFTER || !over.equals(hovered)) {
            hovered = over;
            drawnAt = now;
            canvas.beginFrame(0xFF000000);
            double clock = minecraft.level.getGameTime() + partialTick;
            StrikePayloads.Drone drone = drone();
            if (view == View.MAP) {
                drawBoard(canvas, clock);
            } else if (drone != null) {
                map.centre(Conv.core(drone.at()));
                StrikeWallPicture.drawMap(canvas, map, shows, minecraft.level, clock);
            }
            canvas.flushToImage();
            shown.upload();
        }
        if (view != View.MAP) {
            drawPicture(g, mouseX, mouseY);
        } else {
            g.fill(left - 3, top - 3, left + wide + 3, top + tall + 3, 0xFF2B3128);
            g.fill(left - 1, top - 1, left + wide + 1, top + tall + 1, 0xFF0A0D0B);
            g.blit(RenderPipelines.GUI_TEXTURED, PICTURE, left, top, 0f, 0f, wide, tall, CANVAS_W, CANVAS_H, CANVAS_W, CANVAS_H);
            String tip = canvas.tooltipAt((int) toCanvasX(mouseX), (int) toCanvasY(mouseY));
            if (tip != null) {
                CrtGuiPrimitives.drawTooltip(g, font, mouseX, mouseY, width, height, tip);
            }
        }
    }

    private void button(CrtCanvas c, String id, int x, int y, int w, int h, String text, int colour, boolean lit, @Nullable String tip) {
        c.button(id, x, y, w, h, text, colour, lit, id.equals(hovered), 1, tip);
    }

    private void drawBoard(CrtCanvas c, double clock) {
        c.fillRect(0, 0, CANVAS_W, CANVAS_H, BG_DARK);
        c.fillRect(0, 0, CANVAS_W, TOP, BG_HEADER);
        c.drawText(6, 4, "COMBAT DRONES", GREEN, 1);
        int tab = 110;
        for (int i = 0; i < Math.min(6, shows.drones().size()); i++) {
            button(c, "drone:" + shows.drones().get(i).id(), tab, 1, 56, 12, "DRONE " + (i + 1), CYAN, shows.drones().get(i).id() == chosen, null);
            tab += 60;
        }
        button(c, "close", CANVAS_W - 40, 1, 36, 12, "CLOSE", GREEN, false, null);
        if (minecraft != null && minecraft.level != null) {
            StrikeWallPicture.drawMap(c, map, shows, minecraft.level, clock);
        }
        int bx = map.x + map.w - 16;
        button(c, "in", bx, map.y + 3, 13, 12, "+", GREEN, false, "Closer (mouse wheel)");
        button(c, "out", bx - 15, map.y + 3, 13, 12, "-", GREEN, false, "Further (mouse wheel)");
        button(c, "all", bx - 45, map.y + 3, 28, 12, "ALL", CYAN, false, "Show every drone");
        int x = map.x + map.w + 3;
        int y = TOP + 3;
        c.fillRect(x, y, SIDE, map.h, BG_PANEL);
        c.drawRect(x, y, SIDE, map.h, BORDER_DIM);
        StrikePayloads.Drone drone = drone();
        if (drone == null) {
            c.drawText(x + 6, y + 6, answeredFor > 0 && answer.equals("lost") ? "DRONE LOST" : "NO DRONE", AMBER, 1);
            c.drawText(x + 6, y + 20, "PARK A COMBAT DRONE", MUTED, 1);
            c.drawText(x + 6, y + 30, "IN RADIO REACH AND", MUTED, 1);
            c.drawText(x + 6, y + 40, "RIGHT-CLICK THE DRONE", MUTED, 1);
            c.drawText(x + 6, y + 50, "TO LINK", MUTED, 1);
            return;
        }
        drawSide(c, drone, x + 6, y + 6, SIDE - 12, y + map.h);
    }

    private void drawSide(CrtCanvas c, StrikePayloads.Drone drone, int px, int top, int pw, int bottom) {
        c.drawText(px, top, DroneText.status(drone), DroneText.colour(drone), 1);
        int py = top + 12;
        double share = drone.litres() / DroneText.SPEC.fuel().litres();
        c.drawBar(px, py, pw, 7, (float) share, share < StrikePilot.RESERVE * 1.5 ? RED : GREEN, BG_DARK, BORDER_DIM);
        py = DroneTerminalScreen.row(c, px, pw, py + 10, "FUEL", DroneText.fuel(drone), WHITE);
        py = DroneTerminalScreen.row(c, px, pw, py, "BOMBS", drone.bombs() + " / 4", drone.bombs() == 0 ? AMBER : WHITE);
        py = DroneTerminalScreen.row(c, px, pw, py, "SIGNAL", drone.signal() > 0 ? drone.signal() + "%" : "LOST " + drone.ago() + " s", drone.signal() > 0 ? WHITE : AMBER);
        if (drone.flying()) {
            py = DroneTerminalScreen.row(c, px, pw, py, "HEIGHT", DroneText.height(drone), WHITE);
            py = DroneTerminalScreen.row(c, px, pw, py, "SPEED", Math.round(drone.velocity().length() * 3.6) + " km/h", WHITE);
        }
        py += 3;
        c.drawHLine(px, py, pw, BORDER_DIM);
        py += 6;
        py = DroneTerminalScreen.row(c, px, pw, py, "PILOT", cut(drone.pilot().isEmpty() ? drone.isAway() ? "AUTOPILOT" : "-" : drone.pilot()), drone.pilot().isEmpty() ? GREEN_MID : CYAN);
        DroneTerminalScreen.row(c, px, pw, py, "CAMERA", cut(drone.gunner().isEmpty() ? drone.pilot().isEmpty() ? "-" : "PILOT" : drone.gunner()), drone.gunner().isEmpty() ? GREEN_MID : CYAN);
        if (answeredFor > 0 && !answer.isEmpty() && !answer.equals("lost")) {
            String[] says = DroneText.answer(answer);
            c.drawText(px, bottom - 92, says[0], says[2].equals("bad") ? RED : GREEN, 1);
            c.drawText(px, bottom - 82, says[1], MUTED, 1);
        }
        boolean linked = drone.signal() > 0;
        boolean pilotFree = linked && (drone.pilot().isEmpty() || isPilot(drone));
        boolean cameraFree = linked && (drone.gunner().isEmpty() || isMe(drone.gunner()));
        button(c, "fly", px, bottom - 66, pw, 20, drone.isAway() ? "MANUAL CONTROL" : "START FLIGHT", pilotFree ? GREEN : MUTED, false, "Take the controls. You also get the\ncamera and the bombs if they are free");
        button(c, "camera", px, bottom - 43, pw, 16, "CAMERA AND BOMBS", cameraFree ? CYAN : MUTED, false, "Work these while somebody else flies,\nor the autopilot");
        if (drone.isAway()) {
            button(c, "home", px, bottom - 24, pw, 16, "RETURN TO BASE", pilotFree ? AMBER : MUTED, drone.phase() == StrikePilot.Phase.RETURNING, "Autopilot flies back to the runway and\ncircles there. Landing is manual");
        }
    }

    private static String cut(String text) {
        return text.length() > 12 ? text.substring(0, 12) : text;
    }

    // --- The picture from the drone ------------------------------------------------------------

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

    private static final int BUTTONS = 6;

    private Box pictureButton(int index) {
        Box b = picture();
        int w = (b.w - 4 * (BUTTONS - 1)) / BUTTONS;
        return new Box(b.x + index * (w + 4), b.y + b.h + 4, w, 16);
    }

    private static String say(String key, Object... with) {
        return Component.translatable("screen.modern_warfare.combat_drone." + key, with).getString();
    }

    private void label(GuiGraphicsExtractor g, String text, int x, int y, int colour) {
        g.fill(x - 2, y - 2, x + font.width(text) + 2, y + 9, 0x90000000);
        g.text(font, text, x, y, colour, false);
    }

    private void middle(GuiGraphicsExtractor g, Box b, String text, int y, int colour) {
        label(g, text, b.x + (b.w - font.width(text)) / 2, y, colour);
    }

    private void drawPicture(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        StrikePayloads.Drone drone = drone();
        if (drone == null) {
            return;
        }
        Box b = picture();
        g.fill(b.x - 2, b.y - 2, b.x + b.w + 2, b.y + b.h + 2, 0xFF0A0D0B);
        Identifier live = drone.signal() == 0 ? null : CameraFeeds.pictureFrom(feed(drone));
        if (live == null) {
            StaticNoise.Patch p = StaticNoise.patch(0, 16.0 / 9.0);
            g.blit(StaticNoise.sheet(), b.x, b.y, b.x + b.w, b.y + b.h, p.u0(), p.u1(), p.v0(), p.v1());
            middle(g, b, say(drone.signal() == 0 ? "no_link" : "tuning"), b.y + b.h / 2 - 4, DroneText.LIVE);
        } else {
            g.blit(live, b.x, b.y, b.x + b.w, b.y + b.h, 0f, 1f, 1f, 0f);
            g.enableScissor(b.x, b.y, b.x + b.w, b.y + b.h);
            CameraView now = CameraFeeds.viewNow(feed(drone));
            if (now != null && view == View.NOSE) {
                drawFlying(g, b, drone, now);
            } else if (now != null) {
                drawAiming(g, b, drone, now);
            }
            g.disableScissor();
        }
        drawReadings(g, b, drone);
        drawWarning(g, b, drone);
        boolean mine = isPilot(drone);
        String[] keys = {mine ? "autopilot" : "take", drone.flying() ? fast ? "slow" : "fast" : fast ? "stop" : "take_off", view == View.NOSE ? "to_camera" : "to_nose", "drop", "thermal", "map"};
        for (int i = 0; i < BUTTONS; i++) {
            Box k = pictureButton(i);
            boolean lit = (i == 0 && mine) || (i == 3 && drone.inReach() && aims(drone)) || (i == 4 && CameraFeeds.isThermal(feed(drone)));
            CrtGuiPrimitives.drawHardwareButton(g, font, k.x, k.y, k.w, k.h, say(keys[i]), mouseX, mouseY, lit ? TacticalTheme.KeyStyle.GREEN_LIT : TacticalTheme.KeyStyle.DARK, 0);
        }
        int iw = Math.max(90, b.w / 5);
        int ih = iw * INSET_H / INSET_W;
        g.blit(RenderPipelines.GUI_TEXTURED, PICTURE, b.x + b.w - iw - 5, b.y + b.h - ih - 5, 0f, 0f, iw, ih, INSET_W, INSET_H, CANVAS_W, CANVAS_H);
    }

    /** Where a direction from the camera shows in its picture, or null for behind it. */
    private static int @Nullable [] at(Box b, CameraView from, Vec3 way) {
        double ahead = way.dot(from.forward());
        if (ahead <= 0.01) {
            return null;
        }
        double tan = Math.tan(Math.toRadians(from.fovDeg()) / 2);
        double x = way.dot(from.right()) / ahead / tan / from.aspect();
        double y = way.dot(from.up()) / ahead / tan;
        return Math.abs(x) > 3 || Math.abs(y) > 3 ? null : new int[] {(int) Math.round(b.x + (x + 1) / 2 * b.w), (int) Math.round(b.y + (1 - y) / 2 * b.h)};
    }

    /** The horizon, where it is really going, and where it took off: what somebody needs to put it down on a runway. */
    private void drawFlying(GuiGraphicsExtractor g, Box b, StrikePayloads.Drone drone, CameraView from) {
        double yaw = Math.toRadians(from.yawDeg());
        Vec3 level = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        int[] horizon = at(b, from, level);
        if (horizon != null) {
            var pose = g.pose();
            pose.pushMatrix();
            pose.translate(horizon[0] + 0.5f, horizon[1] + 0.5f);
            pose.rotate((float) Math.toRadians(-drone.bank()));
            int half = b.w / 7;
            g.fill(-half, 0, -half / 3, 1, 0xC0E8EEE8);
            g.fill(half / 3, 0, half, 1, 0xC0E8EEE8);
            pose.popMatrix();
        }
        Vec3 moving = Conv.core(drone.velocity());
        int[] going = drone.flying() && moving.length() > 5 ? at(b, from, moving) : null;
        if (going != null) {
            int x = going[0];
            int y = going[1];
            g.outline(x - 3, y - 3, 7, 7, GOOD);
            g.fill(x - 9, y, x - 3, y + 1, GOOD);
            g.fill(x + 4, y, x + 10, y + 1, GOOD);
            g.fill(x, y - 7, x + 1, y - 3, GOOD);
        }
        if (drone.flying()) {
            Vec3 home = Conv.core(drone.home()).sub(from.pos());
            int[] where = at(b, from, home);
            if (where != null && b.has(where[0], where[1])) {
                g.outline(where[0] - 4, where[1] - 4, 9, 9, WAITS);
                label(g, say("runway", Math.round(home.horizontalLength())), where[0] + 8, where[1] - 4, WAITS);
            }
        }
    }

    private void drawAiming(GuiGraphicsExtractor g, Box b, StrikePayloads.Drone drone, CameraView from) {
        int cx = b.x + b.w / 2;
        int cy = b.y + b.h / 2;
        int colour = drone.follows().isPresent() ? GOOD : 0xE0E8EEE8;
        for (int side = -1; side <= 1; side += 2) {
            g.fill(cx + side * 13 - 5, cy, cx + side * 13 + 6, cy + 1, colour);
            g.fill(cx, cy + side * 13 - 5, cx + 1, cy + side * 13 + 6, colour);
        }
        if (drone.follows().isPresent()) {
            for (int x = -1; x <= 1; x += 2) { // the corners of a frame: it follows whatever is in it
                for (int y = -1; y <= 1; y += 2) {
                    int fx = cx + x * 22;
                    int fy = cy + y * 16;
                    g.fill(Math.min(fx, fx - x * 6), fy, Math.max(fx, fx - x * 6) + 1, fy + 1, colour);
                    g.fill(fx, Math.min(fy, fy - y * 5), fx + 1, Math.max(fy, fy - y * 5) + 1, colour);
                }
            }
        }
        label(g, String.format(Locale.ROOT, "%.1fx", Math.tan(Math.toRadians(30)) / Math.tan(Math.toRadians(from.fovDeg() / 2))), cx + 30, cy + 14, DroneText.LIVE);
        drone.watched().ifPresent(spot -> {
            String far = say("far", Math.round(spot.distanceTo(drone.at())));
            middle(g, b, drone.follows().map(name -> say("following", name, far)).orElse(far), cy + 26, DroneText.LIVE);
            if (drone.flying() && drone.bombs() > 0) {
                middle(g, b, say(drone.inReach() ? "in_reach" : "out_of_reach"), cy + 39, drone.inReach() ? GOOD : WAITS);
            }
        });
    }

    private void drawReadings(GuiGraphicsExtractor g, Box b, StrikePayloads.Drone drone) {
        int x = b.x + 6;
        int y = b.y + 6;
        boolean mine = isPilot(drone);
        String who = drone.pilot().isEmpty() || drone.signal() == 0 ? DroneText.status(drone) : mine ? say("you_fly") : say("flown_by", drone.pilot());
        label(g, who, x, y, drone.signal() == 0 ? WAITS : DroneText.LIVE);
        label(g, say("height", DroneText.height(drone)), x, y + 13, DroneText.LIVE);
        label(g, say("speed", Math.round(drone.velocity().length() * 3.6)), x, y + 26, DroneText.LIVE);
        if (mine) {
            label(g, say(drone.flying() ? fast ? "cruising" : "landing_speed" : fast ? "full_power" : "brakes"), x, y + 39, fast ? DroneText.LIVE : WAITS);
        }
        String[] others = {say("fuel", Math.round(drone.litres())), say("bombs", drone.bombs()), say("signal", drone.signal())};
        int[] colours = {drone.low() ? 0xFFFF6A50 : DroneText.LIVE, DroneText.LIVE, drone.signal() < 25 ? WAITS : DroneText.LIVE};
        for (int i = 0; i < others.length; i++) {
            label(g, others[i], b.x + b.w - font.width(others[i]) - 6, y + 13 * i, colours[i]);
        }
        List<String> help = view == View.CAMERA && aims(drone) ? List.of("help_target", "help_zoom", "help_drop", "help_nose")
                : mine ? List.of("help_turn", "help_climb", drone.flying() ? "help_speed" : "help_runway", "help_camera") : List.of("help_take", view == View.NOSE ? "help_camera" : "help_nose");
        int hy = b.y + b.h - 6 - help.size() * 12;
        for (String line : help) {
            label(g, say(line), x, hy, HELP);
            hy += 12;
        }
        if (answeredFor > 0 && !answer.isEmpty() && !answer.equals("lost")) {
            String[] says = DroneText.answer(answer);
            middle(g, b, says[0] + " - " + says[1], b.y + b.h / 2 + 56, says[2].equals("bad") ? BAD : GOOD);
        }
    }

    private void drawWarning(GuiGraphicsExtractor g, Box b, StrikePayloads.Drone drone) {
        Threat.Kind kind = drone.signal() == 0 ? null : drone.threat().orElse(null);
        if (kind != null) {
            String text = switch (kind) {
                case RADAR -> say("threat_radar");
                case LOCK -> say("threat_lock");
                case MISSILE -> drone.seconds() > 9 ? say("threat_missile") : say("threat_missile_in", (int) Math.ceil(drone.seconds()));
            };
            if (kind != Threat.Kind.MISSILE || age % 6 < 4) {
                middle(g, b, text, b.y + 6, kind == Threat.Kind.RADAR ? WAITS : 0xFFFF5A46);
            }
        } else if (drone.low() && drone.flying()) {
            middle(g, b, say("low_fuel"), b.y + 6, 0xFFFF6A50);
        }
    }

    // --- Mouse ---------------------------------------------------------------------------------

    private void click() {
        if (minecraft != null && minecraft.player != null) {
            minecraft.player.playSound(ModernWarfareSounds.CONSOLE_CLICK, 0.22f, 1.45f);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        boolean leftButton = event.button() == InputConstants.MOUSE_BUTTON_LEFT;
        if (view == View.MAP) {
            double cx = toCanvasX(event.x());
            double cy = toCanvasY(event.y());
            String hit = canvas == null ? null : canvas.hitTest((int) cx, (int) cy);
            if (leftButton && hit != null) {
                press(hit);
                click();
                return true;
            }
            dragging = map.has(cx, cy);
            return dragging || super.mouseClicked(event, doubleClick);
        }
        StrikePayloads.Drone drone = drone();
        if (drone == null) {
            return true;
        }
        for (int i = 0; leftButton && i < BUTTONS; i++) {
            if (pictureButton(i).has(event.x(), event.y())) {
                pressed(i, drone);
                click();
                return true;
            }
        }
        if (!picture().has(event.x(), event.y())) {
            return true;
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            send(Act.DROP);
        } else if (leftButton && view == View.CAMERA && aims(drone)) {
            dragging = true;
            moved = false;
            fromX = event.x();
            fromY = event.y();
            clicked = CameraFeeds.viewNow(feed(drone));
        }
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (!dragging) {
            return false;
        }
        if (view == View.MAP) {
            map.pan(dragX / wide * CANVAS_W, dragY / tall * CANVAS_H);
            drawnAt = 0;
            return true;
        }
        moved |= Math.hypot(event.x() - fromX, event.y() - fromY) > DRAG;
        StrikePayloads.Drone drone = drone();
        CameraView now = drone == null ? null : CameraFeeds.viewOf(feed(drone));
        if (now != null && moved) {
            double perPixel = now.fovDeg() / picture().h;
            lookX -= dragX * perPixel / Math.max(0.2, Math.cos(Math.toRadians(now.pitchDeg())));
            lookY -= dragY * perPixel;
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (!dragging) {
            return super.mouseReleased(event);
        }
        dragging = false;
        StrikePayloads.Drone drone = drone();
        CameraView now = drone == null || view != View.CAMERA ? null : CameraFeeds.viewOf(feed(drone));
        if (now != null) {
            Box b = picture();
            if (moved) {
                send(Act.LOOK, now.yawDeg() + lookX, now.pitchDeg() + lookY, 1, now);
                lookX = 0;
                lookY = 0;
            } else if (b.has(fromX, fromY)) {
                CameraView seen = clicked == null ? now : clicked;
                double[] there = seen.directionAt((fromX - b.x) / b.w, (fromY - b.y) / b.h);
                send(Act.LOOK, there[0], there[1], 1, seen);
            }
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double across, double down) {
        if (view == View.MAP) {
            double cx = toCanvasX(mouseX);
            double cy = toCanvasY(mouseY);
            if (down != 0 && map.has(cx, cy)) {
                map.zoom(down > 0 ? 0.8 : 1.25, cx, cy);
                drawnAt = 0;
            }
            return true;
        }
        StrikePayloads.Drone drone = drone();
        CameraView seen = drone == null || view != View.CAMERA || !aims(drone) ? null : CameraFeeds.viewOf(feed(drone));
        if (seen != null) {
            long now = System.nanoTime();
            zoomTo = now - zoomedAt > 700_000_000L ? seen.fovDeg() : zoomTo;
            zoomedAt = now;
            zoomTo = Math.clamp(zoomTo * Math.pow(ZOOM_PER_NOTCH, Math.clamp(down, -3.0, 3.0)), 3.0, 60.0);
            send(Act.ZOOM, zoomTo, 0, 0);
        }
        return true;
    }

    private void press(String hit) {
        if (hit.startsWith("drone:")) {
            chosen = Integer.parseInt(hit.substring(6));
            stay();
            return;
        }
        switch (hit) {
            case "close" -> onClose();
            case "in" -> map.zoom(0.65, map.x + map.w / 2.0, map.y + map.h / 2.0);
            case "out" -> map.zoom(1.54, map.x + map.w / 2.0, map.y + map.h / 2.0);
            case "all" -> StrikeWallPicture.fit(map, shows);
            case "fly" -> look(View.NOSE, Act.TAKE);
            case "camera" -> look(View.CAMERA, Act.TAKE_CAMERA);
            case "home" -> send(Act.HOME);
            default -> {
            }
        }
        drawnAt = 0;
    }

    private void pressed(int button, StrikePayloads.Drone drone) {
        switch (button) {
            case 0 -> send(isPilot(drone) ? Act.AUTOPILOT : Act.TAKE);
            case 1 -> switchSpeed(drone);
            case 2 -> switchView();
            case 3 -> send(Act.DROP);
            case 4 -> send(Act.THERMAL);
            default -> stopLooking();
        }
    }

    // --- Keys ----------------------------------------------------------------------------------

    @Nullable
    private static Key keyFor(KeyEvent event) {
        Options keys = Minecraft.getInstance().options;
        return keys.keyLeft.matches(event) ? Key.LEFT : keys.keyRight.matches(event) ? Key.RIGHT : keys.keyUp.matches(event) ? Key.UP : keys.keyDown.matches(event) ? Key.DOWN : null;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (view == View.MAP) {
            if (Minecraft.getInstance().options.keyInventory.matches(event)) {
                onClose();
                return true;
            }
            return super.keyPressed(event);
        }
        StrikePayloads.Drone drone = drone();
        Key key = keyFor(event);
        if (event.key() == InputConstants.KEY_ESCAPE) {
            stopLooking();
        } else if (drone == null) {
            return true;
        } else if (key != null) {
            if (!isPilot(drone) && drone.pilot().isEmpty() && held.isEmpty()) {
                send(Act.TAKE);
            }
            held.add(key);
        } else if (Minecraft.getInstance().options.keyJump.matches(event)) {
            if (!jumpHeld) { // the game goes on saying that a key is down for as long as it is
                switchSpeed(drone);
            }
            jumpHeld = true;
        } else {
            int step = 4;
            switch (event.key()) {
                case InputConstants.KEY_C -> switchView();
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
        if (Minecraft.getInstance().options.keyJump.matches(event)) {
            jumpHeld = false;
        }
        Key key = keyFor(event);
        return (key != null && held.remove(key)) || super.keyReleased(event);
    }
}
