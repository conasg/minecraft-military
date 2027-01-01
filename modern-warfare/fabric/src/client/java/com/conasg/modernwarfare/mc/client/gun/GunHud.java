package com.conasg.modernwarfare.mc.client.gun;

import com.conasg.modernwarfare.core.gun.GunKind;
import com.conasg.modernwarfare.mc.client.jammer.JammerHud;
import com.conasg.modernwarfare.mc.gun.GunItem;
import com.conasg.modernwarfare.mc.jammer.JammerBatteryItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** How many rounds are in the gun and in the player's pockets, beside the hotbar. */
public final class GunHud {

    private static final int BESIDE_THE_HOTBAR = 98;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GREY = 0xFFB8BDC0;
    private static final int RED = 0xFFFF5A46;
    private static final int GREEN = 0xFF8FE07A;
    private static final int AMBER = 0xFFFFD24A;
    /** From here on the number turns red, or from a tenth of a full gun. */
    private static final int LOW = 5;

    private GunHud() {
    }

    public static void draw(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        GunKind kind = GunHands.held();
        if (kind == null || player == null) {
            return;
        }
        ItemStack stack = player.getMainHandItem();
        int rounds = GunItem.rounds(stack);
        int x = g.guiWidth() / 2 + BESIDE_THE_HOTBAR;
        int y = g.guiHeight() - 20;
        if (kind.isThrownAway()) {
            String trouble = GunHands.trouble();
            g.text(mc.font, Component.translatable("gui.modern_warfare.gun.range", (int) GunHands.range()), x, y, WHITE, true);
            g.text(mc.font, Component.translatable("gui.modern_warfare.gun." + (rounds == 0 ? "fired" : trouble == null ? "ready" : trouble)),
                    x, y + 10, rounds == 0 ? GREY : trouble == null ? GREEN : AMBER, true);
            return;
        }
        if (kind.jams()) {
            int percent = JammerBatteryItem.percent(stack);
            boolean on = GunHands.isTransmitting();
            g.text(mc.font, Component.translatable("gui.modern_warfare.jammer.battery", percent), x, y, percent <= 15 ? RED : WHITE, true);
            g.text(mc.font, Component.translatable("gui.modern_warfare.jammer." + (GunHands.isReloading() ? "changing" : on ? "on" : rounds == 0 ? "empty" : "ready")),
                    x, y + 10, GunHands.isReloading() ? AMBER : on ? GREEN : GREY, true);
            JammerHud.draw(g, on, GunHands.aimed(1.0f));
            return;
        }
        String loaded = Integer.toString(rounds);
        g.text(mc.font, loaded, x, y, rounds <= (kind.locksOn() ? 0 : Math.max(LOW, GunItem.setup(kind, stack).magazine() / 10)) ? RED : WHITE, true);
        boolean piercing = GunItem.isPiercing(stack);
        String spare = " / " + (player.hasInfiniteMaterials() ? "∞" : GunItem.carried(player, kind, piercing));
        g.text(mc.font, spare, x + mc.font.width(loaded), y, GREY, true);
        if (piercing) {
            g.text(mc.font, Component.translatable("gui.modern_warfare.gun.piercing"), x + mc.font.width(loaded + spare) + 5, y, AMBER, true);
        }
        boolean reloads = GunHands.isReloading();
        boolean steady = GunHands.isRested();
        if (GunHands.atScope(1.0f) > 0 && !reloads) {
            String zoom = (int) GunHands.zoom() + "×  ";
            g.text(mc.font, zoom, x, y + 10, GREY, true);
            x += mc.font.width(zoom);
            if (GunHands.isThermal()) {
                Component view = Component.translatable("gui.modern_warfare.sight.thermal");
                g.text(mc.font, view, x, y + 10, AMBER, true);
                x += mc.font.width(view) + 6;
            }
        }
        g.text(mc.font, Component.translatable("gui.modern_warfare.gun." + (reloads ? "reloading" : kind.locksOn() ? rounds > 0 ? "tube_on" : "no_tube" : steady ? "steady" : GunItem.isAutomatic(stack) ? "automatic" : "single")),
                x, y + 10, reloads ? AMBER : steady || (kind.locksOn() && rounds > 0) ? GREEN : GREY, true);
    }
}
