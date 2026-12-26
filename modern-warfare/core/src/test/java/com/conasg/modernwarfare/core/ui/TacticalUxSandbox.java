package com.conasg.modernwarfare.core.ui;

import com.conasg.modernengineering.core.ui.PixelFont;
import com.conasg.modernengineering.core.ui.PixelSurface;
import com.conasg.modernengineering.core.ui.TacticalChrome;
import com.conasg.modernengineering.core.ui.TacticalTheme;
import com.conasg.modernwarfare.core.comms.MultiTapKeypad;
import com.conasg.modernwarfare.core.comms.RadioChannel;

import javax.imageio.ImageIO;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JToolBar;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.WindowConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Standalone non-Minecraft interactive desktop UX Sandbox &amp; headless PNG snapshot renderer for
 * rapidly experimenting with bezels, physical buttons, scaling, and layouts using the exact same
 * pure-Java {@link PixelSurface} / {@link TacticalChrome} / {@link TacticalRadioView} framework
 * rendered inside Minecraft.
 *
 * <p>Run interactively: {@code ./gradlew :modern-warfare:core:runUxSandbox --offline}
 * <br>Export PNGs headlessly: {@code ./gradlew :modern-warfare:core:runUxSandbox --args="--export /path/to/dir" --offline}
 */
public final class TacticalUxSandbox {

    enum Scene {
        DUAL_WORKSPACE("Dual Workspace (Radio + Tablet)"),
        RADIO_ONLY("PRC-152 Radio Handset"),
        TABLET_ONLY("Rugged EUD Tablet"),
        MONITOR_AND_CONSOLE("Monitor & Machine Console Bezels"),
        MINIMAP_SHOWCASE("Compact Minimap HUD"),
        WIDGET_GALLERY("Bezel & Widget Gallery");

        final String label;
        Scene(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    enum SignalPreset {
        STRONG("Signal: Strong (92%)", 92, false),
        GOOD("Signal: Good (64%)", 64, false),
        WEAK("Signal: Weak (26%)", 26, false),
        OFFLINE("Signal: Offline (0%)", 0, false),
        JAMMED("Signal: Jammed", 18, true);

        final String label;
        final int percent;
        final boolean jammed;
        SignalPreset(String label, int percent, boolean jammed) {
            this.label = label;
            this.percent = percent;
            this.jammed = jammed;
        }
        @Override public String toString() { return label; }
    }

    private Scene activeScene = Scene.DUAL_WORKSPACE;
    private SignalPreset signalPreset = SignalPreset.STRONG;
    private int scaleOverride = 0; // 0 = auto-fit, 1..4 = fixed integer scale

    private RadioChannel radioChannel = new RadioChannel(5, 0, true, 80);
    private boolean radioMsgMode = false;
    private boolean radioPttHeld = false;
    private final MultiTapKeypad radioComposer = new MultiTapKeypad(96);
    private final List<TacticalRadioView.SmsEntry> smsLog = new ArrayList<>(List.of(
            new TacticalRadioView.SmsEntry("BRAVO2", "CONTACT RIDGE N", false, 84, false),
            new TacticalRadioView.SmsEntry("YOU", "COPY MOVING", true, 92, false)
    ));

    private String activeTabletTab = "cfg";
    private final TacticalUiConfig uiConfig = new TacticalUiConfig();
    private final WorkspaceLayoutState workspaceState = new WorkspaceLayoutState(WorkspaceLayoutMode.SPLIT);

    private PixelSurface surface = new PixelSurface(680, 360);
    private int hoverX = -1, hoverY = -1;
    private String hoveredId;
    private String pressedId;

    // Interactive layout offsets in the current surface
    private int radioOffX, radioOffY, radioDrawW, radioDrawH;
    private int tabletOffX, tabletOffY;

    public static void main(String[] args) throws Exception {
        for (int i = 0; i < args.length; i++) {
            if ("--export".equals(args[i]) && i + 1 < args.length) {
                File outDir = new File(args[i + 1]);
                outDir.mkdirs();
                exportAllSnapshots(outDir);
                System.out.println("Exported UX sandbox previews to: " + outDir.getAbsolutePath());
                return;
            }
        }
        SwingUtilities.invokeLater(() -> new TacticalUxSandbox().launchWindow());
    }

    /** Renders high-res pixel-accurate PNG snapshots of every device & state for quick visual review. */
    public static void exportAllSnapshots(File outDir) throws IOException {
        TacticalUxSandbox sb = new TacticalUxSandbox();

        // 1. Radio Handset (strong green bars + mobile T9 letters)
        sb.activeScene = Scene.RADIO_ONLY;
        sb.signalPreset = SignalPreset.STRONG;
        sb.renderCurrentScene(190, 284);
        writeScaledPng(sb.surface, 3, new File(outDir, "ux_radio.png"));

        // 2. Tablet EUD (CFG tab, offline red icon, consistent [-] and [X])
        sb.activeScene = Scene.TABLET_ONLY;
        sb.activeTabletTab = "cfg";
        sb.signalPreset = SignalPreset.OFFLINE;
        sb.renderCurrentScene(510, 362);
        writeScaledPng(sb.surface, 2, new File(outDir, "ux_tablet_cfg.png"));

        // 3. Compact Minimap HUD (3 signal states: green, amber, red offline!)
        sb.activeScene = Scene.MINIMAP_SHOWCASE;
        sb.renderCurrentScene(480, 196);
        writeScaledPng(sb.surface, 2, new File(outDir, "ux_minimap_states.png"));

        // 4. Full Dual-Pane Workspace (Radio + Tablet MAP tab, exact equal height & consistent [-] on both panes)
        sb.activeScene = Scene.DUAL_WORKSPACE;
        sb.activeTabletTab = "map";
        sb.signalPreset = SignalPreset.STRONG;
        sb.renderCurrentScene(736, 366);
        writeScaledPng(sb.surface, 2, new File(outDir, "ux_workspace_split.png"));

        // 5. Canonical Monitor Bezel (Wall Radar Focus) + Industrial Machine Console
        sb.activeScene = Scene.MONITOR_AND_CONSOLE;
        sb.renderCurrentScene(660, 320);
        writeScaledPng(sb.surface, 2, new File(outDir, "ux_monitor_console.png"));
    }

    private static void writeScaledPng(PixelSurface src, int scale, File file) throws IOException {
        int sw = src.width() * scale;
        int sh = src.height() * scale;
        BufferedImage img = new BufferedImage(sw, sh, BufferedImage.TYPE_INT_ARGB);
        int[] raw = src.pixels();
        int w = src.width();
        int h = src.height();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = raw[y * w + x];
                for (int dy = 0; dy < scale; dy++) {
                    for (int dx = 0; dx < scale; dx++) {
                        img.setRGB(x * scale + dx, y * scale + dy, argb);
                    }
                }
            }
        }
        ImageIO.write(img, "PNG", file);
    }

