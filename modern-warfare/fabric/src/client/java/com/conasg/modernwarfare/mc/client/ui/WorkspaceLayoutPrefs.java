package com.conasg.modernwarfare.mc.client.ui;

import com.conasg.modernwarfare.core.ui.TacticalUiConfig;
import com.conasg.modernwarfare.core.ui.WorkspaceLayoutMode;
import com.conasg.modernwarfare.core.ui.WorkspaceLayoutState;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Lightweight client-side persistence for the Tactical Workspace layout, last active Tablet app,
 * and {@link TacticalUiConfig} (minimap scale, zoom, corner, toggles).
 */
public final class WorkspaceLayoutPrefs {

    private static final String FILE_NAME = "modern_warfare_ui.properties";
    private static final String KEY_MODE = "workspace_layout_mode";
    private static final String KEY_TABLET_APP = "tablet_active_app";
    private static final String KEY_MM_VISIBLE = "minimap_visible";
    private static final String KEY_MM_SCALE = "minimap_scale";
    private static final String KEY_MM_ZOOM = "minimap_zoom_blocks";
    private static final String KEY_MM_CORNER = "minimap_corner";
    private static final String KEY_MM_GRID = "minimap_show_grid";
    private static final String KEY_MM_COORDS = "minimap_show_coords";
    private static final String KEY_MM_TURNS = "minimap_turns";

    private static final WorkspaceLayoutState STATE = new WorkspaceLayoutState(WorkspaceLayoutMode.SPLIT);
    private static final TacticalUiConfig CONFIG = new TacticalUiConfig();
    private static String lastTabletAppId = "map";
    private static boolean loaded;

    private WorkspaceLayoutPrefs() {
    }

    public static WorkspaceLayoutState state() {
        ensureLoaded();
        return STATE;
    }

    public static TacticalUiConfig config() {
        ensureLoaded();
        return CONFIG;
    }

    public static String lastTabletAppId() {
        ensureLoaded();
        return lastTabletAppId;
    }

    public static void setLastTabletAppId(String appId) {
        ensureLoaded();
        if (appId != null && !appId.isBlank() && !appId.equals(lastTabletAppId)) {
            lastTabletAppId = appId;
            save();
        }
    }

    public static void save() {
        Path path = configPath();
        Properties props = new Properties();
        props.setProperty(KEY_MODE, STATE.preferredMode().id());
        props.setProperty(KEY_TABLET_APP, lastTabletAppId);
        props.setProperty(KEY_MM_VISIBLE, Boolean.toString(CONFIG.minimapVisible()));
        props.setProperty(KEY_MM_SCALE, String.format(java.util.Locale.ROOT, "%.2f", CONFIG.minimapScale()));
        props.setProperty(KEY_MM_ZOOM, Integer.toString(CONFIG.minimapZoomBlocks()));
        props.setProperty(KEY_MM_CORNER, CONFIG.minimapCorner().id());
        props.setProperty(KEY_MM_GRID, Boolean.toString(CONFIG.minimapShowGrid()));
        props.setProperty(KEY_MM_COORDS, Boolean.toString(CONFIG.minimapShowCoords()));
        props.setProperty(KEY_MM_TURNS, Boolean.toString(CONFIG.minimapTurns()));
        try {
            Path parent = path.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            try (OutputStream out = Files.newOutputStream(path)) {
                props.store(out, "Modern Warfare Tactical Workspace & Minimap preferences");
            }
        } catch (IOException ignored) {
            // Non-fatal client layout preference save failure
        }
    }

    private static void ensureLoaded() {
        if (loaded) {
            return;
        }
        loaded = true;
        Path path = configPath();
        if (!Files.isRegularFile(path)) {
            return;
        }
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(path)) {
            props.load(in);
            STATE.setPreferredMode(WorkspaceLayoutMode.fromId(props.getProperty(KEY_MODE)));
            String app = props.getProperty(KEY_TABLET_APP);
            if (app != null && !app.isBlank()) {
                lastTabletAppId = app.trim();
            }
            if (props.containsKey(KEY_MM_VISIBLE)) {
                CONFIG.setMinimapVisible(Boolean.parseBoolean(props.getProperty(KEY_MM_VISIBLE)));
            }
            if (props.containsKey(KEY_MM_SCALE)) {
                try {
                    CONFIG.setMinimapScale(Double.parseDouble(props.getProperty(KEY_MM_SCALE)));
                } catch (NumberFormatException ignored) {
                    // Keep default minimap scale on malformed property
                }
            }
            if (props.containsKey(KEY_MM_ZOOM)) {
                try {
                    CONFIG.setMinimapZoomBlocks(Integer.parseInt(props.getProperty(KEY_MM_ZOOM)));
                } catch (NumberFormatException ignored) {
                    // Keep default minimap zoom on malformed property
                }
            }
            if (props.containsKey(KEY_MM_CORNER)) {
                CONFIG.setMinimapCorner(TacticalUiConfig.MinimapCorner.fromId(props.getProperty(KEY_MM_CORNER)));
            }
            if (props.containsKey(KEY_MM_GRID)) {
                CONFIG.setMinimapShowGrid(Boolean.parseBoolean(props.getProperty(KEY_MM_GRID)));
            }
            if (props.containsKey(KEY_MM_COORDS)) {
                CONFIG.setMinimapShowCoords(Boolean.parseBoolean(props.getProperty(KEY_MM_COORDS)));
            }
            if (props.containsKey(KEY_MM_TURNS)) {
                CONFIG.setMinimapTurns(Boolean.parseBoolean(props.getProperty(KEY_MM_TURNS)));
            }
        } catch (IOException ignored) {
            // Fall back to default workspace layout on IO error
        }
    }

    private static Path configPath() {
        return FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);
    }
}
