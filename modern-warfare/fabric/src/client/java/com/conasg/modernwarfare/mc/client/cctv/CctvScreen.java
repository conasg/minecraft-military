package com.conasg.modernwarfare.mc.client.cctv;

import com.conasg.modernengineering.core.ui.TacticalTheme;
import com.conasg.modernengineering.mc.client.display.CrtGuiPrimitives;
import com.conasg.modernwarfare.core.cctv.CameraDrive;
import com.conasg.modernwarfare.core.cctv.ScreenGrid;
import com.conasg.modernwarfare.core.cctv.ScreenPlan;
import com.conasg.modernwarfare.mc.cctv.CameraRegistry;
import com.conasg.modernwarfare.mc.cctv.CctvMonitorBlockEntity;
import com.conasg.modernwarfare.mc.cctv.CctvNetwork;
import com.conasg.modernwarfare.mc.cctv.FeedPayloads;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;

/**
 * A CCTV screen's controls. The feeds are on the left as they are on the wall; cameras are listed on the
 * right by group. Click a cell, then the camera to put in it, or a group's heading to show all of it.
 * Taking control of a camera fills the panel with its picture until the player lets go.
 */
final class CctvScreen extends Screen {

    private static final int LIST_W = 124;
    private static final int ROW_H = 13;
    private static final int HEADER_H = 24;
    private static final int PAD = 8;

    /** One line of the list: a group's heading, or a camera. */
    private record Row(String label, @Nullable ScreenPlan.Camera camera) {
    }

    private enum Turn {
        LEFT, RIGHT, UP, DOWN
    }

    /** The server lets go of a camera whose operator says nothing for two seconds. */
    private static final int REPEAT_TICKS = 10;
    private static final double ZOOM_PER_NOTCH = 0.82;
    private static final String[] COMPASS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

    private final BlockPos pos;
    /** The camera being controlled, or null. */
    @Nullable
    private BlockPos steering;
    private int steeringTicks;
    private boolean hadControl;
    private final EnumSet<Turn> held = EnumSet.noneOf(Turn.class);
    private boolean turning;
    private double zoomTarget = CameraDrive.WIDE_FOV;
    private long zoomedAt;
    private int selected;
    private int scroll;

    CctvScreen(CctvNetwork.OpenScreen open) {
        super(Component.translatable("screen.modern_warfare.cctv"));
        pos = open.screen();
        selected = open.cell();
    }

    @Nullable
    private CctvMonitorBlockEntity screen() {
        return minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof CctvMonitorBlockEntity s
                && s.isMaster() ? s : null;
    }

    // --- Where things are ---

    private int left() {
        return Math.max(14, (width - 760) / 2);
    }

    private int top() {
        return Math.max(16, (height - 460) / 2);
    }

    private int right() {
        return width - left();
    }

    private int bottom() {
        return height - top();
    }

    private int listLeft() {
        return right() - LIST_W - PAD;
    }

    private int listTop() {
        return top() + HEADER_H + 42;
    }

    private int listBottom() {
        return bottom() - 46;
    }

