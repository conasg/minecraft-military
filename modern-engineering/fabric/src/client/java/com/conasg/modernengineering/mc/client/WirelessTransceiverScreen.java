package com.conasg.modernengineering.mc.client;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.mc.client.display.CrtGuiPrimitives;
import com.conasg.modernengineering.mc.network.ConfigureTransceiverPayload;
import com.conasg.modernengineering.mc.network.OpenTransceiverPayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * 100% pure retro phosphor-CRT terminal screen for the indoor Radio Base Unit (zero vanilla
 * grey Minecraft widgets). Encryption keys are strictly write-only and never displayed after entry.
 */
public final class WirelessTransceiverScreen extends Screen {

    private static final int W = 286;
    private static final int H = 176;
    private static final int BORDER_DIM = CrtGuiPrimitives.BORDER_DIM;
    private static final int GREEN = CrtGuiPrimitives.GREEN;
    private static final int DIM = CrtGuiPrimitives.DIM;
    private static final int CYAN = CrtGuiPrimitives.CYAN;
    private static final int AMBER = CrtGuiPrimitives.AMBER;
    private static final int RED = CrtGuiPrimitives.RED;

    private OpenTransceiverPayload data;
    private String draftLabel;
    private String draftKey = "";
    private int activeField = 0; // 0=none, 1=label, 2=key

    public WirelessTransceiverScreen(OpenTransceiverPayload data) {
        super(Component.translatable("screen.modern_engineering.transceiver"));
        this.data = data;
        this.draftLabel = data.label();
    }

