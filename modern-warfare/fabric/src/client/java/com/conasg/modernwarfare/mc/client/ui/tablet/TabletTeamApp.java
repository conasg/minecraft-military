package com.conasg.modernwarfare.mc.client.ui.tablet;

import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernengineering.mc.client.display.CrtPixelFont;
import com.conasg.modernwarfare.core.emblem.EmblemKind;
import com.conasg.modernwarfare.core.emblem.Picture;
import com.conasg.modernwarfare.core.team.TeamColor;
import com.conasg.modernwarfare.core.team.TeamInvite;
import com.conasg.modernwarfare.core.team.TeamRecord;
import com.conasg.modernwarfare.core.team.TeamRank;
import com.conasg.modernwarfare.mc.client.ClientTeamState;
import com.conasg.modernwarfare.mc.client.emblem.ClientEmblems;
import com.conasg.modernwarfare.mc.client.ui.ConfirmDialog;
import com.conasg.modernwarfare.mc.client.ui.RankPatch;
import com.conasg.modernwarfare.mc.team.TeamActionPayload;
import com.conasg.modernwarfare.mc.team.TeamSyncPayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static com.conasg.modernengineering.mc.client.display.CrtCanvas.*;

/**
 * The team page, hosted directly inside the EUD Tablet so players can
 * create teams, accept invites, and, as the commander, give ranks and change the team's settings.
 */
public final class TabletTeamApp implements TabletApp {

    private static final String FIELD_NAME = "tm:name";
    private static final String FIELD_CALLSIGN = "tm:call";
    private static final String BTN_CREATE = "tm:create";
    private static final String BTN_LEAVE = "tm:leave";
    private static final String BTN_FF = "tm:ff";
    private static final String BTN_TAGS = "tm:tags";
    private static final String BTN_FLAG = "tm:flag";
    private static final String BTN_EMBLEMS = "tm:emblems";
    private static final String BTN_SETTINGS = "tm:settings";
    private static final String BTN_SAVE = "tm:save";
    private static final String PREFIX_COLOR = "tm:col:";
    private static final String PREFIX_ACC = "tm:acc:";
    private static final String PREFIX_DEC = "tm:dec:";
    private static final String PREFIX_UP = "tm:up:";
    private static final String PREFIX_DOWN = "tm:down:";
    private static final String PREFIX_KICK = "tm:kick:";
    private static final String PREFIX_INV = "tm:inv:";

    private String nameInput = "";
    private String callsignInput = "";
    private TeamColor selectedColor = TeamColor.CYAN;
    private int activeField = -1; // 0=name, 1=callsign
    private final Map<String, Runnable> dynamicActions = new HashMap<>();
    private boolean settingsOpen;
    private boolean friendlyFire;
    private boolean nameTags;
    private int scrolled;
    private final EmblemPage emblems = new EmblemPage();

    @Override
    public String id() {
        return "team";
    }

    @Override
    public String label() {
        return "TEAM";
    }

    @Override
    public int accentColor() {
        return CYAN;
    }

    @Override
    public String tabTooltip() {
        return "Team\nCreate teams, invite players & manage ranks";
    }

    @Override
    public void onActivate() {
        settingsOpen = false;
        emblems.close();
        scrolled = 0;
        ClientPlayNetworking.send(new TeamActionPayload(TeamActionPayload.ACTION_REQUEST_SYNC, "", "", "", false));
    }