    private record Box(int x, int y, int w, int h) {
        boolean has(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    /** The largest area of the same shape as the screen on the wall. */
    private Box picture(CctvMonitorBlockEntity screen) {
        int x = left() + PAD;
        int y = top() + HEADER_H + PAD;
        int w = listLeft() - PAD - x;
        int h = bottom() - PAD - y;
        double aspect = (double) screen.displayWidth() / screen.displayHeight();
        int fitW = Math.min(w, (int) (h * aspect));
        int fitH = Math.min(h, (int) (w / aspect));
        return new Box(x + (w - fitW) / 2, y + (h - fitH) / 2, fitW, fitH);
    }

    private static Box cell(Box picture, ScreenGrid.Area a) {
        int x0 = picture.x + (int) (a.x0() * picture.w);
        int y0 = picture.y + (int) (a.y0() * picture.h);
        int x1 = picture.x + (int) (a.x1() * picture.w);
        int y1 = picture.y + (int) (a.y1() * picture.h);
        return new Box(x0 + 1, y0 + 1, x1 - x0 - 2, y1 - y0 - 2);
    }

    private Box sizeButton(int index) {
        return new Box(listLeft() + index * 25, top() + HEADER_H + 20, 22, 15);
    }

    private Box removeButton() {
        return new Box(listLeft(), bottom() - 22, LIST_W, 15);
    }

    private Box controlButton() {
        return new Box(listLeft(), bottom() - 40, LIST_W - 54, 15);
    }

    private Box thermalButton() {
        return new Box(listLeft() + LIST_W - 51, bottom() - 40, 51, 15);
    }

    /** The picture of the camera being controlled. */
    private Box largePicture() {
        int x = left() + PAD;
        int y = top() + HEADER_H + PAD;
        int w = listLeft() - PAD - x;
        int h = bottom() - PAD - y;
        int fitW = Math.min(w, (int) (h * ScreenGrid.PICTURE_ASPECT));
        int fitH = (int) (fitW / ScreenGrid.PICTURE_ASPECT);
        return new Box(x + (w - fitW) / 2, y + (h - fitH) / 2, fitW, fitH);
    }

    private static List<Row> rows(CctvMonitorBlockEntity screen) {
        TreeMap<String, List<ScreenPlan.Camera>> groups = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        List<Row> rows = new ArrayList<>();
        for (ScreenPlan.Camera c : screen.cameras()) {
            groups.computeIfAbsent(c.group(), k -> new ArrayList<>()).add(c);
        }
        List<ScreenPlan.Camera> loose = groups.remove("");
        groups.forEach((group, members) -> {
            rows.add(new Row(group, null));
            members.forEach(c -> rows.add(new Row(c.name(), c)));
        });
        if (loose != null) {
            loose.forEach(c -> rows.add(new Row(c.name(), c)));
        }
        return rows;
    }

    private int visibleRows() {
        return Math.max(1, (listBottom() - listTop()) / ROW_H);
    }

    // --- Drawing ---

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0x90040806);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        CctvMonitorBlockEntity screen = screen();
        if (screen == null) {
            onClose();
            return;
        }
        CrtGuiPrimitives.drawFrame(g, left(), top(), right() - left(), bottom() - top());
        CrtGuiPrimitives.drawHeader(g, font, left(), top(), right() - left(), title.getString(), mouseX, mouseY);
        if (steering != null) {
            drawSteering(g, screen, steering, mouseX, mouseY);
        } else {
            drawCells(g, screen, mouseX, mouseY);
            drawControls(g, screen, mouseX, mouseY);
        }
    }

    private void drawSteering(GuiGraphicsExtractor g, CctvMonitorBlockEntity screen, BlockPos camera,
                              int mouseX, int mouseY) {
        Box b = largePicture();
        CameraFeed feed = CameraFeeds.feedOf(camera);
        Identifier picture = CameraFeeds.pictureFrom(camera);
        if (picture == null || feed == null) {
            StaticNoise.Patch p = StaticNoise.patch(0, ScreenGrid.PICTURE_ASPECT);
            g.blit(StaticNoise.sheet(), b.x, b.y, b.x + b.w, b.y + b.h, p.u0(), p.u1(), p.v0(), p.v1());
            return;
        }
        g.blit(picture, b.x, b.y, b.x + b.w, b.y + b.h, 0f, 1f, 1f, 0f);
        int cx = b.x + b.w / 2;
        int cy = b.y + b.h / 2;
        for (int side = -1; side <= 1; side += 2) {
            g.fill(cx + side * 9 - 4, cy, cx + side * 9 + 5, cy + 1, 0xB0E8EEE8);
            g.fill(cx, cy + side * 9 - 4, cx + 1, cy + side * 9 + 5, 0xB0E8EEE8);
        }
        label(g, Component.literal(nameOf(screen, camera)), b.x + 5, b.y + b.h - 13);
        label(g, aimText(feed), b.x + 5, b.y + 6);
        FeedPayloads.Status status = feed.status;
        if (status.battery() != FeedPayloads.Status.NONE) {
            Component power = Component.translatable("screen.modern_warfare.cctv.battery", status.battery());
            label(g, power, b.x + b.w - font.width(power) - 5, b.y + 6);
        }
        if (status.signal() != FeedPayloads.Status.NONE) {
            Component signal = Component.translatable("screen.modern_warfare.cctv.signal", status.signal());
            label(g, signal, b.x + b.w - font.width(signal) - 5, b.y + 19);
        }

        int x = listLeft();
        int y = top() + HEADER_H + 10;
        for (String line : new String[] {"help_turn", "help_click", "help_zoom", "help_thermal", "help_release"}) {
            if (line.equals("help_thermal") && !feed.status.optics().hasThermal()) {
                continue;
            }
            g.text(font, Component.translatable("screen.modern_warfare.cctv." + line), x, y, CrtGuiPrimitives.DIM, false);
            y += 13;
        }
        button(g, controlButton(), "release", TacticalTheme.KeyStyle.CRIMSON, mouseX, mouseY);
        drawThermalButton(g, camera, mouseX, mouseY);
    }

