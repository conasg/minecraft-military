package com.conasg.modernengineering.mc.client;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.mc.client.display.CrtGuiPrimitives;
import com.conasg.modernengineering.mc.network.ConfigureDevicePayload;
import com.conasg.modernengineering.mc.network.OpenConfiguratorPayload;
import com.conasg.modernengineering.mc.network.SetConfiguratorProfilePayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Pure retro military phosphor-CRT terminal GUI for the Network Configurator handheld tool.
 * <ul>
 *   <li>Left pane: configure Target Device (Callsign, VLAN, masked Encryption Key, Apply / Open Reset).</li>
 *   <li>Right pane: user-specific Saved Presets (Save, Arm onto tool for Sneak+Click rapid-stamping,
 *       1-click Stamp onto target device, Delete).</li>
 * </ul>
 */
public final class NetworkConfiguratorScreen extends Screen {

    private static final int W = 380;
    private static final int H = 236;
    private static final int LEFT_W = 192;
    private static final int PANEL_BG = CrtGuiPrimitives.PANEL_BG;
    private static final int HEADER = CrtGuiPrimitives.HEADER;
    private static final int BORDER = CrtGuiPrimitives.BORDER;
    private static final int BORDER_DIM = CrtGuiPrimitives.BORDER_DIM;
    private static final int GREEN = CrtGuiPrimitives.GREEN;
    private static final int DIM = CrtGuiPrimitives.DIM;
    private static final int CYAN = CrtGuiPrimitives.CYAN;
    private static final int AMBER = CrtGuiPrimitives.AMBER;
    private static final int RED = CrtGuiPrimitives.RED;
    private static final int WHITE = CrtGuiPrimitives.WHITE;
    private static final int VISIBLE_PRESETS = 6;

    private OpenConfiguratorPayload data;
    private List<ConfiguratorPresetStore.Preset> presets;
    private int selectedPresetIdx = -1;
    private int scrollOffset = 0;

    private String draftLabel;
    private String draftVlan;
    private String draftKey = "";
    private String draftPresetName;
    private boolean keyDirty = false;
    private int activeField = 0; // 0=none, 1=label, 2=vlan, 3=key, 4=presetName
    private String feedbackMsg = "";
    private long feedbackUntilMs = 0L;

    public NetworkConfiguratorScreen(OpenConfiguratorPayload data) {
        super(Component.translatable("screen.modern_engineering.configurator"));
        this.data = data;
        this.presets = ConfiguratorPresetStore.loadAll();
        this.draftLabel = data.displayName();
        this.draftVlan = data.currentVlan();
        this.draftPresetName = data.armedPresetName();
        for (int i = 0; i < presets.size(); i++) {
            if (presets.get(i).name().equalsIgnoreCase(data.armedPresetName())) {
                selectedPresetIdx = i;
                break;
            }
        }
    }