    private void launchWindow() {
        JFrame frame = new JFrame("Modern Warfare — Tactical UX Sandbox (No Minecraft)");
        frame.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        frame.setLayout(new BorderLayout());

        SandboxPanel canvasPanel = new SandboxPanel();

        JToolBar bar = new JToolBar();
        bar.setFloatable(false);

        JComboBox<Scene> sceneBox = new JComboBox<>(Scene.values());
        sceneBox.addActionListener(e -> {
            activeScene = (Scene) sceneBox.getSelectedItem();
            canvasPanel.repaint();
        });

        JComboBox<SignalPreset> sigBox = new JComboBox<>(SignalPreset.values());
        sigBox.addActionListener(e -> {
            signalPreset = (SignalPreset) sigBox.getSelectedItem();
            canvasPanel.repaint();
        });

        String[] scaleLabels = {"Scale: Auto", "Scale: 1x", "Scale: 2x", "Scale: 3x"};
        JComboBox<String> scaleBox = new JComboBox<>(scaleLabels);
        scaleBox.setSelectedIndex(2);
        scaleOverride = 2;
        scaleBox.addActionListener(e -> {
            scaleOverride = scaleBox.getSelectedIndex();
            canvasPanel.repaint();
        });

        JButton pwrBtn = new JButton("Toggle Radio PWR");
        pwrBtn.addActionListener(e -> {
            radioChannel = radioChannel.togglePower();
            canvasPanel.repaint();
        });

        JButton exportBtn = new JButton("Export PNGs");
        exportBtn.addActionListener(e -> {
            try {
                File out = new File("build/ux-previews");
                out.mkdirs();
                exportAllSnapshots(out);
                frame.setTitle("Modern Warfare — UX Sandbox (Exported to " + out.getPath() + ")");
            } catch (IOException ex) {
                throw new java.io.UncheckedIOException("Failed to export UX preview PNGs", ex);
            }
        });

        bar.add(new JLabel(" View: "));
        bar.add(sceneBox);
        bar.addSeparator();
        bar.add(sigBox);
        bar.addSeparator();
        bar.add(scaleBox);
        bar.addSeparator();
        bar.add(pwrBtn);
        bar.addSeparator();
        bar.add(exportBtn);

        frame.add(bar, BorderLayout.NORTH);
        frame.add(canvasPanel, BorderLayout.CENTER);
        frame.setSize(1280, 800);
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);

