package com.conasg.modernengineering.mc.client.display;

import com.conasg.modernengineering.core.ui.TacticalChrome;
import com.conasg.modernengineering.mc.ModernEngineering;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Lightweight LRU cache of {@link DynamicTexture}s rendered directly from the pure-Java
 * {@link TacticalChrome} bezel generators in {@code :modern-engineering:core}.
 *
 * <p>Guarantees that EVERY wall display, modal terminal, handheld configurator, and industrial
 * machine container across both Modern Engineering and Modern Warfare shares the exact same
 * pixel-art Monitor and Tablet bezels — changing {@link TacticalChrome} in one place updates every
 * screen everywhere.
 */
public final class TacticalChromeCache {

    private static final int MAX_ENTRIES = 24;
    private static final Map<CacheKey, Entry> CACHE = new LinkedHashMap<>(32, 0.75f, true);
    private static int nextSeq = 1;

    private record CacheKey(String kind, int w, int h, int p1, int p2, int p3, boolean flag) {
    }

    private record Entry(DynamicTexture texture, Identifier id, int w, int h) {
        void close() {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getTextureManager() != null) {
                mc.getTextureManager().release(id);
            }
            texture.close();
        }
    }

    private TacticalChromeCache() {
    }

    /**
     * Blits the canonical rack/wall-mounted {@link TacticalChrome#drawMonitorChassis} bezel around
     * an inner screen viewport {@code (innerX, innerY, innerW, innerH)}.
     */
    public static void blitMonitorBezel(GuiGraphicsExtractor g,
                                        int innerX, int innerY, int innerW, int innerH,
                                        int railX, int topRail, int botRail,
                                        boolean poweredOn) {
        int totalW = innerW + railX * 2;
        int totalH = innerH + topRail + botRail;
        CacheKey key = new CacheKey("mon", totalW, totalH, railX, topRail, botRail, poweredOn);
        Entry e = getOrBuild(key, totalW, totalH, c -> {
            c.beginFrame(0x00000000);
            TacticalChrome.Rect scr = TacticalChrome.drawMonitorChassis(
                    c, 0, 0, totalW - 1, totalH - 1,
                    railX, topRail, botRail, poweredOn,
                    null, null, null, null);
            c.fillRect(scr.x(), scr.y(), scr.w(), scr.h(), CrtCanvas.BG_DARK);
        });
        g.blit(RenderPipelines.GUI_TEXTURED, e.id,
                innerX - railX, innerY - topRail, 0f, 0f,
                totalW, totalH, totalW, totalH, totalW, totalH);
    }

    /**
     * Blits the canonical ruggedized {@link TacticalChrome#drawTabletChassis} bezel around an
     * inner screen viewport {@code (innerX, innerY, innerW, innerH)}.
     */
    public static void blitTabletBezel(GuiGraphicsExtractor g,
                                       int innerX, int innerY, int innerW, int innerH,
                                       boolean focused) {
        int railX = 14;
        int topRail = 19;
        int botRail = 13;
        int totalW = innerW + railX * 2;
        int totalH = innerH + topRail + botRail;
        CacheKey key = new CacheKey("tab", totalW, totalH, railX, topRail, botRail, focused);
        Entry e = getOrBuild(key, totalW, totalH, c -> {
            c.beginFrame(0x00000000);
            TacticalChrome.Rect scr = TacticalChrome.drawTabletChassis(
                    c, 0, 0, totalW - 1, totalH - 1, focused,
                    null, null, null, null, null, null, null);
            c.fillRect(scr.x(), scr.y(), scr.w(), scr.h(), CrtCanvas.BG_DARK);
        });
        g.blit(RenderPipelines.GUI_TEXTURED, e.id,
                innerX - railX, innerY - topRail, 0f, 0f,
                totalW, totalH, totalW, totalH, totalW, totalH);
    }

    /**
     * Blits the canonical industrial {@link TacticalChrome#drawContainerChassis} housing for
     * container/machine screens (generators, crushers, mixers, smelters, centrifuges, batteries,
     * launchers, assembly bench).
     */
    public static void blitContainerChassis(GuiGraphicsExtractor g, int x, int y, int w, int h, int bayBottomOffset) {
        CacheKey key = new CacheKey("ctr", w, h, bayBottomOffset, 0, 0, true);
        Entry e = getOrBuild(key, w, h, c -> {
            c.beginFrame(0x00000000);
            TacticalChrome.drawContainerChassis(c, 0, 0, w, h, bayBottomOffset);
        });
        g.blit(RenderPipelines.GUI_TEXTURED, e.id, x, y, 0f, 0f, w, h, w, h, w, h);
    }

    public static void clearAll() {
        for (Entry e : CACHE.values()) {
            e.close();
        }
        CACHE.clear();
    }

    private static Entry getOrBuild(CacheKey key, int w, int h, Consumer<CrtCanvas> painter) {
        Entry existing = CACHE.get(key);
        if (existing != null) {
            return existing;
        }
        if (CACHE.size() >= MAX_ENTRIES) {
            Iterator<Map.Entry<CacheKey, Entry>> it = CACHE.entrySet().iterator();
            if (it.hasNext()) {
                it.next().getValue().close();
                it.remove();
            }
        }
        int safeW = Math.max(8, w);
        int safeH = Math.max(8, h);
        NativeImage img = new NativeImage(safeW, safeH, false);
        CrtCanvas canvas = new CrtCanvas(img);
        painter.accept(canvas);
        canvas.flushToImage();

        int seq = nextSeq++;
        DynamicTexture tex = new DynamicTexture(() -> "me_tactical_chrome_" + seq, img);
        Identifier id = ModernEngineering.id("dynamic/tactical_chrome_" + seq);
        Minecraft.getInstance().getTextureManager().register(id, tex);
        tex.upload();

        Entry created = new Entry(tex, id, safeW, safeH);
        CACHE.put(key, created);
        return created;
    }
}
