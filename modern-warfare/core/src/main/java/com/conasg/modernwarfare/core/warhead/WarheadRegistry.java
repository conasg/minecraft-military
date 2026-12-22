package com.conasg.modernwarfare.core.warhead;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Registry of warheads by id — the pure-Java mirror of ICBM's effect-factory registry
 * (design note D4). Adding a warhead is registering one instance; everything downstream
 * (entity, launcher, guidance) is unchanged. In the mod, the integration layer seeds this
 * from datapack JSON; here it's seeded with the built-ins.
 *
 * <p>Instance-based (not a global static) so tests stay isolated.
 */
public final class WarheadRegistry {

    private final Map<String, Warhead> byId = new LinkedHashMap<>();

    /** Register (or replace) a warhead under its {@link Warhead#id()}. Returns it for chaining. */
    public Warhead register(Warhead warhead) {
        byId.put(warhead.id(), warhead);
        return warhead;
    }

    public Optional<Warhead> get(String id) {
        return Optional.ofNullable(byId.get(id));
    }

    public boolean has(String id) {
        return byId.containsKey(id);
    }

    public Set<String> ids() {
        return Set.copyOf(byId.keySet());
    }

    /** A registry pre-loaded with the built-in warheads. */
    public static WarheadRegistry withDefaults() {
        WarheadRegistry r = new WarheadRegistry();
        r.register(new InertWarhead());
        r.register(new MarkerWarhead());
        r.register(new HighExplosiveWarhead());
        r.register(new AirburstWarhead());
        r.register(new ChemicalWarhead(ChemicalAgent.BLISTER));
        r.register(new ChemicalWarhead(ChemicalAgent.NERVE));
        r.register(new BunkerBusterWarhead());
        r.register(new ClusterWarhead());
        r.register(new NapalmWarhead());
        r.register(ThermobaricWarhead.light());
        r.register(ThermobaricWarhead.heavy());
        r.register(NuclearWarhead.surface());
        r.register(NuclearWarhead.airburst());
        r.register(NuclearWarhead.emp());
        r.register(NuclearWarhead.salted());
        r.register(NuclearWarhead.neutron());
        return r;
    }

    /** The v1 default warhead: inert (no explosion). */
    public static Warhead defaultWarhead() {
        return new InertWarhead();
    }
}
