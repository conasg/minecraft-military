package com.conasg.modernwarfare.core.emblem;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static com.conasg.modernwarfare.core.emblem.EmblemKind.FLAG;
import static com.conasg.modernwarfare.core.emblem.EmblemKind.SYMBOL;
import static org.junit.jupiter.api.Assertions.*;

class EmblemTest {
    private static final int RED = 0xFFFF0000;
    private static final int BLUE = 0xFF0000FF;

    private static Picture noise(EmblemKind kind, int seed) {
        Random random = new Random(seed);
        return new Picture(kind.width(), kind.height(), random.ints(kind.dots()).map(i -> i | 0xFF000000).toArray());
    }

    private static Picture halves(int width, int height) {
        int[] dots = new int[width * height];
        for (int i = 0; i < dots.length; i++) {
            dots[i] = i % width < width / 2 ? RED : BLUE;
        }
        return new Picture(width, height, dots);
    }

    @Test
    void everyDesignUsesAllItsColours() {
        for (EmblemDesign design : EmblemDesign.values()) {
            int[] dots = design.paint(new int[] {1, 2, 3}).dots();
            Set<Integer> found = new HashSet<>();
            Arrays.stream(dots).forEach(found::add);
            assertTrue(found.containsAll(List.of(0xFF000001, 0xFF000002, 0xFF000003)), design + " has " + found);
            assertEquals(design.kind() == SYMBOL, found.contains(0), design + ": only symbols are see-through");
        }
        assertEquals(8, EmblemDesign.of(FLAG).size());
        assertEquals(8, EmblemDesign.of(SYMBOL).size());
    }

    @Test
    void pictureIsCutToShapeAndShrunk() {
        Picture flag = halves(1920, 1080).fit(FLAG, 1, 0.5, 0.5);
        assertEquals(96, flag.width());
        assertEquals(64, flag.height());
        assertEquals(RED, flag.dots()[0]);
        assertEquals(BLUE, flag.dots()[95]);
        Picture right = halves(1920, 1080).fit(FLAG, 3, 0.75, 0.5);
        assertTrue(Arrays.stream(right.dots()).allMatch(dot -> dot == BLUE), "moved and zoomed to the right half");
        Picture tiny = halves(2, 2).fit(FLAG, 1, 0.5, 0.5);
        assertEquals(RED, tiny.dots()[0], "a small picture is made larger");
    }

    @Test
    void framingFollowsTheMouse() {
        Picture photo = halves(1920, 1080);
        Framing filled = Framing.of(photo, FLAG);
        assertEquals(1, filled.zoom());
        assertTrue(Framing.of(photo, SYMBOL).zoom() < 0.6, "a symbol shows all of it");
        assertEquals(0, Framing.of(photo, SYMBOL).picture().dots()[0]);
        Framing left = filled.moved(48, 0);
        assertTrue(left.x() < filled.x());
        assertEquals(RED, left.picture().dots()[52 + 96 * 20], "pulled to the right");
        assertEquals(BLUE, filled.picture().dots()[52 + 96 * 20]);
        assertTrue(Arrays.stream(filled.moved(1e6, -1e6).picture().dots()).noneMatch(dot -> dot == 0xFFFFFFFF), "no empty edge");
        Framing close = filled.zoomed(5, 90, 32);
        assertTrue(close.zoom() > 1.5);
        assertEquals(BLUE, close.picture().dots()[90 + 96 * 32]);
        double before = filled.x() + (90 - 48) * photo.step(FLAG, filled.zoom()) / photo.width();
        double after = close.x() + (90 - 48) * photo.step(FLAG, close.zoom()) / photo.width();
        assertEquals(before, after, 1e-9, "what is under the mouse stays there");
        assertEquals(16, filled.zoomed(1000, 48, 32).zoom());
        assertTrue(filled.zoomed(-1000, 48, 32).zoom() > 0.5, "never smaller than all of it");
    }

    @Test
    void scalingKeepsTheColours() {
        Picture flag = halves(96, 64);
        assertArrayEquals(flag.dots(), flag.scaled(96).dots());
        assertEquals(32, flag.scaled(48).height());
        assertEquals(RED, flag.scaled(48).dots()[23]);
        assertEquals(BLUE, flag.scaled(192).dots()[191]);
    }

    @Test
    void edgesAreWhiteOnFlagsAndNothingOnSymbols() {
        Picture small = new Picture(10, 10, new int[100]);
        Arrays.fill(small.dots(), RED);
        assertEquals(0xFFFFFFFF, small.fit(FLAG, 0.5, 0.5, 0.5).dots()[0]);
        assertEquals(0, small.fit(SYMBOL, 0.5, 0.5, 0.5).dots()[0]);
        Arrays.fill(small.dots(), 0x40FF0000);
        assertEquals(0, small.fit(SYMBOL, 1, 0.5, 0.5).dots()[2000], "too faint to be there");
    }

    @Test
    void picturesTravelUnchanged() {
        for (EmblemKind kind : EmblemKind.values()) {
            Picture picture = noise(kind, 1);
            assertTrue(picture.toBytes().length < 32_000, "has to fit into one message");
            Picture back = Picture.of(kind, picture.toBytes());
            assertArrayEquals(picture.dots(), back.dots());
            assertEquals(picture.fingerprint(), back.fingerprint());
        }
        assertNull(Picture.of(FLAG, new byte[10]));
        assertNull(Picture.of(FLAG, noise(SYMBOL, 1).toBytes()));
    }