    public void refresh(OpenTransceiverPayload updated) {
        if (updated.pos().equals(this.data.pos())) {
            this.data = updated;
            this.draftLabel = updated.label();
            this.draftKey = "";
        }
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

    private boolean isScrambled() {
        return minecraft != null && DimensionInterference.isScrambled(minecraft.level);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        boolean scrambled = isScrambled();
        CrtGuiPrimitives.syncTextInput(this, !scrambled && activeField != 0);
        g.fill(0, 0, width, height, 0xAA040806);

        int l = left();
        int t = top();
        boolean blink = ((System.currentTimeMillis() / 450L) & 1L) == 0L;

        // Industrial CRT frame & header
        CrtGuiPrimitives.drawFrame(g, l, t, W, H);
        CrtGuiPrimitives.drawHeader(g, font, l, t, W, "RF TRANSCEIVER", mouseX, mouseY);
        if (scrambled) {
            CrtGuiPrimitives.drawScrambledOverlay(g, font, l + 2, t + 25, W - 4, H - 27,
                    DimensionInterference.SHORT_TAG, DimensionInterference.detailWarning(minecraft.level));
            return;
        }

        // Connected Antenna + Link telemetry
        boolean hasAnt = !data.antennaName().startsWith("NONE");
        g.text(font, Component.literal("ANT: " + data.antennaName()), l + 12, t + 31, hasAnt ? CYAN : RED, false);

        String statusText;
        int statusCol;
        if (data.jammed() || "JAMMED".equals(data.signalReason())) {
            statusText = "STATUS: JAMMED";
            statusCol = RED;
        } else if (!hasAnt) {
            statusText = "STATUS: NO ANTENNA";
            statusCol = RED;
        } else if (!data.hasKey()) {
            statusText = "STATUS: NO KEY";
            statusCol = RED;
        } else if (!data.powered()) {
            statusText = "STATUS: NO PWR";
            statusCol = AMBER;
        } else if (data.peerCount() > 0) {
            statusText = "STATUS: LINKED (" + data.peerCount() + ")  SIG " + data.signalPercent() + "%";
            statusCol = data.signalPercent() >= 50 ? GREEN : AMBER;
        } else {
            statusText = "STATUS: " + data.signalReason();
            statusCol = ("ANTENNA BURIED".equals(data.signalReason()) || "TERRAIN BLOCKED".equals(data.signalReason())) ? RED : AMBER;
        }
        g.text(font, Component.literal(statusText), l + 12, t + 44, statusCol, false);

        // Power bar
        int barX = l + 12;
        int barY = t + 59;
        int barW = W - 24;
        g.fill(barX, barY, barX + barW, barY + 8, 0xFF12201A);
        int fillW = data.capacity() > 0 ? (int) ((barW * data.energy()) / data.capacity()) : 0;
        g.fill(barX, barY, barX + fillW, barY + 8, data.powered() ? 0xFF28D868 : 0xFFD87828);
        CrtGuiPrimitives.drawBorder(g, barX, barY, barW, 8, BORDER_DIM);
        g.text(font, Component.literal("PWR " + data.energy() + "/" + data.capacity() + " E (-" + data.drawPerTick() + " E/t)"),
                l + 12, t + 71, DIM, false);

        // Callsign CRT terminal field
        g.text(font, Component.literal("CALLSIGN"), l + 12, t + 89, DIM, false);
        int f1x = l + 12, f1y = t + 100, f1w = W - 92, fh = 18;
        g.fill(f1x, f1y, f1x + f1w, f1y + fh, activeField == 1 ? 0xFF102A1C : 0xFF0A1610);
        CrtGuiPrimitives.drawBorder(g, f1x, f1y, f1w, fh, activeField == 1 ? GREEN : BORDER_DIM);
        String lblStr = "> " + draftLabel + (activeField == 1 && blink ? "_" : "");
        g.text(font, Component.literal(lblStr), f1x + 5, f1y + 5, GREEN, false);
        CrtGuiPrimitives.drawButton(g, font, f1x + f1w + 6, f1y, 62, fh, "SET", mouseX, mouseY, 0xFF143C24, GREEN, GREEN);

        // Write-Only Crypto Key CRT terminal field
        String keyHdr = data.hasKey() ? "CRYPTO KEY  [SET]" : "CRYPTO KEY  [UNSET]";
        g.text(font, Component.literal(keyHdr), l + 12, t + 128, data.hasKey() ? GREEN : RED, false);
        int f2x = l + 12, f2y = t + 139, f2w = W - 92;
        g.fill(f2x, f2y, f2x + f2w, f2y + fh, activeField == 2 ? 0xFF102A1C : 0xFF0A1610);
        CrtGuiPrimitives.drawBorder(g, f2x, f2y, f2w, fh, activeField == 2 ? CYAN : BORDER_DIM);
        String keyDisp;
        if (!draftKey.isEmpty()) {
            keyDisp = "> " + "*".repeat(Math.min(20, draftKey.length())) + (activeField == 2 && blink ? "_" : "");
        } else if (activeField == 2) {
            keyDisp = "> " + (blink ? "_" : "");
        } else {
            keyDisp = data.hasKey() ? "[LOADED]" : "[EMPTY]";
        }
        g.text(font, Component.literal(keyDisp), f2x + 5, f2y + 5,
                (!draftKey.isEmpty() || activeField == 2) ? CYAN : DIM, false);
        CrtGuiPrimitives.drawButton(g, font, f2x + f2w + 6, f2y, 62, fh, "LOAD", mouseX, mouseY, 0xFF12363E, CYAN, CYAN);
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
        // Exit button
        if (hit(mx, my, l + W - 46, t + 4, 40, 15)) {
            onClose();
            return true;
        }
        if (isScrambled()) {
            activeField = 0;
            return true;
        }
        int f1x = l + 12, f1y = t + 100, fw = W - 92, fh = 18;
        int f2y = t + 139;

        if (hit(mx, my, f1x, f1y, fw, fh)) {
            activeField = 1;
            return true;
        }
        if (hit(mx, my, f1x + fw + 6, f1y, 62, fh)) {
            ClientPlayNetworking.send(new ConfigureTransceiverPayload(data.pos(), draftLabel, "", false));
            return true;
        }
        if (hit(mx, my, f1x, f2y, fw, fh)) {
            activeField = 2;
            return true;
        }
        if (hit(mx, my, f1x + fw + 6, f2y, 62, fh)) {
            submitKey();
            return true;
        }
        activeField = 0;
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (isScrambled()) {
            return false;
        }
        char ch = (char) event.codepoint();
        if (ch < 32 || ch > 126) {
            return false;
        }
        if (activeField == 1 && draftLabel.length() < 26) {
            draftLabel += ch;
            return true;
        }
        if (activeField == 2 && draftKey.length() < 42) {
            draftKey += ch;
            return true;
        }
        return super.charTyped(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == InputConstants.KEY_TAB) {
            activeField = (activeField == 1) ? 2 : 1;
            return true;
        }
        if (key == InputConstants.KEY_BACKSPACE) {
            if (activeField == 1 && !draftLabel.isEmpty()) {
                draftLabel = draftLabel.substring(0, draftLabel.length() - 1);
                return true;
            }
            if (activeField == 2 && !draftKey.isEmpty()) {
                draftKey = draftKey.substring(0, draftKey.length() - 1);
                return true;
            }
            return activeField != 0;
        }
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            if (activeField == 2 && !draftKey.trim().isEmpty()) {
                submitKey();
            } else {
                ClientPlayNetworking.send(new ConfigureTransceiverPayload(data.pos(), draftLabel, "", false));
            }
            return true;
        }
        if (key == InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (activeField == 0 && minecraft != null && minecraft.options.keyInventory.matches(event)) {
            onClose();
            return true;
        }
        return activeField != 0 || super.keyPressed(event);
    }

    @Override
    public void removed() {
        CrtGuiPrimitives.syncTextInput(this, false);
        super.removed();
    }

    private void submitKey() {
        String raw = draftKey.trim();
        if (!raw.isEmpty()) {
            ClientPlayNetworking.send(new ConfigureTransceiverPayload(data.pos(), draftLabel, raw, true));
            draftKey = "";
        }
    }

    private static boolean hit(int mx, int my, int x, int y, int w, int h) {
        return CrtGuiPrimitives.inRect(mx, my, x, y, w, h);
    }
}
