package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.comms.CommsSlotContainer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** The places for radio, tablet and parachute, as the inventory screens draw them. Empty ones show what they are for. */
public enum GearSlots {
    COMMS {
        @Override
        ItemStack in(Player player) {
            return CommsSlotContainer.getCommsItem(player);
        }

        @Override
        void outline(GuiGraphicsExtractor g, int x, int y) {
            g.fill(x + 6, y + 2, x + 7, y + 7, GREY);
            g.fill(x + 5, y + 7, x + 13, y + 8, GREY);
            g.fill(x + 5, y + 14, x + 13, y + 15, GREY);
            g.fill(x + 5, y + 7, x + 6, y + 15, GREY);
            g.fill(x + 12, y + 7, x + 13, y + 15, GREY);
            g.fill(x + 7, y + 9, x + 11, y + 11, GREY);
            g.fill(x + 7, y + 12, x + 11, y + 13, GREY);
        }
    },
    TABLET {
        @Override
        ItemStack in(Player player) {
            return CommsSlotContainer.getTabletItem(player);
        }

        @Override
        void outline(GuiGraphicsExtractor g, int x, int y) {
            g.fill(x + 3, y + 4, x + 15, y + 5, GREY);
            g.fill(x + 3, y + 13, x + 15, y + 14, GREY);
            g.fill(x + 3, y + 4, x + 4, y + 14, GREY);
            g.fill(x + 14, y + 4, x + 15, y + 14, GREY);
            g.fill(x + 6, y + 8, x + 11, y + 9, GREY);
            g.fill(x + 8, y + 6, x + 9, y + 11, GREY);
        }
    },
    PARACHUTE {
        @Override
        ItemStack in(Player player) {
            return CommsSlotContainer.getParachute(player);
        }

        // A canopy, its lines, and somebody below
        @Override
        void outline(GuiGraphicsExtractor g, int x, int y) {
            g.fill(x + 6, y + 3, x + 12, y + 4, GREY);
            g.fill(x + 4, y + 4, x + 14, y + 5, GREY);
            g.fill(x + 3, y + 5, x + 15, y + 8, GREY);
            for (int i = 0; i < 3; i++) {
                g.fill(x + 4 + i, y + 8 + 2 * i, x + 5 + i, y + 10 + 2 * i, GREY);
                g.fill(x + 13 - i, y + 8 + 2 * i, x + 14 - i, y + 10 + 2 * i, GREY);
            }
            g.fill(x + 7, y + 13, x + 11, y + 15, GREY);
        }
    };

    private static final int GREY = 0xFF6B6B6B;

    abstract ItemStack in(Player player);

    abstract void outline(GuiGraphicsExtractor g, int x, int y);

    /** The frame is a dot larger than the item all round, and so begins one up and to the left of it. */
    public void draw(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x, y, x + 18, y + 18, 0xFF8B8B8B);
        g.fill(x, y, x + 17, y + 1, 0xFF373737);
        g.fill(x, y, x + 1, y + 17, 0xFF373737);
        g.fill(x + 1, y + 17, x + 18, y + 18, 0xFFFFFFFF);
        g.fill(x + 17, y + 1, x + 18, y + 18, 0xFFFFFFFF);
        Player player = Minecraft.getInstance().player;
        if (player != null && in(player).isEmpty()) {
            outline(g, x, y);
        }
    }
}
