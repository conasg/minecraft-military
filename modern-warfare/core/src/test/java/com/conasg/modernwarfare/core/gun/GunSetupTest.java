package com.conasg.modernwarfare.core.gun;

import com.conasg.modernwarfare.core.gun.Attachment.Place;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GunSetupTest {

    private static final GunSetup RIFLE = GunSetup.of(GunKind.ASSAULT_RIFLE);
    private static final GunSetup MARKSMAN = GunSetup.of(GunKind.MARKSMAN_RIFLE);

    /** Nobody's gun changes because there is a bench now. */
    @Test
    void gunsAreMadeAsTheyAlwaysWere() {
        assertEquals(4, RIFLE.aimTicks(), 1e-9);
        assertEquals(7, MARKSMAN.aimTicks(), 1e-9);
        assertEquals(8, GunSetup.of(GunKind.LIGHT_MACHINE_GUN).aimTicks(), 1e-9);
        assertTrue(MARKSMAN.hasScope() && RIFLE.hasRedDot() && !RIFLE.fillsTheEye());
        assertEquals(1.3, RIFLE.zoom(0));
    }

    @Test
    void everythingButMagazinesFitsSeveralGuns() {
        for (Attachment attachment : Attachment.values()) {
            assertEquals(attachment.place() != Place.MAGAZINE, Arrays.stream(GunKind.values()).filter(attachment::fits).count() >= 2, attachment.id());
            assertTrue(Arrays.stream(GunKind.values()).filter(attachment::fits).allMatch(GunSetup::isOpen), attachment.id());
        }
    }

    @Test
    void aThermalCameraNeedsAScope() {
        assertFalse(RIFLE.takes(Attachment.THERMAL_OPTICS));
        assertFalse(RIFLE.with(Place.FRONT, Attachment.THERMAL_OPTICS).thermal());
        GunSetup thermal = RIFLE.with(Place.SIGHT, Attachment.SCOPE).with(Place.FRONT, Attachment.THERMAL_OPTICS);
        assertEquals(Attachment.THERMAL_OPTICS, thermal.at(Place.FRONT));
        assertNull(thermal.with(Place.SIGHT, Attachment.RED_DOT).at(Place.FRONT), "it comes off with the scope");
        assertTrue(thermal.with(Place.SIGHT, Attachment.LONG_SCOPE).thermal());
    }

    /** Each has its price, or everybody would carry the same. */
    @Test
    void whatHelpsAlsoSlows() {
        GunSetup iron = RIFLE.with(Place.SIGHT, null);
        assertTrue(iron.zoom(0) < RIFLE.zoom(0), "iron sights show least");
        assertTrue(RIFLE.with(Place.SIGHT, Attachment.SCOPE).aimTicks() > RIFLE.aimTicks());
        assertTrue(RIFLE.with(Place.SIGHT, Attachment.LONG_SCOPE).aimTicks() > RIFLE.with(Place.SIGHT, Attachment.SCOPE).aimTicks());
        assertTrue(RIFLE.with(Place.MUZZLE, Attachment.SUPPRESSOR).aimTicks() > RIFLE.aimTicks());
        assertTrue(RIFLE.with(Place.SIGHT, Attachment.SCOPE).wanders(Support.STANDING) > 0);
    }

    /** At every place where there is a choice, no part is at least as good as another in every way. */
    @Test
    void noPartIsSimplyBetter() {
        for (GunKind kind : new GunKind[] {GunKind.ASSAULT_RIFLE, GunKind.MARKSMAN_RIFLE, GunKind.LIGHT_MACHINE_GUN}) {
            for (Place place : new Place[] {Place.STOCK, Place.REAR_GRIP, Place.MAGAZINE, Place.LOWER_RAIL}) {
                List<GunSetup> choices = new ArrayList<>(List.of(GunSetup.of(kind).with(place, null)));
                Arrays.stream(Attachment.values()).filter(a -> a.place() == place && a.fits(kind)).forEach(a -> choices.add(GunSetup.of(kind).with(place, a)));
                assertEquals(3, choices.size());
                for (GunSetup one : choices) {
                    for (GunSetup other : choices) {
                        assertTrue(one == other || isBetterInSomething(one, other), one.parts() + " against " + other.parts());
                    }
                }
            }
        }
    }

    private static boolean isBetterInSomething(GunSetup one, GunSetup other) {
        return one.aimTicks() < other.aimTicks() - 1e-9 || one.kick() < other.kick() - 1e-9 || one.strays(Support.STANDING) < other.strays(Support.STANDING) - 1e-9
                || one.strays(Support.RESTED) < other.strays(Support.RESTED) - 1e-9 || one.magazine() > other.magazine() || one.reloadTicks(false) < other.reloadTicks(false);
    }

    @Test
    void aGunAsItIsMadeHasTheNumbersOfItsKind() {
        for (GunKind kind : GunKind.values()) {
            GunSetup gun = GunSetup.of(kind);
            assertEquals(kind.aimTicks(), gun.aimTicks(), 1e-9);
            assertEquals(kind.kick(), gun.kick(), 1e-9);
            assertEquals(kind.magazine(), gun.magazine());
            assertEquals(kind.reloadTicks(true), gun.reloadTicks(true));
            for (Support support : Support.values()) {
                assertEquals(kind.spread(true, 2, support, false), gun.spread(true, 2, support, false), 1e-9);
            }
        }
    }

    /** Even with everything that makes it quick it still has to be brought up, and with everything heavy on it it can be used. */
    @Test
    void whatIsPutTogetherStaysWithinReason() {
        GunSetup quick = RIFLE.with(Place.STOCK, Attachment.LIGHT_STOCK).with(Place.REAR_GRIP, Attachment.SLIM_GRIP).with(Place.LOWER_RAIL, null)
                .with(Place.MAGAZINE, Attachment.ASSAULT_RIFLE_SHORT_MAGAZINE);
        assertTrue(quick.aimTicks() > 1.5 && quick.aimTicks() < 2.5, "takes " + quick.aimTicks());
        assertTrue(quick.kick() > 1.3 * RIFLE.kick(), "and kicks");
        GunSetup heavy = GunSetup.of(GunKind.LIGHT_MACHINE_GUN).with(Place.STOCK, Attachment.HEAVY_STOCK).with(Place.REAR_GRIP, Attachment.RUBBER_GRIP)
                .with(Place.SIGHT, Attachment.SCOPE).with(Place.MUZZLE, Attachment.SUPPRESSOR).with(Place.MAGAZINE, Attachment.LIGHT_MACHINE_GUN_EXTENDED_MAGAZINE);
        assertTrue(heavy.aimTicks() < 16, "takes " + heavy.aimTicks());
    }

    /** It is no use down the sight, and none while it is off. */
    @Test
    void aLaserHelpsFromTheHipWhileItIsOn() {
        GunSetup laser = RIFLE.with(Place.SIDE_RAIL, Attachment.LASER);
        double without = RIFLE.spread(false, 0, Support.STANDING, false, true);
        assertEquals(without, laser.spread(false, 0, Support.STANDING, false, false), 1e-9);
        assertEquals(0.55 * without, laser.spread(false, 0, Support.STANDING, false, true), 1e-9);
        assertEquals(RIFLE.spread(true, 0, Support.STANDING, false, true), laser.spread(true, 0, Support.STANDING, false, true), 1e-9);
        assertEquals(without, RIFLE.with(Place.SIDE_RAIL, Attachment.TORCH).spread(false, 0, Support.STANDING, false, true), 1e-9);
        assertTrue(laser.aimTicks() > RIFLE.aimTicks());
        assertTrue(laser.spread(false, 0, Support.STANDING, false, true) > 5 * laser.spread(true, 0, Support.STANDING, false, true), "aiming is still far better");
    }

    @Test
    void aBipodOnlyHelpsOnARest() {
        GunSetup without = MARKSMAN.with(Place.LOWER_RAIL, null);
        assertEquals(without.strays(Support.STANDING), MARKSMAN.strays(Support.STANDING), 1e-9);
        assertEquals(2 * MARKSMAN.wanders(Support.RESTED), without.wanders(Support.RESTED), 1e-9);
    }

    /** Every step is heard, in its order, before the reload is over. */
    @Test
    void reloadsOfOtherMagazinesSoundComplete() {
        for (GunKind kind : new GunKind[] {GunKind.ASSAULT_RIFLE, GunKind.MARKSMAN_RIFLE, GunKind.LIGHT_MACHINE_GUN}) {
            for (Attachment magazine : Arrays.stream(Attachment.values()).filter(a -> a.place() == Place.MAGAZINE && a.fits(kind)).toList()) {
                GunSetup gun = GunSetup.of(kind).with(Place.MAGAZINE, magazine);
                assertEquals(magazine.rounds() > kind.magazine(), gun.reloadTicks(true) > kind.reloadTicks(true));
                List<ReloadStep> heard = new ArrayList<>();
                for (int tick = 0; tick < gun.reloadTicks(true); tick++) {
                    if (gun.stepAt(tick, true) != null) {
                        heard.add(gun.stepAt(tick, true));
                    }
                }
                assertEquals(kind.isBeltFed() ? 5 : 3, heard.size(), magazine.id());
                assertEquals(heard.stream().sorted().toList(), heard);
            }
        }
    }

    @Test
    void scopesZoomByTheirOwnSteps() {
        assertEquals(1, RIFLE.with(Place.SIGHT, Attachment.SCOPE).settings());
        assertEquals(4, RIFLE.with(Place.SIGHT, Attachment.LONG_SCOPE).settings());
        assertEquals(10, RIFLE.with(Place.SIGHT, Attachment.LONG_SCOPE).zoom(3));
        assertEquals(1, MARKSMAN.with(Place.SIGHT, Attachment.RED_DOT).settings());
    }

    /** The marks are worked out for the round of each gun. */
    @Test
    void theMarksAreTrueOnEveryGun() {
        for (GunKind kind : new GunKind[] {GunKind.ASSAULT_RIFLE, GunKind.MARKSMAN_RIFLE, GunKind.LIGHT_MACHINE_GUN}) {
            GunSetup scoped = GunSetup.of(kind).with(Place.SIGHT, Attachment.SCOPE);
            for (int at = 100; at <= 600; at += 100) {
                double raise = Math.toRadians(scoped.raise(0)) + kind.holdOver(at);
                assertEquals(0, Math.tan(raise) * at - kind.round().drop(at / Math.cos(raise)), 0.02, kind + " at " + at);
            }
        }
    }

    @Test
    void nothingGoesOnALauncher() {
        for (Attachment attachment : Attachment.values()) {
            assertFalse(GunSetup.of(GunKind.JAVELIN).takes(attachment));
        }
        assertTrue(GunSetup.of(GunKind.JAVELIN).fillsTheEye(), "it has a camera of its own");
        assertEquals(4, GunSetup.of(GunKind.ANTI_TANK_LAUNCHER).settings());
    }
}
