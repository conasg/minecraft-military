package com.conasg.modernwarfare.mc.munition;

import com.conasg.modernwarfare.core.warhead.AirburstWarhead;
import com.conasg.modernwarfare.core.warhead.BunkerBusterWarhead;
import com.conasg.modernwarfare.core.warhead.ChemicalAgent;
import com.conasg.modernwarfare.core.warhead.ChemicalWarhead;
import com.conasg.modernwarfare.core.warhead.ClusterWarhead;
import com.conasg.modernwarfare.core.warhead.HighExplosiveWarhead;
import com.conasg.modernwarfare.core.warhead.InertWarhead;
import com.conasg.modernwarfare.core.warhead.NapalmWarhead;
import com.conasg.modernwarfare.core.warhead.NuclearSubtype;
import com.conasg.modernwarfare.core.warhead.NuclearWarhead;
import com.conasg.modernwarfare.core.warhead.ThermobaricWarhead;
import com.conasg.modernwarfare.core.warhead.Warhead;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.mojang.serialization.Codec;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Modular warhead types installable into Cruise Missiles, Gravity Bombs, Ballistic Missiles, MIRV RVs, and
 * Kamikaze (OWA) Strike Drones via the ModernWarfare Assembly Bench.
 */
public enum WarheadKind {
    DUMMY("dummy", "Dummy / Decoy", "DMY", false, true, false,
            "Weighted inert decoy — pure kinetic impact punch without detonation, mimics a live RV on radar"),
    HE("he", "High Explosive", "HE", true, true, true,
            "Standard high-explosive blast warhead"),
    HE_MEDIUM("he_medium", "HE Medium", "HE-M", true, true, false,
            "Reinforced medium-yield high explosive"),
    HE_HEAVY("he_heavy", "HE Heavy", "HE-H", true, true, false,
            "Heavy structural demolition charge (~6 TNT)"),
    AIRBURST("airburst", "Airburst", "AB", true, false, true,
            "Fragmentation airburst — lethal to personnel, spares terrain"),
    CLUSTER("cluster", "Cluster", "CLU", true, true, true,
            "Disperses 16 delayed-fuse submunition bomblets"),
    BUNKER_BUSTER("bunker_buster", "Bunker Buster", "BB", true, true, false,
            "Hardened penetrator that punches through cover before detonating"),
    DU_BUNKER_BUSTER("du_bunker_buster", "DU Bunker Buster", "DU-BB", true, true, false,
            "Depleted-Uranium deep penetrator — pierces Obsidian & Reinforced Concrete bunkers"),
    NAPALM("napalm", "Napalm", "NAP", true, true, true,
            "Wide incendiary area-denial payload"),
    THERMOBARIC_LIGHT("thermobaric_light", "Thermobaric (Light)", "TB-L", false, false, true,
            "Drone-sized fuel-air charge — mist seeps into dugouts through any opening, then ignites. Shut the hatch!"),
    THERMOBARIC("thermobaric", "Thermobaric", "TB", true, true, false,
            "Fuel-air charge — mist floods caves and bunkers through any opening, then ignites. Sealed rooms are safe"),
    BLISTER("blister", "Blister Agent", "HD", true, true, true,
            "Persistent incapacitating chemical agent cloud"),
    NERVE("nerve", "Nerve Agent", "VX", true, true, true,
            "Persistent lethal nerve-agent area denial"),
    NUCLEAR("nuclear", "Nuclear (Surface)", "NUK", true, true, false,
            "500t tactical nuclear surface burst — vitrified crater, flash, and fallout zone"),
    NUCLEAR_AIRBURST("nuclear_airburst", "Nuclear (Airburst)", "N-AB", true, true, false,
            "500t elevated nuclear airburst — wide thermal/shockwave blast, minimal crater"),
    NUCLEAR_EMP("nuclear_emp", "Nuclear (EMP)", "EMP", false, true, false,
            "High-altitude ballistic EMP burst — disables radars, CIWS, lasers, jammers, and drones"),
    NUCLEAR_SALTED("nuclear_salted", "Nuclear (Salted)", "N-SLT", true, true, false,
            "Cobalt-salted nuclear warhead — extreme long-lived area contamination"),
    NUCLEAR_NEUTRON("nuclear_neutron", "Nuclear (Neutron)", "N-ERW", true, true, false,
            "Enhanced radiation weapon — intense prompt neutron flash, light residual fallout");

    public static final Codec<WarheadKind> CODEC = Codec.STRING.xmap(WarheadKind::byId, WarheadKind::id);

    private final String id;
    private final String displayName;
    private final String shortCode;
    private final boolean fitsCruise;
    private final boolean fitsBallistic;
    private final boolean fitsOwa;
    private final String description;