    private static Component aimText(CameraFeed feed) {
        int bearing = Math.floorMod((int) Math.round(feed.view.yawDeg() + 180.0), 360);
        return Component.translatable("screen.modern_warfare.cctv.aim", String.format(Locale.ROOT, "%03d", bearing),
                COMPASS[Math.round(bearing / 45f) % 8],
                String.format(Locale.ROOT, "%.1f", CameraDrive.zoomOf(feed.view.fovDeg())));
    }

    private static String nameOf(CctvMonitorBlockEntity screen, BlockPos camera) {
        for (int i = 0; i < screen.plan().size(); i++) {
            ScreenPlan.Camera c = screen.plan().cell(i);
            if (c != null && c.id() == camera.asLong()) {
                return c.name();
            }
        }
        return "";
    }

    private void button(GuiGraphicsExtractor g, Box b, String key, TacticalTheme.KeyStyle style, int mouseX, int mouseY) {
        CrtGuiPrimitives.drawHardwareButton(g, font, b.x, b.y, b.w, b.h,
                Component.translatable("screen.modern_warfare.cctv." + key).getString(), mouseX, mouseY, style, 0);
    }

    /** Lit while the camera is on thermal. Not there for a camera without a thermal module. */
    private void drawThermalButton(GuiGraphicsExtractor g, BlockPos camera, int mouseX, int mouseY) {
        CameraFeed feed = CameraFeeds.feedOf(camera);
        if (feed != null && feed.status.optics().hasThermal()) {
            button(g, thermalButton(), "thermal", feed.status.optics() == CameraRegistry.Optics.THERMAL_ON
                    ? TacticalTheme.KeyStyle.GREEN_LIT : TacticalTheme.KeyStyle.DARK, mouseX, mouseY);
        }
    }

    /** The camera in the selected cell if its picture is live, or null. */
    @Nullable
    private BlockPos liveSelection(CctvMonitorBlockEntity screen) {
        ScreenPlan.Camera c = screen.plan().cell(selected);
        return c != null && screen.isPowered() && !screen.isDisrupted() && screen.isLive(selected)
                ? BlockPos.of(c.id()) : null;
    }

    /** Who else has control of a camera, or empty. */
    private String otherOperator(BlockPos camera) {
        CameraFeed feed = CameraFeeds.feedOf(camera);
        String operator = feed == null ? "" : feed.status.operator();
        return minecraft.player != null && operator.equals(minecraft.player.getScoreboardName()) ? "" : operator;
    }

