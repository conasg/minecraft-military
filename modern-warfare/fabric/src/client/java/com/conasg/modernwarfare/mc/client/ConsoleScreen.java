package com.conasg.modernwarfare.mc.client;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.mc.client.display.CrtGuiPrimitives;
import com.conasg.modernwarfare.mc.ConsoleBlockEntity;
import com.conasg.modernwarfare.mc.ShotStatus;
import com.conasg.modernwarfare.mc.firecontrol.ConsoleShot;
import com.conasg.modernwarfare.mc.network.ConsoleActionPayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/**
 * Pure retro phosphor-CRT fire-control console screen: coordinate entry, firing solution,
 * tube readiness, and salvo board, built on Modern Engineering's {@link CrtGuiPrimitives}.
 */
public class ConsoleScreen extends Screen {

    private static final int W = 224;
    private static final int H = 212;
    private static final int MAX_ROWS = 6;

    private final BlockPos consolePos;
    private final String[] coords = {"", "", ""};
    private int activeField = -1; // -1=none, 0=X, 1=Y, 2=Z
    private boolean initialized;

    public ConsoleScreen(BlockPos consolePos) {
        super(Component.translatable("screen.modern_warfare.console"));
        this.consolePos = consolePos;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private int left() {
        return (width - W) / 2;
    }

    private int top() {
        return (height - H) / 2;
    }

    @Override
    protected void init() {
        if (!initialized) {
            initialized = true;
            ConsoleBlockEntity console = console();
            BlockPos target = console != null ? console.target() : null;
            if (target != null) {
                coords[0] = Integer.toString(target.getX());
                coords[1] = Integer.toString(target.getY());
                coords[2] = Integer.toString(target.getZ());
            }
        }
    }

    private void send(boolean launch) {
        ClientPlayNetworking.send(new ConsoleActionPayload(
                consolePos, parse(0), parse(1), parse(2), launch));
    }

    private int parse(int idx) {
        try {
            String v = coords[idx];
            return (v.isEmpty() || v.equals("-")) ? 0 : Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private ConsoleBlockEntity console() {
        if (minecraft != null && minecraft.level != null
                && minecraft.level.getBlockEntity(consolePos) instanceof ConsoleBlockEntity console) {
            return console;
        }
        return null;
    }

    private static int statusColor(ShotStatus status) {
        return switch (status) {
            case HIT -> CrtGuiPrimitives.GREEN;
            case LOST -> CrtGuiPrimitives.RED;
            default -> CrtGuiPrimitives.AMBER;
        };
    }

    private boolean isScrambled() {
        return minecraft != null && DimensionInterference.isScrambled(minecraft.level);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        boolean scrambled = isScrambled();
        CrtGuiPrimitives.syncTextInput(this, !scrambled && activeField >= 0);
        g.fill(0, 0, width, height, 0xAA040806);

        int l = left();
        int t = top();
        int r = l + W;
        boolean blink = ((System.currentTimeMillis() / 450L) & 1L) == 0L;

        CrtGuiPrimitives.drawFrame(g, l, t, W, H);
        CrtGuiPrimitives.drawHeader(g, font, l, t, W, "FIRE CONTROL", mouseX, mouseY);
        if (scrambled) {
            CrtGuiPrimitives.drawScrambledOverlay(g, font, l + 2, t + 25, W - 4, H - 27,
                    DimensionInterference.SHORT_TAG, DimensionInterference.detailWarning(minecraft.level));
            return;
        }

        ConsoleBlockEntity console = console();
        int wired = console != null ? console.tubesWired() : 0;
        int ready = console != null ? console.tubesReady() : 0;

        // Coordinate fields (X / Y / Z)
        int fw = 62;
        int gap = 9;
        int fy = t + 40;
        String[] labels = {"X", "Y", "Z"};
        for (int i = 0; i < 3; i++) {
            int fx = l + 10 + i * (fw + gap);
            g.text(font, labels[i], fx, t + 29,
                    activeField == i ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.DIM, false);
            CrtGuiPrimitives.drawField(g, font, fx, fy, fw, 16, coords[i], activeField == i, blink, false);
        }

        // SET TGT / LAUNCH action row
        int btnY = t + 63;
        int btnW = 98;
        CrtGuiPrimitives.drawButton(g, font, l + 10, btnY, btnW, 16, "SET TGT",
                mouseX, mouseY, CrtGuiPrimitives.GREEN_DIM, CrtGuiPrimitives.BORDER, CrtGuiPrimitives.GREEN);
        CrtGuiPrimitives.drawButton(g, font, l + 10 + btnW + 8, btnY, btnW, 16, "LAUNCH",
                mouseX, mouseY,
                ready > 0 ? CrtGuiPrimitives.AMBER_DIM : 0xFF141816,
                ready > 0 ? CrtGuiPrimitives.AMBER : CrtGuiPrimitives.BORDER_DIM,
                ready > 0 ? CrtGuiPrimitives.AMBER : CrtGuiPrimitives.MUTED);

        // Tube readiness + ballistic solution row
        long dx = (long) parse(0) - consolePos.getX();
        long dz = (long) parse(2) - consolePos.getZ();
        int rng = (int) Math.round(Math.hypot((double) dx, (double) dz));
        int brg = (((int) Math.round(Math.toDegrees(Math.atan2((double) dx, (double) -dz)))) + 360) % 360;
        String solution = String.format("RNG %dM  BRG %03d", rng, brg);
        g.text(font, solution, r - 10 - font.width(solution), t + 86, CrtGuiPrimitives.CYAN, false);

        if (wired == 0) {
            g.text(font, "NO TUBES", l + 10, t + 86, CrtGuiPrimitives.RED, false);
        } else {
            g.text(font, "TUBES " + ready + "/" + wired, l + 10, t + 86,
                    ready > 0 ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.RED, false);
            int px = l + 10;
            int py = t + 97;
            for (int i = 0; i < Math.min(wired, 18); i++) {
                int color = i < ready ? CrtGuiPrimitives.GREEN : 0xFF1A2D22;
                g.fill(px, py, px + 7, py + 4, color);
                px += 9;
            }
        }

        // Salvo board
        int sy = t + 110;
        g.text(font, "SALVO", l + 10, sy, CrtGuiPrimitives.DIM, false);
        Component status = console != null ? console.statusComponent() : Component.empty();
        g.text(font, status, r - 10 - font.width(status), sy, CrtGuiPrimitives.AMBER, false);
        g.fill(l + 10, sy + 10, r - 10, sy + 11, CrtGuiPrimitives.BORDER_DIM);
        sy += 15;

        int shown = 0;
        if (console != null) {
            for (ConsoleShot shot : console.shots()) {
                if (shown >= MAX_ROWS) {
                    break;
                }
                BlockPos target = shot.target();
                String row = (shown + 1) + "  " + target.getX() + ", " + target.getY() + ", " + target.getZ();
                g.text(font, row, l + 10, sy, CrtGuiPrimitives.WHITE, false);
                Component st = Component.translatable(shot.status().translationKey());
                g.text(font, st, r - 10 - font.width(st), sy, statusColor(shot.status()), false);
                sy += 11;
                shown++;
            }
        }
        if (shown == 0) {
            g.text(font, "NO SHOTS", l + 10, sy, CrtGuiPrimitives.MUTED, false);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return super.mouseClicked(event, doubleClick);
        }
        int mx = (int) Math.round(event.x());
        int my = (int) Math.round(event.y());
        int l = left();
        int t = top();

        if (mx < l - 6 || mx > l + W + 6 || my < t - 6 || my > t + H + 6) {
            onClose();
            return true;
        }
        if (CrtGuiPrimitives.inRect(mx, my, l + W - 46, t + 4, 40, 15)) {
            onClose();
            return true;
        }
        if (isScrambled()) {
            activeField = -1;
            return true;
        }

        int fw = 62;
        int gap = 9;
        int fy = t + 40;
        activeField = -1;
        for (int i = 0; i < 3; i++) {
            int fx = l + 10 + i * (fw + gap);
            if (CrtGuiPrimitives.inRect(mx, my, fx, fy, fw, 16)) {
                activeField = i;
                return true;
            }
        }

        int btnY = t + 63;
        int btnW = 98;
        if (CrtGuiPrimitives.inRect(mx, my, l + 10, btnY, btnW, 16)) {
            send(false);
            return true;
        }
        if (CrtGuiPrimitives.inRect(mx, my, l + 10 + btnW + 8, btnY, btnW, 16)) {
            ConsoleBlockEntity console = console();
            if (console != null && console.tubesReady() > 0) {
                send(true);
            }
            return true;
        }
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (isScrambled() || activeField < 0) {
            return super.charTyped(event);
        }
        char ch = (char) event.codepoint();
        String cur = coords[activeField];
        if (ch == '-' && cur.isEmpty()) {
            coords[activeField] = "-";
            return true;
        }
        if (ch >= '0' && ch <= '9' && cur.length() < 8) {
            coords[activeField] = cur + ch;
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
            activeField = (activeField + 1) % 3;
            return true;
        }
        if (activeField >= 0) {
            if (key == InputConstants.KEY_BACKSPACE) {
                String cur = coords[activeField];
                if (!cur.isEmpty()) {
                    coords[activeField] = cur.substring(0, cur.length() - 1);
                }
                return true;
            }
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                send(false);
                activeField = -1;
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

    @Override
    public void removed() {
        CrtGuiPrimitives.syncTextInput(this, false);
        super.removed();
    }
}
