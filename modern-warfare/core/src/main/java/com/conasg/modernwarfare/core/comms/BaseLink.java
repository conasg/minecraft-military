package com.conasg.modernwarfare.core.comms;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.List;
import java.util.Locale;

/**
 * Whether a tablet reaches one of its team's base stations, directly or through relays, and if not, what is missing. A
 * relay alone is not enough: it has nobody to pass anything on to.
 */
public final class BaseLink {

    /** Within this many blocks of the station itself its own cables and rooms carry the signal, also deep in a bunker. */
    public static final double INDOORS = 32;
    /** Share of a radio's range at which its signal gives out. */
    private static final double GIVES_OUT = 0.91;

    /** In the order in which somebody would have to put things right. New ones go at the end: messages use their order. */
    public enum State {
        LINKED, NO_BASE, NO_POWER, NO_ANTENNA, TOO_FAR, BLOCKED, JAMMED;

        private static final State[] ALL = values();

        public static State of(int number) {
            return number >= 0 && number < ALL.length ? ALL[number] : NO_BASE;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * An antenna wired to a base station.
     *
     * @param tip        where it sends from
     * @param range      of its radio, without end for a satellite dish
     * @param overburden roof and rock above it
     * @param jamming    how strongly it is jammed, 0 to 1
     */
    public record Antenna(Vec3 tip, double range, double overburden, double jamming) {
        double jamResistance() {
            return Double.isInfinite(range) ? CommsNode.NodeKind.SATCOM.defaultJamResistance() : 0;
        }
    }

    /** @param running whether it has power and is not knocked out */
    public record Base(Vec3 at, boolean running, List<Antenna> antennas) {
    }

    public record Result(State state, CommsMesh.MeshLink link) {
    }

    private BaseLink() {
    }

    /** How far a tablet in the open gets through to an antenna, in blocks. */
    public static double reach(double range) {
        return Math.max(range, CommsMesh.HANDHELD_DIRECT_RANGE) * GIVES_OUT;
    }

    public static Result find(CommsMesh.Endpoint tablet, List<Base> bases, List<CommsNode> relays) {
        List<Base> running = bases.stream().filter(Base::running).toList();
        List<Base> sending = running.stream().filter(b -> !b.antennas.isEmpty()).toList();
        if (sending.isEmpty()) {
            return new Result(bases.isEmpty() ? State.NO_BASE : running.isEmpty() ? State.NO_POWER : State.NO_ANTENNA, CommsMesh.MeshLink.OFFLINE);
        }
        CommsMesh.MeshLink link = best(tablet, sending, relays, true, true);
        if (link.connected()) {
            return new Result(State.LINKED, link);
        }
        State why = best(tablet, sending, relays, true, false).connected() ? State.JAMMED
                : best(tablet, sending, relays, false, false).connected() ? State.BLOCKED : State.TOO_FAR;
        return new Result(why, link);
    }

    private static CommsMesh.MeshLink best(CommsMesh.Endpoint tablet, List<Base> bases, List<CommsNode> relays, boolean roofs, boolean jammers) {
        List<CommsNode> between = roofs && jammers ? relays : relays.stream().map(r -> new CommsNode(r.id(), r.teamId(), r.pos(), r.kind(),
                r.range(), r.jamResistance(), r.operational(), roofs ? r.overburden() : 0, jammers ? r.localJamming() : 0, r.wiredPeerIds())).toList();
        double jamming = jammers ? tablet.localJamming() : 0;
        CommsMesh.MeshLink best = CommsMesh.MeshLink.OFFLINE;
        for (Base base : bases) {
            if (base.at.sub(tablet.pos()).length() <= INDOORS) {
                best = better(best, new CommsMesh.MeshLink(RfAttenuation.evaluate(tablet.pos(), base.at, Double.POSITIVE_INFINITY, 0, jamming, tablet.jamResistance()),
                        false, 0, ""));
            }
            for (Antenna antenna : base.antennas) {
                double resists = Math.max(tablet.jamResistance(), antenna.jamResistance());
                best = better(best, CommsMesh.connectEndpoints(
                        new CommsMesh.Endpoint(tablet.pos(), tablet.directRange(), roofs ? tablet.overburden() : 0, jamming, resists),
                        new CommsMesh.Endpoint(antenna.tip, antenna.range, roofs ? antenna.overburden : 0, jammers ? antenna.jamming : 0, resists), between));
            }
        }
        return best;
    }

    /** Of two dead ones, that which knows of a jammer. */
    private static CommsMesh.MeshLink better(CommsMesh.MeshLink one, CommsMesh.MeshLink other) {
        return other.snr() > one.snr() || (!one.connected() && other.signal().jamDominated()) ? other : one;
    }
}