    @Test
    void bannersAreFlagsHungUpByTheirSide() {
        for (EmblemDesign design : EmblemDesign.of(FLAG)) {
            Picture banner = BannerCloth.of(new Emblem.Design(design, List.of(1, 2, 3)));
            assertEquals(48, banner.width());
            assertEquals(96, banner.height());
            assertTrue(Arrays.stream(banner.dots()).allMatch(dot -> dot >>> 24 == 255), design + " has holes");
        }
        Picture photo = BannerCloth.of(halves(96, 64));
        assertEquals(RED, photo.dots()[0]);
        assertEquals(BLUE, photo.dots()[48 * 96 - 1]);
        int[] corner = halves(96, 64).dots().clone();
        Arrays.fill(corner, 0, 96 * 32, 0xFF00FF00);
        Picture upperHalf = BannerCloth.of(new Picture(96, 64, corner));
        assertEquals(0xFF00FF00, upperHalf.dots()[47], "what was on top is at the right");
        assertEquals(RED, upperHalf.dots()[0]);
    }

    @Test
    void textSaysWhichEmblem() {
        for (EmblemKind kind : EmblemKind.values()) {
            for (Emblem emblem : List.of(Emblem.standard(kind, 0x33DDFF), new Emblem.Own("0123456789abcdef0123456789abcdef"))) {
                assertEquals(emblem, Emblem.parse(kind, emblem.toText()));
                assertTrue(emblem.toText().length() <= Emblem.LONGEST);
            }
        }
        for (String bad : new String[] {null, "", "design:", "design:peaks:1:2:3", "design:nope:000000:000000:000000",
                "design:wings:000000:000000:000000", "picture:../../secret", "picture:XYZ"}) {
            assertNull(Emblem.parse(FLAG, bad), bad);
        }
    }

    @Test
    void ownPicturesAreKeptWhileATeamUsesThem() {
        EmblemBook book = new EmblemBook();
        Picture first = noise(FLAG, 1);
        assertNull(book.send("a", FLAG, first.toBytes()));
        assertEquals(new Emblem.Own(first.fingerprint()), book.shown("a", FLAG, 0));
        assertNotNull(book.picture(FLAG, first.fingerprint()));
        assertFalse(book.choose("b", FLAG, new Emblem.Own(first.fingerprint())), "another team's picture is not theirs to take");
        assertNull(book.picture(SYMBOL, first.fingerprint()), "it is a flag");
        assertNull(book.send("a", FLAG, noise(FLAG, 2).toBytes()));
        assertNull(book.picture(FLAG, first.fingerprint()), "nobody uses it any more");
        assertTrue(book.keepOnly(List.of("b")));
        assertTrue(book.sent(FLAG).isEmpty());
    }

    @Test
    void serverDecides() {
        EmblemBook book = new EmblemBook();
        Picture real = noise(FLAG, 3);
        EmblemBook.Offer offer = new EmblemBook.Offer(FLAG, "Real", real.fingerprint());
        book.offer(Map.of(offer, real));
        book.send("a", FLAG, noise(FLAG, 1).toBytes());
        book.allowOwn(false);
        assertEquals(Emblem.standard(FLAG, 5), book.shown("a", FLAG, 5), "own pictures are off, also those from before");
        assertNotNull(book.send("a", FLAG, noise(FLAG, 1).toBytes()));
        assertTrue(book.choose("b", FLAG, new Emblem.Own(real.fingerprint())), "what the server offers stays allowed");
        book.allowOwn(true);
        assertNotEquals(Emblem.standard(FLAG, 5), book.shown("a", FLAG, 5), "and back");

        book.send("c", FLAG, noise(FLAG, 1).toBytes());
        assertTrue(book.takeAway("a"));
        assertEquals(Emblem.standard(FLAG, 5), book.shown("a", FLAG, 5));
        assertEquals(Emblem.standard(FLAG, 5), book.shown("c", FLAG, 5), "a banned picture goes from every team");
        assertNotNull(book.send("a", FLAG, noise(FLAG, 1).toBytes()), "it may not come back");
        assertTrue(book.takeAway("b"));
        assertTrue(book.choose("b", FLAG, new Emblem.Own(real.fingerprint())), "the server's own is never banned");
    }

    @Test
    void bookIsSavedWhole() {
        EmblemBook book = new EmblemBook();
        book.send("a", FLAG, noise(FLAG, 1).toBytes());
        book.send("a", SYMBOL, noise(SYMBOL, 2).toBytes());
        book.choose("b", SYMBOL, Emblem.standard(SYMBOL, 7));
        book.send("c", FLAG, noise(FLAG, 9).toBytes());
        book.takeAway("c");
        EmblemBook back = new EmblemBook();
        back.load(new java.util.LinkedHashMap<>(book.chosen()), Map.of(FLAG, new ArrayList<>(book.sent(FLAG)), SYMBOL, new ArrayList<>(book.sent(SYMBOL))),
                List.copyOf(book.banned()));
        assertEquals(book.chosen(), back.chosen());
        assertEquals(book.banned(), back.banned());
        assertEquals(book.shown("a", SYMBOL, 0), back.shown("a", SYMBOL, 0));
    }
}
