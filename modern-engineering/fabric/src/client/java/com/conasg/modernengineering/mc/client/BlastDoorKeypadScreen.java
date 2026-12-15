package com.conasg.modernengineering.mc.client;

import com.conasg.modernengineering.mc.client.display.CrtGuiPrimitives;
import com.conasg.modernengineering.mc.network.BlastDoorActionPayload;
import com.conasg.modernengineering.mc.network.OpenBlastDoorKeypadPayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

/**
 * Phosphor-CRT built-in numeric security keypad for 1x2 and 3x3 Lockable Blast Doors.
 * Supports both mouse clicks on the tactile 3x4 keypad grid and direct keyboard digit input.
 */
public final class BlastDoorKeypadScreen extends Screen {

    private static final int W = 196;
    private static final int H = 224;
    private static final String[] KEYS = {
            "1", "2", "3",
            "4", "5", "6",
            "7", "8", "9",
            "CLR", "0", "ENT"
    };

    private OpenBlastDoorKeypadPayload data;
    private String entered = "";
    private String feedback = "";
    private int feedbackColor = CrtGuiPrimitives.DIM;

    public BlastDoorKeypadScreen(OpenBlastDoorKeypadPayload data) {
        super(Component.translatable("screen.modern_engineering.blast_door_keypad"));
        this.data = data;
    }

