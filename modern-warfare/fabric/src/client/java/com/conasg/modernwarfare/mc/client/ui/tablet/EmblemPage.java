package com.conasg.modernwarfare.mc.client.ui.tablet;

import com.conasg.modernengineering.core.ui.PixelSurface;
import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernengineering.mc.client.display.CrtPixelFont;
import com.conasg.modernwarfare.core.emblem.Emblem;
import com.conasg.modernwarfare.core.emblem.EmblemBook;
import com.conasg.modernwarfare.core.emblem.EmblemDesign;
import com.conasg.modernwarfare.core.emblem.EmblemKind;
import com.conasg.modernwarfare.core.emblem.Framing;
import com.conasg.modernwarfare.core.emblem.Picture;
import com.conasg.modernwarfare.core.team.TeamRecord;
import com.conasg.modernwarfare.mc.client.ClientTeamState;
import com.conasg.modernwarfare.mc.client.emblem.ClientEmblems;
import com.conasg.modernwarfare.mc.client.ui.PictureChooser;
import com.conasg.modernwarfare.mc.emblem.EmblemPayloads;
import com.conasg.modernwarfare.mc.emblem.PictureFiles;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.conasg.modernengineering.mc.client.display.CrtCanvas.*;

/**
 * Where the General chooses the team's flag and emblem: a design in three colours, a picture the server offers, or
 * one of their own, dropped onto the game's window or chosen, and then moved and zoomed.
 */
final class EmblemPage {
    private static final String BACK = "em:back";
    private static final String KIND = "em:kind:";
    private static final String CELL = "em:cell:";
    private static final String OWN = "em:own";
    private static final String SLOT = "em:slot:";
    private static final String PAINT = "em:paint:";
    private static final String USE = "em:use";
    private static final String CHOOSE = "em:choose";
    private static final int COLUMNS = 4;
    private static final int THUMB = 32;
    private static final int RIGHT_W = 210;
    /** Behind a symbol, which has holes: about the grey of an aircraft. */
    private static final int HULL = 0xFF86919A;
    private static final int[] PALETTE = {
            0xF2F2EA, 0xC9C6B8, 0x8B9094, 0x4A5157, 0x2B333B, 0x14181C, 0xF0D060, 0xE8A62E, 0xD9822B, 0xB8542A, 0x7A4A2B, 0xC8AD7F,
            0xE0584A, 0xB3202C, 0x7A1F2B, 0xD98AA0, 0x7E4FA0, 0x4A3170, 0x8CC8EE, 0x3F86C9, 0x1F4E79, 0x7FC08A, 0x3F8F5B, 0x55613A,
    };

    private final Map<String, Runnable> actions = new HashMap<>();
    private boolean open;
    private String team = "";
    private EmblemKind kind = EmblemKind.FLAG;
    /** What is chosen but not in use yet. Null while their own picture is chosen and there is none. */
    @Nullable
    private Emblem draft;
    @Nullable
    private Framing framing;
    @Nullable
    private Picture framed;
    private final List<Integer> colours = new ArrayList<>();
    private int slot;
    private int scrolled;
    private int previewX;
    private int previewY;

    boolean isOpen() {
        return open;
    }

    void close() {
        open = false;
        framing = null;
        framed = null;
    }

    void open(TeamRecord of) {
        open = true;
        team = of.id();
        show(EmblemKind.FLAG);
    }

    private void show(EmblemKind of) {
        kind = of;
        framing = null;
        framed = null;
        slot = 0;
        scrolled = 0;
        draft = current();
        colours.clear();
        colours.addAll((draft instanceof Emblem.Design design ? design : Emblem.standard(kind, teamColour())).colours());
    }

    private static int teamColour() {
        TeamRecord mine = ClientTeamState.team();
        return mine == null ? 0 : mine.color().argb();
    }

    @Nullable
    private Emblem current() {
        return ClientEmblems.of(team, kind);
    }

    /** What they chose, once it is a picture that can be used. */
    @Nullable
    private Emblem chosen() {
        return framed != null ? new Emblem.Own(framed.fingerprint()) : draft;
    }