    @Override
    public void render(CrtCanvas c, int x, int y, int w, int h, Context ctx) {
        dynamicActions.clear();
        TeamRecord team = ctx.team();
        boolean blink = ((int) (ctx.animTime() / 8.0) & 1) == 0;

        int px = x + 8;
        int py = y + 6;
        int pw = w - 16;
        int footerH = 14;

        if (team == null) {
            c.drawText(px, py + 12, "SYNCING TEAM DIRECTORY...", MUTED, 1);
        } else if (team.solo()) {
            renderSolo(c, px, py, pw, h - footerH - 12, blink, ctx);
        } else {
            renderTeam(c, px, py, pw, h - footerH - 12, team, blink, ctx);
        }

        // What the server answered, for a few seconds
        String status = ClientTeamState.statusMessage();
        if (!status.isEmpty()) {
            int fy = y + h - footerH;
            c.fillRect(x + 1, fy, w - 2, footerH - 1, BG_HEADER);
            c.drawHLine(x + 1, fy - 1, w - 2, BORDER_DIM);
            c.drawText(x + 6, fy + 3, CrtPixelFont.truncate(status, w - 12, 1),
                    ClientTeamState.statusError() ? RED : GREEN, 1);
        }
    }

    private void renderSolo(CrtCanvas c, int px, int py, int pw, int availH, boolean blink, Context ctx) {
        settingsOpen = false;

        // New team card
        int cardH = 92;
        c.fillRect(px, py, pw, cardH, BG_PANEL);
        c.drawRect(px, py, pw, cardH, BORDER_DIM);
        c.drawText(px + 8, py + 6, "CREATE NEW TEAM", GREEN, 1);

        int nameW = Math.min(220, pw - 130);
        field(c, FIELD_NAME, 0, "TEAM NAME", nameInput, px + 8, py + 18, nameW, blink);
        field(c, FIELD_CALLSIGN, 1, "CALLSIGN", callsignInput, px + 16 + nameW, py + 18, pw - nameW - 24, blink);
        c.drawText(px + 8, py + 50, "COLOR", MUTED, 1);
        swatches(c, px + 46, py + 47, ctx);

        c.button(BTN_CREATE, px + 8, py + 68, pw - 16, 16, "CREATE",
                GREEN, true, ctx.isHovered(BTN_CREATE), 1);

        // Invites card
        py += cardH + 8;
        int invH = Math.max(48, availH - cardH - 8);
        c.fillRect(px, py, pw, invH, BG_PANEL);
        c.drawRect(px, py, pw, invH, BORDER_DIM);
        c.drawText(px + 8, py + 6, "INCOMING INVITATIONS", CYAN, 1);
        List<TeamInvite> invites = ClientTeamState.invites();
        if (invites.isEmpty()) {
            c.drawText(px + 8, py + 22, "NO PENDING INVITATIONS.", MUTED, 1);
        } else {
            int iy = py + 19;
            for (TeamInvite inv : invites) {
                if (iy + 16 > py + invH) {
                    break;
                }
                c.drawText(px + 8, iy + 3,
                        CrtPixelFont.truncate(inv.teamName() + " (FROM " + inv.inviterName() + ")", pw - 108, 1),
                        WHITE, 1);
                String accId = PREFIX_ACC + inv.teamId();
                String decId = PREFIX_DEC + inv.teamId();
                c.button(accId, px + pw - 96, iy, 44, 14, "ACCEPT", GREEN, true, ctx.isHovered(accId), 1);
                c.button(decId, px + pw - 48, iy, 42, 14, "DECL", RED, false, ctx.isHovered(decId), 1);
                String tid = inv.teamId();
                dynamicActions.put(accId, () -> ClientPlayNetworking.send(
                        new TeamActionPayload(TeamActionPayload.ACTION_ACCEPT, tid, "", "", false)));
                dynamicActions.put(decId, () -> ClientPlayNetworking.send(
                        new TeamActionPayload(TeamActionPayload.ACTION_DECLINE, tid, "", "", false)));
                iy += 17;
            }
        }
    }

    private void field(CrtCanvas c, String id, int number, String title, String text, int x, int y, int w, boolean blink) {
        boolean active = activeField == number;
        c.drawText(x, y, title, active ? GREEN : MUTED, 1);
        c.fillRect(x, y + 9, w, 14, active ? 0xFF13241A : BG_DARK);
        c.drawRect(x, y + 9, w, 14, active ? GREEN : BORDER_DIM);
        c.drawText(x + 4, y + 13, CrtPixelFont.truncate(text + (active && blink ? "_" : ""), w - 8, 1), WHITE, 1);
        c.registerHit(id, x, y + 9, w, 14);
    }

