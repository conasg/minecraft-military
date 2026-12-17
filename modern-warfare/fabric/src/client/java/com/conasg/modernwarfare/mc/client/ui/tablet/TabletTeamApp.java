package com.conasg.modernwarfare.mc.client.ui.tablet;

import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernengineering.mc.client.display.CrtPixelFont;
import com.conasg.modernwarfare.core.team.TeamColor;
import com.conasg.modernwarfare.core.team.TeamInvite;
import com.conasg.modernwarfare.core.team.TeamRecord;
import com.conasg.modernwarfare.core.team.TeamRole;
import com.conasg.modernwarfare.mc.client.ClientTeamState;
import com.conasg.modernwarfare.mc.team.TeamActionPayload;
import com.conasg.modernwarfare.mc.team.TeamSyncPayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.conasg.modernengineering.mc.client.display.CrtCanvas.*;

/**
 * Embedded Task Force / Team Command app hosted directly inside the EUD Tablet so players can
 * create teams, accept invites, manage roles, and toggle friendly fire without leaving the EUD.
 */
public final class TabletTeamApp implements TabletApp {

    private static final String FIELD_NAME = "tm:name";
    private static final String FIELD_CALLSIGN = "tm:call";
    private static final String BTN_CREATE = "tm:create";
    private static final String BTN_LEAVE = "tm:leave";
    private static final String BTN_FF = "tm:ff";
    private static final String PREFIX_COLOR = "tm:col:";
    private static final String PREFIX_ACC = "tm:acc:";
    private static final String PREFIX_DEC = "tm:dec:";
    private static final String PREFIX_ROLE = "tm:role:";
    private static final String PREFIX_KICK = "tm:kick:";
    private static final String PREFIX_INV = "tm:inv:";