    void render(CrtCanvas c, int x, int y, int w, int h, TabletApp.Context ctx) {
        actions.clear();
        c.button(BACK, x, y, 44, 14, "< BACK", GREEN, false, ctx.isHovered(BACK), 1);
        actions.put(BACK, this::close);
        int tab = x + 50;
        for (EmblemKind one : EmblemKind.values()) {
            String id = KIND + one.id();
            int wide = one == EmblemKind.FLAG ? 50 : 62;
            c.button(id, tab, y, wide, 14, one == EmblemKind.FLAG ? "FLAG" : "EMBLEM", CYAN, one == kind, ctx.isHovered(id), 1);
            actions.put(id, () -> show(one));
            tab += wide + 4;
        }
        int top = y + 19;
        renderChoice(c, x, top, w - RIGHT_W - 6, h - 19, ctx);
        renderDraft(c, x + w - RIGHT_W, top, RIGHT_W, h - 19, ctx);
    }

    private void renderChoice(CrtCanvas c, int x, int y, int w, int h, TabletApp.Context ctx) {
        c.fillRect(x, y, w, h, BG_PANEL);
        c.drawRect(x, y, w, h, BORDER_DIM);
        int thumbW = THUMB * kind.width() / kind.height();
        int cellW = (w - 8) / COLUMNS;
        int cellH = THUMB + 8;
        List<Runnable> cells = new ArrayList<>();
        int[] at = new int[2];
        for (EmblemDesign design : EmblemDesign.of(kind)) {
            Emblem.Design emblem = new Emblem.Design(design, colours);
            cells.add(() -> cell(c, CELL + design.id(), at, thumbW, ClientEmblems.picture(kind, emblem), design.title(),
                    framing == null && draft instanceof Emblem.Design mine && mine.design() == design, () -> choose(emblem), ctx));
        }
        if (ClientEmblems.isOwnAllowed()) {
            boolean had = current() instanceof Emblem.Own own && !ClientEmblems.isOffered(own.fingerprint());
            cells.add(() -> {
                Picture picture = framed != null ? framed : had ? ClientEmblems.picture(kind, current()) : null;
                cell(c, OWN, at, thumbW, picture, "Your own picture", framing != null || draft == null || (had && draft.equals(current())),
                        () -> choose(framing == null && had ? current() : null), ctx);
                if (picture == null) {
                    c.drawCenteredText(at[0] + thumbW / 2, at[1] + 8, "YOUR", GREEN, 1);
                    c.drawCenteredText(at[0] + thumbW / 2, at[1] + 18, "OWN", GREEN, 1);
                }
            });
        }
        for (EmblemBook.Offer offer : ClientEmblems.offers(kind)) {
            Emblem.Own emblem = new Emblem.Own(offer.fingerprint());
            cells.add(() -> cell(c, CELL + offer.fingerprint(), at, thumbW, ClientEmblems.picture(kind, emblem), offer.title(),
                    framing == null && emblem.equals(draft), () -> choose(emblem), ctx));
        }
        int rows = (h - 6) / cellH;
        int all = (cells.size() + COLUMNS - 1) / COLUMNS;
        scrolled = Math.clamp(scrolled, 0, Math.max(0, all - rows));
        for (int i = scrolled * COLUMNS; i < Math.min(cells.size(), (scrolled + rows) * COLUMNS); i++) {
            at[0] = x + 4 + i % COLUMNS * cellW + (cellW - thumbW) / 2;
            at[1] = y + 7 + (i / COLUMNS - scrolled) * cellH;
            cells.get(i).run();
        }
        if (all > rows) {
            int bar = h - 8;
            c.fillRect(x + w - 4, y + 4 + bar * scrolled / all, 2, bar * rows / all, GREEN_DIM);
        }
    }

    private void cell(CrtCanvas c, String id, int[] at, int w, @Nullable Picture picture, String title, boolean selected,
                      Runnable job, TabletApp.Context ctx) {
        int x = at[0];
        int y = at[1];
        c.fillRect(x, y, w, THUMB, picture != null && kind == EmblemKind.SYMBOL ? HULL : BG_DARK);
        draw(c, picture, x, y, w);
        c.drawRect(x - 2, y - 2, w + 4, THUMB + 4, selected ? AMBER : ctx.isHovered(id) ? WHITE : BORDER_DIM);
        c.registerHit(id, x - 2, y - 2, w + 4, THUMB + 4, title);
        actions.put(id, job);
    }

