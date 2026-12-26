package com.conasg.modernwarfare.mc.munition;

import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Countermeasure and guidance upgrade modules installable into airframes at the ModernWarfare Assembly Bench.
 */
public enum MunitionModuleKind {
    ECCM("eccm", "ECCM Hardening Module", "ECCM",
            "Shielded INS/frequency-hopping bus (~85% EM jam resistance)",
            true, false, false, true, true),
    STEALTH("stealth", "RAM Stealth Coating", "STLH",
            "Radar-absorbent airframe coating (slashes radar cross-section by ~70%)",
            true, false, false, true, false),
    CHAFF("chaff", "Chaff Dispenser Module", "CHAF",
            "Deploys radar-spoofing chaff clouds to confuse radars & decoy SAMs",
            true, false, false, false, false),
    MARV("marv", "MaRV Evasion Module", "MaRV",
            "Maneuverable Reentry Vehicle — erratic terminal jinks defeat ABM locks",
            false, true, true, false, false),
    RADIO_LINK("radio_link", "Long-Range Radio Datalink", "RF-L",
            "Upgrades UAV range to 850 m via a Long-Range Mast Antenna (mutually exclusive with SATCOM)",
            false, false, false, true, true),
    SATCOM_LINK("satcom_link", "SATCOM Orbital Uplink Module", "SAT",
            "Global unlimited UAV range via a ground Satellite Dish + ~70% EW jam resistance",
            false, false, false, true, true),
    THERMAL("thermal_optics", "Thermal Optics Module", "FLIR",
            "LWIR microbolometer camera — adds toggleable B&W thermal vision to FPV drones (also crafts Thermal Helmet)",
            false, false, false, false, true);

    private final String id;
    private final String displayName;
    private final String shortCode;
    private final String description;
    private final boolean fitsCruise;
    private final boolean fitsBallistic;
    private final boolean fitsMirv;
    private final boolean fitsOwa;
    private final boolean fitsFpv;

    MunitionModuleKind(String id, String displayName, String shortCode, String description,
                       boolean fitsCruise, boolean fitsBallistic, boolean fitsMirv,
                       boolean fitsOwa, boolean fitsFpv) {
        this.id = id;
        this.displayName = displayName;
        this.shortCode = shortCode;
        this.description = description;
        this.fitsCruise = fitsCruise;
        this.fitsBallistic = fitsBallistic;
        this.fitsMirv = fitsMirv;
        this.fitsOwa = fitsOwa;
        this.fitsFpv = fitsFpv;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public String shortCode() {
        return shortCode;
    }

    public String description() {
        return description;
    }

    public boolean fits(WarheadKind.AirframeKind airframe) {
        return switch (airframe) {
            case CRUISE -> fitsCruise;
            case BALLISTIC -> fitsBallistic;
            case MIRV -> fitsMirv;
            case OWA -> fitsOwa;
            case FPV_DRONE -> fitsFpv;
            case BOMB -> false;
        };
    }

    public Item item() {
        return switch (this) {
            case ECCM -> ModernWarfareRegistries.MOD_ECCM;
            case STEALTH -> ModernWarfareRegistries.MOD_STEALTH;
            case CHAFF -> ModernWarfareRegistries.MOD_CHAFF;
            case MARV -> ModernWarfareRegistries.MOD_MARV;
            case RADIO_LINK -> ModernWarfareRegistries.MOD_RADIO_LINK;
            case SATCOM_LINK -> ModernWarfareRegistries.MOD_SATCOM_LINK;
            case THERMAL -> ModernWarfareRegistries.MOD_THERMAL_OPTICS;
        };
    }

    public boolean isCommsModule() {
        return this == RADIO_LINK || this == SATCOM_LINK;
    }

    @Nullable
    public static MunitionModuleKind fromStack(ItemStack stack) {
        return stack.getItem() instanceof MunitionModuleItem item ? item.kind() : null;
    }
}
