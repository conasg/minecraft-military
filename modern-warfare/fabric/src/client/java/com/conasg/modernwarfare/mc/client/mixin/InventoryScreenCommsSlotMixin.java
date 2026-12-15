package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.mc.comms.CommsSlotContainer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws the vanilla-styled EUD Tablet slot {@code (77, 26)} and Comms/IFF slot {@code (77, 44)}
 * in a clean vertical gear column directly above the Offhand slot {@code (77, 62)}.
 */
@Mixin(InventoryScreen.class)
public abstract class InventoryScreenCommsSlotMixin {

    @Inject(method = "extractBackground", at = @At("TAIL"))
    private void mw$drawCommsSlotFrame(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) (Object) this;
        int left = ((AbstractContainerScreenAccessor) screen).mw$leftPos();
        int top = ((AbstractContainerScreenAccessor) screen).mw$topPos();

        Minecraft mc = Minecraft.getInstance();
        boolean hasComms = mc.player != null && !CommsSlotContainer.getCommsItem(mc.player).isEmpty();
        boolean hasTablet = mc.player != null && !CommsSlotContainer.getTabletItem(mc.player).isEmpty();

        // 1. EUD Tablet slot directly above Comms slot
        int tx = left + 76;
        int ty = top + 25;
        mw$drawVanillaSlot(g, tx, ty);
        if (!hasTablet) {
            // Subtle vanilla-style recessed grey rugged tablet outline
            int sil = 0xFF6B6B6B;
            // Outer landscape tablet frame (x=3..15, y=4..14)
            g.fill(tx + 3, ty + 4, tx + 15, ty + 5, sil);
            g.fill(tx + 3, ty + 13, tx + 15, ty + 14, sil);
            g.fill(tx + 3, ty + 4, tx + 4, ty + 14, sil);
            g.fill(tx + 14, ty + 4, tx + 15, ty + 14, sil);
            // Tiny map crosshair/grid hint inside screen
            g.fill(tx + 6, ty + 8, tx + 11, ty + 9, sil);
            g.fill(tx + 8, ty + 6, tx + 9, ty + 11, sil);
        }

        // 2. Comms / IFF slot directly above Offhand slot
        int cx = left + 76;
        int cy = top + 43;
        mw$drawVanillaSlot(g, cx, cy);
        if (!hasComms) {
            // Subtle vanilla-style recessed grey handheld radio outline silhouette
            int sil = 0xFF6B6B6B;
            g.fill(cx + 6, cy + 2, cx + 7, cy + 7, sil);
            g.fill(cx + 5, cy + 7, cx + 13, cy + 8, sil);
            g.fill(cx + 5, cy + 14, cx + 13, cy + 15, sil);
            g.fill(cx + 5, cy + 7, cx + 6, cy + 15, sil);
            g.fill(cx + 12, cy + 7, cx + 13, cy + 15, sil);
            g.fill(cx + 7, cy + 9, cx + 11, cy + 11, sil);
            g.fill(cx + 7, cy + 12, cx + 11, cy + 13, sil);
        }
    }

    @Unique
    private static void mw$drawVanillaSlot(GuiGraphicsExtractor g, int sx, int sy) {
        g.fill(sx, sy, sx + 18, sy + 18, 0xFF8B8B8B);
        g.fill(sx, sy, sx + 17, sy + 1, 0xFF373737);        // top shadow
        g.fill(sx, sy, sx + 1, sy + 17, 0xFF373737);        // left shadow
        g.fill(sx + 1, sy + 17, sx + 18, sy + 18, 0xFFFFFFFF); // bottom highlight
        g.fill(sx + 17, sy + 1, sx + 18, sy + 18, 0xFFFFFFFF); // right highlight
        g.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0xFF8B8B8B);  // inner slot grey
    }
}
