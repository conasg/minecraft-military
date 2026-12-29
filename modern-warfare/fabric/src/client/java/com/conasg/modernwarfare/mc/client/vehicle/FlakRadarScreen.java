package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernengineering.mc.client.display.CrtGuiPrimitives;
import com.conasg.modernwarfare.core.vehicle.FlakControl;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.mc.vehicle.AirSensors;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernwarfare.mc.vehicle.VehiclePayloads;
import com.conasg.modernwarfare.mc.vehicle.VehicleTurret;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Interactive 2D PPI radar scope for the Flakpanzer Gepard's commander station.
 *
 * <p>Left-clicking a non-friendly blip designates and locks it in {@link FlakControl.Mode#TRACK}; right-clicking or
 * clicking empty scope drops lock. Bezel buttons control mode, radar mast, burst length, and direct firing.
 */
public final class FlakRadarScreen extends Screen {

    private static final int W = 316;
    private static final int H = 224;
    private static final int SCOPE_R = 82;
    private static final int PICK_R = 11;
    private static final int BLUE = 0xFF5AB8FF;

    private final VehicleEntity vehicle;
    private boolean mouseFiring;
    private boolean spaceFiring;
    private boolean sentFiring;

    public FlakRadarScreen(VehicleEntity vehicle) {
        super(Component.translatable("screen.modern_warfare.flak_radar"));
        this.vehicle = vehicle;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private int left() {
        return (width - W) / 2;
    }

    private int top() {
        return (height - H) / 2;
    }

    private int scopeX() {
        return left() + 94;
    }

    private int scopeY() {
        return top() + 116;
    }

    @Nullable
    private VehicleTurret turret() {
        if (minecraft == null || minecraft.player == null || minecraft.player.getVehicle() != vehicle || vehicle.isRemoved()) {
            return null;
        }
        VehicleTurret t = vehicle.turret();
        return t != null && !t.isBroken() && t.flak() != null && t.hasSight(vehicle.seatOf(minecraft.player)) ? t : null;
    }

    @Override
    public void tick() {
        VehicleTurret t = turret();
        if (t == null) {
            onClose();
            return;
        }
        boolean firing = mouseFiring || spaceFiring;
        if (firing || sentFiring) {
            ClientPlayNetworking.send(new VehiclePayloads.RadarFire(firing));
            sentFiring = firing;
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        VehicleTurret t = turret();
        if (t == null || t.flak() == null) {
            return;
        }
        FlakControl flak = t.flak();
        g.fill(0, 0, width, height, 0xAA040806);

        int l = left();
        int top = top();
        CrtGuiPrimitives.drawFrame(g, l, top, W, H);
        CrtGuiPrimitives.drawHeader(g, font, l, top, W, "GEPARD RADAR PPI", mouseX, mouseY);

        int cx = scopeX();
        int cy = scopeY();
        AirSensors.Picture picture = SensorHud.of(vehicle.getId());
        boolean radarOn = vehicle.isRadarOn() && picture != null && picture.on();
        double maxRange = t.spec().radar().map(r -> r.sees().range()).orElse(500.0);

        // Dark phosphor scope background & range rings
        drawDisc(g, cx, cy, SCOPE_R, 0xFF06120B);
        drawCircle(g, cx, cy, SCOPE_R, CrtGuiPrimitives.BORDER);
        drawCircle(g, cx, cy, SCOPE_R / 2, CrtGuiPrimitives.BORDER_DIM);
        g.fill(cx - SCOPE_R, cy, cx + SCOPE_R + 1, cy + 1, 0x40245838);
        g.fill(cx, cy - SCOPE_R, cx + 1, cy + SCOPE_R + 1, 0x40245838);

        // Turret bearing line
        double gunRad = Math.toRadians(t.turn(partialTick));
        drawLine(g, cx, cy, cx - (int) Math.round(Math.sin(gunRad) * SCOPE_R),
                cy - (int) Math.round(Math.cos(gunRad) * SCOPE_R), radarOn ? 0x90FFFFFF : 0x40FFFFFF);

        AirSensors.Contact lockedContact = null;
        AirSensors.Contact hoveredContact = null;

        if (!radarOn) {
            g.centeredText(font, Component.translatable("gui.modern_warfare.air.radar_off"), cx, cy - 4, CrtGuiPrimitives.AMBER);
        } else {
            // Rotating sweep line
            double sweepRad = gunRad + Math.toRadians(t.mast().spin(partialTick));
            drawLine(g, cx, cy, cx - (int) Math.round(Math.sin(sweepRad) * SCOPE_R),
                    cy - (int) Math.round(Math.cos(sweepRad) * SCOPE_R), CrtGuiPrimitives.GREEN);

            double heading = Math.toRadians(vehicle.getYRot());
            double sin = Math.sin(heading);
            double cos = Math.cos(heading);
            double scale = SCOPE_R / maxRange;
            double bestPick = PICK_R;

            for (AirSensors.Contact c : picture.contacts()) {
                double dx = c.at().x - vehicle.getX();
                double dz = c.at().z - vehicle.getZ();
                double px = (dz * sin - dx * cos) * scale;
                double py = -(dx * sin + dz * cos) * scale;
                if (Math.hypot(px, py) >= SCOPE_R - 2) {
                    continue;
                }
                int bx = cx + (int) Math.round(px);
                int by = cy + (int) Math.round(py);
                boolean isLocked = !c.coasting() && c.id() == flak.targetId();
                if (isLocked) {
                    lockedContact = c;
                }
                if (!c.friendly()) {
                    double d = Math.hypot(mouseX - bx, mouseY - by);
                    if (d < bestPick) {
                        bestPick = d;
                        hoveredContact = c;
                    }
                }
                int colour = c.coasting()
                        ? (c.friendly() ? 0x705AB8FF : 0x78FFB428)
                        : (c.friendly() ? BLUE : isLocked ? CrtGuiPrimitives.RED : CrtGuiPrimitives.AMBER);
                // Velocity vector
                double vx = (c.velocity().z * sin - c.velocity().x * cos) * scale * 2.0;
                double vy = -(c.velocity().x * sin + c.velocity().z * cos) * scale * 2.0;
                drawLine(g, bx, by, bx + (int) Math.round(vx), by + (int) Math.round(vy), colour);

                if (c.friendly() || c.coasting()) {
                    g.outline(bx - 3, by - 3, 7, 7, colour);
                } else {
                    g.fill(bx - 2, by - 2, bx + 3, by + 3, colour);
                }
                if (isLocked) {
                    int lockCol = flak.status() == FlakControl.Status.IN_RANGE ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.RED;
                    g.outline(bx - 6, by - 6, 13, 13, lockCol);
                }
            }
            if (hoveredContact != null && hoveredContact != lockedContact) {
                double dx = hoveredContact.at().x - vehicle.getX();
                double dz = hoveredContact.at().z - vehicle.getZ();
                int hx = cx + (int) Math.round((dz * sin - dx * cos) * scale);
                int hy = cy + (int) Math.round(-(dx * sin + dz * cos) * scale);
                g.outline(hx - 5, hy - 5, 11, 11, CrtGuiPrimitives.WHITE);
            }
        }

        // Range label
        g.text(font, ((int) maxRange) + "M", cx + SCOPE_R - 24, cy - SCOPE_R + 2, CrtGuiPrimitives.DIM, false);

        // --- Right bezel controls & telemetry ---
        int rx = l + 190;
        int rw = 116;
        int y = top + 30;

        // Status readout
        FlakControl.Status status = flak.status();
        int stCol = statusColor(status);
        g.text(font, Component.translatable("gui.modern_warfare.flak.status." + status.name().toLowerCase(Locale.ROOT)), rx, y, stCol, false);
        y += 11;
        if (status == FlakControl.Status.LOCKING) {
            g.outline(rx, y, rw, 5, CrtGuiPrimitives.BORDER);
            g.fill(rx + 1, y + 1, rx + 1 + (int) Math.round((rw - 2) * flak.lockProgress()), y + 4, CrtGuiPrimitives.AMBER);
        } else {
            g.fill(rx, y + 2, rx + rw, y + 3, CrtGuiPrimitives.BORDER_DIM);
        }
        y += 9;

        // Mode button
        String modeLabel = "MODE: " + flak.mode().name();
        int modeBg = flak.mode() == FlakControl.Mode.AUTO ? CrtGuiPrimitives.AMBER_DIM
                : flak.mode() == FlakControl.Mode.TRACK ? CrtGuiPrimitives.GREEN_DIM : 0xFF141816;
        int modeFg = flak.mode() == FlakControl.Mode.AUTO ? CrtGuiPrimitives.AMBER
                : flak.mode() == FlakControl.Mode.TRACK ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.WHITE;
        CrtGuiPrimitives.drawButton(g, font, rx, y, rw, 16, modeLabel, mouseX, mouseY, modeBg, modeFg, modeFg);
        y += 20;

        // Radar button
        CrtGuiPrimitives.drawButton(g, font, rx, y, rw, 16, radarOn ? "RADAR: ON" : "RADAR: OFF", mouseX, mouseY,
                radarOn ? CrtGuiPrimitives.GREEN_DIM : 0xFF141816,
                radarOn ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.BORDER,
                radarOn ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.MUTED);
        y += 20;

        // Burst button
        CrtGuiPrimitives.drawButton(g, font, rx, y, rw, 16, "BURST: " + flak.burst().name(), mouseX, mouseY,
                0xFF122018, CrtGuiPrimitives.BORDER, CrtGuiPrimitives.GREEN);
        y += 20;

        // Fire button
        boolean canFire = flak.mode() == FlakControl.Mode.TRACK && status == FlakControl.Status.IN_RANGE;
        boolean fireLit = canFire && (mouseFiring || spaceFiring);
        CrtGuiPrimitives.drawButton(g, font, rx, y, rw, 18, fireLit ? "FIRING" : "FIRE [SPACE]", mouseX, mouseY,
                fireLit ? 0xFF551812 : canFire ? 0xFF2D1410 : 0xFF141816,
                canFire ? CrtGuiPrimitives.RED : CrtGuiPrimitives.BORDER_DIM,
                canFire ? CrtGuiPrimitives.RED : CrtGuiPrimitives.MUTED);
        y += 24;

        // Target telemetry (locked, else hovered)
        AirSensors.Contact shown = lockedContact != null ? lockedContact : hoveredContact;
        String tgtHeader = lockedContact != null ? "LOCKED TARGET"
                : shown == null ? "NO TARGET"
                : shown.coasting() ? "LOST (MEM)" : "HOVER CONTACT";
        g.text(font, tgtHeader, rx, y,
                lockedContact != null ? CrtGuiPrimitives.GREEN : shown != null && shown.coasting() ? CrtGuiPrimitives.AMBER : CrtGuiPrimitives.DIM, false);
        y += 11;
        if (shown != null) {
            double rng = shown.at().distanceTo(vehicle.position());
            int alt = (int) Math.round(shown.at().y - vehicle.getY());
            int spd = (int) Math.round(shown.velocity().length());
            g.text(font, String.format("RNG %03dM  ALT %+dM", (int) Math.round(rng), alt), rx, y, CrtGuiPrimitives.WHITE, false);
            y += 10;
            g.text(font, String.format("SPD %d M/S", spd), rx, y, CrtGuiPrimitives.CYAN, false);
        } else {
            g.text(font, "CLICK BLIP TO LOCK", rx, y, CrtGuiPrimitives.MUTED, false);
            y += 10;
        }
        y += 14;

        // Flak ammo
        int flakRounds = t.gun().rounds(ShellKind.FLAK);
        g.text(font, "FLAK: " + flakRounds, rx, y, flakRounds == 0 ? CrtGuiPrimitives.RED : flakRounds <= 100 ? CrtGuiPrimitives.AMBER : CrtGuiPrimitives.GREEN, false);

        // Footer hint
        g.text(font, "LMB: LOCK   RMB: DROP   SPACE: FIRE", l + 10, top + H - 14, CrtGuiPrimitives.DIM, false);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        VehicleTurret t = turret();
        if (t == null) {
            onClose();
            return true;
        }
        int mx = (int) Math.round(event.x());
        int my = (int) Math.round(event.y());
        int l = left();
        int top = top();

        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            ClientPlayNetworking.send(new VehiclePayloads.Designate(FlakControl.NO_TARGET));
            playClick(0.7f);
            return true;
        }
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return super.mouseClicked(event, doubleClick);
        }

        // Close button or outside frame
        if (mx < l - 6 || mx > l + W + 6 || my < top - 6 || my > top + H + 6
                || CrtGuiPrimitives.inRect(mx, my, l + W - 46, top + 4, 40, 15)) {
            onClose();
            return true;
        }

        // Right bezel buttons
        int rx = l + 190;
        int rw = 116;
        int y = top + 50;
        if (CrtGuiPrimitives.inRect(mx, my, rx, y, rw, 16)) {
            ClientPlayNetworking.send(new VehiclePayloads.Work(VehiclePayloads.Control.FLAK_MODE));
            playClick(1.0f);
            return true;
        }
        y += 20;
        if (CrtGuiPrimitives.inRect(mx, my, rx, y, rw, 16)) {
            ClientPlayNetworking.send(new VehiclePayloads.Work(VehiclePayloads.Control.RADAR));
            playClick(1.1f);
            return true;
        }
        y += 20;
        if (CrtGuiPrimitives.inRect(mx, my, rx, y, rw, 16)) {
            ClientPlayNetworking.send(new VehiclePayloads.Work(VehiclePayloads.Control.FLAK_BURST));
            playClick(1.0f);
            return true;
        }
        y += 20;
        if (CrtGuiPrimitives.inRect(mx, my, rx, y, rw, 18)) {
            mouseFiring = true;
            ClientPlayNetworking.send(new VehiclePayloads.RadarFire(true));
            sentFiring = true;
            return true;
        }

        // Click inside PPI scope -> pick nearest non-friendly blip or drop lock
        int cx = scopeX();
        int cy = scopeY();
        if (Math.hypot(mx - cx, my - cy) <= SCOPE_R) {
            AirSensors.Contact picked = pickBlip(t, mx, my);
            ClientPlayNetworking.send(new VehiclePayloads.Designate(picked != null ? picked.id() : FlakControl.NO_TARGET));
            playClick(picked != null ? 1.3f : 0.7f);
            return true;
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && mouseFiring) {
            mouseFiring = false;
            if (!spaceFiring && sentFiring) {
                ClientPlayNetworking.send(new VehiclePayloads.RadarFire(false));
                sentFiring = false;
            }
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == InputConstants.KEY_ESCAPE || (minecraft != null && minecraft.options.keyInventory.matches(event))) {
            onClose();
            return true;
        }
        if (key == InputConstants.KEY_SPACE) {
            spaceFiring = true;
            ClientPlayNetworking.send(new VehiclePayloads.RadarFire(true));
            sentFiring = true;
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (event.key() == InputConstants.KEY_SPACE && spaceFiring) {
            spaceFiring = false;
            if (!mouseFiring && sentFiring) {
                ClientPlayNetworking.send(new VehiclePayloads.RadarFire(false));
                sentFiring = false;
            }
            return true;
        }
        return super.keyReleased(event);
    }

    @Override
    public void removed() {
        if (sentFiring) {
            ClientPlayNetworking.send(new VehiclePayloads.RadarFire(false));
            sentFiring = false;
        }
        super.removed();
    }

    @Nullable
    private AirSensors.Contact pickBlip(VehicleTurret t, int mx, int my) {
        AirSensors.Picture picture = SensorHud.of(vehicle.getId());
        if (picture == null || !picture.on()) {
            return null;
        }
        double maxRange = t.spec().radar().map(r -> r.sees().range()).orElse(500.0);
        double heading = Math.toRadians(vehicle.getYRot());
        double sin = Math.sin(heading);
        double cos = Math.cos(heading);
        double scale = SCOPE_R / maxRange;
        int cx = scopeX();
        int cy = scopeY();
        AirSensors.Contact best = null;
        double bestDist = PICK_R;
        for (AirSensors.Contact c : picture.contacts()) {
            if (c.friendly() || c.coasting()) {
                continue;
            }
            double dx = c.at().x - vehicle.getX();
            double dz = c.at().z - vehicle.getZ();
            double px = (dz * sin - dx * cos) * scale;
            double py = -(dx * sin + dz * cos) * scale;
            if (Math.hypot(px, py) >= SCOPE_R - 2) {
                continue;
            }
            double d = Math.hypot(mx - (cx + px), my - (cy + py));
            if (d < bestDist) {
                bestDist = d;
                best = c;
            }
        }
        return best;
    }

    private void playClick(float pitch) {
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.LEVER_CLICK, pitch, 0.5f));
        }
    }

    private static int statusColor(FlakControl.Status status) {
        return switch (status) {
            case IN_RANGE -> CrtGuiPrimitives.GREEN;
            case HOLD_FIRE, NO_FLAK -> CrtGuiPrimitives.RED;
            case SLEWING, LOCKING, OUT_OF_RANGE, BLOCKED -> CrtGuiPrimitives.AMBER;
            default -> CrtGuiPrimitives.DIM;
        };
    }

    private static void drawDisc(GuiGraphicsExtractor g, int cx, int cy, int r, int colour) {
        for (int dy = -r; dy <= r; dy++) {
            int dx = (int) Math.floor(Math.sqrt(r * r - dy * dy));
            g.fill(cx - dx, cy + dy, cx + dx + 1, cy + dy + 1, colour);
        }
    }

    private static void drawCircle(GuiGraphicsExtractor g, int cx, int cy, int r, int colour) {
        int steps = Math.max(32, r * 2);
        for (int i = 0; i < steps; i++) {
            double a = i * Math.TAU / steps;
            int px = cx + (int) Math.round(Math.cos(a) * r);
            int py = cy + (int) Math.round(Math.sin(a) * r);
            g.fill(px, py, px + 1, py + 1, colour);
        }
    }

    private static void drawLine(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int colour) {
        int dx = Math.abs(x1 - x0);
        int dy = Math.abs(y1 - y0);
        int steps = Math.max(dx, dy);
        if (steps == 0) {
            g.fill(x0, y0, x0 + 1, y0 + 1, colour);
            return;
        }
        for (int i = 0; i <= steps; i++) {
            int x = x0 + (x1 - x0) * i / steps;
            int y = y0 + (y1 - y0) * i / steps;
            g.fill(x, y, x + 1, y + 1, colour);
        }
    }
}