    private void swatches(CrtCanvas c, int x, int y, Context ctx) {
        for (TeamColor col : TeamColor.values()) {
            String cid = PREFIX_COLOR + col.id();
            c.fillRect(x, y, 16, 13, col.argb());
            c.drawRect(x - 1, y - 1, 18, 15, col == selectedColor || ctx.isHovered(cid) ? WHITE : BORDER_DIM);
            c.registerHit(cid, x - 1, y - 1, 18, 15);
            dynamicActions.put(cid, () -> selectedColor = col);
            x += 21;
        }
    }

    private void renderTeam(CrtCanvas c, int px, int py, int pw, int availH, TeamRecord team, boolean blink, Context ctx) {
        Minecraft mc = Minecraft.getInstance();
        UUID selfId = mc.player != null ? mc.player.getUUID() : null;
        boolean commander = team.isCommander(selfId);
        settingsOpen &= commander;
        if (emblems.isOpen() && commander) {
            emblems.render(c, px, py, pw, availH, ctx);
            return;
        }
        emblems.close();

        // Team banner, with the player's own rank
        c.fillRect(px, py, pw, 34, BG_PANEL);
        c.drawRect(px, py, pw, 34, team.color().argb());
        int textX = px + 8;
        TeamRank mine = team.rankOf(selfId);
        if (mine != null) {
            RankPatch.draw(c, px + 6, py + 4, mine, 2);
            textX += RankPatch.WIDTH * 2 + 4;
            c.drawText(textX, py + 20, mine.title().toUpperCase(Locale.ROOT), GREEN_MID, 1);
        }
        int buttons = commander ? 124 : 58;
        int flagX = px + pw - buttons - 42;
        Picture flag = ClientEmblems.picture(EmblemKind.FLAG, ClientEmblems.of(team.id(), EmblemKind.FLAG));
        EmblemPage.draw(c, flag, flagX, py + 5, 36);
        c.drawRect(flagX - 1, py + 4, 38, 26, commander && ctx.isHovered(BTN_FLAG) ? WHITE : BORDER_DIM);
        c.registerHit(BTN_FLAG, flagX - 1, py + 4, 38, 26, commander ? "Change the team's flag" : "The team's flag");
        if (commander) {
            dynamicActions.put(BTN_FLAG, () -> emblems.open(team));
        }
        c.drawText(textX, py + 8, CrtPixelFont.truncate("[" + team.callsign() + "] " + team.name(),
                flagX - 6 - textX, 1), team.color().argb(), 1);
        if (commander) {
            c.button(BTN_SETTINGS, px + pw - 120, py + 9, 62, 16, "SETTINGS", CYAN, settingsOpen, ctx.isHovered(BTN_SETTINGS), 1);
            dynamicActions.put(BTN_SETTINGS, () -> openSettings(team));
        }
        c.button(BTN_LEAVE, px + pw - 54, py + 9, 46, 16, "LEAVE", RED, false, ctx.isHovered(BTN_LEAVE), 1);
        dynamicActions.put(BTN_LEAVE, () -> askToLeave(team, selfId, ctx));

        py += 40;
        int panelH = Math.max(80, availH - 42);
        int leftW = pw * 14 / 25;
        int rightX = px + leftW + 6;
        int rightW = pw - leftW - 6;
        renderRoster(c, px, py, leftW, panelH, team, selfId, ctx);
        if (settingsOpen) {
            renderSettings(c, rightX, py, rightW, panelH, team, blink, ctx);
        } else {
            renderInvites(c, rightX, py, rightW, panelH, team.mayInvite(selfId), ctx);
        }
    }