    WarheadKind(String id, String displayName, String shortCode,
                boolean fitsCruise, boolean fitsBallistic, boolean fitsOwa, String description) {
        this.id = id;
        this.displayName = displayName;
        this.shortCode = shortCode;
        this.fitsCruise = fitsCruise;
        this.fitsBallistic = fitsBallistic;
        this.fitsOwa = fitsOwa;
        this.description = description;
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

    public boolean fitsCruise() {
        return fitsCruise;
    }

    public boolean fitsBallistic() {
        return fitsBallistic;
    }

    public boolean fitsOwa() {
        return fitsOwa;
    }

    /** True for any nuclear warhead variant (requires wide strategic MIRV separation). */
    public boolean isNuclear() {
        return this == NUCLEAR
                || this == NUCLEAR_AIRBURST
                || this == NUCLEAR_EMP
                || this == NUCLEAR_SALTED
                || this == NUCLEAR_NEUTRON;
    }

    public String description() {
        return description;
    }

    public boolean fits(AirframeKind airframe) {
        return switch (airframe) {
            case CRUISE, BOMB -> fitsCruise;
            case BALLISTIC, MIRV -> fitsBallistic;
            case OWA -> fitsOwa;
            case FPV_DRONE -> false;
        };
    }

    /** Creates the pure-Java {@link Warhead} scaled for either ballistic or cruise/OWA delivery. */
    public Warhead createWarhead(boolean ballistic) {
        return switch (this) {
            case DUMMY -> new InertWarhead();
            case HE -> ballistic ? new HighExplosiveWarhead(7.0, 10.0, true) : new HighExplosiveWarhead();
            case HE_MEDIUM -> new HighExplosiveWarhead(6.0, 9.0, true);
            case HE_HEAVY -> new HighExplosiveWarhead(8.0, 11.0, true);
            case AIRBURST -> new AirburstWarhead();
            case CLUSTER -> new ClusterWarhead();
            case BUNKER_BUSTER -> new BunkerBusterWarhead();
            case DU_BUNKER_BUSTER -> BunkerBusterWarhead.depletedUranium();
            case NAPALM -> ballistic ? new NapalmWarhead(16.0, 6.0) : new NapalmWarhead(12.0, 6.0);
            case THERMOBARIC_LIGHT -> ThermobaricWarhead.light();
            case THERMOBARIC -> ThermobaricWarhead.heavy();
            case BLISTER -> new ChemicalWarhead(ChemicalAgent.BLISTER, ballistic ? 15.0 : 10.0, 10.0);
            case NERVE -> new ChemicalWarhead(ChemicalAgent.NERVE, ballistic ? 15.0 : 10.0, 10.0);
            case NUCLEAR -> NuclearWarhead.surface();
            case NUCLEAR_AIRBURST -> ballistic
                    ? NuclearWarhead.airburst()
                    : new NuclearWarhead(NuclearSubtype.AIRBURST, NuclearWarhead.DEFAULT_YIELD_TONS, 18.0);
            case NUCLEAR_EMP -> NuclearWarhead.emp();
            case NUCLEAR_SALTED -> NuclearWarhead.salted();
            case NUCLEAR_NEUTRON -> ballistic
                    ? NuclearWarhead.neutron()
                    : new NuclearWarhead(NuclearSubtype.NEUTRON, NuclearWarhead.DEFAULT_YIELD_TONS, 16.0);
        };
    }

    public Item item() {
        return switch (this) {
            case DUMMY -> ModernWarfareRegistries.WARHEAD_DUMMY;
            case HE -> ModernWarfareRegistries.WARHEAD_HE;
            case HE_MEDIUM -> ModernWarfareRegistries.WARHEAD_HE_MEDIUM;
            case HE_HEAVY -> ModernWarfareRegistries.WARHEAD_HE_HEAVY;
            case AIRBURST -> ModernWarfareRegistries.WARHEAD_AIRBURST;
            case CLUSTER -> ModernWarfareRegistries.WARHEAD_CLUSTER;
            case BUNKER_BUSTER -> ModernWarfareRegistries.WARHEAD_BUNKER_BUSTER;
            case DU_BUNKER_BUSTER -> ModernWarfareRegistries.WARHEAD_DU_BUNKER_BUSTER;
            case NAPALM -> ModernWarfareRegistries.WARHEAD_NAPALM;
            case THERMOBARIC_LIGHT -> ModernWarfareRegistries.WARHEAD_THERMOBARIC_LIGHT;
            case THERMOBARIC -> ModernWarfareRegistries.WARHEAD_THERMOBARIC;
            case BLISTER -> ModernWarfareRegistries.WARHEAD_BLISTER;
            case NERVE -> ModernWarfareRegistries.WARHEAD_NERVE;
            case NUCLEAR -> ModernWarfareRegistries.WARHEAD_NUCLEAR;
            case NUCLEAR_AIRBURST -> ModernWarfareRegistries.WARHEAD_NUCLEAR_AIRBURST;
            case NUCLEAR_EMP -> ModernWarfareRegistries.WARHEAD_NUCLEAR_EMP;
            case NUCLEAR_SALTED -> ModernWarfareRegistries.WARHEAD_NUCLEAR_SALTED;
            case NUCLEAR_NEUTRON -> ModernWarfareRegistries.WARHEAD_NUCLEAR_NEUTRON;
        };
    }

    @Nullable
    public static WarheadKind fromStack(ItemStack stack) {
        return stack.getItem() instanceof WarheadItem item ? item.kind() : null;
    }

    public static WarheadKind byId(String id) {
        if (id == null) {
            return DUMMY;
        }
        String norm = id.toLowerCase(Locale.ROOT);
        for (WarheadKind kind : values()) {
            if (kind.id.equals(norm)) {
                return kind;
            }
        }
        return DUMMY;
    }

    public enum AirframeKind {
        CRUISE,
        BALLISTIC,
        MIRV,
        OWA,
        FPV_DRONE,
        BOMB
    }
}
