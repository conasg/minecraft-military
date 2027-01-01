package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.vehicle.Cockpit;
import com.conasg.modernwarfare.core.vehicle.FlakControl;
import com.conasg.modernwarfare.core.vehicle.PanelSpec;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.vehicle.WindowSpec;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernwarfare.mc.vehicle.VehicleLauncher;
import com.conasg.modernwarfare.mc.vehicle.VehiclePayloads;
import com.conasg.modernwarfare.mc.vehicle.VehicleTurret;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/** The switches on a vehicle's panels: whoever looks at one from their seat can work it with the use button. */
public final class CockpitHands {

    /** How long a button stays in, in ticks. */
    private static final int HELD = 4;

    @Nullable
    private static VehicleEntity vehicle;
    @Nullable
    private static Cockpit.Seen seen;
    @Nullable
    private static Cockpit.SeenScreen seenScreen;
    @Nullable
    private static PanelSpec.Switch pushed;
    private static int pushedIn;
    private static int since = HELD;
    private static boolean down;

    private CockpitHands() {
    }

    static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(CockpitHands::tick);
    }

    private static void tick(Minecraft mc) {
        down &= mc.options.keyUse.isDown();
        since = Math.min(HELD, since + 1);
        vehicle = null;
        seen = null;
        seenScreen = null;
        LocalPlayer player = mc.player;
        if (player == null || mc.gui.screen() != null || GunnerSight.isOn() || AirSight.isOn() || !mc.options.getCameraType().isFirstPerson()
                || !(player.getVehicle() instanceof VehicleEntity ridden) || ridden.damage().isWreck()) {
            return;
        }
        VehicleState state = ridden.state();
        vehicle = ridden;
        int seat = ridden.seatOf(player);
        var eyes = state.toLocal(Conv.core(player.getEyePosition()));
        var look = state.rotation().inverse().rotate(GunnerSight.look(player));
        seen = Cockpit.of(ridden.spec()).flatMap(c -> c.lookedAt(seat, ridden.spec().swivel(), ridden.swung(1), eyes, look)).orElse(null);
        if (seen == null && ridden.turret() != null && ridden.turret().flak() != null && ridden.turret().hasSight(seat)) {
            seenScreen = Cockpit.of(ridden.spec())
                    .flatMap(c -> c.lookedAtScreen(seat, ridden.spec().swivel(), ridden.swung(1), eyes, look))
                    .filter(s -> s.which().view() == PanelSpec.View.RADAR)
                    .orElse(null);
        }
    }

    static boolean isLooking() {
        return seen != null || seenScreen != null;
    }

    static boolean isPressing(int which, PanelSpec.Switch each) {
        return since < HELD && which == pushedIn && each.equals(pushed);
    }

    /**
     * The player has pressed the use button.
     *
     * @return whether that was meant for a switch
     */
    public static boolean press() {
        if (down) {
            return true; // held down, the game calls this several times a second
        }
        Cockpit.Seen at = seen;
        VehicleEntity mine = vehicle;
        if (mine == null) {
            return false;
        }
        if (at == null) {
            if (seenScreen != null && mine.turret() != null && !mine.turret().isBroken()) {
                down = true;
                Minecraft.getInstance().gui.setScreen(new FlakRadarScreen(mine));
                return true;
            }
            return false;
        }
        down = true;
        since = 0;
        pushed = at.which();
        pushedIn = mine.getId();
        ClientPlayNetworking.send(new VehiclePayloads.Work(switch (at.which().job()) {
            case HEADLIGHTS -> VehiclePayloads.Control.HEADLIGHTS;
            case WINDOW -> VehiclePayloads.Control.WINDOW;
            case SMOKE -> VehiclePayloads.Control.SMOKE;
            case SHELLS -> VehiclePayloads.Control.SHELLS;
            case STOW -> VehiclePayloads.Control.STOW;
            case HORN -> VehiclePayloads.Control.HORN;
            case LAY -> VehiclePayloads.Control.LAY;
            case CRANE -> VehiclePayloads.Control.CRANE;
            case FIRE -> VehiclePayloads.Control.FIRE;
            case JACKS -> VehiclePayloads.Control.JACKS;
            case GEAR -> VehiclePayloads.Control.GEAR;
            case RADAR -> VehiclePayloads.Control.RADAR;
            case RAMP -> VehiclePayloads.Control.RAMP;
            case FLAK_MODE -> VehiclePayloads.Control.FLAK_MODE;
        }));
        return true;
    }

    /** What the switch in front of them does, and how it stands. */
    public static void draw(GuiGraphicsExtractor g) {
        Cockpit.Seen at = seen;
        VehicleEntity mine = vehicle;
        if (mine == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        int x = g.guiWidth() / 2;
        int y = g.guiHeight() / 2 + 12;
        if (at == null) {
            if (seenScreen != null) {
                g.centeredText(mc.font, Component.translatable("gui.modern_warfare.switch.radar_scope"), x, y, 0xFFFFFFFF);
                g.centeredText(mc.font, Component.translatable("gui.modern_warfare.switch.hint", mc.options.keyUse.getTranslatedKeyMessage()), x, y + 11, 0xFF7DFF8C);
            }
            return;
        }
        String key = "gui.modern_warfare.switch." + at.which().job().name().toLowerCase(Locale.ROOT);
        VehicleTurret turret = mine.turret();
        VehicleLauncher launcher = mine.launcher();
        Component what = switch (at.which().job()) {
            case HEADLIGHTS -> Component.translatable(key + (mine.isLit() ? ".on" : ".off"));
            case WINDOW -> Component.translatable(key + (hasShutter(mine) ? "" : ".glass") + (isOpen(mine, at.panel().seats().getFirst()) ? ".on" : ".off"));
            case SMOKE -> Component.translatable(key, mine.smokeGrenades());
            case SHELLS -> Component.translatable(key, launcher != null
                    ? Component.translatable("gui.modern_warfare.filling." + launcher.rack().chosen().name().toLowerCase(Locale.ROOT)) : Component.translatable("gui.modern_warfare.sight.round_"
                    + (turret == null ? ShellKind.HEAT : turret.gun().chosen()).name().toLowerCase(Locale.ROOT)));
            case STOW -> Component.translatable(key + (launcher == null ? "" : ".launcher"));
            case JACKS -> Component.translatable(key + (launcher != null && launcher.rack().jacksWanted() ? ".on" : ".off"));
            case GEAR -> Component.translatable(key + (mine.wantsWheels() ? ".on" : ".off"));
            case RADAR -> Component.translatable(key + (SensorHud.isOn(mine.getId()) ? ".on" : ".off"));
            case RAMP -> Component.translatable(key + (mine.isRampDown() ? ".on" : ".off"));
            case LAY -> Component.translatable(key + (launcher == null ? ".gun" : ""));
            case FLAK_MODE -> Component.translatable(key,
                    (turret != null && turret.flak() != null ? turret.flak().mode() : FlakControl.Mode.MANUAL).name());
            case HORN, CRANE, FIRE -> Component.translatable(key);
        };
        g.centeredText(mc.font, what, x, y, 0xFFFFFFFF);
        g.centeredText(mc.font, Component.translatable("gui.modern_warfare.switch.hint", mc.options.keyUse.getTranslatedKeyMessage()), x, y + 11, 0xFF7DFF8C);
    }

    private static boolean hasShutter(VehicleEntity mine) {
        return mine.spec().fittings().windows().stream().anyMatch(WindowSpec::shutter);
    }

    private static boolean isOpen(VehicleEntity mine, int seat) {
        var windows = mine.spec().fittings().windows();
        for (int i = 0; i < windows.size(); i++) {
            if (windows.get(i).seats().getFirst() == seat && mine.isWindowOpen(i)) {
                return true;
            }
        }
        return false;
    }
}