    private void drawCells(GuiGraphicsExtractor g, CctvMonitorBlockEntity screen, int mouseX, int mouseY) {
        Box picture = picture(screen);
        g.fill(picture.x, picture.y, picture.x + picture.w, picture.y + picture.h, 0xFF000000);
        if (!screen.isPowered()) {
            return;
        }
        ScreenGrid grid = screen.grid();
        for (int i = 0; i < screen.plan().size(); i++) {
            Box box = cell(picture, grid.cell(i));
            ScreenPlan.Camera c = screen.plan().cell(i);
            boolean hovered = box.has(mouseX, mouseY);
            if (c == null && !screen.isDisrupted()) {
                g.fill(box.x, box.y, box.x + box.w, box.y + box.h, hovered ? 0xFF14241C : 0xFF0A1410);
                g.centeredText(font, "+", box.x + box.w / 2, box.y + box.h / 2 - 4, CrtGuiPrimitives.GREEN_DIM);
            } else {
                boolean live = screen.isLive(i) && !screen.isDisrupted();
                Identifier feed = live && c != null ? CameraFeeds.pictureFrom(BlockPos.of(c.id())) : null;
                double aspect = (double) box.w / box.h;
                if (feed != null) {
                    ScreenGrid.Area crop = ScreenGrid.crop(aspect);
                    g.blit(feed, box.x, box.y, box.x + box.w, box.y + box.h, (float) crop.x0(), (float) crop.x1(),
                            1f - (float) crop.y0(), 1f - (float) crop.y1());
                } else {
                    StaticNoise.Patch p = StaticNoise.patch(i, aspect);
                    g.blit(StaticNoise.sheet(), box.x, box.y, box.x + box.w, box.y + box.h, p.u0(), p.u1(), p.v0(), p.v1());
                }
                if (!live) {
                    label(g, CctvMonitorRenderer.NO_SIGNAL, box.x + (box.w - font.width(CctvMonitorRenderer.NO_SIGNAL)) / 2,
                            box.y + box.h / 2 - 4);
                }
                if (c != null) {
                    label(g, Component.literal(c.name()), box.x + 4, box.y + box.h - 12);
                }
            }
            if (i == selected || hovered) {
                CrtGuiPrimitives.drawBorder(g, box.x - 1, box.y - 1, box.w + 2, box.h + 2,
                        i == selected ? CrtGuiPrimitives.AMBER : CrtGuiPrimitives.GREEN_DIM);
            }
        }
    }

    private void label(GuiGraphicsExtractor g, Component text, int x, int y) {
        g.fill(x - 2, y - 2, x + font.width(text) + 2, y + 9, 0xA0000000);
        g.text(font, text, x, y, 0xFFE8EEE8, false);
    }

    private void drawControls(GuiGraphicsExtractor g, CctvMonitorBlockEntity screen, int mouseX, int mouseY) {
        int x = listLeft();
        g.text(font, Component.translatable("screen.modern_warfare.cctv.split"), x, top() + HEADER_H + 8,
                CrtGuiPrimitives.DIM, false);
        for (int i = 0; i < ScreenPlan.SIZES.size(); i++) {
            Box b = sizeButton(i);
            int size = ScreenPlan.SIZES.get(i);
            CrtGuiPrimitives.drawHardwareButton(g, font, b.x, b.y, b.w, b.h, Integer.toString(size), mouseX, mouseY,
                    size == screen.plan().size() ? TacticalTheme.KeyStyle.GREEN_LIT : TacticalTheme.KeyStyle.DARK, 0);
        }
        List<Row> rows = rows(screen);
        if (rows.isEmpty()) {
            g.textWithWordWrap(font, Component.translatable("screen.modern_warfare.cctv.none"), x, listTop(), LIST_W,
                    CrtGuiPrimitives.DIM, false);
        }
        scroll = Math.clamp(scroll, 0, Math.max(0, rows.size() - visibleRows()));
        ScreenPlan.Camera chosen = screen.plan().cell(selected);
        for (int i = scroll; i < rows.size() && i < scroll + visibleRows(); i++) {
            Row row = rows.get(i);
            Box b = row(i);
            boolean hovered = b.has(mouseX, mouseY);
            if (row.camera == null) {
                boolean following = row.label.equals(screen.plan().group());
                g.fill(b.x, b.y, b.x + b.w, b.y + b.h - 1, following ? 0xFF1C4A30 : hovered ? 0xFF1A3226 : 0xFF122019);
                g.text(font, row.label, b.x + 4, b.y + 2, following ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.CYAN, false);
                Component all = Component.translatable("screen.modern_warfare.cctv.show_all");
                if (hovered && !following) {
                    g.text(font, all, b.x + b.w - font.width(all) - 4, b.y + 2, CrtGuiPrimitives.WHITE, false);
                }
            } else {
                boolean here = chosen != null && chosen.id() == row.camera.id();
                if (hovered || here) {
                    g.fill(b.x, b.y, b.x + b.w, b.y + b.h - 1, here ? 0xFF3A3214 : 0xFF16281F);
                }
                g.text(font, row.label, b.x + (row.camera.group().isEmpty() ? 4 : 12), b.y + 2,
                        here ? CrtGuiPrimitives.AMBER : CrtGuiPrimitives.GREEN, false);
            }
        }
        BlockPos live = liveSelection(screen);
        if (live != null) {
            String other = otherOperator(live);
            if (other.isEmpty()) {
                button(g, controlButton(), "control", TacticalTheme.KeyStyle.DARK, mouseX, mouseY);
                drawThermalButton(g, live, mouseX, mouseY);
            } else {
                g.text(font, Component.translatable("screen.modern_warfare.cctv.in_use", other), x, bottom() - 36,
                        CrtGuiPrimitives.AMBER, false);
            }
        }
        if (chosen != null) {
            Box b = removeButton();
            CrtGuiPrimitives.drawHardwareButton(g, font, b.x, b.y, b.w, b.h,
                    Component.translatable("screen.modern_warfare.cctv.remove").getString(), mouseX, mouseY,
                    TacticalTheme.KeyStyle.CRIMSON, 0);
        }
    }

