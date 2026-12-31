package com.conasg.modernwarfare.core.emblem;

import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

/**
 * What a team has chosen for its flag or symbol: a design in its colours, or a picture that is known by its fingerprint.
 * Short enough to be sent to everybody for every team.
 */
public sealed interface Emblem {

    record Design(EmblemDesign design, List<Integer> colours) implements Emblem {
        public Design {
            if (colours.size() != 3) {
                throw new IllegalArgumentException("Three colours, not " + colours);
            }
            colours = colours.stream().map(colour -> colour & 0xFFFFFF).toList();
        }

        @Override
        public String toText() {
            HexFormat hex = HexFormat.of();
            StringBuilder out = new StringBuilder("design:").append(design.id());
            colours.forEach(colour -> out.append(':').append(hex.toHexDigits(colour, 6)));
            return out.toString();
        }

        public Picture paint() {
            return design.paint(colours.stream().mapToInt(Integer::intValue).toArray());
        }
    }

    record Own(String fingerprint) implements Emblem {
        @Override
        public String toText() {
            return "picture:" + fingerprint;
        }
    }

    String toText();

    /** How long the text of one can be. */
    int LONGEST = 64;

    /** @return null if that says nothing, or something of the other kind */
    static Emblem parse(EmblemKind kind, String text) {
        String[] parts = text == null ? new String[0] : text.split(":");
        if (parts.length == 2 && parts[0].equals("picture") && parts[1].matches("[0-9a-f]{32}")) {
            return new Own(parts[1]);
        }
        EmblemDesign design = parts.length == 5 && parts[0].equals("design") ? EmblemDesign.byId(parts[1]) : null;
        if (design == null || design.kind() != kind || !Arrays.stream(parts, 2, 5).allMatch(p -> p.matches("[0-9a-f]{6}"))) {
            return null;
        }
        return new Design(design, Arrays.stream(parts, 2, 5).map(p -> Integer.parseInt(p, 16)).toList());
    }

    /** What a team shows that has not chosen anything: something in its own colour. */
    static Emblem.Design standard(EmblemKind kind, int teamColour) {
        return new Design(kind == EmblemKind.FLAG ? EmblemDesign.ARROWHEAD : EmblemDesign.DELTA,
                List.of(0x2B333B, teamColour & 0xFFFFFF, 0xF2F2EA));
    }
}