    private void choose(@Nullable Emblem emblem) {
        if (emblem != null || !(framing != null || draft == null)) {
            framing = null;
            framed = null;
        }
        draft = emblem;
    }

    private void renderDraft(CrtCanvas c, int x, int y, int w, int h, TabletApp.Context ctx) {
        c.fillRect(x, y, w, h, BG_PANEL);
        c.drawRect(x, y, w, h, BORDER_DIM);
        int wide = kind.width() * 2;
        int tall = kind.height() * 2;
        previewX = x + (w - wide) / 2;
        previewY = y + 7;
        Picture picture = framed != null ? framed : ClientEmblems.picture(kind, draft);
        c.fillRect(previewX, previewY, wide, tall, picture != null && kind == EmblemKind.SYMBOL ? HULL : BG_DARK);
        draw(c, picture, previewX, previewY, wide);
        c.drawRect(previewX - 1, previewY - 1, wide + 2, tall + 2, BORDER_BRIGHT);
        int below = previewY + tall + 6;
        if (draft == null && framed == null) {
            c.drawCenteredText(x + w / 2, previewY + tall / 2 - 12, "DROP A PICTURE", WHITE, 1);
            c.drawCenteredText(x + w / 2, previewY + tall / 2, "ONTO THE GAME", WHITE, 1);
            c.drawCenteredText(x + w / 2, previewY + tall / 2 + 14, "PNG, JPG OR BMP", MUTED, 1);
        } else if (framing != null) {
            c.drawCenteredText(x + w / 2, below + 4, "DRAG TO MOVE", MUTED, 1);
            c.drawCenteredText(x + w / 2, below + 16, "SCROLL TO ZOOM", MUTED, 1);
        } else if (draft instanceof Emblem.Design design) {
            renderColours(c, x, below, w, design, ctx);
        } else if (draft instanceof Emblem.Own own && !ClientEmblems.isOffered(own.fingerprint())) {
            c.drawCenteredText(x + w / 2, below + 4, "DROP OR CHOOSE A PICTURE", MUTED, 1);
            c.drawCenteredText(x + w / 2, below + 16, "TO CHANGE IT", MUTED, 1);
        }
        boolean own = draft == null || (draft instanceof Emblem.Own mine && !ClientEmblems.isOffered(mine.fingerprint()));
        if (own && ClientEmblems.isOwnAllowed()) {
            c.button(CHOOSE, x + (w - 110) / 2, below + 30, 110, 14, "CHOOSE PICTURE", CYAN, false, ctx.isHovered(CHOOSE), 1);
            actions.put(CHOOSE, EmblemPage::choosePicture);
        }
        Emblem chosen = chosen();
        boolean used = chosen != null && chosen.equals(current());
        if (chosen != null) {
            c.button(USE, x + 9, y + h - 23, w - 18, 16, used ? "IN USE" : kind == EmblemKind.FLAG ? "USE THIS FLAG" : "USE THIS EMBLEM",
                    used ? GREEN_DIM : GREEN, !used, !used && ctx.isHovered(USE), 1);
            if (!used) {
                actions.put(USE, this::use);
            }
        }
    }