    private String nameInput = "";
    private String callsignInput = "";
    private TeamColor selectedColor = TeamColor.CYAN;
    private int activeField = -1; // 0=name, 1=callsign
    private final Map<String, Runnable> dynamicActions = new HashMap<>();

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
        return "Task Force & Team Command\nCreate teams, invite players & manage ranks";
    }

    @Override
    public void onActivate() {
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
            renderTeam(c, px, py, pw, h - footerH - 12, team, ctx);
        }

        // Status footer
        int fy = y + h - footerH;
        c.fillRect(x + 1, fy, w - 2, footerH - 1, BG_HEADER);
        c.drawHLine(x + 1, fy - 1, w - 2, BORDER_DIM);
        String status = ClientTeamState.statusMessage();
        if (!status.isEmpty()) {
            c.drawText(x + 6, fy + 3, CrtPixelFont.truncate(status, w - 12, 1),
                    ClientTeamState.statusError() ? RED : GREEN, 1);
        } else {
            c.drawText(x + 6, fy + 3, "TIP: /mw team <create|invite|accept|leave>", MUTED, 1);
        }
    }

    private void renderSolo(CrtCanvas c, int px, int py, int pw, int availH, boolean blink, Context ctx) {
        c.drawText(px, py, "STATUS: SOLO OPERATIONS (AUTO-TEAM ACTIVE)", AMBER, 1);
        py += 12;

        // Form new task force card
        int cardH = 92;
        c.fillRect(px, py, pw, cardH, BG_PANEL);
        c.drawRect(px, py, pw, cardH, BORDER_DIM);
        c.drawText(px + 8, py + 6, "FORM NEW TASK FORCE", GREEN, 1);

        int nameW = Math.min(220, pw - 130);
        c.drawText(px + 8, py + 18, "TEAM NAME", activeField == 0 ? GREEN : MUTED, 1);
        c.fillRect(px + 8, py + 27, nameW, 14, activeField == 0 ? 0xFF13241A : BG_DARK);
        c.drawRect(px + 8, py + 27, nameW, 14, activeField == 0 ? GREEN : BORDER_DIM);
        c.drawText(px + 12, py + 31,
                CrtPixelFont.truncate(nameInput + (activeField == 0 && blink ? "_" : ""), nameW - 8, 1), WHITE, 1);
        c.registerHit(FIELD_NAME, px + 8, py + 27, nameW, 14);

        int callX = px + 16 + nameW;
        int callW = pw - (callX - px) - 8;
        c.drawText(callX, py + 18, "CALLSIGN", activeField == 1 ? GREEN : MUTED, 1);
        c.fillRect(callX, py + 27, callW, 14, activeField == 1 ? 0xFF13241A : BG_DARK);
        c.drawRect(callX, py + 27, callW, 14, activeField == 1 ? GREEN : BORDER_DIM);
        c.drawText(callX + 4, py + 31,
                CrtPixelFont.truncate(callsignInput + (activeField == 1 && blink ? "_" : ""), callW - 8, 1), WHITE, 1);
        c.registerHit(FIELD_CALLSIGN, callX, py + 27, callW, 14);

        // Color swatches
        c.drawText(px + 8, py + 50, "COLOR", MUTED, 1);
        int cx = px + 46;
        for (TeamColor col : TeamColor.values()) {
            String cid = PREFIX_COLOR + col.id();
            boolean sel = col == selectedColor;
            boolean hov = ctx.isHovered(cid);
            c.fillRect(cx, py + 47, 16, 13, col.argb());
            c.drawRect(cx - 1, py + 46, 18, 15, (sel || hov) ? WHITE : BORDER_DIM);
            c.registerHit(cid, cx - 1, py + 46, 18, 15);
            dynamicActions.put(cid, () -> selectedColor = col);
            cx += 21;
        }

        c.button(BTN_CREATE, px + 8, py + 68, pw - 16, 16, "CREATE TASK FORCE",
                GREEN, true, ctx.isHovered(BTN_CREATE), 1);

        // Invites card
        py += cardH + 8;
        int invH = Math.max(48, availH - cardH - 20);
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

    private void renderTeam(CrtCanvas c, int px, int py, int pw, int availH, TeamRecord team, Context ctx) {
        Minecraft mc = Minecraft.getInstance();
        UUID selfId = mc.player != null ? mc.player.getUUID() : null;
        TeamRole myRole = team.roleOf(selfId);

        // Team banner
        c.fillRect(px, py, pw, 26, BG_PANEL);
        c.drawRect(px, py, pw, 26, team.color().argb());
        c.drawText(px + 8, py + 5, "[" + team.callsign() + "] " + team.name(), team.color().argb(), 1);
        c.drawText(px + 8, py + 15,
                "MEMBERS: " + team.memberCount() + "  |  FRIENDLY FIRE: " + (team.friendlyFire() ? "ON" : "OFF"),
                GREEN_MID, 1);

        if (myRole != null && myRole.canManageSettings()) {
            c.button(BTN_FF, px + pw - 112, py + 5, 52, 16,
                    "FF:" + (team.friendlyFire() ? "ON" : "OFF"), AMBER, team.friendlyFire(), ctx.isHovered(BTN_FF), 1);
            dynamicActions.put(BTN_FF, () -> ClientPlayNetworking.send(new TeamActionPayload(
                    TeamActionPayload.ACTION_UPDATE_SETTINGS,
                    team.name(), team.callsign(), team.color().id(), !team.friendlyFire())));
        }
        c.button(BTN_LEAVE, px + pw - 56, py + 5, 48, 16, "LEAVE", RED, false, ctx.isHovered(BTN_LEAVE), 1);

        py += 32;
        int panelH = Math.max(80, availH - 34);
        int leftW = (pw - 6) / 2 + 16;
        int rightX = px + leftW + 6;
        int rightW = pw - leftW - 6;

        // Left: Roster
        c.fillRect(px, py, leftW, panelH, BG_PANEL);
        c.drawRect(px, py, leftW, panelH, BORDER_DIM);
        c.drawText(px + 6, py + 5, "ROSTER", GREEN, 1);
        int ry = py + 17;
        for (Map.Entry<UUID, TeamRole> entry : team.members().entrySet()) {
            if (ry + 15 > py + panelH) {
                break;
            }
            UUID mid = entry.getKey();
            TeamRole role = entry.getValue();
            String badge = role == TeamRole.LEADER ? "LDR" : role == TeamRole.OFFICER ? "OFC" : "MBR";
            int bCol = role == TeamRole.LEADER ? AMBER : role == TeamRole.OFFICER ? CYAN : MUTED;
            c.drawText(px + 6, ry + 3, badge, bCol, 1);
            c.drawText(px + 30, ry + 3, CrtPixelFont.truncate(team.nameOf(mid), leftW - 82, 1), WHITE, 1);

            if (myRole != null && !mid.equals(selfId)) {
                if (myRole.canChangeRoles()) {
                    TeamRole next = role == TeamRole.MEMBER ? TeamRole.OFFICER : TeamRole.MEMBER;
                    String rid = PREFIX_ROLE + mid;
                    c.button(rid, px + leftW - 44, ry, 18, 13, role == TeamRole.MEMBER ? "+" : "-",
                            CYAN, false, ctx.isHovered(rid), 1);
                    dynamicActions.put(rid, () -> ClientPlayNetworking.send(new TeamActionPayload(
                            TeamActionPayload.ACTION_SET_ROLE, mid.toString(), next.name(), "", false)));
                }
                if (myRole.canKick(role)) {
                    String kid = PREFIX_KICK + mid;
                    c.button(kid, px + leftW - 23, ry, 18, 13, "X", RED, false, ctx.isHovered(kid), 1);
                    dynamicActions.put(kid, () -> ClientPlayNetworking.send(new TeamActionPayload(
                            TeamActionPayload.ACTION_KICK, mid.toString(), "", "", false)));
                }
            }
            ry += 16;
        }

        // Right: Online invite candidates
        c.fillRect(rightX, py, rightW, panelH, BG_PANEL);
        c.drawRect(rightX, py, rightW, panelH, BORDER_DIM);
        c.drawText(rightX + 6, py + 5, "INVITE ONLINE", CYAN, 1);
        List<TeamSyncPayload.Candidate> cands = ClientTeamState.candidates();
        if (cands.isEmpty()) {
            c.drawText(rightX + 6, py + 20, "(NONE ONLINE)", MUTED, 1);
        } else {
            int iy = py + 17;
            boolean canInvite = myRole != null && myRole.canInvite();
            for (TeamSyncPayload.Candidate cand : cands) {
                if (iy + 15 > py + panelH) {
                    break;
                }
                c.drawText(rightX + 6, iy + 3, CrtPixelFont.truncate(cand.name(), rightW - 50, 1), WHITE, 1);
                if (canInvite) {
                    String iid = PREFIX_INV + cand.uuid();
                    c.button(iid, rightX + rightW - 40, iy, 34, 13, "INV", GREEN, false, ctx.isHovered(iid), 1);
                    UUID tid = cand.uuid();
                    dynamicActions.put(iid, () -> ClientPlayNetworking.send(new TeamActionPayload(
                            TeamActionPayload.ACTION_INVITE, tid.toString(), "", "", false)));
                }
                iy += 16;
            }
        }
    }

    @Override
    public boolean handleHit(String hitId, double exactCanvasX, double exactCanvasY, Context ctx) {
        activeField = -1;
        if (FIELD_NAME.equals(hitId)) {
            activeField = 0;
            return true;
        }
        if (FIELD_CALLSIGN.equals(hitId)) {
            activeField = 1;
            return true;
        }
        if (BTN_CREATE.equals(hitId)) {
            submitCreate();
            return true;
        }
        if (BTN_LEAVE.equals(hitId)) {
            ClientPlayNetworking.send(new TeamActionPayload(TeamActionPayload.ACTION_LEAVE, "", "", "", false));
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

    private void submitCreate() {
        if (nameInput.trim().isEmpty()) {
            return;
        }
        ClientPlayNetworking.send(new TeamActionPayload(
                TeamActionPayload.ACTION_CREATE, nameInput.trim(), callsignInput.trim(), selectedColor.id(), false));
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
            submitCreate();
            return true;
        }
        return true;
    }

    @Override
    public boolean isCapturingTextInput() {
        return activeField >= 0;
    }
}