    public void refresh(OpenConfiguratorPayload updated) {
        this.data = updated;
        if (updated.hasTarget()) {
            this.draftLabel = updated.displayName();
            this.draftVlan = updated.currentVlan();
            this.draftKey = "";
            this.keyDirty = false;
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

    private void flash(String msg) {
        this.feedbackMsg = msg;
        this.feedbackUntilMs = System.currentTimeMillis() + 3000L;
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

        // Handheld field configurator uses the canonical armored olive-drab Tablet bezel
        CrtGuiPrimitives.drawTabletFrame(g, l, t, W, H);
        CrtGuiPrimitives.drawHeader(g, font, l, t, W, "NET CONFIGURATOR", mouseX, mouseY);
        if (scrambled) {
            CrtGuiPrimitives.drawScrambledOverlay(g, font, l + 2, t + 25, W - 4, H - 27,
                    DimensionInterference.SHORT_TAG, DimensionInterference.detailWarning(minecraft.level));
            return;
        }

        // Vertical divider between Left (Device/Fields) and Right (Profiles)
        int divX = l + LEFT_W;
        g.fill(divX, t + 24, divX + 1, t + H - 20, BORDER_DIM);

        // === LEFT PANE: TARGET DEVICE + FIELDS ===
        int lx = l + 10;
        int fw = LEFT_W - 20;
        if (data.hasTarget()) {
            g.text(font, Component.literal(data.deviceType().toUpperCase(java.util.Locale.ROOT)), lx, t + 31, CYAN, false);
            g.text(font, Component.literal(data.pos().toShortString()
                    + "  " + (data.currentHasKey() ? "[KEY]" : "[OPEN]")),
                    lx, t + 42, data.currentHasKey() ? GREEN : AMBER, false);

            // Callsign field
            g.text(font, Component.literal("CALLSIGN"), lx, t + 57, DIM, false);
            drawField(g, lx, t + 68, fw, 16, draftLabel, activeField == 1, blink, false);
        } else {
            g.text(font, Component.literal("MODE: STANDBY"), lx, t + 31, CYAN, false);
            g.text(font, Component.literal("ARMED: " + data.armedPresetName()), lx, t + 42, GREEN, false);
        }

        // VLAN field
        int vlanY = t + 92;
        g.text(font, Component.literal("VLAN"), lx, vlanY, DIM, false);
        drawField(g, lx, vlanY + 11, fw, 16, draftVlan, activeField == 2, blink, false);

        // Encryption Key field (masked)
        int keyY = t + 126;
        String keyState = keyDirty
                ? (draftKey.isEmpty() ? "[CLR]" : "[PENDING]")
                : (data.currentHasKey() ? "[SET]" : "[OPEN]");
        g.text(font, Component.literal("KEY " + keyState), lx, keyY, DIM, false);
        drawField(g, lx, keyY + 11, fw, 16, draftKey, activeField == 3, blink, true);

        // Left action buttons
        int btnY = t + 162;
        if (data.hasTarget()) {
            drawCrtButton(g, lx, btnY, fw, 18, "WRITE", mouseX, mouseY, 0xFF143522, BORDER, GREEN);
            drawCrtButton(g, lx, btnY + 23, (fw - 4) / 2, 16, "CLR KEY", mouseX, mouseY, 0xFF281814, 0xFF994433, AMBER);
            drawCrtButton(g, lx + (fw - 4) / 2 + 4, btnY + 23, (fw - 4) / 2, 16, "RESET", mouseX, mouseY, 0xFF182220, BORDER_DIM, DIM);
        } else {
            drawCrtButton(g, lx, btnY, fw, 18, "ARM", mouseX, mouseY, 0xFF143522, BORDER, GREEN);
        }

        // === RIGHT PANE: SAVED PROFILES ===
        int rx = divX + 10;
        int rw = W - LEFT_W - 20;
        g.text(font, Component.literal("PROFILES"), rx, t + 31, GREEN, false);

        // Profile Name input + SAVE button
        drawField(g, rx, t + 43, rw - 46, 16, draftPresetName, activeField == 4, blink, false);
        drawCrtButton(g, rx + rw - 42, t + 43, 42, 16, "SAVE", mouseX, mouseY, 0xFF143522, BORDER, GREEN);

        // Profile list box
        int listY = t + 65;
        int rowH = 18;
        int listH = VISIBLE_PRESETS * rowH;
        g.fill(rx, listY, rx + rw, listY + listH, PANEL_BG);
        drawBorder(g, rx, listY, rw, listH, BORDER_DIM);

        for (int i = 0; i < VISIBLE_PRESETS; i++) {
            int idx = scrollOffset + i;
            if (idx >= presets.size()) {
                break;
            }
            ConfiguratorPresetStore.Preset p = presets.get(idx);
            int ry = listY + i * rowH;
            boolean sel = idx == selectedPresetIdx;
            boolean hov = mouseX >= rx + 1 && mouseX < rx + rw - 24 && mouseY >= ry && mouseY < ry + rowH;
            if (sel) {
                g.fill(rx + 1, ry + 1, rx + rw - 1, ry + rowH - 1, 0xFF163524);
            } else if (hov) {
                g.fill(rx + 1, ry + 1, rx + rw - 1, ry + rowH - 1, 0xFF102218);
            }
            String title = p.name();
            if (title.length() > 11) {
                title = title.substring(0, 11);
            }
            String meta = p.vlan() + (p.hasKey() ? "*" : "");
            if (meta.length() > 9) {
                meta = meta.substring(0, 9);
            }
            g.text(font, Component.literal((sel ? ">" : " ") + title), rx + 4, ry + 5, sel ? GREEN : WHITE, false);
            g.text(font, Component.literal(meta), rx + rw - 24 - font.width(meta) - 4, ry + 5, p.hasKey() ? AMBER : DIM, false);
            drawCrtButton(g, rx + rw - 22, ry + 2, 20, 14, "X", mouseX, mouseY, 0xFF2A1414, 0xFF883333, RED);
        }

        // Profile action bar below list
        int pBtnY = listY + listH + 6;
        if (data.hasTarget()) {
            drawCrtButton(g, rx, pBtnY, (rw - 4) / 2, 18, "ARM", mouseX, mouseY, 0xFF142830, 0xFF307890, CYAN);
            drawCrtButton(g, rx + (rw - 4) / 2 + 4, pBtnY, (rw - 4) / 2, 18, "WRITE", mouseX, mouseY, 0xFF143522, BORDER, GREEN);
        } else {
            drawCrtButton(g, rx, pBtnY, rw, 18, "ARM PROFILE", mouseX, mouseY, 0xFF142830, 0xFF307890, CYAN);
        }

        // Footer status line
        g.fill(l + 1, t + H - 19, l + W - 1, t + H - 1, HEADER);
        g.fill(l + 1, t + H - 20, l + W - 1, t + H - 19, BORDER_DIM);
        String foot = System.currentTimeMillis() < feedbackUntilMs
                ? feedbackMsg
                : "ARMED: " + data.armedPresetName() + "  VL:" + data.armedVlan()
                + (data.armedHasKey() ? " [KEY]" : " [OPEN]");
        int footCol = System.currentTimeMillis() < feedbackUntilMs ? GREEN : DIM;
        g.text(font, Component.literal(foot), l + 8, t + H - 13, footCol, false);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return super.mouseClicked(event, doubleClick);
        }
        int mx = (int) event.x();
        int my = (int) event.y();
        int l = left();
        int t = top();
        int divX = l + LEFT_W;
        int lx = l + 10;
        int fw = LEFT_W - 20;
        int rx = divX + 10;
        int rw = W - LEFT_W - 20;

        // EXIT or click outside bezel
        if (inRect(mx, my, l + W - 46, t + 4, 40, 15) || !inRect(mx, my, l, t, W, H)) {
            onClose();
            return true;
        }
        if (isScrambled()) {
            activeField = 0;
            return true;
        }

        // Text fields focus
        activeField = 0;
        if (data.hasTarget() && inRect(mx, my, lx, t + 68, fw, 16)) {
            activeField = 1;
            return true;
        }
        if (inRect(mx, my, lx, t + 103, fw, 16)) {
            activeField = 2;
            return true;
        }
        if (inRect(mx, my, lx, t + 137, fw, 16)) {
            activeField = 3;
            return true;
        }
        if (inRect(mx, my, rx, t + 43, rw - 46, 16)) {
            activeField = 4;
            return true;
        }

        // Left action buttons
        int btnY = t + 162;
        if (data.hasTarget()) {
            if (inRect(mx, my, lx, btnY, fw, 18)) {
                ClientPlayNetworking.send(new ConfigureDevicePayload(
                        data.pos(), draftLabel, draftVlan, draftKey, keyDirty));
                flash("WRITTEN");
                return true;
            }
            if (inRect(mx, my, lx, btnY + 23, (fw - 4) / 2, 16)) {
                draftKey = "";
                keyDirty = true;
                ClientPlayNetworking.send(new ConfigureDevicePayload(
                        data.pos(), draftLabel, draftVlan, "", true));
                flash("KEY CLEARED");
                return true;
            }
            if (inRect(mx, my, lx + (fw - 4) / 2 + 4, btnY + 23, (fw - 4) / 2, 16)) {
                draftVlan = "default";
                draftKey = "";
                keyDirty = true;
                ClientPlayNetworking.send(new ConfigureDevicePayload(
                        data.pos(), draftLabel, "default", "", true));
                flash("RESET TO OPEN");
                return true;
            }
        } else if (inRect(mx, my, lx, btnY, fw, 18)) {
            armProfile(draftPresetName, draftVlan, draftKey);
            return true;
        }

        // Right: SAVE PRESET
        if (inRect(mx, my, rx + rw - 42, t + 43, 42, 16)) {
            String keyToSave = keyDirty ? draftKey
                    : (selectedPresetIdx >= 0 && selectedPresetIdx < presets.size()
                    ? presets.get(selectedPresetIdx).key() : "");
            ConfiguratorPresetStore.saveOrUpdate(draftPresetName, draftVlan, keyToSave);
            presets = ConfiguratorPresetStore.loadAll();
            for (int i = 0; i < presets.size(); i++) {
                if (presets.get(i).name().equalsIgnoreCase(draftPresetName.trim())) {
                    selectedPresetIdx = i;
                    break;
                }
            }
            armProfile(draftPresetName, draftVlan, keyToSave);
            flash("SAVED & ARMED PRESET [" + draftPresetName.trim() + "]");
            return true;
        }

        // Right: Preset list rows
        int listY = t + 65;
        int rowH = 18;
        for (int i = 0; i < VISIBLE_PRESETS; i++) {
            int idx = scrollOffset + i;
            if (idx >= presets.size()) {
                break;
            }
            int ry = listY + i * rowH;
            if (inRect(mx, my, rx + rw - 22, ry + 2, 20, 14)) {
                ConfiguratorPresetStore.delete(idx);
                presets = ConfiguratorPresetStore.loadAll();
                if (selectedPresetIdx == idx) selectedPresetIdx = -1;
                else if (selectedPresetIdx > idx) selectedPresetIdx--;
                flash("DELETED PRESET");
                return true;
            }
            if (inRect(mx, my, rx, ry, rw - 24, rowH)) {
                selectedPresetIdx = idx;
                ConfiguratorPresetStore.Preset p = presets.get(idx);
                draftPresetName = p.name();
                draftVlan = p.vlan();
                draftKey = p.key();
                keyDirty = true;
                armProfile(p.name(), p.vlan(), p.key());
                return true;
            }
        }

        // Right: ARM TOOL / STAMP NOW
        int pBtnY = listY + VISIBLE_PRESETS * rowH + 6;
        if (data.hasTarget()) {
            if (inRect(mx, my, rx, pBtnY, (rw - 4) / 2, 18)) {
                if (selectedPresetIdx >= 0 && selectedPresetIdx < presets.size()) {
                    ConfiguratorPresetStore.Preset p = presets.get(selectedPresetIdx);
                    armProfile(p.name(), p.vlan(), p.key());
                } else {
                    armProfile(draftPresetName, draftVlan, draftKey);
                }
                return true;
            }
            if (inRect(mx, my, rx + (rw - 4) / 2 + 4, pBtnY, (rw - 4) / 2, 18)) {
                ConfiguratorPresetStore.Preset p = (selectedPresetIdx >= 0 && selectedPresetIdx < presets.size())
                        ? presets.get(selectedPresetIdx)
                        : new ConfiguratorPresetStore.Preset(draftPresetName, draftVlan, draftKey);
                ClientPlayNetworking.send(new ConfigureDevicePayload(
                        data.pos(), draftLabel, p.vlan(), p.key(), true));
                armProfile(p.name(), p.vlan(), p.key());
                flash("STAMPED [" + p.name() + "] ONTO DEVICE");
                return true;
            }
        } else if (inRect(mx, my, rx, pBtnY, rw, 18)) {
            if (selectedPresetIdx >= 0 && selectedPresetIdx < presets.size()) {
                ConfiguratorPresetStore.Preset p = presets.get(selectedPresetIdx);
                armProfile(p.name(), p.vlan(), p.key());
            } else {
                armProfile(draftPresetName, draftVlan, draftKey);
            }
            return true;
        }

        return super.mouseClicked(event, doubleClick);
    }

    private void armProfile(String name, String vlan, String key) {
        String cleanName = (name == null || name.isBlank()) ? "PRESET" : name.trim();
        String cleanVlan = (vlan == null || vlan.isBlank()) ? "default" : vlan.trim();
        String cleanKey = key == null ? "" : key.trim();
        ClientPlayNetworking.send(new SetConfiguratorProfilePayload(cleanName, cleanVlan, cleanKey));
        this.data = new OpenConfiguratorPayload(
                data.hasTarget(), data.pos(), data.deviceType(), data.displayName(),
                data.currentVlan(), data.currentHasKey(), cleanName, cleanVlan, !cleanKey.isEmpty());
        flash("ARMED: " + cleanName);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (isScrambled()) {
            return false;
        }
        int maxScroll = Math.max(0, presets.size() - VISIBLE_PRESETS);
        if (scrollY < 0 && scrollOffset < maxScroll) {
            scrollOffset++;
            return true;
        } else if (scrollY > 0 && scrollOffset > 0) {
            scrollOffset--;
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (isScrambled()) {
            return false;
        }
        if (activeField == 0) {
            return super.charTyped(event);
        }
        String s = event.codepointAsString();
        if (s.isEmpty() || s.charAt(0) < 32 || s.charAt(0) == 127) {
            return false;
        }
        switch (activeField) {
            case 1 -> { if (draftLabel.length() < 24) draftLabel += s; }
            case 2 -> { if (draftVlan.length() < 20) draftVlan += s; }
            case 3 -> { if (draftKey.length() < 32) { draftKey += s; keyDirty = true; } }
            case 4 -> { if (draftPresetName.length() < 20) draftPresetName += s; }
            default -> { }
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (activeField != 0) {
            if (key == InputConstants.KEY_BACKSPACE) {
                switch (activeField) {
                    case 1 -> { if (!draftLabel.isEmpty()) draftLabel = draftLabel.substring(0, draftLabel.length() - 1); }
                    case 2 -> { if (!draftVlan.isEmpty()) draftVlan = draftVlan.substring(0, draftVlan.length() - 1); }
                    case 3 -> {
                        if (!draftKey.isEmpty()) draftKey = draftKey.substring(0, draftKey.length() - 1);
                        keyDirty = true;
                    }
                    case 4 -> { if (!draftPresetName.isEmpty()) draftPresetName = draftPresetName.substring(0, draftPresetName.length() - 1); }
                    default -> { }
                }
                return true;
            }
            if (key == InputConstants.KEY_TAB) {
                activeField = (activeField % 4) + 1;
                if (activeField == 1 && !data.hasTarget()) activeField = 2;
                return true;
            }
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                if (data.hasTarget()) {
                    ClientPlayNetworking.send(new ConfigureDevicePayload(
                            data.pos(), draftLabel, draftVlan, draftKey, keyDirty));
                    flash("APPLIED CONFIG TO DEVICE");
                }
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

    private void drawField(GuiGraphicsExtractor g, int x, int y, int w, int h,
                           String value, boolean focused, boolean blink, boolean masked) {
        CrtGuiPrimitives.drawField(g, font, x, y, w, h, value, focused, blink, masked);
    }

    private void drawCrtButton(GuiGraphicsExtractor g, int x, int y, int w, int h, String text,
                               int mouseX, int mouseY, int bg, int border, int textCol) {
        CrtGuiPrimitives.drawButton(g, font, x, y, w, h, text, mouseX, mouseY, bg, border, textCol);
    }

    private static boolean inRect(int mx, int my, int x, int y, int w, int h) {
        return CrtGuiPrimitives.inRect(mx, my, x, y, w, h);
    }

    private static void drawBorder(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        CrtGuiPrimitives.drawBorder(g, x, y, w, h, color);
    }
}