    private Box row(int index) {
        return new Box(listLeft(), listTop() + (index - scroll) * ROW_H, LIST_W, ROW_H);
    }

    // --- Controlling a camera ---

    private void takeControl(BlockPos camera) {
        if (!otherOperator(camera).isEmpty()) {
            return;
        }
        steering = camera;
        steeringTicks = 0;
        hadControl = false;
        turning = false;
        held.clear();
        ClientPlayNetworking.send(CctvNetwork.Steer.take(pos, camera));
    }

    private void letGo() {
        if (steering != null) {
            ClientPlayNetworking.send(CctvNetwork.Steer.release(pos, steering));
            steering = null;
        }
    }

    @Override
    public void tick() {
        super.tick();
        BlockPos camera = steering;
        if (camera == null) {
            return;
        }
        CctvMonitorBlockEntity screen = screen();
        CameraFeed feed = CameraFeeds.feedOf(camera);
        boolean mine = feed != null && !feed.status.operator().isEmpty() && otherOperator(camera).isEmpty();
        hadControl |= mine;
        steeringTicks++;
        // Control is confirmed by the server, so allow it a moment; after that, losing it ends this.
        if (screen == null || !screen.isShowing(camera) || (!mine && (hadControl || steeringTicks > 40))) {
            letGo();
            return;
        }
        if (!minecraft.isWindowActive()) {
            held.clear();
        }
        boolean turn = !held.isEmpty();
        if (turn || turning || steeringTicks % REPEAT_TICKS == 0) {
            ClientPlayNetworking.send(CctvNetwork.Steer.hold(pos, camera,
                    axis(Turn.LEFT, Turn.RIGHT), axis(Turn.UP, Turn.DOWN), 0f));
        }
        turning = turn;
    }

    private float axis(Turn less, Turn more) {
        return (held.contains(more) ? 1f : 0f) - (held.contains(less) ? 1f : 0f);
    }

    @Nullable
    private Turn turnFor(KeyEvent event) {
        Options keys = minecraft.options;
        int key = event.key();
        if (key == InputConstants.KEY_LEFT || keys.keyLeft.matches(event)) {
            return Turn.LEFT;
        }
        if (key == InputConstants.KEY_RIGHT || keys.keyRight.matches(event)) {
            return Turn.RIGHT;
        }
        if (key == InputConstants.KEY_UP || keys.keyUp.matches(event)) {
            return Turn.UP;
        }
        return key == InputConstants.KEY_DOWN || keys.keyDown.matches(event) ? Turn.DOWN : null;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        BlockPos camera = steering;
        if (camera == null) {
            return super.keyPressed(event);
        }
        Turn turn = turnFor(event);
        if (event.key() == InputConstants.KEY_ESCAPE) {
            letGo();
        } else if (turn != null) {
            held.add(turn);
        } else if (event.key() == InputConstants.KEY_T) {
            ClientPlayNetworking.send(CctvNetwork.Steer.thermal(pos, camera));
        }
        return true;
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        Turn turn = turnFor(event);
        return (turn != null && held.remove(turn)) || super.keyReleased(event);
    }

    @Override
    public void removed() {
        letGo();
        super.removed();
    }