    private void renderRoster(CrtCanvas c, int x, int y, int w, int h, TeamRecord team, UUID selfId, Context ctx) {
        c.fillRect(x, y, w, h, BG_PANEL);
        c.drawRect(x, y, w, h, BORDER_DIM);
        c.drawText(x + 6, y + 5, "ROSTER (" + team.memberCount() + ")", GREEN, 1);
        List<UUID> members = new ArrayList<>(team.members().keySet());
        members.sort(Comparator.comparing(team::rankOf, Comparator.reverseOrder())
                .thenComparing(team::nameOf, String.CASE_INSENSITIVE_ORDER));
        int rows = (h - 18) / 16;
        scrolled = Math.clamp(scrolled, 0, Math.max(0, members.size() - rows));
        if (members.size() > rows) {
            c.drawRightText(x + w - 6, y + 5, (scrolled + 1) + "-" + Math.min(members.size(), scrolled + rows)
                    + " (SCROLL)", MUTED, 1);
        }
        int ry = y + 17;
        for (UUID id : members.subList(scrolled, Math.min(members.size(), scrolled + rows))) {
            TeamRank rank = team.rankOf(id);
            RankPatch.draw(c, x + 6, ry, rank, 1);
            c.registerHit("tm:patch:" + id, x + 6, ry, RankPatch.WIDTH, RankPatch.HEIGHT, rank.title() + " (" + rank.natoCode() + ")");
            c.drawText(x + 20, ry + 3, rank.abbreviation(), MUTED, 1);
            int right = x + w - 5;
            if (team.mayRemove(selfId, id)) {
                right -= 15;
                c.button(PREFIX_KICK + id, right, ry, 15, 13, "X", RED, false, ctx.isHovered(PREFIX_KICK + id), 1,
                        "Remove from the team");
                dynamicActions.put(PREFIX_KICK + id, () -> askToRemove(team, id, ctx));
                right -= 2;
            }
            if (team.mayRank(selfId, id)) {
                right -= 15;
                TeamRank up = rank.above();
                boolean general = up == TeamRank.GENERAL;
                c.button(PREFIX_UP + id, right, ry, 15, 13, "+", general ? AMBER : CYAN, false, ctx.isHovered(PREFIX_UP + id), 1,
                        general ? "Make General and hand over the team" : "Make " + up.title());
                dynamicActions.put(PREFIX_UP + id, general ? () -> askToHandOver(team, id, ctx)
                        : () -> send(TeamActionPayload.ACTION_SET_RANK, id.toString(), up.name(), "", false));
                right -= 17;
                if (rank != TeamRank.PRIVATE) {
                    c.button(PREFIX_DOWN + id, right, ry, 15, 13, "-", CYAN, false, ctx.isHovered(PREFIX_DOWN + id), 1,
                            "Make " + rank.below().title());
                    dynamicActions.put(PREFIX_DOWN + id, () -> send(TeamActionPayload.ACTION_SET_RANK, id.toString(),
                            rank.below().name(), "", false));
                }
            }
            c.drawText(x + 42, ry + 3, CrtPixelFont.truncate(team.nameOf(id), right - x - 45, 1),
                    id.equals(selfId) ? GREEN : WHITE, 1);
            ry += 16;
        }
    }

    private void askToLeave(TeamRecord team, UUID selfId, Context ctx) {
        String next = team.isCommander(selfId) ? team.nextGeneral().map(team::nameOf).orElse("") : "";
        String text = team.memberCount() == 1 ? "You are the only member. The team will be deleted."
                : (next.isEmpty() ? "" : next + " will become the General.\n") + "You will need an invitation to come back.";
        ctx.ask().accept(new ConfirmDialog("Leave " + team.name() + "?", text, "LEAVE", RED,
                () -> send(TeamActionPayload.ACTION_LEAVE, "", "", "", false)));
    }

    private void askToRemove(TeamRecord team, UUID id, Context ctx) {
        ctx.ask().accept(new ConfirmDialog("Remove " + team.nameOf(id) + "?",
                team.nameOf(id) + " will need an invitation to come back.", "REMOVE", RED,
                () -> send(TeamActionPayload.ACTION_KICK, id.toString(), "", "", false)));
    }

