package com.conasg.modernwarfare.mc.client;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.mc.client.display.CrtGuiPrimitives;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.PanelBlockEntity;
import com.conasg.modernwarfare.mc.network.RadarConfigPayload;
import com.conasg.modernwarfare.mc.radar.ScopeBlip;
import com.conasg.modernwarfare.mc.radar.TargetCategory;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.List;

/** Air-defence fire-control console: PPI scope, contact table, ammo/power bars, and EMCON switches. */
public class RadarScreen extends Screen {

    private static final Identifier SCOPE = ModernWarfare.id("textures/gui/radar_scope.png");
    private static final int SIZE = 256;
    private static final float SCALE = 0.66f;
    private static final int GREEN = 0x33FF55;
    private static final int AMBER = 0xFFB000;
    private static final int CYAN = 0x33DDFF;
    private static final int RED = 0xFF5050;

    private final BlockPos pos;
    private final RadarScopeRenderer scope = new RadarScopeRenderer();
    private boolean active = true;
    private int mask = TargetCategory.defaultMask();
    private int switchesTop;

    public RadarScreen(BlockPos pos) {
        super(Component.translatable("screen.modern_warfare.radar"));
        this.pos = pos;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private int scopeCx() {
        return width / 2 - 86;
    }

    private int scopeCy() {
        return height / 2;
    }

    private int scaledHalf() {
        return (int) (SIZE / 2 * SCALE);
    }

    private int rightX() {
        return scopeCx() + scaledHalf() + 14;
    }

    @Override
    protected void init() {
        if (minecraft != null && DimensionInterference.isScrambled(minecraft.level)) {
            return;
        }
        PanelBlockEntity panel = panel();
        this.active = panel == null || panel.primaryActive();
        this.mask = panel != null ? panel.categoryMask() : TargetCategory.defaultMask();

        int x = rightX();
        int w = Math.max(120, Math.min(170, width - x - 8));
        int h = 13;
        int y = scopeCy() + 26;
        this.switchesTop = y;

        CrtButton power = new CrtButton(x, y, w, h,
                Component.translatable("button.modern_warfare.radar.emitter"), b -> {
            active = !active;
            ((CrtButton) b).withState(active);
            send();
        }, AMBER);
        addRenderableWidget(power.withState(active));
        y += h + 9;

        for (TargetCategory category : TargetCategory.values()) {
            final TargetCategory cat = category;
            CrtButton toggle = new CrtButton(x, y, w, h,
                    Component.translatable(category.translationKey()), b -> {
                mask ^= cat.bit();
                ((CrtButton) b).withState((mask & cat.bit()) != 0);
                send();
            }, GREEN);
            addRenderableWidget(toggle.withState((mask & category.bit()) != 0));
            y += h + 3;
        }
    }

    private void send() {
        ClientPlayNetworking.send(new RadarConfigPayload(pos, active, mask));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        if (minecraft != null && DimensionInterference.isScrambled(minecraft.level)) {
            g.fill(0, 0, width, height, 0xAA040806);
            int l = (width - 280) / 2;
            int t = (height - 180) / 2;
            CrtGuiPrimitives.drawFrame(g, l, t, 280, 180);
            CrtGuiPrimitives.drawHeader(g, font, l, t, 280, "AIR DEFENCE RADAR", mouseX, mouseY);
            CrtGuiPrimitives.drawScrambledOverlay(g, font, l + 2, t + 25, 276, 153,
                    DimensionInterference.SHORT_TAG, DimensionInterference.detailWarning(minecraft.level));
            return;
        }
        super.extractRenderState(g, mouseX, mouseY, partialTick);

        PanelBlockEntity panel = panel();
        double range = panel != null ? panel.displayRange() : 160.0;
        boolean op = panel != null && panel.radarCount() > 0 && panel.anyOperational();
        List<ScopeBlip> blips = op ? panel.scopeBlips() : List.of();
        scope.update(blips);

        int cx = scopeCx();
        int cy = scopeCy();
        double scale = RadarScopeRenderer.RADIUS / range;

        g.pose().pushMatrix();
        g.pose().translate(cx, cy);
        g.pose().scale(SCALE, SCALE);
        g.blit(RenderPipelines.GUI_TEXTURED, SCOPE, -SIZE / 2, -SIZE / 2, 0f, 0f, SIZE, SIZE, SIZE, SIZE);

        if (op) {
            double time = (minecraft != null && minecraft.level != null)
                    ? minecraft.level.getGameTime() + partialTick : 0.0;
            float sweepDeg = (float) ((time * (90.0 / 20.0)) % 360.0);
            scope.draw(g, blips, scale, sweepDeg);
        }
        g.pose().popMatrix();

        int scopeTop = cy - scaledHalf();
        g.centeredText(font, Component.translatable("direction.modern_warfare.north"),
                cx, scopeTop - 10, 0xFF000000 | GREEN);
        g.centeredText(font, Component.translatable("gui.modern_warfare.radar.scale",
                        (int) range, (int) (range / 3)),
                cx, cy + scaledHalf() + 4, 0xFF3A7A4A);
        if (!op) {
            Component offline = Component.translatable((panel == null || panel.radarCount() == 0)
                    ? "gui.modern_warfare.radar.no_radar"
                    : !active ? "gui.modern_warfare.radar.offline" : "gui.modern_warfare.radar.no_power");
            g.centeredText(font, offline, cx, cy - 4, 0xFF000000 | RED);
        }

        g.text(font, Component.translatable("gui.modern_warfare.radar.title"),
                8, 8, 0xFF000000 | GREEN, false);
        g.fill(8, 19, scopeCx() + scaledHalf(), 20, 0x9033FF55);

        g.text(font, Component.translatable("gui.modern_warfare.radar.emission_tracking"),
                rightX(), switchesTop - 11, 0xFF3A7A4A, false);

        drawContacts(g, blips);
    }

    private void drawContacts(GuiGraphicsExtractor g, List<ScopeBlip> blips) {
        int x = rightX();
        int barW = Math.max(110, Math.min(170, width - x - 8));
        int y = scopeCy() - scaledHalf();

        PanelBlockEntity panel = panel();
        int loaded = panel != null ? panel.ammoLoaded() : 0;
        int cap = panel != null ? panel.ammoCapacity() : 0;
        g.text(font, Component.translatable("gui.modern_warfare.radar.engagement"),
                x, y, 0xFF3A7A4A, false);
        y += 10;
        if (cap == 0) {
            g.text(font, Component.translatable("gui.modern_warfare.radar.no_batteries"),
                    x, y, 0xFF000000 | RED, false);
            y += 13;
        } else {
            g.text(font, Component.translatable("gui.modern_warfare.radar.rockets", loaded, cap), x, y,
                    0xFF000000 | (loaded == 0 ? RED : GREEN), false);
            y += 11;
            g.fill(x, y, x + barW, y + 6, 0xFF202020);
            int filled = (int) Math.round(barW * (loaded / (double) cap));
            int color = loaded == 0 ? RED : (loaded * 2 >= cap ? GREEN : AMBER);
            g.fill(x, y, x + filled, y + 6, 0xFF000000 | color);
            y += 13;
        }

        if (panel != null && panel.requiresPower()) {
            int stored = panel.energyStored();
            int eCap = panel.energyCapacity();
            int pct = eCap > 0 ? (int) Math.round(100.0 * stored / eCap) : 0;
            g.text(font, Component.translatable("gui.modern_warfare.radar.power", pct),
                    x, y, 0xFF000000 | GREEN, false);
            y += 11;
            g.fill(x, y, x + barW, y + 6, 0xFF202020);
            int pFilled = eCap > 0 ? (int) Math.round(barW * (stored / (double) eCap)) : 0;
            int pColor = stored == 0 ? RED : (stored * 4 >= eCap ? GREEN : AMBER);
            g.fill(x, y, x + pFilled, y + 6, 0xFF000000 | pColor);
            y += 13;
        }

        String code = panel != null ? panel.iffCode() : "";
        Component iff = code.isEmpty()
                ? Component.translatable("gui.modern_warfare.radar.iff_off")
                : Component.translatable("gui.modern_warfare.radar.iff_on", code);
        g.text(font, iff, x, y, 0xFF000000 | (code.isEmpty() ? 0x808080 : CYAN), false);
        y += 13;

        g.text(font, Component.translatable("gui.modern_warfare.radar.contacts"),
                x, y, 0xFF000000 | GREEN, false);
        y += 12;
        int shown = 0;
        for (ScopeBlip b : blips) {
            if (b.interceptor()) {
                continue;
            }
            if (shown++ >= 5) {
                break;
            }
            double r = Math.max(0.01, Math.hypot(b.dx(), b.dz()));
            int range = (int) Math.round(r);
            int bearing = (((int) Math.round(Math.toDegrees(Math.atan2(b.dx(), -b.dz())))) + 360) % 360;
            int closing = (int) Math.round(-(b.vx() * b.dx() + b.vz() * b.dz()) / r);
            Component row = Component.translatable("gui.modern_warfare.radar.contact",
                    b.id(), range, String.format("%03d", bearing), String.format("%+d", closing));
            if (b.friendly()) {
                g.text(font, Component.translatable("gui.modern_warfare.radar.contact_friendly", row),
                        x, y, 0xFF000000 | CYAN, false);
            } else {
                Component contact = b.engaged()
                        ? Component.translatable("gui.modern_warfare.radar.contact_engaged", row) : row;
                g.text(font, contact, x, y,
                        0xFF000000 | (b.engaged() ? AMBER : GREEN), false);
            }
            y += 11;
        }
        if (shown == 0) {
            g.text(font, Component.translatable(active
                    ? "gui.modern_warfare.radar.no_contacts" : "gui.modern_warfare.radar.contacts_offline"),
                    x, y, 0xFF808080, false);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (minecraft != null && DimensionInterference.isScrambled(minecraft.level)) {
            int l = (width - 280) / 2;
            int t = (height - 180) / 2;
            int mx = (int) Math.round(event.x());
            int my = (int) Math.round(event.y());
            if (CrtGuiPrimitives.inRect(mx, my, l + 280 - 46, t + 4, 40, 15)
                    || !CrtGuiPrimitives.inRect(mx, my, l - 6, t - 6, 292, 192)) {
                onClose();
            }
            return true;
        }
        return super.mouseClicked(event, doubled);
    }

    private PanelBlockEntity panel() {
        if (minecraft == null || minecraft.level == null) {
            return null;
        }
        BlockEntity be = minecraft.level.getBlockEntity(pos);
        return be instanceof PanelBlockEntity p ? p : null;
    }
}
