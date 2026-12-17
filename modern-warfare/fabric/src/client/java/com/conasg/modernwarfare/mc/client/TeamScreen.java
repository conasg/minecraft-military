package com.conasg.modernwarfare.mc.client;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.mc.client.display.CrtGuiPrimitives;
import com.conasg.modernwarfare.core.team.TeamColor;
import com.conasg.modernwarfare.core.team.TeamInvite;
import com.conasg.modernwarfare.core.team.TeamRecord;
import com.conasg.modernwarfare.core.team.TeamRole;
import com.conasg.modernwarfare.mc.team.TeamActionPayload;
import com.conasg.modernwarfare.mc.team.TeamSyncPayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Military phosphor-CRT team management terminal (create/join/invite/ranks/settings).
 */
public class TeamScreen extends Screen {

    private static final int W = 320;
    private static final int H = 240;

    private String nameInput = "";
    private String callsignInput = "";
    private TeamColor selectedColor = TeamColor.CYAN;
    private int activeField = -1; // 0=name, 1=callsign

    private final List<ClickArea> clicks = new ArrayList<>();

    private record ClickArea(int x, int y, int w, int h, Runnable action) {
    }

    public TeamScreen() {
        super(Component.literal("TASK FORCE COMMAND"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        ClientPlayNetworking.send(new TeamActionPayload(TeamActionPayload.ACTION_REQUEST_SYNC, "", "", "", false));
    }

    private int left() {
        return (width - W) / 2;
    }

    private int top() {
        return (height - H) / 2;
    }

    private void addClick(int x, int y, int w, int h, Runnable action) {
        clicks.add(new ClickArea(x, y, w, h, action));
    }

    private boolean isScrambled() {
        return minecraft != null && DimensionInterference.isScrambled(minecraft.level);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        boolean scrambled = isScrambled();
        CrtGuiPrimitives.syncTextInput(this, !scrambled && activeField >= 0);
        clicks.clear();
        g.fill(0, 0, width, height, 0xAA040806);

        int l = left();
        int t = top();
        boolean blink = ((System.currentTimeMillis() / 450L) & 1L) == 0L;

        CrtGuiPrimitives.drawTabletFrame(g, l, t, W, H);
        CrtGuiPrimitives.drawHeader(g, font, l, t, W, "TASK FORCE // TEAM COMMAND", mouseX, mouseY);
        addClick(l + W - 46, t + 4, 40, 15, this::onClose);
        if (scrambled) {
            CrtGuiPrimitives.drawScrambledOverlay(g, font, l + 2, t + 25, W - 4, H - 27,
                    DimensionInterference.SHORT_TAG, DimensionInterference.detailWarning(minecraft.level));
            return;
        }

        TeamRecord team = ClientTeamState.team();
        if (team == null) {
            g.text(font, "SYNCING TEAM DIRECTORY...", l + 12, t + 36, CrtGuiPrimitives.DIM, false);
            return;
        }

        if (team.solo()) {
            renderSoloMode(g, l, t, mouseX, mouseY, blink);
        } else {
            renderTeamMode(g, l, t, team, mouseX, mouseY);
        }

        // Status footer bar
        String status = ClientTeamState.statusMessage();
        g.fill(l + 1, t + H - 18, l + W - 1, t + H - 1, CrtGuiPrimitives.HEADER);
        g.fill(l + 1, t + H - 19, l + W - 1, t + H - 18, CrtGuiPrimitives.BORDER_DIM);
        if (!status.isEmpty()) {
            int col = ClientTeamState.statusError() ? CrtGuiPrimitives.RED : CrtGuiPrimitives.GREEN;
            g.text(font, status, l + 8, t + H - 13, col, false);
        } else {
            g.text(font, "TIP: /mw team <create|invite|accept|leave>", l + 8, t + H - 13, CrtGuiPrimitives.MUTED, false);
        }
    }

    private void renderSoloMode(GuiGraphicsExtractor g, int l, int t, int mouseX, int mouseY, boolean blink) {
        int px = l + 10;
        int py = t + 32;
        int pw = W - 20;

        g.text(font, "STATUS: SOLO OPERATIONS (AUTO-TEAM ACTIVE)", px, py, CrtGuiPrimitives.AMBER, false);
        py += 14;

        // Create team panel
        g.fill(px, py, px + pw, py + 92, CrtGuiPrimitives.PANEL_BG);
        CrtGuiPrimitives.drawBorder(g, px, py, pw, 92, CrtGuiPrimitives.BORDER_DIM);
        g.text(font, "FORM NEW TASK FORCE", px + 8, py + 6, CrtGuiPrimitives.GREEN, false);

        g.text(font, "TEAM NAME", px + 8, py + 20, activeField == 0 ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.DIM, false);
        CrtGuiPrimitives.drawField(g, font, px + 8, py + 30, 172, 16, nameInput, activeField == 0, blink, false);
        addClick(px + 8, py + 30, 172, 16, () -> activeField = 0);

        g.text(font, "CALLSIGN", px + 188, py + 20, activeField == 1 ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.DIM, false);
        CrtGuiPrimitives.drawField(g, font, px + 188, py + 30, 104, 16, callsignInput, activeField == 1, blink, false);
        addClick(px + 188, py + 30, 104, 16, () -> activeField = 1);

        // Color swatches
        g.text(font, "COLOR", px + 8, py + 54, CrtGuiPrimitives.DIM, false);
        int cx = px + 46;
        for (TeamColor c : TeamColor.values()) {
            boolean sel = c == selectedColor;
            g.fill(cx, py + 52, cx + 14, py + 64, c.argb());
            CrtGuiPrimitives.drawBorder(g, cx - 1, py + 51, 16, 14, sel ? CrtGuiPrimitives.WHITE : CrtGuiPrimitives.BORDER_DIM);
            TeamColor pick = c;
            addClick(cx - 1, py + 51, 16, 14, () -> selectedColor = pick);
            cx += 18;
        }

        CrtGuiPrimitives.drawButton(g, font, px + 8, py + 70, pw - 16, 16, "CREATE TEAM",
                mouseX, mouseY, 0xFF123020, CrtGuiPrimitives.GREEN, CrtGuiPrimitives.GREEN);
        addClick(px + 8, py + 70, pw - 16, 16, this::submitCreate);

        // Incoming invites
        py += 100;
        renderInvitesPanel(g, px, py, pw, H - (py - t) - 24, mouseX, mouseY);
    }

    private void renderTeamMode(GuiGraphicsExtractor g, int l, int t, TeamRecord team, int mouseX, int mouseY) {
        int px = l + 10;
        int py = t + 30;
        int pw = W - 20;
        UUID selfId = minecraft != null && minecraft.player != null ? minecraft.player.getUUID() : null;
        TeamRole myRole = team.roleOf(selfId);

        // Team banner
        g.fill(px, py, px + pw, py + 26, CrtGuiPrimitives.PANEL_BG);
        CrtGuiPrimitives.drawBorder(g, px, py, pw, 26, team.color().argb());
        g.text(font, "[" + team.callsign() + "] " + team.name(), px + 8, py + 5, team.color().argb(), false);
        g.text(font, "MEMBERS: " + team.memberCount() + "  |  FF: " + (team.friendlyFire() ? "ON" : "OFF"),
                px + 8, py + 15, CrtGuiPrimitives.DIM, false);

        if (myRole != null && myRole.canManageSettings()) {
            CrtGuiPrimitives.drawButton(g, font, px + pw - 118, py + 5, 52, 16,
                    "FF:" + (team.friendlyFire() ? "ON" : "OFF"),
                    mouseX, mouseY, 0xFF14241C, CrtGuiPrimitives.BORDER_DIM, CrtGuiPrimitives.AMBER);
            addClick(px + pw - 118, py + 5, 52, 16, () ->
                    ClientPlayNetworking.send(new TeamActionPayload(
                            TeamActionPayload.ACTION_UPDATE_SETTINGS,
                            team.name(), team.callsign(), team.color().id(), !team.friendlyFire())));
        }

        CrtGuiPrimitives.drawButton(g, font, px + pw - 62, py + 5, 56, 16, "LEAVE",
                mouseX, mouseY, 0xFF2A1414, CrtGuiPrimitives.RED, CrtGuiPrimitives.RED);
        addClick(px + pw - 62, py + 5, 56, 16, () ->
                ClientPlayNetworking.send(new TeamActionPayload(TeamActionPayload.ACTION_LEAVE, "", "", "", false)));

        py += 32;
        int leftW = 166;
        int rightX = px + leftW + 6;
        int rightW = pw - leftW - 6;
        int panelH = H - (py - t) - 24;

        // Left: Roster
        g.fill(px, py, px + leftW, py + panelH, CrtGuiPrimitives.PANEL_BG);
        CrtGuiPrimitives.drawBorder(g, px, py, leftW, panelH, CrtGuiPrimitives.BORDER_DIM);
        g.text(font, "ROSTER", px + 6, py + 5, CrtGuiPrimitives.GREEN, false);
        int ry = py + 18;
        int maxRows = (panelH - 22) / 16;
        int shown = 0;
        for (Map.Entry<UUID, TeamRole> entry : team.members().entrySet()) {
            if (shown++ >= maxRows) {
                break;
            }
            UUID mid = entry.getKey();
            TeamRole role = entry.getValue();
            String badge = role == TeamRole.LEADER ? "LDR" : role == TeamRole.OFFICER ? "OFC" : "MBR";
            int badgeCol = role == TeamRole.LEADER ? CrtGuiPrimitives.AMBER
                    : role == TeamRole.OFFICER ? CrtGuiPrimitives.CYAN : CrtGuiPrimitives.DIM;
            g.text(font, badge, px + 6, ry + 3, badgeCol, false);
            String mName = team.nameOf(mid);
            if (mName.length() > 11) {
                mName = mName.substring(0, 11);
            }
            g.text(font, mName, px + 28, ry + 3, CrtGuiPrimitives.WHITE, false);

            if (myRole != null && !mid.equals(selfId)) {
                if (myRole.canChangeRoles()) {
                    TeamRole next = role == TeamRole.MEMBER ? TeamRole.OFFICER : TeamRole.MEMBER;
                    String lbl = role == TeamRole.MEMBER ? "+" : "-";
                    CrtGuiPrimitives.drawButton(g, font, px + leftW - 44, ry, 18, 13, lbl,
                            mouseX, mouseY, 0xFF12241C, CrtGuiPrimitives.BORDER_DIM, CrtGuiPrimitives.CYAN);
                    addClick(px + leftW - 44, ry, 18, 13, () ->
                            ClientPlayNetworking.send(new TeamActionPayload(
                                    TeamActionPayload.ACTION_SET_ROLE, mid.toString(), next.name(), "", false)));
                }
                if (myRole.canKick(role)) {
                    CrtGuiPrimitives.drawButton(g, font, px + leftW - 23, ry, 18, 13, "X",
                            mouseX, mouseY, 0xFF281212, CrtGuiPrimitives.RED, CrtGuiPrimitives.RED);
                    addClick(px + leftW - 23, ry, 18, 13, () ->
                            ClientPlayNetworking.send(new TeamActionPayload(
                                    TeamActionPayload.ACTION_KICK, mid.toString(), "", "", false)));
                }
            }
            ry += 16;
        }

        // Right: Online invite candidates
        g.fill(rightX, py, rightX + rightW, py + panelH, CrtGuiPrimitives.PANEL_BG);
        CrtGuiPrimitives.drawBorder(g, rightX, py, rightW, panelH, CrtGuiPrimitives.BORDER_DIM);
        g.text(font, "INVITE ONLINE", rightX + 6, py + 5, CrtGuiPrimitives.CYAN, false);
        List<TeamSyncPayload.Candidate> cands = ClientTeamState.candidates();
        if (cands.isEmpty()) {
            g.text(font, "(none online)", rightX + 6, py + 22, CrtGuiPrimitives.MUTED, false);
        } else {
            int iy = py + 18;
            int iShown = 0;
            boolean canInvite = myRole != null && myRole.canInvite();
            for (TeamSyncPayload.Candidate c : cands) {
                if (iShown++ >= maxRows) {
                    break;
                }
                String cname = c.name().length() > 10 ? c.name().substring(0, 10) : c.name();
                g.text(font, cname, rightX + 6, iy + 3, CrtGuiPrimitives.WHITE, false);
                if (canInvite) {
                    CrtGuiPrimitives.drawButton(g, font, rightX + rightW - 42, iy, 36, 13, "INV",
                            mouseX, mouseY, 0xFF122C20, CrtGuiPrimitives.GREEN, CrtGuiPrimitives.GREEN);
                    UUID targetId = c.uuid();
                    addClick(rightX + rightW - 42, iy, 36, 13, () ->
                            ClientPlayNetworking.send(new TeamActionPayload(
                                    TeamActionPayload.ACTION_INVITE, targetId.toString(), "", "", false)));
                }
                iy += 16;
            }
        }
    }

    private void renderInvitesPanel(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        g.fill(x, y, x + w, y + h, CrtGuiPrimitives.PANEL_BG);
        CrtGuiPrimitives.drawBorder(g, x, y, w, h, CrtGuiPrimitives.BORDER_DIM);
        g.text(font, "INCOMING INVITATIONS", x + 8, y + 6, CrtGuiPrimitives.CYAN, false);

        List<TeamInvite> invites = ClientTeamState.invites();
        if (invites.isEmpty()) {
            g.text(font, "No pending team invitations.", x + 8, y + 24, CrtGuiPrimitives.MUTED, false);
            return;
        }
        int ry = y + 20;
        for (TeamInvite inv : invites) {
            if (ry + 16 > y + h - 4) {
                break;
            }
            g.text(font, "[" + inv.teamCallsign() + "] " + inv.teamName() + " (by " + inv.inviterName() + ")",
                    x + 8, ry + 3, CrtGuiPrimitives.WHITE, false);
            CrtGuiPrimitives.drawButton(g, font, x + w - 98, ry, 44, 14, "JOIN",
                    mouseX, mouseY, 0xFF123020, CrtGuiPrimitives.GREEN, CrtGuiPrimitives.GREEN);
            addClick(x + w - 98, ry, 44, 14, () ->
                    ClientPlayNetworking.send(new TeamActionPayload(
                            TeamActionPayload.ACTION_ACCEPT, inv.teamId(), "", "", false)));
            CrtGuiPrimitives.drawButton(g, font, x + w - 50, ry, 42, 14, "NO",
                    mouseX, mouseY, 0xFF2A1414, CrtGuiPrimitives.RED, CrtGuiPrimitives.RED);
            addClick(x + w - 50, ry, 42, 14, () ->
                    ClientPlayNetworking.send(new TeamActionPayload(
                            TeamActionPayload.ACTION_DECLINE, inv.teamId(), "", "", false)));
            ry += 18;
        }
    }

    private void submitCreate() {
        if (nameInput.isBlank()) {
            return;
        }
        ClientPlayNetworking.send(new TeamActionPayload(
                TeamActionPayload.ACTION_CREATE, nameInput.trim(), callsignInput.trim(), selectedColor.id(), false));
        activeField = -1;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return super.mouseClicked(event, doubled);
        }
        int mx = (int) event.x();
        int my = (int) event.y();
        activeField = -1;
        for (int i = clicks.size() - 1; i >= 0; i--) {
            ClickArea area = clicks.get(i);
            if (CrtGuiPrimitives.inRect(mx, my, area.x, area.y, area.w, area.h)) {
                area.action.run();
                return true;
            }
        }
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (isScrambled() || activeField < 0) {
            return super.charTyped(event);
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
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (key == InputConstants.KEY_TAB) {
            activeField = activeField == 0 ? 1 : 0;
            return true;
        }
        if (activeField >= 0) {
            if (key == InputConstants.KEY_BACKSPACE) {
                if (activeField == 0 && !nameInput.isEmpty()) {
                    nameInput = nameInput.substring(0, nameInput.length() - 1);
                } else if (activeField == 1 && !callsignInput.isEmpty()) {
                    callsignInput = callsignInput.substring(0, callsignInput.length() - 1);
                }
                return true;
            }
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                submitCreate();
                return true;
            }
            return true;
        }
        if (minecraft != null && minecraft.options.keyInventory.matches(event)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }
}
