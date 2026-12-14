package com.conasg.modernwarfare.mc.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Flat phosphor-styled console button/toggle matching the CRT scope aesthetic. */
public class CrtButton extends Button {

    private final int color;
    private Boolean state;

    public CrtButton(int x, int y, int width, int height, Component caption, OnPress onPress, int color) {
        super(x, y, width, height, caption, onPress, DEFAULT_NARRATION);
        this.color = color;
    }

    public CrtButton withState(boolean on) {
        this.state = on;
        return this;
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x0 = getX();
        int y0 = getY();
        int x1 = x0 + width;
        int y1 = y0 + height;

        boolean hot = this.active && isHoveredOrFocused();
        g.fill(x0, y0, x1, y1, hot ? 0xE0122A1A : 0xC00A140C);
        int border = !this.active ? 0xFF2A4030 : (hot ? 0xFF000000 | color : 0xCC000000 | color);
        g.fill(x0, y0, x1, y0 + 1, border);
        g.fill(x0, y1 - 1, x1, y1, border);
        g.fill(x0, y0, x0 + 1, y1, border);
        g.fill(x1 - 1, y0, x1, y1, border);

        var font = Minecraft.getInstance().font;
        int textY = y0 + (height - 8) / 2 + 1;
        int caption = !this.active ? 0xFF4A6050 : 0xFF000000 | color;
        if (state == null) {
            g.centeredText(font, getMessage(), (x0 + x1) / 2, textY, caption);
        } else {
            g.text(font, getMessage(), x0 + 5, textY, caption, false);
            Component s = Component.translatable(state
                    ? "button.modern_warfare.state.on" : "button.modern_warfare.state.off");
            int sColor = !this.active ? 0xFF4A6050 : (state ? 0xFF000000 | color : 0xFF5A6A5A);
            g.text(font, s, x1 - 5 - font.width(s), textY, sColor, false);
        }
    }
}
