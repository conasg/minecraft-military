package com.conasg.modernwarfare.mc.client.cctv;

import com.conasg.modernengineering.core.ui.TacticalTheme;
import com.conasg.modernengineering.mc.client.display.CrtGuiPrimitives;
import com.conasg.modernwarfare.core.cctv.ScreenGrid;
import com.conasg.modernwarfare.core.cctv.ScreenPlan;
import com.conasg.modernwarfare.mc.cctv.CctvMonitorBlockEntity;
import com.conasg.modernwarfare.mc.cctv.CctvNetwork;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/**
 * A CCTV screen's controls. The feeds are on the left as they are on the wall; cameras are listed on the
 * right by group. Click a cell, then the camera to put in it, or a group's heading to show all of it.
 */
final class CctvScreen extends Screen {

    private static final int LIST_W = 124;
    private static final int ROW_H = 13;
    private static final int HEADER_H = 24;
    private static final int PAD = 8;

    /** One line of the list: a group's heading, or a camera. */
    private record Row(String label, @Nullable ScreenPlan.Camera camera) {
    }

    private final BlockPos pos;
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
        return bottom() - 28;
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
        drawCells(g, screen, mouseX, mouseY);
        drawControls(g, screen, mouseX, mouseY);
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

    // --- Clicks ---

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        CctvMonitorBlockEntity screen = screen();
        double mx = event.x();
        double my = event.y();
        if (screen == null || event.button() != 0) {
            return super.mouseClicked(event, doubleClick);
        }
        if (new Box(right() - 46, top() + 4, 40, 15).has(mx, my)) {
            onClose();
            return true;
        }
        Box picture = picture(screen);
        int cell = screen.grid().cellAt((mx - picture.x) / picture.w, (my - picture.y) / picture.h);
        if (cell >= 0) {
            selected = cell;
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
        scroll -= (int) Math.signum(down);
        return true;
    }
}