    private void askToHandOver(TeamRecord team, UUID id, Context ctx) {
        String name = team.nameOf(id);
        ctx.ask().accept(new ConfirmDialog("Hand over the team?",
                name + " will become the General and run the team. You will become a Captain.\nOnly " + name + " can undo this.",
                "HAND OVER", AMBER,
                () -> send(TeamActionPayload.ACTION_SET_RANK, id.toString(), TeamRank.GENERAL.name(), "", false)));
    }

    private void openSettings(TeamRecord team) {
        settingsOpen = !settingsOpen;
        nameInput = settingsOpen ? team.name() : "";
        callsignInput = settingsOpen ? team.callsign() : "";
        selectedColor = team.color();
        friendlyFire = team.friendlyFire();
        nameTags = team.nameTags();
    }

    private void renderSettings(CrtCanvas c, int x, int y, int w, int h, TeamRecord team, boolean blink, Context ctx) {
        c.fillRect(x, y, w, h, BG_PANEL);
        c.drawRect(x, y, w, h, BORDER_DIM);
        c.drawText(x + 6, y + 5, "SETTINGS", CYAN, 1);
        field(c, FIELD_NAME, 0, "TEAM NAME", nameInput, x + 6, y + 18, w - 12, blink);
        field(c, FIELD_CALLSIGN, 1, "CALLSIGN", callsignInput, x + 6, y + 46, 60, blink);
        c.drawText(x + 6, y + 75, "COLOR", MUTED, 1);
        swatches(c, x + 7, y + 85, ctx);
        c.button(BTN_FF, x + 6, y + 106, w - 12, 15, "FRIENDLY FIRE: " + (friendlyFire ? "ON" : "OFF"),
                AMBER, friendlyFire, ctx.isHovered(BTN_FF), 1,
                "Whether shots and blows hurt teammates\nExplosions always do");
        dynamicActions.put(BTN_FF, () -> friendlyFire = !friendlyFire);
        c.button(BTN_TAGS, x + 6, y + 126, w - 12, 15, "NAME TAGS: " + (nameTags ? "ON" : "OFF"),
                CYAN, nameTags, ctx.isHovered(BTN_TAGS), 1,
                "Whether teammates see each other's names\nOther teams never do");
        dynamicActions.put(BTN_TAGS, () -> nameTags = !nameTags);
        c.button(BTN_SAVE, x + 6, y + 147, w - 12, 16, "SAVE", GREEN, true, ctx.isHovered(BTN_SAVE), 1);
        dynamicActions.put(BTN_SAVE, this::submit);
        c.button(BTN_EMBLEMS, x + 6, y + 176, w - 12, 16, "FLAG & SYMBOL", CYAN, false, ctx.isHovered(BTN_EMBLEMS), 1);
        dynamicActions.put(BTN_EMBLEMS, () -> emblems.open(team));
    }

    private void renderInvites(CrtCanvas c, int x, int y, int w, int h, boolean mayInvite, Context ctx) {
        c.fillRect(x, y, w, h, BG_PANEL);
        c.drawRect(x, y, w, h, BORDER_DIM);
        c.drawText(x + 6, y + 5, "INVITE ONLINE", CYAN, 1);
        if (!mayInvite) {
            c.drawText(x + 6, y + 20, "OFFICERS ONLY", MUTED, 1);
            return;
        }
        List<TeamSyncPayload.Candidate> cands = ClientTeamState.candidates();
        if (cands.isEmpty()) {
            c.drawText(x + 6, y + 20, "(NONE ONLINE)", MUTED, 1);
        }
        int iy = y + 17;
        for (TeamSyncPayload.Candidate cand : cands) {
            if (iy + 15 > y + h) {
                break;
            }
            c.drawText(x + 6, iy + 3, CrtPixelFont.truncate(cand.name(), w - 50, 1), WHITE, 1);
            String iid = PREFIX_INV + cand.uuid();
            c.button(iid, x + w - 40, iy, 34, 13, "INV", GREEN, false, ctx.isHovered(iid), 1);
            dynamicActions.put(iid, () -> send(TeamActionPayload.ACTION_INVITE, cand.uuid().toString(), "", "", false));
            iy += 16;
        }
    }

