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

import java.util.Collections;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * Modular warhead types installable into Cruise Missiles, Gravity Bombs, Ballistic Missiles, MIRV RVs, and
 * Kamikaze (OWA) Strike Drones via the ModernWarfare Assembly Bench.
 */
public enum WarheadKind {
    DUMMY("dummy", "Dummy / Decoy", "DMY", EnumSet.of(AirframeKind.BALLISTIC, AirframeKind.MIRV),
            "Weighted inert decoy — pure kinetic impact punch without detonation, mimics a live RV on radar"),
    HE("he", "High Explosive", "HE", EnumSet.of(AirframeKind.CRUISE, AirframeKind.BALLISTIC, AirframeKind.BOMB, AirframeKind.OWA),
            "As large as whatever carries it can lift"),
    AIRBURST("airburst", "Shrapnel Airburst", "AB", EnumSet.of(AirframeKind.CRUISE, AirframeKind.BOMB, AirframeKind.OWA),
            "Bursts overhead and showers the ground with splinters. Buildings stay up"),
    CLUSTER("cluster", "Cluster", "CLU", EnumSet.of(AirframeKind.CRUISE, AirframeKind.BALLISTIC, AirframeKind.BOMB, AirframeKind.OWA),
            "Opens in the air and scatters bomblets over the target"),
    BUNKER_BUSTER("bunker_buster", "Bunker Buster", "BB", EnumSet.of(AirframeKind.CRUISE, AirframeKind.BALLISTIC, AirframeKind.BOMB),
            "Hardened penetrator that punches through cover before detonating"),
    HEAVY_BUNKER_BUSTER("heavy_bunker_buster", "Heavy Bunker Buster", "HBB", EnumSet.of(AirframeKind.CRUISE, AirframeKind.BALLISTIC, AirframeKind.BOMB),
            "Goes deeper, even through obsidian and reinforced concrete"),
    NAPALM("napalm", "Napalm", "NAP", EnumSet.of(AirframeKind.BOMB),
            "Wide incendiary area-denial payload"),
    THERMOBARIC_LIGHT("thermobaric_light", "Thermobaric (Light)", "TB-L", EnumSet.of(AirframeKind.OWA),
            "Drone-sized fuel-air charge — mist seeps into dugouts through any opening, then ignites. Shut the hatch!"),
    THERMOBARIC("thermobaric", "Thermobaric", "TB", EnumSet.of(AirframeKind.BALLISTIC, AirframeKind.BOMB),
            "Fuel-air charge — mist floods caves and bunkers through any opening, then ignites. Sealed rooms are safe"),
    BLISTER("blister", "Blister Agent", "HD", EnumSet.of(AirframeKind.BALLISTIC, AirframeKind.BOMB),
            "Persistent incapacitating chemical agent cloud"),
    NERVE("nerve", "Nerve Agent", "VX", EnumSet.of(AirframeKind.BALLISTIC, AirframeKind.BOMB),
            "Persistent lethal nerve-agent area denial"),
    NUCLEAR("nuclear", "Nuclear (Surface)", "NUK", EnumSet.of(AirframeKind.CRUISE, AirframeKind.BALLISTIC, AirframeKind.MIRV, AirframeKind.BOMB),
            "500t tactical nuclear surface burst — vitrified crater, flash, and fallout zone"),
    NUCLEAR_AIRBURST("nuclear_airburst", "Nuclear (Airburst)", "N-AB", EnumSet.of(AirframeKind.CRUISE, AirframeKind.BALLISTIC, AirframeKind.MIRV, AirframeKind.BOMB),
            "500t elevated nuclear airburst — wide thermal/shockwave blast, minimal crater"),
    NUCLEAR_EMP("nuclear_emp", "Nuclear (EMP)", "EMP", EnumSet.of(AirframeKind.BALLISTIC, AirframeKind.MIRV),
            "High-altitude ballistic EMP burst — disables radars, CIWS, lasers, jammers, and drones"),
    NUCLEAR_SALTED("nuclear_salted", "Nuclear (Salted)", "N-SLT", EnumSet.of(AirframeKind.CRUISE, AirframeKind.BALLISTIC, AirframeKind.MIRV, AirframeKind.BOMB),
            "Cobalt-salted nuclear warhead — extreme long-lived area contamination"),
    NUCLEAR_NEUTRON("nuclear_neutron", "Nuclear (Neutron)", "N-ERW", EnumSet.of(AirframeKind.CRUISE, AirframeKind.BALLISTIC, AirframeKind.MIRV, AirframeKind.BOMB),
            "Enhanced radiation weapon — intense prompt neutron flash, light residual fallout");

