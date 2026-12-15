package com.conasg.modernwarfare.core.ui;

/**
 * Three-state sliding focus mode for the unified Tactical Workspace (Radio on left, Tablet on right).
 *
 * <pre>
 *   TABLET_ONLY  <-- minimiseLeft (◀) --  SPLIT  -- minimiseRight (▶) -->  RADIO_ONLY
 * </pre>
 */
public enum WorkspaceLayoutMode {
    /** Radio hidden off the left edge; Tablet fills the workspace. */
    TABLET_ONLY("tablet_only"),
    /** Radio docked on the left, Tablet filling the remaining workspace on the right. */
    SPLIT("split"),
    /** Tablet hidden off the right edge; Radio centered prominently. */
    RADIO_ONLY("radio_only");

    private final String id;

    WorkspaceLayoutMode(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    /** Steps one notch left (hides Radio in SPLIT, or restores Tablet from RADIO_ONLY). */
    public WorkspaceLayoutMode minimiseLeft() {
        return switch (this) {
            case RADIO_ONLY -> SPLIT;
            case SPLIT, TABLET_ONLY -> TABLET_ONLY;
        };
    }

    /** Steps one notch right (restores Radio from TABLET_ONLY, or hides Tablet in SPLIT). */
    public WorkspaceLayoutMode minimiseRight() {
        return switch (this) {
            case TABLET_ONLY -> SPLIT;
            case SPLIT, RADIO_ONLY -> RADIO_ONLY;
        };
    }

    public boolean showsRadio() {
        return this == SPLIT || this == RADIO_ONLY;
    }

    public boolean showsTablet() {
        return this == SPLIT || this == TABLET_ONLY;
    }

    public static WorkspaceLayoutMode fromId(String raw) {
        if (raw != null) {
            for (WorkspaceLayoutMode m : values()) {
                if (m.id.equalsIgnoreCase(raw.trim())) {
                    return m;
                }
            }
        }
        return SPLIT;
    }
}