    private boolean steeringClicked(BlockPos camera, double mx, double my) {
        Box b = largePicture();
        CameraFeed feed = CameraFeeds.feedOf(camera);
        if (controlButton().has(mx, my)) {
            letGo();
        } else if (feed != null && thermalButton().has(mx, my) && feed.status.optics().hasThermal()) {
            ClientPlayNetworking.send(CctvNetwork.Steer.thermal(pos, camera));
        } else if (feed != null && b.has(mx, my)) {
            double[] there = feed.view.directionAt((mx - b.x) / b.w, (my - b.y) / b.h);
            ClientPlayNetworking.send(CctvNetwork.Steer.look(pos, camera, there[0], there[1]));
        }
        return true;
    }

    // --- Clicks ---

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        CctvMonitorBlockEntity screen = screen();
        double mx = event.x();
        double my = event.y();
        if (screen == null || event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return super.mouseClicked(event, doubleClick);
        }
        if (new Box(right() - 46, top() + 4, 40, 15).has(mx, my)) {
            onClose();
            return true;
        }
        if (steering != null) {
            return steeringClicked(steering, mx, my);
        }
        BlockPos live = liveSelection(screen);
        if (live != null && otherOperator(live).isEmpty()) {
            CameraFeed feed = CameraFeeds.feedOf(live);
            if (controlButton().has(mx, my)) {
                takeControl(live);
                return true;
            }
            if (thermalButton().has(mx, my) && feed != null && feed.status.optics().hasThermal()) {
                ClientPlayNetworking.send(CctvNetwork.Steer.thermal(pos, live));
                return true;
            }
        }
        Box picture = picture(screen);
        int cell = screen.grid().cellAt((mx - picture.x) / picture.w, (my - picture.y) / picture.h);
        if (cell >= 0) {
            selected = cell;
            BlockPos clicked = liveSelection(screen);
            if (doubleClick && clicked != null) {
                takeControl(clicked);
            }
            return true;
        }
        for (int i = 0; i < ScreenPlan.SIZES.size(); i++) {
            if (sizeButton(i).has(mx, my)) {
                int size = ScreenPlan.SIZES.get(i);
                selected = Math.min(selected, size - 1);
                ClientPlayNetworking.send(CctvNetwork.Edit.split(pos, size));
                return true;
            }
        }
        if (removeButton().has(mx, my) && screen.plan().cell(selected) != null) {
            ClientPlayNetworking.send(CctvNetwork.Edit.clear(pos, selected));
            return true;
        }
        List<Row> rows = rows(screen);
        for (int i = scroll; i < rows.size() && i < scroll + visibleRows(); i++) {
            if (row(i).has(mx, my)) {
                pick(screen, rows.get(i));
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    private void pick(CctvMonitorBlockEntity screen, Row row) {
        if (row.camera == null) {
            ClientPlayNetworking.send(CctvNetwork.Edit.showGroup(pos, row.label));
            return;
        }
        selected = Math.min(selected, screen.plan().size() - 1);
        ClientPlayNetworking.send(CctvNetwork.Edit.assign(pos, selected, row.camera.id()));
        // Move on to the next empty cell, so filling a screen is one click per camera.
        for (int i = 0; i < screen.plan().size(); i++) {
            if (i != selected && screen.plan().cell(i) == null) {
                selected = i;
                return;
            }
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double across, double down) {
        BlockPos camera = steering;
        CameraFeed feed = camera == null ? null : CameraFeeds.feedOf(camera);
        if (feed != null) {
            long now = System.nanoTime();
            if (now - zoomedAt > 700_000_000L) {
                zoomTarget = feed.view.fovDeg();
            }
            zoomedAt = now;
            zoomTarget = Math.clamp(zoomTarget * Math.pow(ZOOM_PER_NOTCH, Math.clamp(down, -3.0, 3.0)),
                    CameraDrive.WIDE_FOV / CameraDrive.MAX_ZOOM, CameraDrive.WIDE_FOV);
            ClientPlayNetworking.send(CctvNetwork.Steer.zoom(pos, feed.camera, zoomTarget));
            return true;
        }
        scroll -= (int) Math.signum(down);
        return true;
    }
}