    public static final Codec<WarheadKind> CODEC = Codec.STRING.xmap(WarheadKind::byId, WarheadKind::id);

    private final String id;
    private final String displayName;
    private final String shortCode;
    private final Set<AirframeKind> fits;
    private final String description;

    WarheadKind(String id, String displayName, String shortCode,
                EnumSet<AirframeKind> fits, String description) {
        this.id = id;
        this.displayName = displayName;
        this.shortCode = shortCode;
        this.fits = Collections.unmodifiableSet(fits);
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

    /** Only what real weapons of that kind have carried. */
    public boolean fits(AirframeKind airframe) {
        return fits.contains(airframe);
    }

    /** What it does when that weapon carries it. A missile that comes down from high up opens higher and spreads wider. */
    public Warhead createWarhead(AirframeKind airframe) {
        boolean ballistic = airframe == AirframeKind.BALLISTIC || airframe == AirframeKind.MIRV;
        return switch (this) {
            case DUMMY -> new InertWarhead();
            case HE -> switch (airframe) {
                case BALLISTIC, MIRV -> new HighExplosiveWarhead(8.0, 11.0, true);
                case CRUISE, BOMB -> new HighExplosiveWarhead(6.0, 9.0, true);
                case OWA, FPV_DRONE -> new HighExplosiveWarhead(3.0, 5.0, true);
            };
            case AIRBURST -> airframe == AirframeKind.OWA ? new AirburstWarhead(3.0, 6.0, 8.0) : new AirburstWarhead(5.0, 9.0, 10.0);
            case CLUSTER -> switch (airframe) {
                case BALLISTIC, MIRV -> new ClusterWarhead(28, 15.0, 40.0);
                case BOMB -> new ClusterWarhead(20, 12.0, 24.0);
                case CRUISE -> new ClusterWarhead(20, 10.0, 18.0);
                case OWA, FPV_DRONE -> new ClusterWarhead(10, 7.0, 18.0);
            };
            case BUNKER_BUSTER -> new BunkerBusterWarhead();
            case HEAVY_BUNKER_BUSTER -> BunkerBusterWarhead.heavy();
            case NAPALM -> new NapalmWarhead(12.0, 6.0);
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
            case AIRBURST -> ModernWarfareRegistries.WARHEAD_AIRBURST;
            case CLUSTER -> ModernWarfareRegistries.WARHEAD_CLUSTER;
            case BUNKER_BUSTER -> ModernWarfareRegistries.WARHEAD_BUNKER_BUSTER;
            case HEAVY_BUNKER_BUSTER -> ModernWarfareRegistries.WARHEAD_HEAVY_BUNKER_BUSTER;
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
        String norm = switch (id.toLowerCase(Locale.ROOT)) { // what they were called in older worlds
            case "he_medium", "he_heavy" -> HE.id;
            case "du_bunker_buster" -> HEAVY_BUNKER_BUSTER.id;
            default -> id.toLowerCase(Locale.ROOT);
        };
        for (WarheadKind kind : values()) {
            if (kind.id.equals(norm)) {
                return kind;
            }
        }
        return DUMMY;
    }

    /** What a warhead can go into. */
    public enum AirframeKind {
        CRUISE("Cruise Missile"),
        BALLISTIC("Ballistic Missile"),
        MIRV("MIRV"),
        OWA("Kamikaze Drone"),
        FPV_DRONE("FPV Drone"),
        BOMB("Gravity Bomb");

        private final String displayName;

        AirframeKind(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }
    }
}