    public void refresh(OpenBlastDoorKeypadPayload next, String statusMsg, int color) {
        this.data = next;
        this.entered = "";
        this.feedback = statusMsg;
        this.feedbackColor = color;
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

    private boolean isUnlockPrompt() {
        return data.hasPin() && !data.open();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        CrtGuiPrimitives.syncTextInput(this, true);
        int l = left();
        int t = top();

        CrtGuiPrimitives.drawFrame(g, l, t, W, H);
        String header = data.heavy() ? "HEAVY BLAST DOOR" : "BLAST DOOR KEYPAD";
        CrtGuiPrimitives.drawHeader(g, font, l, t, W, header, mouseX, mouseY);

        // Status subtitle + authorized switches
        String modeLine = isUnlockPrompt()
                ? "LOCKED · ENTER 4-6 DIGIT PIN"
                : (data.hasPin() ? "UNLOCKED · ENTER NEW PIN" : "NO PIN · SET 4-6 DIGIT PIN");
        int modeCol = isUnlockPrompt() ? CrtGuiPrimitives.AMBER : CrtGuiPrimitives.GREEN;
        g.text(font, modeLine, l + 10, t + 30, modeCol, false);

        String authLine = "AUTH SWITCHES: " + data.authorizedSwitches() + "  ·  OUTAGE-PROOF";
        g.text(font, authLine, l + 10, t + 41, CrtGuiPrimitives.DIM, false);

        // Masked PIN display well
        int dx = l + 12;
        int dy = t + 54;
        int dw = W - 24;
        int dh = 22;
        g.fill(dx, dy, dx + dw, dy + dh, CrtGuiPrimitives.PANEL_BG);
        CrtGuiPrimitives.drawBorder(g, dx, dy, dw, dh, isUnlockPrompt() ? CrtGuiPrimitives.AMBER : CrtGuiPrimitives.BORDER);
        String disp = entered.isEmpty() ? (feedback.isEmpty() ? "_ _ _ _" : feedback) : "* ".repeat(entered.length()).trim();
        int dispCol = entered.isEmpty() ? (feedback.isEmpty() ? CrtGuiPrimitives.MUTED : feedbackColor) : CrtGuiPrimitives.WHITE;
        g.text(font, disp, dx + (dw - font.width(disp)) / 2, dy + 7, dispCol, false);

        // 3x4 tactile numeric keypad grid
        int gridX = l + 16;
        int gridY = t + 84;
        int btnW = 50;
        int btnH = 22;
        int gapX = 7;
        int gapY = 6;
        for (int i = 0; i < KEYS.length; i++) {
            int col = i % 3;
            int row = i / 3;
            int bx = gridX + col * (btnW + gapX);
            int by = gridY + row * (btnH + gapY);
            String label = KEYS[i];
            int bg = "ENT".equals(label) ? 0xFF103620 : ("CLR".equals(label) ? 0xFF331814 : 0xFF101C16);
            int border = "ENT".equals(label) ? CrtGuiPrimitives.GREEN
                    : ("CLR".equals(label) ? CrtGuiPrimitives.RED : CrtGuiPrimitives.BORDER_DIM);
            int fg = "ENT".equals(label) ? CrtGuiPrimitives.GREEN
                    : ("CLR".equals(label) ? CrtGuiPrimitives.RED : CrtGuiPrimitives.WHITE);
            CrtGuiPrimitives.drawButton(g, font, bx, by, btnW, btnH, label, mouseX, mouseY, bg, border, fg);
        }

        // Optional REMOVE PIN button when open & PIN is currently active
        if (data.hasPin() && data.open()) {
            CrtGuiPrimitives.drawButton(g, font, l + 16, t + H - 24, W - 32, 16,
                    "REMOVE PIN LOCK", mouseX, mouseY, 0xFF381616, CrtGuiPrimitives.RED, CrtGuiPrimitives.RED);
        } else {
            String hint = isUnlockPrompt() ? "Wire switches only while open" : "Press ENTER to save PIN";
            g.text(font, hint, l + (W - font.width(hint)) / 2, t + H - 17, CrtGuiPrimitives.MUTED, false);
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

        int gridX = l + 16;
        int gridY = t + 84;
        int btnW = 50;
        int btnH = 22;
        int gapX = 7;
        int gapY = 6;
        for (int i = 0; i < KEYS.length; i++) {
            int bx = gridX + (i % 3) * (btnW + gapX);
            int by = gridY + (i / 3) * (btnH + gapY);
            if (CrtGuiPrimitives.inRect(mx, my, bx, by, btnW, btnH)) {
                handleKeyLabel(KEYS[i]);
                return true;
            }
        }

        if (data.hasPin() && data.open() && CrtGuiPrimitives.inRect(mx, my, l + 16, t + H - 24, W - 32, 16)) {
            playBeep(0.9f);
            ClientPlayNetworking.send(new BlastDoorActionPayload(
                    data.masterPos(), BlastDoorActionPayload.ACTION_CLEAR_PIN, ""));
            onClose();
            return true;
        }
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        char ch = (char) event.codepoint();
        if (ch >= '0' && ch <= '9') {
            handleKeyLabel(String.valueOf(ch));
            return true;
        }
        return super.charTyped(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == InputConstants.KEY_BACKSPACE) {
            if (!entered.isEmpty()) {
                entered = entered.substring(0, entered.length() - 1);
                playBeep(0.85f);
            }
            return true;
        }
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            submitPin();
            return true;
        }
        if (key == InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    private void handleKeyLabel(String label) {
        if ("CLR".equals(label)) {
            entered = "";
            feedback = "";
            playBeep(0.75f);
        } else if ("ENT".equals(label)) {
            submitPin();
        } else if (entered.length() < 6) {
            entered += label;
            feedback = "";
            playBeep(1.25f);
        }
    }

    private void submitPin() {
        if (entered.length() < 4 || entered.length() > 6) {
            feedback = "NEED 4-6 DIGITS";
            feedbackColor = CrtGuiPrimitives.RED;
            playBeep(0.55f);
            return;
        }
        playBeep(1.45f);
        int action = isUnlockPrompt()
                ? BlastDoorActionPayload.ACTION_UNLOCK
                : BlastDoorActionPayload.ACTION_SET_PIN;
        ClientPlayNetworking.send(new BlastDoorActionPayload(data.masterPos(), action, entered));
        onClose();
    }

    private void playBeep(float pitch) {
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, pitch));
        }
    }
}