        Timer blinkTimer = new Timer(420, e -> canvasPanel.repaint());
        blinkTimer.start();
    }

    private void renderCurrentScene(int surfW, int surfH) {
        if (surface.width() != surfW || surface.height() != surfH) {
            surface = new PixelSurface(surfW, surfH);
        }
        // Subtle simulated military backdrop gradient
        surface.beginFrame(0xFF14181A);
        for (int y = 0; y < surfH; y++) {
            int shade = 18 + (y * 14) / Math.max(1, surfH);
            surface.drawHLine(0, y, surfW, 0xFF000000 | (shade << 16) | ((shade + 3) << 8) | (shade + 2));
        }

        switch (activeScene) {
            case DUAL_WORKSPACE -> renderDualWorkspace(surface);
            case RADIO_ONLY -> renderRadioOnly(surface);
            case TABLET_ONLY -> renderTabletOnly(surface);
            case MONITOR_AND_CONSOLE -> renderMonitorAndConsole(surface);
            case MINIMAP_SHOWCASE -> renderMinimapShowcase(surface);
            case WIDGET_GALLERY -> renderWidgetGallery(surface);
        }

        if (hoverX >= 0 && hoverY >= 0) {
            String tip = surface.tooltipAt(hoverX, hoverY);
            if (tip != null) {
                TacticalChrome.drawTooltip(surface, hoverX, hoverY, tip);
            }
        }
    }

    private void renderDualWorkspace(PixelSurface dst) {
        int tw = WorkspaceLayoutState.TABLET_CANVAS_W;
        int th = WorkspaceLayoutState.TABLET_CANVAS_H;
        int gap = 12;

        WorkspaceLayoutMode mode = workspaceState.preferredMode();
        if (mode == WorkspaceLayoutMode.SPLIT) {
            // Scale radio cleanly to match the tablet's exact height (mirroring WorkspaceLayoutState)
            int scaledRadioW = (int) Math.round(th * WorkspaceLayoutState.RADIO_ASPECT);
            int totalW = scaledRadioW + gap + tw;
            int startX = Math.max(8, (dst.width() - totalW) / 2);
            int sharedY = Math.max(8, (dst.height() - th) / 2);
            radioOffX = startX;
            radioOffY = sharedY;
            tabletOffX = startX + scaledRadioW + gap;
            tabletOffY = sharedY;

            blitRadioScaled(dst, radioOffX, radioOffY, scaledRadioW, th, "-", true);
            renderTabletInto(dst, tabletOffX, tabletOffY, "-", true);
        } else if (mode == WorkspaceLayoutMode.TABLET_ONLY) {
            tabletOffX = (dst.width() - tw) / 2;
            tabletOffY = (dst.height() - th) / 2;
            renderTabletInto(dst, tabletOffX, tabletOffY, "-", true);
            drawEdgePullTab(dst, 2, (dst.height() - 90) / 2, 18, 90, true, "RADIO", "ws:restore_radio");
        } else {
            int rw = TacticalRadioView.CANVAS_W;
            int rh = TacticalRadioView.CANVAS_H;
            radioOffX = (dst.width() - rw) / 2;
            radioOffY = (dst.height() - rh) / 2;
            blitRadio(dst, radioOffX, radioOffY, "-", true);
            drawEdgePullTab(dst, dst.width() - 20, (dst.height() - 78) / 2, 18, 78, false, "EUD", "ws:restore_tablet");
        }
    }

    private void renderRadioOnly(PixelSurface dst) {
        radioOffX = (dst.width() - TacticalRadioView.CANVAS_W) / 2;
        radioOffY = (dst.height() - TacticalRadioView.CANVAS_H) / 2;
        blitRadio(dst, radioOffX, radioOffY, "-", true);
    }

    private void renderTabletOnly(PixelSurface dst) {
        tabletOffX = (dst.width() - 485) / 2;
        tabletOffY = (dst.height() - 337) / 2;
        renderTabletInto(dst, tabletOffX, tabletOffY, "-", true);
    }

    private void renderMonitorAndConsole(PixelSurface dst) {
        // Left: Canonical Wall-Mounted Military Monitor Bezel (Radar Focus Mode)
        int mx = 16, my = 24, mw = 396, mh = 276;
        dst.drawCenteredText(mx + mw / 2, my - 11, "WALL MONITOR BEZEL (RADAR / STRIKE / TELEMETRY)", TacticalTheme.MUTED, 1);
        TacticalChrome.Rect scr = TacticalChrome.drawMonitorChassis(
                dst, mx, my, mw, mh, 12, 16, 12, true,
                "mon:close", "Close Monitor Focus", hoveredId, pressedId);
        dst.fillRect(scr.x(), scr.y(), scr.w(), scr.h(), TacticalTheme.SCREEN_BG);
        dst.fillRect(scr.x(), scr.y(), scr.w(), 14, TacticalTheme.SCREEN_HEADER);
        dst.drawHLine(scr.x(), scr.y() + 14, scr.w(), TacticalTheme.SCREEN_BORDER_DIM);
        dst.drawText(scr.x() + 5, scr.y() + 4, "AIR SEARCH RADAR // SECTOR NORTH", TacticalTheme.GREEN, 1);
        dst.drawRightText(scr.x() + scr.w() - 5, scr.y() + 4, "ONLINE", TacticalTheme.CYAN, 1);

        int cx = scr.x() + scr.w() / 2;
        int cy = scr.y() + 15 + (scr.h() - 15) / 2;
        int rad = Math.min(scr.w(), scr.h() - 24) / 2 - 8;
        dst.drawCircle(cx, cy, rad, TacticalTheme.SCREEN_BORDER_DIM);
        dst.drawCircle(cx, cy, (rad * 2) / 3, TacticalTheme.SCREEN_BORDER_DIM);
        dst.drawCircle(cx, cy, rad / 3, TacticalTheme.SCREEN_BORDER_DIM);
        dst.drawHLine(cx - rad, cy, rad * 2, 0x4422503D);
        dst.drawVLine(cx, cy - rad, rad * 2, 0x4422503D);
        dst.drawRadarSweep(cx, cy, rad, 52f, TacticalTheme.GREEN);
        dst.fillDiamond(cx + 36, cy - 28, 3, TacticalTheme.RED);
        dst.drawText(cx + 42, cy - 31, "BOGEY-01", TacticalTheme.RED, 1);
        dst.applyScanlines(scr.x(), scr.y(), scr.w(), scr.h());

        // Right: Canonical Industrial Machine Console Container Chassis
        int cx0 = mx + mw + 22;
        int cw = 204, ch = 206;
        int cy0 = my + (mh - ch) / 2;
        dst.drawCenteredText(cx0 + cw / 2, cy0 - 11, "INDUSTRIAL CONSOLE BEZEL", TacticalTheme.MUTED, 1);
        TacticalChrome.drawContainerChassis(dst, cx0, cy0, cw, ch, 104);
        dst.drawText(cx0 + 8, cy0 + 6, "COAL GENERATOR", TacticalTheme.GREEN, 1);
        dst.fillRect(cx0 + cw - 52, cy0 + 4, 44, 11, TacticalTheme.GREEN_DIM);
        dst.drawRect(cx0 + cw - 52, cy0 + 4, 44, 11, TacticalTheme.GREEN);
        dst.drawCenteredText(cx0 + cw - 30, cy0 + 6, "ACTIVE", TacticalTheme.GREEN, 1);

        // Hardware power toggle inside machine bay
        TacticalChrome.drawHardwareKey(dst, "con:pwr", cx0 + 12, cy0 + 42, 42, 18, "ON", null,
                TacticalTheme.KeyStyle.GREEN_LIT, 0, "con:pwr".equals(hoveredId), "con:pwr".equals(pressedId),
                "Toggle Generator Power");
        dst.drawBar(cx0 + 68, cy0 + 44, 120, 10, 0.78f, TacticalTheme.GREEN,
                TacticalTheme.SCREEN_BG, TacticalTheme.SCREEN_BORDER_DIM);
        dst.drawText(cx0 + 68, cy0 + 32, "OUT +40 FE/T", TacticalTheme.GREEN, 1);
        dst.drawText(cx0 + 68, cy0 + 60, "31,200 / 40K E", TacticalTheme.WHITE, 1);
        dst.drawText(cx0 + 12, cy0 + 112, "INVENTORY", TacticalTheme.MUTED, 1);
        // Sample inventory slot grid
        for (int row = 0; row < 4; row++) {
            for (int col = 0; col < 9; col++) {
                int sx = cx0 + 12 + col * 20;
                int sy = cy0 + 124 + row * 19;
                dst.fillRect(sx - 1, sy - 1, 18, 18, TacticalTheme.OUTLINE);
                dst.fillRect(sx, sy, 16, 16, 0xFF101C17);
                dst.drawRect(sx, sy, 16, 16, 0xFF284D3D);
            }
        }
    }

    private void renderMinimapShowcase(PixelSurface dst) {
        int[] sigs = {92, 32, 0};
        boolean[] jams = {false, false, false};
        String[] titles = {"STRONG SIGNAL (GREEN)", "WEAK SIGNAL (AMBER)", "OFFLINE (RED ICON)"};

        int mapSz = 114;
        int bezel = TacticalUiConfig.MINIMAP_BEZEL_PX;
        int w = mapSz + bezel * 2;
        int h = bezel * 2 + TacticalUiConfig.MINIMAP_TOP_BAR_H + 1 + mapSz + TacticalUiConfig.MINIMAP_BOT_BAR_H + 1;
        int gap = 18;
        int startX = (dst.width() - (w * 3 + gap * 2)) / 2;
        int startY = (dst.height() - h) / 2 + 6;

        for (int i = 0; i < 3; i++) {
            int ox = startX + i * (w + gap);
            dst.drawCenteredText(ox + w / 2, startY - 11, titles[i], TacticalTheme.MUTED, 1);
            renderSampleMinimap(dst, ox, startY, w, h, mapSz, sigs[i], jams[i]);
        }
    }

    private void renderSampleMinimap(PixelSurface dst, int ox, int oy, int w, int h, int mapSz,
                                     int sigPct, boolean jammed) {
        TacticalChrome.Rect scr = TacticalChrome.drawMiniTabletChassis(dst, ox, oy, w, h, TacticalUiConfig.MINIMAP_BEZEL_PX);
        int sx = scr.x(), sy = scr.y(), sw = scr.w(), sh = scr.h();
        dst.fillRect(sx, sy, sw, sh, TacticalTheme.SCREEN_BG);

        // Top Screen Bar: Channel left, Classic Mobile Signal Icon right
        int topH = TacticalUiConfig.MINIMAP_TOP_BAR_H;
        dst.fillRect(sx, sy, sw, topH, TacticalTheme.SCREEN_HEADER);
        dst.drawHLine(sx, sy + topH, sw, TacticalTheme.SCREEN_BORDER_DIM);

        int bars = sw >= 100 ? 5 : 4;
        int sigW = TacticalChrome.signalIconWidth(bars);
        TacticalChrome.drawSignalIcon(dst, sx + sw - 3, sy + topH - 2, 8, bars, sigPct, jammed);
        String chLbl = String.format("CH%02d %s", radioChannel.activeChannel(), radioChannel.channelTag());
        dst.drawText(sx + 3, sy + 2, PixelFont.truncate(chLbl, sw - sigW - 10, 1), TacticalTheme.CYAN, 1);

        // Simulated terrain + 16x16 chunk grid
        int mx = sx;
        int my = sy + topH + 1;
        drawMockTerrain(dst, mx, my, mapSz, mapSz, uiConfig.minimapShowGrid(), false);

        // Cardinal ticks + player center arrow
        int midX = mx + mapSz / 2;
        int midY = my + mapSz / 2;
        dst.fillRect(midX - 4, my + 1, 9, 8, 0xAA08110C);
        dst.drawText(midX - 2, my + 2, "N", TacticalTheme.RED, 1);
        dst.drawText(midX - 2, my + mapSz - 8, "S", TacticalTheme.MUTED, 1);
        dst.drawText(mx + 2, midY - 3, "W", TacticalTheme.MUTED, 1);
        dst.drawText(mx + mapSz - 7, midY - 3, "E", TacticalTheme.MUTED, 1);
        dst.drawCircle(midX, midY, 3, TacticalTheme.GREEN);
        dst.drawLine(midX, midY, midX - 4, midY - 4, TacticalTheme.WHITE);

        // Bottom Screen Bar: 2D Coords + [TAB]
        int fy = my + mapSz;
        dst.drawHLine(sx, fy, sw, TacticalTheme.SCREEN_BORDER_DIM);
        dst.fillRect(sx, fy + 1, sw, Math.max(0, sy + sh - (fy + 1)), TacticalTheme.SCREEN_HEADER);
        dst.drawText(sx + 3, fy + 3, "6523, 2361", TacticalTheme.GREEN_MID, 1);
        dst.drawRightText(sx + sw - 3, fy + 3, "[TAB]", TacticalTheme.MUTED, 1);

        dst.applyScanlines(sx, sy, sw, sh);
    }

    private void renderWidgetGallery(PixelSurface dst) {
        TacticalChrome.Rect scr = TacticalChrome.drawTabletChassis(
                dst, 20, 14, dst.width() - 40, dst.height() - 28,
                true, "gal:min", "<<", "Minimise", "gal:close", "Close", hoveredId, pressedId);
        dst.fillRect(scr.x(), scr.y(), scr.w(), scr.h(), TacticalTheme.SCREEN_BG);
        dst.drawText(scr.x() + 10, scr.y() + 8, "TACTICAL UX FRAMEWORK // HARDWARE WIDGET GALLERY", TacticalTheme.GREEN, 1);
        dst.drawHLine(scr.x() + 10, scr.y() + 20, scr.w() - 20, TacticalTheme.SCREEN_BORDER_DIM);

        // Key styles showcase
        int ky = scr.y() + 34;
        int kx = scr.x() + 12;
        TacticalTheme.KeyStyle[] styles = TacticalTheme.KeyStyle.values();
        for (TacticalTheme.KeyStyle st : styles) {
            String id = "gal:key:" + st.name();
            TacticalChrome.drawHardwareKey(dst, id, kx, ky, 66, 20, st.name().replace("_", " "), null,
                    st, 0, id.equals(hoveredId), id.equals(pressedId), "Hardware Key Style: " + st.name());
            kx += 72;
        }

        // Signal states showcase
        int sy = ky + 42;
        dst.drawText(scr.x() + 12, sy, "CLASSIC MOBILE SIGNAL STATES:", TacticalTheme.CYAN, 1);
        int[] samples = {95, 70, 50, 30, 14, 0};
        String[] labels = {"5 BAR", "4 BAR", "3 BAR", "2 BAR", "1 BAR", "OFFLINE"};
        for (int i = 0; i < samples.length; i++) {
            int bx = scr.x() + 16 + i * 68;
            dst.fillRect(bx, sy + 14, 54, 24, TacticalTheme.SCREEN_HEADER);
            dst.drawRect(bx, sy + 14, 54, 24, TacticalTheme.SCREEN_BORDER_DIM);
            TacticalChrome.drawSignalIcon(dst, bx + 36, sy + 30, 10, 5, samples[i], false);
            dst.drawCenteredText(bx + 27, sy + 42, labels[i], TacticalTheme.MUTED, 1);
        }
        dst.applyScanlines(scr.x(), scr.y(), scr.w(), scr.h());
    }

    private void blitRadio(PixelSurface dst, int ox, int oy, String minLabel, boolean showClose) {
        blitRadioScaled(dst, ox, oy, TacticalRadioView.CANVAS_W, TacticalRadioView.CANVAS_H, minLabel, showClose);
    }

    private void blitRadioScaled(PixelSurface dst, int ox, int oy, int dw, int dh,
                                 String minLabel, boolean showClose) {
        radioDrawW = dw;
        radioDrawH = dh;
        PixelSurface rs = new PixelSurface(TacticalRadioView.CANVAS_W, TacticalRadioView.CANVAS_H);
        String localHover = null;
        if (hoverX >= ox && hoverX < ox + dw && hoverY >= oy && hoverY < oy + dh) {
            localHover = hoveredId;
        }
        boolean blink = ((System.currentTimeMillis() / 420L) & 1L) == 0L;
        TacticalRadioView.State st = new TacticalRadioView.State(
                true, radioChannel, null,
                signalPreset.percent, signalPreset.jammed,
                radioPttHeld, radioMsgMode, radioComposer.text(), radioComposer.uppercase(),
                smsLog, true, blink, minLabel, showClose, localHover, pressedId);
        TacticalRadioView.render(rs, st);
        compositeScaled(dst, rs, ox, oy, dw, dh);
    }

    private void renderTabletInto(PixelSurface dst, int ox, int oy, String minLabel, boolean showClose) {
        int tw = 485;
        int th = 337;
        TacticalChrome.Rect scr = TacticalChrome.drawTabletChassis(
                dst, ox, oy, tw, th, true,
                "eud:hdr_act", minLabel, "Shift Layout Right\nRestore Radio / Hide Tablet",
                showClose ? "eud:close" : null, "Close Tactical Workspace",
                hoveredId, pressedId);

        int sx = scr.x(), sy = scr.y(), sw = scr.w(), sh = scr.h();
        dst.fillRect(sx, sy, sw, sh, TacticalTheme.SCREEN_BG);
        dst.drawRect(sx, sy, sw, sh, TacticalTheme.SCREEN_BORDER_DIM);

        // Top Screen Status Bar: Callsign left, Channel + Signal Icon right
        dst.fillRect(sx + 1, sy + 1, sw - 2, 15, TacticalTheme.SCREEN_HEADER);
        dst.drawHLine(sx + 1, sy + 16, sw - 2, TacticalTheme.SCREEN_BORDER_DIM);
        dst.drawText(sx + 6, sy + 5, "PLAYER698", TacticalTheme.CYAN, 1);

        int sigRightX = sx + sw - 6;
        TacticalChrome.drawSignalIcon(dst, sigRightX, sy + 13, 10, 5, signalPreset.percent, signalPreset.jammed);
        int sigW = TacticalChrome.signalIconWidth(5);
        String chLabel = String.format("CH%02d %s", radioChannel.activeChannel(), radioChannel.channelTag());
        dst.drawRightText(sigRightX - sigW - 10, sy + 5, chLabel, TacticalTheme.CYAN, 1);

        // App Tabs
        dst.fillRect(sx + 1, sy + 17, sw - 2, 16, 0xFF0A1612);
        dst.drawHLine(sx + 1, sy + 33, sw - 2, TacticalTheme.SCREEN_BORDER_DIM);
        String[] tabs = {"map", "team", "net", "cfg"};
        String[] labels = {"MAP", "TEAM", "NET", "CFG"};
        int[] accents = {TacticalTheme.GREEN, TacticalTheme.CYAN, TacticalTheme.AMBER, TacticalTheme.GREEN_MID};
        int tx = sx + 5;
        for (int i = 0; i < tabs.length; i++) {
            String tid = "eud:app:" + tabs[i];
            dst.button(tid, tx, sy + 19, 48, 12, labels[i], accents[i],
                    tabs[i].equals(activeTabletTab), tid.equals(hoveredId), 1,
                    "Switch to " + labels[i] + " App");
            tx += 52;
        }

        int vx = sx + 1, vy = sy + 34, vw = sw - 2, vh = sh - 35;
        if ("cfg".equals(activeTabletTab)) {
            renderMockCfgApp(dst, vx, vy, vw, vh);
        } else {
            renderMockMapApp(dst, vx, vy, vw, vh);
        }
        dst.applyScanlines(sx, sy, sw, sh);
    }

    private void renderMockCfgApp(PixelSurface c, int x, int y, int w, int h) {
        int px = x + 10, py = y + 8, pw = w - 20;
        c.fillRect(px, py, pw, h - 16, TacticalTheme.SCREEN_PANEL);
        c.drawRect(px, py, pw, h - 16, TacticalTheme.SCREEN_BORDER_DIM);

        int rx = px + 10, rw = pw - 20, ry = py + 8;
        c.drawText(rx, ry, "TACTICAL MINIMAP SETTINGS", TacticalTheme.GREEN, 1);
        c.drawRightText(rx + rw, ry, "LIVE: 76X89 GUI (288PX)", TacticalTheme.MUTED, 1);
        ry += 14;
        c.drawHLine(rx, ry, rw, TacticalTheme.SCREEN_BORDER_DIM);
        ry += 10;

        drawCfgRow(c, rx, ry, rw - 86, "MINIMAP HUD OVERLAY", "Show tactical minimap when Tablet is equipped");
        c.button("cfg:vis", rx + rw - 78, ry, 78, 15, uiConfig.minimapVisible() ? "ENABLED" : "HIDDEN",
                uiConfig.minimapVisible() ? TacticalTheme.GREEN : TacticalTheme.RED,
                uiConfig.minimapVisible(), "cfg:vis".equals(hoveredId), 1, "Toggle minimap overlay");
        ry += 23;

        int ctrlX = rx + rw - 110;
        drawCfgRow(c, rx, ry, rw - 118, "MINIMAP SCALE", "Physical size independent of Minecraft GUI scale");
        c.button("cfg:sc_dn", ctrlX, ry, 22, 15, "-", TacticalTheme.CYAN, false, "cfg:sc_dn".equals(hoveredId), 1, "Scale -10%");
        c.fillRect(ctrlX + 25, ry, 60, 15, TacticalTheme.SCREEN_BG);
        c.drawRect(ctrlX + 25, ry, 60, 15, TacticalTheme.SCREEN_BORDER_DIM);
        c.drawCenteredText(ctrlX + 55, ry + 4, (int) Math.round(uiConfig.minimapScale() * 100) + "%", TacticalTheme.WHITE, 1);
        c.button("cfg:sc_up", ctrlX + 88, ry, 22, 15, "+", TacticalTheme.CYAN, false, "cfg:sc_up".equals(hoveredId), 1, "Scale +10%");
        ry += 23;

        drawCfgRow(c, rx, ry, rw - 118, "MINIMAP ZOOM SPAN", "Terrain width visible across the minimap");
        c.button("cfg:zm_dn", ctrlX, ry, 22, 15, "-", TacticalTheme.GREEN, false, "cfg:zm_dn".equals(hoveredId), 1, "Zoom in");
        c.fillRect(ctrlX + 25, ry, 60, 15, TacticalTheme.SCREEN_BG);
        c.drawRect(ctrlX + 25, ry, 60, 15, TacticalTheme.SCREEN_BORDER_DIM);
        c.drawCenteredText(ctrlX + 55, ry + 4, uiConfig.minimapZoomBlocks() + "M", TacticalTheme.WHITE, 1);
        c.button("cfg:zm_up", ctrlX + 88, ry, 22, 15, "+", TacticalTheme.GREEN, false, "cfg:zm_up".equals(hoveredId), 1, "Zoom out");
        ry += 23;

        drawCfgRow(c, rx, ry, rw - 100, "MINIMAP CORNER", "Screen anchor position for HUD minimap");
        c.button("cfg:corner", rx + rw - 92, ry, 92, 15, uiConfig.minimapCorner().label(),
                TacticalTheme.CYAN, false, "cfg:corner".equals(hoveredId), 1, "Cycle minimap corner");
        ry += 23;

        drawCfgRow(c, rx, ry, rw - 100, "MINIMAP DIRECTION", "What is at the top: the way ahead of you, or north");
        c.button("cfg:turns", rx + rw - 92, ry, 92, 15, uiConfig.minimapTurns() ? "AHEAD UP" : "NORTH UP",
                TacticalTheme.CYAN, false, "cfg:turns".equals(hoveredId), 1, "Turn the minimap or keep north up");
        ry += 23;

        drawCfgRow(c, rx, ry, rw - 86, "MINIMAP CHUNK GRID", "Draw 16x16 chunk boundaries on the HUD minimap");
        c.button("cfg:grid", rx + rw - 78, ry, 78, 15, uiConfig.minimapShowGrid() ? "ON" : "OFF",
                uiConfig.minimapShowGrid() ? TacticalTheme.GREEN : TacticalTheme.MUTED,
                uiConfig.minimapShowGrid(), "cfg:grid".equals(hoveredId), 1, "Toggle chunk grid");
        ry += 23;

        drawCfgRow(c, rx, ry, rw - 86, "MINIMAP COORDINATES", "Show 2D X, Z coordinates bar inside the minimap");
        c.button("cfg:coords", rx + rw - 78, ry, 78, 15, uiConfig.minimapShowCoords() ? "ON" : "OFF",
                uiConfig.minimapShowCoords() ? TacticalTheme.GREEN : TacticalTheme.MUTED,
                uiConfig.minimapShowCoords(), "cfg:coords".equals(hoveredId), 1, "Toggle coordinates bar");

        int by = py + h - 38;
        c.drawHLine(rx, by - 6, rw, TacticalTheme.SCREEN_BORDER_DIM);
        c.drawText(rx, by + 3, "CHANGES APPLY IMMEDIATELY AND SAVE AUTOMATICALLY", TacticalTheme.MUTED, 1);
        c.button("cfg:reset", rx + rw - 98, by, 98, 15, "RESET DEFAULTS",
                TacticalTheme.AMBER, false, "cfg:reset".equals(hoveredId), 1, "Reset defaults");
    }

    private static void drawCfgRow(PixelSurface c, int x, int y, int maxW, String title, String desc) {
        c.drawText(x, y + 1, PixelFont.truncate(title, maxW, 1), TacticalTheme.WHITE, 1);
        c.drawText(x, y + 10, PixelFont.truncate(desc, maxW, 1), TacticalTheme.MUTED, 1);
    }

    private void renderMockMapApp(PixelSurface c, int x, int y, int w, int h) {
        int drawerW = 122;
        int mapW = w - drawerW - 6;
        drawMockTerrain(c, x + 2, y + 2, mapW, h - 4, true, true);
        c.drawRect(x + 2, y + 2, mapW, h - 4, TacticalTheme.SCREEN_BORDER_DIM);

        int dx = x + mapW + 4;
        c.fillRect(dx, y + 2, drawerW, h - 4, TacticalTheme.SCREEN_PANEL);
        c.drawRect(dx, y + 2, drawerW, h - 4, TacticalTheme.SCREEN_BORDER_DIM);
        c.drawText(dx + 6, y + 8, "POI INTEL", TacticalTheme.GREEN, 1);
        c.drawHLine(dx + 4, y + 19, drawerW - 8, TacticalTheme.SCREEN_BORDER_DIM);
        c.drawText(dx + 6, y + 26, "TGT-01 SAM SITE", TacticalTheme.RED, 1);
        c.drawText(dx + 6, y + 37, "X: 6590  Z: 2310", TacticalTheme.MUTED, 1);
        c.drawText(dx + 6, y + 48, "PRI: HIGH  AGE: 2M", TacticalTheme.AMBER, 1);
    }

    private static void drawMockTerrain(PixelSurface c, int x, int y, int w, int h, boolean grid, boolean pois) {
        c.setClip(x, y, w, h);
        c.fillRect(x, y, w, h, 0xFF0A120F);
        int cell = 24;
        for (int py = 0; py < h; py++) {
            for (int px = 0; px < w; px++) {
                double n = Math.sin((px + 17) * 0.045) * Math.cos((py + 9) * 0.045)
                        + 0.4 * Math.sin((px - py) * 0.08);
                int col;
                if (n < -0.55) {
                    col = 0xFF1D384C; // desaturated river/water
                } else if (n < 0.15) {
                    col = ((px + py) & 2) == 0 ? 0xFF283E2B : 0xFF2D4530; // military grass
                } else if (n < 0.55) {
                    col = 0xFF394A35; // hills
                } else {
                    col = 0xFF4C514B; // rocky ridge
                }
                c.setOpaquePixelUnchecked(x + px, y + py, col);
            }
        }
        if (grid) {
            for (int gx = x + cell; gx < x + w; gx += cell) {
                c.drawVLine(gx, y, h, 0x44329E5A);
            }
            for (int gy = y + cell; gy < y + h; gy += cell) {
                c.drawHLine(x, gy, w, 0x44329E5A);
            }
        }
        if (pois) {
            int px1 = x + w / 2 + 34, py1 = y + h / 2 - 22;
            c.fillDiamond(px1, py1, 4, TacticalTheme.RED);
            c.drawDiamond(px1, py1, 5, TacticalTheme.WHITE);
            int px2 = x + w / 2 - 28, py2 = y + h / 2 + 18;
            c.drawCircle(px2, py2, 4, TacticalTheme.CYAN);
            c.fillCircle(x + w / 2, y + h / 2, 2, TacticalTheme.GREEN);
        }
        c.clearClip();
    }

    private void drawEdgePullTab(PixelSurface s, int x, int y, int w, int h,
                                 boolean leftSide, String label, String id) {
        boolean hov = id.equals(hoveredId);
        s.fillRect(x, y, w, h, TacticalTheme.OUTLINE);
        s.fillRect(x + 1, y + 1, w - 2, h - 2, hov ? TacticalTheme.OLIVE_LIGHT : TacticalTheme.OLIVE_BASE);
        s.fillRect(x + 3, y + 3, w - 6, h - 6, TacticalTheme.SCREEN_BG);
        s.drawRect(x + 3, y + 3, w - 6, h - 6, hov ? TacticalTheme.WHITE : TacticalTheme.SCREEN_BORDER_DIM);
        s.drawCenteredText(x + w / 2, y + 6, leftSide ? ">" : "<", TacticalTheme.CYAN, 1);
        for (int i = 0; i < label.length(); i++) {
            s.drawCenteredText(x + w / 2, y + 18 + i * 9, label.substring(i, i + 1), TacticalTheme.GREEN, 1);
        }
        s.registerHit(id, x, y, w, h, "Restore " + label + " Pane");
    }

    private static void compositeScaled(PixelSurface dst, PixelSurface src, int ox, int oy, int dw, int dh) {
        int[] sp = src.pixels();
        int sw = src.width();
        int sh = src.height();
        for (int y = 0; y < dh; y++) {
            int sy = Math.min(sh - 1, (y * sh) / Math.max(1, dh));
            int row = sy * sw;
            for (int x = 0; x < dw; x++) {
                int sx = Math.min(sw - 1, (x * sw) / Math.max(1, dw));
                int argb = sp[row + sx];
                if ((argb >>> 24) != 0) {
                    dst.setPixel(ox + x, oy + y, argb);
                }
            }
        }
    }

    private String resolveHitAt(int sx, int sy) {
        // Check direct surface hits first
        String hit = surface.hitTest(sx, sy);
        if (hit != null) {
            return hit;
        }
        // Check radio sub-surface hits when radio is visible
        boolean radioVisible = activeScene == Scene.RADIO_ONLY
                || (activeScene == Scene.DUAL_WORKSPACE && workspaceState.preferredMode().showsRadio());
        if (radioVisible && radioDrawW > 0 && radioDrawH > 0) {
            int lx = ((sx - radioOffX) * TacticalRadioView.CANVAS_W) / radioDrawW;
            int ly = ((sy - radioOffY) * TacticalRadioView.CANVAS_H) / radioDrawH;
            if (lx >= 0 && lx < TacticalRadioView.CANVAS_W && ly >= 0 && ly < TacticalRadioView.CANVAS_H) {
                PixelSurface probe = new PixelSurface(TacticalRadioView.CANVAS_W, TacticalRadioView.CANVAS_H);
                TacticalRadioView.render(probe, new TacticalRadioView.State(
                        true, radioChannel, null, signalPreset.percent, signalPreset.jammed,
                        radioPttHeld, radioMsgMode, radioComposer.text(), radioComposer.uppercase(),
                        smsLog, true, true, "-", true, null, null));
                return probe.hitTest(lx, ly);
            }
        }
        return null;
    }

    private void handleAction(String hit) {
        if (hit == null) return;
        switch (hit) {
            case TacticalRadioView.ID_PWR -> radioChannel = radioChannel.togglePower();
            case TacticalRadioView.ID_MSG -> {
                if (radioChannel.poweredOn()) {
                    radioMsgMode = !radioMsgMode;
                    radioComposer.commitPending();
                }
            }
            case TacticalRadioView.ID_GRD -> radioChannel = radioChannel.toggleGuard();
            case TacticalRadioView.ID_CLR -> { if (radioMsgMode) radioComposer.backspace(); }
            case TacticalRadioView.ID_CH_DOWN -> radioChannel = radioChannel.prevChannel();
            case TacticalRadioView.ID_CH_UP -> radioChannel = radioChannel.nextChannel();
            case TacticalRadioView.ID_VOL_DOWN -> radioChannel = radioChannel.adjustVolume(-10);
            case TacticalRadioView.ID_VOL_UP -> radioChannel = radioChannel.adjustVolume(10);
            case TacticalRadioView.ID_STAR -> {
                if (radioMsgMode) radioComposer.toggleCase();
                else radioChannel = radioChannel.toggleGuard();
            }
            case TacticalRadioView.ID_ZERO -> { if (radioMsgMode) radioComposer.pressDigit(0, System.currentTimeMillis()); }
            case TacticalRadioView.ID_HASH -> {
                if (radioMsgMode) {
                    radioComposer.commitPending();
                    String txt = radioComposer.text().trim();
                    if (!txt.isEmpty()) {
                        smsLog.add(new TacticalRadioView.SmsEntry("YOU", txt, true, signalPreset.percent, signalPreset.jammed));
                        radioComposer.clear();
                    }
                } else {
                    radioMsgMode = true;
                }
            }
            case TacticalRadioView.ID_MIN -> workspaceState.minimiseLeft(true);
            case "eud:hdr_act" -> workspaceState.minimiseRight(true);
            case "ws:restore_radio" -> workspaceState.minimiseRight(true);
            case "ws:restore_tablet" -> workspaceState.minimiseLeft(true);
            case "cfg:vis" -> uiConfig.toggleMinimapVisible();
            case "cfg:sc_dn" -> uiConfig.adjustMinimapScale(-TacticalUiConfig.SCALE_STEP);
            case "cfg:sc_up" -> uiConfig.adjustMinimapScale(TacticalUiConfig.SCALE_STEP);
            case "cfg:zm_dn" -> uiConfig.stepMinimapZoom(-1);
            case "cfg:zm_up" -> uiConfig.stepMinimapZoom(1);
            case "cfg:corner" -> uiConfig.cycleMinimapCorner();
            case "cfg:turns" -> uiConfig.toggleMinimapTurns();
            case "cfg:grid" -> uiConfig.toggleMinimapShowGrid();
            case "cfg:coords" -> uiConfig.toggleMinimapShowCoords();
            case "cfg:reset" -> uiConfig.resetDefaults();
            default -> {
                if (hit.startsWith(TacticalRadioView.PREFIX_CH_PILL)) {
                    int ch = Integer.parseInt(hit.substring(TacticalRadioView.PREFIX_CH_PILL.length()));
                    radioChannel = radioChannel.withChannel(ch);
                } else if (hit.startsWith(TacticalRadioView.PREFIX_DIGIT)) {
                    int d = Integer.parseInt(hit.substring(TacticalRadioView.PREFIX_DIGIT.length()));
                    if (radioMsgMode) radioComposer.pressDigit(d, System.currentTimeMillis());
                    else if (d <= 8) radioChannel = radioChannel.withChannel(d);
                } else if (hit.startsWith("eud:app:")) {
                    activeTabletTab = hit.substring("eud:app:".length());
                }
            }
        }
    }

    private final class SandboxPanel extends JPanel {
        private int drawX, drawY, drawW, drawH;

        SandboxPanel() {
            setBackground(new Color(0x10, 0x13, 0x15));
            setFocusable(true);
            addMouseMotionListener(new MouseMotionAdapter() {
                @Override public void mouseMoved(MouseEvent e) {
                    updateHover(e.getX(), e.getY());
                    repaint();
                }
                @Override public void mouseDragged(MouseEvent e) {
                    updateHover(e.getX(), e.getY());
                    repaint();
                }
            });
            addMouseListener(new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) {
                    requestFocusInWindow();
                    updateHover(e.getX(), e.getY());
                    pressedId = hoveredId;
                    if (TacticalRadioView.ID_PTT.equals(pressedId)) {
                        radioPttHeld = true;
                    } else {
                        handleAction(pressedId);
                    }
                    repaint();
                }
                @Override public void mouseReleased(MouseEvent e) {
                    pressedId = null;
                    radioPttHeld = false;
                    repaint();
                }
            });
            addKeyListener(new KeyAdapter() {
                @Override public void keyTyped(KeyEvent e) {
                    if (radioMsgMode && radioChannel.poweredOn()) {
                        char c = e.getKeyChar();
                        if (c >= 32 && c < 127) {
                            radioComposer.typeChar(c);
                            repaint();
                        }
                    }
                }
                @Override public void keyPressed(KeyEvent e) {
                    if (radioMsgMode) {
                        if (e.getKeyCode() == KeyEvent.VK_BACK_SPACE) {
                            radioComposer.backspace();
                            repaint();
                        } else if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                            handleAction(TacticalRadioView.ID_HASH);
                            repaint();
                        } else if (e.getKeyCode() == KeyEvent.VK_ESCAPE) {
                            radioMsgMode = false;
                            repaint();
                        }
                    }
                }
            });
        }

        private void updateHover(int mx, int my) {
            if (drawW <= 0 || drawH <= 0) {
                hoverX = hoverY = -1;
                hoveredId = null;
                return;
            }
            int sx = (int) Math.floor(((mx - drawX) / (double) drawW) * surface.width());
            int sy = (int) Math.floor(((my - drawY) / (double) drawH) * surface.height());
            if (sx >= 0 && sx < surface.width() && sy >= 0 && sy < surface.height()) {
                hoverX = sx;
                hoverY = sy;
                hoveredId = resolveHitAt(sx, sy);
            } else {
                hoverX = hoverY = -1;
                hoveredId = null;
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Dimension sz = switch (activeScene) {
                case RADIO_ONLY -> new Dimension(190, 284);
                case TABLET_ONLY -> new Dimension(510, 362);
                case MONITOR_AND_CONSOLE -> new Dimension(660, 320);
                case MINIMAP_SHOWCASE -> new Dimension(480, 196);
                default -> new Dimension(736, 366);
            };
            renderCurrentScene(sz.width, sz.height);

            BufferedImage img = new BufferedImage(surface.width(), surface.height(), BufferedImage.TYPE_INT_ARGB);
            img.setRGB(0, 0, surface.width(), surface.height(), surface.pixels(), 0, surface.width());

            int pw = getWidth();
            int ph = getHeight();
            double sc = scaleOverride > 0
                    ? scaleOverride
                    : Math.min((double) (pw - 24) / surface.width(), (double) (ph - 24) / surface.height());
            sc = Math.max(0.5, sc);
            drawW = (int) Math.round(surface.width() * sc);
            drawH = (int) Math.round(surface.height() * sc);
            drawX = (pw - drawW) / 2;
            drawY = (ph - drawH) / 2;

            Graphics2D g2 = (Graphics2D) g;
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g2.drawImage(img, drawX, drawY, drawW, drawH, null);
        }
    }
}