    private void renderColours(CrtCanvas c, int x, int y, int w, Emblem.Design design, TabletApp.Context ctx) {
        int slotW = 40;
        int slotX = x + (w - 3 * slotW - 12) / 2;
        for (int i = 0; i < 3; i++) {
            int number = i;
            String id = SLOT + i;
            c.fillRect(slotX, y, slotW, 14, 0xFF000000 | design.colours().get(i));
            c.drawRect(slotX - 1, y - 1, slotW + 2, 16, i == slot ? AMBER : ctx.isHovered(id) ? WHITE : BORDER_DIM);
            c.registerHit(id, slotX - 1, y - 1, slotW + 2, 16, "Colour " + (i + 1));
            actions.put(id, () -> slot = number);
            slotX += slotW + 6;
        }
        int perRow = PALETTE.length / 2;
        int left = x + (w - perRow * 16) / 2;
        for (int i = 0; i < PALETTE.length; i++) {
            int colour = PALETTE[i];
            String id = PAINT + i;
            int px = left + i % perRow * 16;
            int py = y + 20 + i / perRow * 14;
            c.fillRect(px + 1, py + 1, 14, 12, 0xFF000000 | colour);
            c.drawRect(px, py, 16, 14, ctx.isHovered(id) ? WHITE : BORDER_DIM);
            c.registerHit(id, px, py, 16, 14);
            actions.put(id, () -> {
                colours.set(slot, colour);
                draft = new Emblem.Design(design.design(), colours);
            });
        }
    }

    private void use() {
        if (framed != null) {
            ClientEmblems.remember(framed.fingerprint(), framed);
            ClientPlayNetworking.send(new EmblemPayloads.Send(kind, framed.toBytes()));
        } else if (draft != null) {
            ClientPlayNetworking.send(new EmblemPayloads.Choose(kind, draft.toText()));
        }
    }

    /** A chosen file goes the way of a dropped one, if they still have the tablet open. */
    private static void choosePicture() {
        Minecraft mc = Minecraft.getInstance();
        Screen screen = mc.gui.screen();
        PictureChooser.open(file -> {
            if (screen != null && mc.gui.screen() == screen) {
                screen.onFilesDrop(List.of(file));
            }
        }, () -> ClientTeamState.say("No file window here. Drop a picture onto the game", true));
    }

    /** Draws a flag or symbol as wide as asked, and as high as its shape makes it. */
    static void draw(PixelSurface c, @Nullable Picture picture, int x, int y, int w) {
        if (picture == null) {
            return;
        }
        Picture sized = picture.width() == w ? picture : picture.scaled(w);
        for (int row = 0; row < sized.height(); row++) {
            for (int col = 0; col < w; col++) {
                int dot = sized.dots()[row * w + col];
                if (dot >>> 24 != 0) {
                    c.setPixel(x + col, y + row, dot);
                }
            }
        }
    }

    boolean click(String hit) {
        Runnable job = actions.get(hit);
        if (job != null) {
            job.run();
        }
        return job != null;
    }

    private boolean isOverPreview(double x, double y) {
        return x >= previewX && y >= previewY && x < previewX + kind.width() * 2 && y < previewY + kind.height() * 2;
    }

    boolean drag(double x, double y, double dx, double dy) {
        if (framing == null || !isOverPreview(x, y)) {
            return false;
        }
        frame(framing.moved(dx / 2, dy / 2));
        return true;
    }

    boolean scroll(double x, double y, double notches) {
        if (framing != null && isOverPreview(x, y)) {
            frame(framing.zoomed(notches, (x - previewX) / 2, (y - previewY) / 2));
        } else {
            scrolled -= (int) Math.signum(notches);
        }
        return true;
    }

    private void frame(Framing to) {
        framing = to;
        framed = to.picture();
    }

    /** A file was dropped onto the window, or chosen. It is read here and never leaves this computer: only the small flag is sent. */
    void drop(List<Path> files, Runnable changed) {
        if (files.isEmpty()) {
            return;
        }
        if (!ClientEmblems.isOwnAllowed()) {
            ClientTeamState.say("This server does not allow your own pictures", true);
            return;
        }
        EmblemKind of = kind;
        Util.backgroundExecutor().execute(() -> {
            Picture picture;
            String wrong;
            try {
                picture = PictureFiles.read(files.getFirst());
                wrong = "";
            } catch (IOException e) {
                picture = null;
                wrong = e.getMessage();
            }
            Picture read = picture;
            String problem = wrong;
            Minecraft.getInstance().execute(() -> {
                if (read == null) {
                    ClientTeamState.say(problem, true);
                } else if (open && kind == of) {
                    ClientTeamState.say("", false);
                    draft = null;
                    frame(Framing.of(read, of));
                }
                changed.run();
            });
        });
    }
}
