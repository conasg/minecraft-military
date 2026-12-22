package com.conasg.modernwarfare.mc.client.cctv;

import com.conasg.modernengineering.core.ui.TacticalTheme;
import com.conasg.modernengineering.mc.client.display.CrtGuiPrimitives;
import com.conasg.modernwarfare.mc.cctv.CctvNetwork;
import com.conasg.modernwarfare.mc.cctv.FeedPayloads;
import com.conasg.modernwarfare.mc.cctv.SecurityCameraBlockEntity;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * The small box that names a camera. It opens when one is placed, and again on right-click. Closing it
 * without saving leaves the camera as it was, which for a new one is "Camera 3" or the like.
 */
final class CameraNamingScreen extends Screen {

    private static final int W = 220;
    private static final int H = 130;
    private static final int CHIP_H = 13;

    private final CctvNetwork.OpenNaming camera;
    private EditBox name;
    private EditBox group;

    CameraNamingScreen(CctvNetwork.OpenNaming camera) {
        super(Component.translatable("screen.modern_warfare.camera_naming"));
        this.camera = camera;
    }

    private int left() {
        return (width - W) / 2;
    }

    private int top() {
        return (height - H) / 2;
    }

    @Override
    protected void init() {
        String typedName = name != null ? name.getValue() : camera.name();
        String typedGroup = group != null ? group.getValue() : camera.group();
        name = field(top() + 32, typedName, "screen.modern_warfare.camera_naming.name");
        group = field(top() + 62, typedGroup, "screen.modern_warfare.camera_naming.group");
        group.setHint(Component.translatable("screen.modern_warfare.camera_naming.optional"));
        setInitialFocus(name);
        name.moveCursorToEnd(false);
        name.setHighlightPos(0);
    }

    private EditBox field(int y, String value, String label) {
        EditBox box = new EditBox(font, left() + 58, y, W - 70, 16, Component.translatable(label));
        box.setMaxLength(SecurityCameraBlockEntity.MAX_NAME);
        box.setValue(value);
        return addRenderableWidget(box);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int l = left();
        int t = top();
        CrtGuiPrimitives.drawFrame(g, l, t, W, H);
        g.fill(l + 1, t + 1, l + W - 1, t + 23, CrtGuiPrimitives.HEADER);
        g.text(font, title, l + 10, t + 8, CrtGuiPrimitives.GREEN, false);
        g.text(font, name.getMessage(), l + 12, t + 36, CrtGuiPrimitives.DIM, false);
        g.text(font, group.getMessage(), l + 12, t + 66, CrtGuiPrimitives.DIM, false);
        chips((x, w, label) -> CrtGuiPrimitives.drawHardwareButton(g, font, x, t + 83, w, CHIP_H, label, mouseX, mouseY,
                label.equals(group.getValue()) ? TacticalTheme.KeyStyle.GREEN_LIT : TacticalTheme.KeyStyle.DARK, 0));
        if (camera.battery() != FeedPayloads.Status.NONE) {
            g.text(font, Component.translatable("screen.modern_warfare.cctv.battery", camera.battery()), l + 12, t + H - 28,
                    camera.battery() > 15 ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.RED, false);
            g.text(font, camera.signal() > 0
                            ? Component.translatable("screen.modern_warfare.camera_naming.signal", camera.signal())
                            : Component.translatable("screen.modern_warfare.camera_naming.no_base"), l + 12, t + H - 16,
                    camera.signal() >= 50 ? CrtGuiPrimitives.GREEN
                            : camera.signal() > 0 ? CrtGuiPrimitives.AMBER : CrtGuiPrimitives.RED, false);
        }
        CrtGuiPrimitives.drawHardwareButton(g, font, l + W - 72, t + H - 24, 60, 16,
                Component.translatable("gui.done").getString(), mouseX, mouseY, TacticalTheme.KeyStyle.GREEN_LIT, 0);
    }

    private interface Chip {
        void at(int x, int w, String label);
    }

    /** Groups already in use, so joining one is a click. */
    private void chips(Chip each) {
        int x = left() + 58;
        for (String label : camera.groups()) {
            int w = font.width(label) + 10;
            if (x + w > left() + W - 10) {
                return;
            }
            each.at(x, w, label);
            x += w + 4;
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return super.mouseClicked(event, doubleClick);
        }
        int mx = (int) event.x();
        int my = (int) event.y();
        if (CrtGuiPrimitives.inRect(mx, my, left() + W - 72, top() + H - 24, 60, 16)) {
            save();
            return true;
        }
        boolean[] hit = {false};
        chips((x, w, label) -> {
            if (CrtGuiPrimitives.inRect(mx, my, x, top() + 83, w, CHIP_H)) {
                group.setValue(label.equals(group.getValue()) ? "" : label);
                hit[0] = true;
            }
        });
        return hit[0] || super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (List.of(InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER).contains(event.key())) {
            save();
            return true;
        }
        return super.keyPressed(event);
    }

    private void save() {
        ClientPlayNetworking.send(new CctvNetwork.Rename(camera.camera(), name.getValue(), group.getValue()));
        onClose();
    }
}