    private static void send(int action, String a, String b, String c, boolean flag) {
        ClientPlayNetworking.send(new TeamActionPayload(action, a, b, c, flag));
    }

    @Override
    public boolean onMouseScrolled(double exactCanvasX, double exactCanvasY, double scrollY, Context ctx) {
        if (emblems.isOpen()) {
            return emblems.scroll(exactCanvasX, exactCanvasY, scrollY);
        }
        scrolled -= (int) Math.signum(scrollY);
        return true;
    }

    @Override
    public boolean onMouseDragged(double exactCanvasX, double exactCanvasY, double dCanvasX, double dCanvasY, Context ctx) {
        return emblems.isOpen() && emblems.drag(exactCanvasX, exactCanvasY, dCanvasX, dCanvasY);
    }

    @Override
    public void onFilesDropped(List<Path> files, Runnable changed) {
        if (emblems.isOpen()) {
            emblems.drop(files, changed);
        }
    }

    @Override
    public boolean handleHit(String hitId, double exactCanvasX, double exactCanvasY, Context ctx) {
        activeField = -1;
        if (emblems.isOpen()) {
            return emblems.click(hitId);
        }
        if (FIELD_NAME.equals(hitId)) {
            activeField = 0;
            return true;
        }
        if (FIELD_CALLSIGN.equals(hitId)) {
            activeField = 1;
            return true;
        }
        if (BTN_CREATE.equals(hitId)) {
            submit();
            return true;
        }
        Runnable act = dynamicActions.get(hitId);
        if (act != null) {
            act.run();
            return true;
        }
        return false;
    }

    @Override
    public boolean onBodyClick(double exactCanvasX, double exactCanvasY, int button, Context ctx) {
        activeField = -1;
        return false;
    }

    /** Makes the team, or changes it if the settings are open. */
    private void submit() {
        if (nameInput.isBlank()) {
            return;
        }
        if (settingsOpen) {
            ClientPlayNetworking.send(new TeamActionPayload(TeamActionPayload.ACTION_UPDATE_SETTINGS,
                    nameInput.trim(), callsignInput.trim(), selectedColor.id(), friendlyFire, nameTags));
        } else {
            send(TeamActionPayload.ACTION_CREATE, nameInput.trim(), callsignInput.trim(), selectedColor.id(), false);
        }
        activeField = -1;
    }

    @Override
    public boolean charTyped(CharacterEvent event, Context ctx) {
        if (activeField < 0) {
            return false;
        }
        char ch = (char) event.codepoint();
        if (ch < 32 || ch == 127) {
            return false;
        }
        if (activeField == 0 && nameInput.length() < TeamRecord.MAX_NAME_LEN) {
            nameInput += ch;
            return true;
        }
        if (activeField == 1 && callsignInput.length() < TeamRecord.MAX_CALLSIGN_LEN
                && (Character.isLetterOrDigit(ch) || ch == '-')) {
            callsignInput += Character.toUpperCase(ch);
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event, Context ctx) {
        if (activeField < 0) {
            return false;
        }
        int key = event.key();
        if (key == InputConstants.KEY_ESCAPE) {
            activeField = -1;
            return true;
        }
        if (key == InputConstants.KEY_BACKSPACE) {
            if (activeField == 0 && !nameInput.isEmpty()) {
                nameInput = nameInput.substring(0, nameInput.length() - 1);
            } else if (activeField == 1 && !callsignInput.isEmpty()) {
                callsignInput = callsignInput.substring(0, callsignInput.length() - 1);
            }
            return true;
        }
        if (key == InputConstants.KEY_TAB) {
            activeField = (activeField == 0) ? 1 : 0;
            return true;
        }
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            submit();
            return true;
        }
        return true;
    }

    @Override
    public boolean isCapturingTextInput() {
        return activeField >= 0;
    }
}
