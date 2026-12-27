package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernengineering.core.ui.TacticalTheme.KeyStyle;
import com.conasg.modernengineering.mc.client.display.CrtGuiPrimitives;
import com.conasg.modernwarfare.core.vehicle.Blueprint;
import com.conasg.modernwarfare.core.vehicle.Box;
import com.conasg.modernwarfare.core.vehicle.BuildJob;
import com.conasg.modernwarfare.core.vehicle.BuildJob.Snag;
import com.conasg.modernwarfare.core.vehicle.BuildZone;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.mc.vehicle.VehicleBayBlockEntity;
import com.conasg.modernwarfare.mc.vehicle.VehicleBayMenu;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The vehicle bay controller's screen: a list of vehicles beside what the chosen one needs. The zone is set up
 * behind the cog, or before anything else when there is none.
 */
public final class VehicleBayScreen extends AbstractContainerScreen<VehicleBayMenu> {

    private static final int HEIGHT = 230;
    /** The list, on the left. */
    private static final int LIST_X = 8;
    private static final int LIST_Y = 35;
    private static final int LIST_W = 84;
    private static final int ROW = 14;
    private static final int ROWS = 8;
    private static final int PREVIEW_Y = 151;
    private static final int PREVIEW_H = 71;
    /** Everything else, on the right. */
    private static final int MAIN_X = 98;
    private static final int MAIN_W = 188;
    private static final int COLUMNS = 4;
    private static final int CELL = 47;
    private static final int GAUGE_X = 277;
    private static final int GAUGE_Y = 106;
    private static final int GAUGE_H = 116;
    private static final int PLAN_Y = 34;
    private static final int PLAN_H = 116;

    private static final String[] COG = {
            "...##...", ".######.", ".##..##.", "##....##", "##....##", ".##..##.", ".######.", "...##..."};

    private record Button(int x, int y, int w, String text, KeyStyle style, Runnable press) {
        static final int H = 13;
    }

    /** Which way the player was looking when this opened, so that the plan is the way round they see it. */
    private final Direction ahead;
    private Blueprint.Kind tab = Blueprint.Kind.LAND;
    private int scroll;
    private boolean settings;
    @Nullable
    private VehicleEntity model;

    public VehicleBayScreen(VehicleBayMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, VehicleBayMenu.WIDTH, HEIGHT);
        ahead = inventory.player.getDirection();
        VehicleBayBlockEntity bay = menu.bay();
        if (bay != null) {
            tab = bay.job().blueprint().kind();
        }
    }

    boolean isFor(BlockPos pos) {
        VehicleBayBlockEntity bay = menu.bay();
        return bay != null && bay.getBlockPos().equals(pos);
    }

    // --- Buttons and the list --------------------------------------------------------------------

    private List<Button> buttons(VehicleBayBlockEntity bay) {
        List<Button> all = new ArrayList<>();
        boolean running = bay.job().isRunning();
        if (bay.zone() == null) {
            all.add(new Button(leftPos + VehicleBayMenu.WIDTH / 2 - 50, topPos + 160, 100, "MARK ZONE",
                    KeyStyle.AMBER_LIT, () -> markZone(bay)));
            return all;
        }
        for (Blueprint.Kind kind : Blueprint.Kind.values()) {
            all.add(new Button(leftPos + LIST_X + kind.ordinal() * 28, topPos + 20, 27, kind.name(),
                    kind == tab ? KeyStyle.GREEN_LIT : KeyStyle.DARK, () -> {
                        tab = kind;
                        scroll = 0;
                    }));
        }
        if (settings) {
            if (!running) {
                all.add(new Button(leftPos + MAIN_X, topPos + 168, 58, "< TURN", KeyStyle.DARK,
                        () -> send(VehicleBayMenu.TURN_LEFT)));
                all.add(new Button(leftPos + MAIN_X + 62, topPos + 168, 58, "TURN >", KeyStyle.DARK,
                        () -> send(VehicleBayMenu.TURN_RIGHT)));
                all.add(new Button(leftPos + MAIN_X + 124, topPos + 168, 64, "NEW ZONE", KeyStyle.DARK,
                        () -> markZone(bay)));
            }
            all.add(new Button(leftPos + MAIN_X + 124, topPos + 206, 64, "DONE", KeyStyle.GREEN_LIT,
                    () -> settings = false));
        } else if (running) {
            all.add(new Button(leftPos + MAIN_X + 134, topPos + 84, 54, "CANCEL", KeyStyle.CRIMSON,
                    () -> send(VehicleBayMenu.CANCEL)));
        } else {
            all.add(new Button(leftPos + MAIN_X + 134, topPos + 84, 54, "BUILD",
                    bay.snag() == Snag.NONE ? KeyStyle.GREEN_LIT : KeyStyle.DARK, () -> send(VehicleBayMenu.BUILD)));
        }
        return all;
    }

    private void markZone(VehicleBayBlockEntity bay) {
        BlockPos pos = bay.getBlockPos();
        onClose();
        VehicleBayMarker.start(pos);
    }

    private void send(int button) {
        if (minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, button);
        }
    }

    private List<Blueprint> listed() {
        return Blueprint.ALL.stream().filter(b -> b.kind() == tab).toList();
    }

    private boolean isOverCog(int mouseX, int mouseY) {
        return CrtGuiPrimitives.inRect(mouseX, mouseY, leftPos + VehicleBayMenu.WIDTH - 22, topPos + 2, 14, 12);
    }

    /** The vehicle in the list under the mouse. */
    @Nullable
    private Blueprint listedAt(int mouseX, int mouseY) {
        if (!CrtGuiPrimitives.inRect(mouseX, mouseY, leftPos + LIST_X, topPos + LIST_Y, LIST_W, ROWS * ROW)) {
            return null;
        }
        int row = scroll + (mouseY - topPos - LIST_Y) / ROW;
        List<Blueprint> all = listed();
        return row < all.size() ? all.get(row) : null;
    }

    private void click() {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        VehicleBayBlockEntity bay = menu.bay();
        if (bay != null && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            int x = (int) event.x();
            int y = (int) event.y();
            for (Button b : buttons(bay)) {
                if (CrtGuiPrimitives.inRect(x, y, b.x, b.y, b.w, Button.H)) {
                    click();
                    b.press.run();
                    return true;
                }
            }
            if (bay.zone() != null) {
                if (isOverCog(x, y)) {
                    click();
                    settings = !settings;
                    return true;
                }
                Blueprint chosen = listedAt(x, y);
                if (chosen != null) {
                    click();
                    send(VehicleBayMenu.CHOOSE + Blueprint.ALL.indexOf(chosen));
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double across, double down) {
        if (CrtGuiPrimitives.inRect((int) mouseX, (int) mouseY, leftPos + LIST_X, topPos + LIST_Y, LIST_W, ROWS * ROW)) {
            scroll = Mth.clamp(scroll - (int) Math.signum(down), 0, Math.max(0, listed().size() - ROWS));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, across, down);
    }

    // --- Drawing ---------------------------------------------------------------------------------

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        g.text(font, title, 8, 5, CrtGuiPrimitives.GREEN, false);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(g, mouseX, mouseY, partialTick);
        CrtGuiPrimitives.drawContainerChassis(g, leftPos, topPos, imageWidth, imageHeight, topPos + imageHeight - 5);
        VehicleBayBlockEntity bay = menu.bay();
        BuildZone zone = bay == null ? null : bay.zone();
        menu.hideSlots(zone == null || settings);
        if (bay == null) {
            return;
        }
        if (zone == null) {
            drawWelcome(g, bay);
        } else {
            drawCog(g, mouseX, mouseY);
            drawList(g, bay, mouseX, mouseY);
            drawPreview(g, bay.job().blueprint().vehicle());
            if (settings) {
                drawSettings(g, bay, zone);
            } else {
                drawMain(g, bay);
            }
        }
        for (Button b : buttons(bay)) {
            CrtGuiPrimitives.drawHardwareButton(g, font, b.x, b.y, b.w, Button.H, b.text, mouseX, mouseY, b.style, 0);
        }
    }

    private void drawWelcome(GuiGraphicsExtractor g, VehicleBayBlockEntity bay) {
        VehicleSpec vehicle = bay.job().blueprint().vehicle();
        String[] lines = {"Vehicles are built out in the open.", "First, choose where.", "",
                "1. Press MARK ZONE.", "2. Right-click one corner of the ground.", "3. Right-click the opposite corner.", "",
                name(bay.job().blueprint()) + " needs at least " + size(vehicle) + " blocks."};
        centred(g, "SET UP A BUILD ZONE", 34, CrtGuiPrimitives.AMBER);
        for (int i = 0; i < lines.length; i++) {
            centred(g, lines[i], 56 + i * 11, CrtGuiPrimitives.DIM);
        }
    }

    private void centred(GuiGraphicsExtractor g, String text, int y, int colour) {
        g.text(font, text, leftPos + (VehicleBayMenu.WIDTH - font.width(text)) / 2, topPos + y, colour, false);
    }

    private void drawCog(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int colour = settings || isOverCog(mouseX, mouseY) ? CrtGuiPrimitives.WHITE : CrtGuiPrimitives.GREEN;
        for (int y = 0; y < COG.length; y++) {
            for (int x = 0; x < COG[y].length(); x++) {
                if (COG[y].charAt(x) == '#') {
                    int px = leftPos + VehicleBayMenu.WIDTH - 19 + x;
                    g.fill(px, topPos + 4 + y, px + 1, topPos + 5 + y, colour);
                }
            }
        }
    }

    private void drawList(GuiGraphicsExtractor g, VehicleBayBlockEntity bay, int mouseX, int mouseY) {
        int x = leftPos + LIST_X;
        int y = topPos + LIST_Y;
        g.fill(x, y, x + LIST_W, y + ROWS * ROW, CrtGuiPrimitives.SLOT_BG);
        CrtGuiPrimitives.drawBorder(g, x - 1, y - 1, LIST_W + 2, ROWS * ROW + 2, CrtGuiPrimitives.BORDER);
        List<Blueprint> all = listed();
        if (all.isEmpty()) {
            g.text(font, "NONE YET", x + 5, y + 4, CrtGuiPrimitives.MUTED, false);
        }
        Blueprint under = listedAt(mouseX, mouseY);
        boolean longer = all.size() > ROWS;
        for (int i = 0; i < ROWS && scroll + i < all.size(); i++) {
            Blueprint b = all.get(scroll + i);
            int ry = y + i * ROW;
            boolean chosen = b.equals(bay.job().blueprint());
            if (chosen || b.equals(under)) {
                g.fill(x, ry, x + LIST_W, ry + ROW, chosen ? CrtGuiPrimitives.BORDER : CrtGuiPrimitives.SLOT_BORDER);
            }
            boolean possible = b.suits(bay.isOnWater()) && (chosen || !bay.job().isRunning());
            int colour = !possible ? CrtGuiPrimitives.MUTED : chosen ? CrtGuiPrimitives.WHITE : CrtGuiPrimitives.GREEN;
            g.text(font, font.plainSubstrByWidth(name(b), LIST_W - (longer ? 10 : 6)), x + 4, ry + 3, colour, false);
        }
        if (longer) {
            int length = ROWS * ROW * ROWS / all.size();
            int from = (ROWS * ROW - length) * scroll / (all.size() - ROWS);
            g.fill(x + LIST_W - 3, y + from, x + LIST_W, y + from + length, CrtGuiPrimitives.GREEN_DIM);
        }
    }

    /** The chosen vehicle, turning slowly. */
    private void drawPreview(GuiGraphicsExtractor g, VehicleSpec vehicle) {
        int x = leftPos + LIST_X;
        int y = topPos + PREVIEW_Y;
        g.fill(x, y, x + LIST_W, y + PREVIEW_H, CrtGuiPrimitives.SLOT_BG);
        CrtGuiPrimitives.drawBorder(g, x - 1, y - 1, LIST_W + 2, PREVIEW_H + 2, CrtGuiPrimitives.BORDER_DIM);
        if (minecraft.level == null) {
            return;
        }
        if (model == null || model.spec() != vehicle) {
            model = VehicleEntity.create(minecraft.level, vehicle);
        }
        if (model == null) {
            return;
        }
        EntityRenderState state = minecraft.getEntityRenderDispatcher().getRenderer(model).createRenderState(model, 1.0f);
        state.lightCoords = net.minecraft.util.LightCoordsUtil.FULL_BRIGHT;
        state.shadowPieces.clear();
        state.outlineColor = 0;
        Box size = vehicle.outline();
        float length = (float) Math.hypot(size.maxZ() - size.minZ(), size.maxX() - size.minX());
        Quaternionf turn = new Quaternionf().rotateZ(Mth.PI).rotateX(-0.42f)
                .rotateY((Util.getMillis() % 14_000L) / 14_000.0f * Mth.TWO_PI);
        g.entity(state, (LIST_W - 6) / length, new Vector3f(0, (float) (size.minY() + size.maxY()) / 2, 0), turn, null,
                x, y, x + LIST_W, y + PREVIEW_H);
    }

    private void drawMain(GuiGraphicsExtractor g, VehicleBayBlockEntity bay) {
        for (Slot slot : menu.slots) {
            CrtGuiPrimitives.drawSlotFrame(g, leftPos + slot.x, topPos + slot.y,
                    slot.index < VehicleBayBlockEntity.SLOTS ? CrtGuiPrimitives.BORDER : CrtGuiPrimitives.SLOT_BORDER);
        }
        Blueprint blueprint = bay.job().blueprint();
        BuildJob job = bay.job();
        int x = leftPos + MAIN_X;
        g.text(font, name(blueprint), x, topPos + 22, CrtGuiPrimitives.WHITE, false);
        drawMaterials(g, blueprint, job.isRunning(), x, topPos + 34);
        boolean clear = bay.snag() == Snag.NONE;
        g.text(font, clear ? job.isRunning() ? "BUILDING" : "READY" : status(bay.snag(), blueprint), x, topPos + 75,
                clear ? CrtGuiPrimitives.GREEN : job.isRunning() ? CrtGuiPrimitives.RED : CrtGuiPrimitives.AMBER, false);
        if (job.isRunning()) {
            CrtGuiPrimitives.drawHorizontalBar(g, x + 1, topPos + 87, 92, 7, (int) (job.progress() * 100),
                    clear ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.AMBER);
            g.text(font, job.secondsLeft() + " s", x + 98, topPos + 87, CrtGuiPrimitives.GREEN, false);
        } else {
            g.text(font, "TAKES " + blueprint.seconds() + " s" + (bay.needsPower() ? ", " + blueprint.power() + " E/t" : ""),
                    x, topPos + 87, CrtGuiPrimitives.DIM, false);
        }
        if (bay.needsPower()) {
            CrtGuiPrimitives.drawVerticalGauge(g, font, leftPos + GAUGE_X, topPos + GAUGE_Y, 8, GAUGE_H, menu.energy(),
                    VehicleBayBlockEntity.ENERGY_CAPACITY,
                    bay.snag() == Snag.NO_POWER ? CrtGuiPrimitives.RED : CrtGuiPrimitives.GREEN, 0xFF0E1D15, "");
        }
    }

    private static String name(Blueprint blueprint) {
        return Component.translatable("entity.modern_warfare." + blueprint.vehicle().id()).getString();
    }

    private static String size(VehicleSpec vehicle) {
        Box b = vehicle.room();
        return (int) Math.ceil(b.maxX() - b.minX()) + "x" + (int) Math.ceil(b.maxZ() - b.minZ());
    }

    private void drawMaterials(GuiGraphicsExtractor g, Blueprint blueprint, boolean used, int x, int y) {
        for (int i = 0; i < blueprint.materials().size(); i++) {
            Blueprint.Material material = blueprint.materials().get(i);
            int cx = x + i % COLUMNS * CELL;
            int cy = y + i / COLUMNS * 19;
            int have = menu.stored(VehicleBayBlockEntity.item(material));
            boolean enough = used || have >= material.count();
            g.item(new ItemStack(VehicleBayBlockEntity.item(material)), cx, cy);
            g.text(font, used ? "x" + material.count() : have + "/" + material.count(), cx + 17, cy + 5,
                    enough ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.AMBER, false);
        }
    }

    private static String status(Snag snag, Blueprint blueprint) {
        return switch (snag) {
            case NONE -> "";
            case NO_ZONE -> "MARK A ZONE FIRST";
            case WRONG_PLACE -> blueprint.kind() == Blueprint.Kind.SEA ? "NEEDS A ZONE ON WATER" : "NEEDS A ZONE ON LAND";
            case TOO_SMALL -> "ZONE TOO SMALL: NEEDS " + size(blueprint.vehicle());
            case NO_GROUND -> blueprint.kind() == Blueprint.Kind.SEA ? "NEEDS WATER UNDER ALL OF IT" : "NOTHING TO STAND ON";
            case BLOCKED -> "BLOCKS IN THE WAY";
            case OCCUPIED -> "SOMETHING IN THE WAY";
            case MATERIALS -> "MATERIALS MISSING";
            case NO_POWER -> "NOT ENOUGH POWER";
        };
    }

    // --- The zone's settings ---------------------------------------------------------------------

    private void drawSettings(GuiGraphicsExtractor g, VehicleBayBlockEntity bay, BuildZone zone) {
        int x = leftPos + MAIN_X;
        g.text(font, "ZONE " + zone.width() + "x" + zone.length() + (bay.isOnWater() ? " ON WATER" : " ON LAND"), x, topPos + 22,
                CrtGuiPrimitives.WHITE, false);
        drawPlan(g, bay, zone, x, topPos + PLAN_Y);
        Direction facing = Direction.from2DDataValue(bay.turns());
        String way = facing == ahead ? "AWAY FROM YOU" : facing == ahead.getOpposite() ? "TOWARDS YOU"
                : facing == ahead.getClockWise() ? "TO YOUR RIGHT" : "TO YOUR LEFT";
        g.text(font, "FACES " + way, x, topPos + 154, CrtGuiPrimitives.GREEN, false);
        if (bay.job().isRunning()) {
            g.text(font, "FIXED WHILE BUILDING", x, topPos + 171, CrtGuiPrimitives.AMBER, false);
        } else if (bay.snag() != Snag.NONE && bay.snag().ordinal() < Snag.MATERIALS.ordinal()) {
            g.text(font, status(bay.snag(), bay.job().blueprint()), x, topPos + 188, CrtGuiPrimitives.AMBER, false);
        }
    }

    /** The zone from above, with whatever is ahead of the player at the top. */
    private void drawPlan(GuiGraphicsExtractor g, VehicleBayBlockEntity bay, BuildZone zone, int x, int y) {
        g.fill(x, y, x + MAIN_W, y + PLAN_H, CrtGuiPrimitives.SLOT_BG);
        CrtGuiPrimitives.drawBorder(g, x, y, MAIN_W, PLAN_H, CrtGuiPrimitives.BORDER);
        Direction right = ahead.getClockWise();
        int[] letters = {MAIN_W / 2 - 3, 3, MAIN_W - 9, PLAN_H / 2 - 4, MAIN_W / 2 - 3, PLAN_H - 11, 4, PLAN_H / 2 - 4};
        Direction side = ahead;
        for (int i = 0; i < 4; i++) {
            g.text(font, side.getName().substring(0, 1).toUpperCase(Locale.ROOT), x + letters[i * 2], y + letters[i * 2 + 1],
                    side == Direction.NORTH ? CrtGuiPrimitives.WHITE : CrtGuiPrimitives.MUTED, false);
            side = side.getClockWise();
        }
        double deskX = bay.getBlockPos().getX() + 0.5;
        double deskZ = bay.getBlockPos().getZ() + 0.5;
        double[] area = seen(zone.minX() - deskX, zone.minZ() - deskZ, zone.maxX() - deskX, zone.maxZ() - deskZ, right);
        double left = Math.min(area[0], -1);
        double top = Math.min(area[1], -1);
        double across = Math.max(area[2], 1) - left;
        double down = Math.max(area[3], 1) - top;
        double scale = Math.min(8, Math.min((MAIN_W - 34) / across, (PLAN_H - 34) / down));
        double ox = x + (MAIN_W - across * scale) / 2 - left * scale;
        double oy = y + (PLAN_H - down * scale) / 2 - top * scale;

        rect(g, area, ox, oy, scale, CrtGuiPrimitives.AMBER, 0x30FFB428);
        VehicleSpec vehicle = bay.job().blueprint().vehicle();
        Box space = zone.space(vehicle, bay.turns());
        boolean clear = bay.snag() == Snag.NONE || bay.snag().ordinal() >= Snag.MATERIALS.ordinal();
        int colour = clear ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.RED;
        double[] body = seen(space.minX() - deskX, space.minZ() - deskZ, space.maxX() - deskX, space.maxZ() - deskZ, right);
        rect(g, body, ox, oy, scale, colour, clear ? 0x3050E070 : 0x30FF4030);
        arrow(g, (int) Math.round(ox + (body[0] + body[2]) / 2 * scale), (int) Math.round(oy + (body[1] + body[3]) / 2 * scale),
                Direction.from2DDataValue(bay.turns()), right, colour);

        int half = Math.max(2, (int) Math.round(scale / 2));
        g.fill((int) ox - half, (int) oy - half, (int) ox + half, (int) oy + half, CrtGuiPrimitives.CYAN);
        g.text(font, "DESK", Mth.clamp((int) ox + half + 3, x + 12, x + MAIN_W - 36),
                Mth.clamp((int) oy - 4, y + 3, y + PLAN_H - 11), CrtGuiPrimitives.CYAN, false);
    }

    /** A rectangle on the ground, measured from the desk, as left, top, right, bottom on the plan. */
    private double[] seen(double x0, double z0, double x1, double z1, Direction right) {
        double u0 = x0 * right.getStepX() + z0 * right.getStepZ();
        double u1 = x1 * right.getStepX() + z1 * right.getStepZ();
        double v0 = -(x0 * ahead.getStepX() + z0 * ahead.getStepZ());
        double v1 = -(x1 * ahead.getStepX() + z1 * ahead.getStepZ());
        return new double[] {Math.min(u0, u1), Math.min(v0, v1), Math.max(u0, u1), Math.max(v0, v1)};
    }

    private static void rect(GuiGraphicsExtractor g, double[] r, double ox, double oy, double scale, int line, int fill) {
        int x0 = (int) Math.round(ox + r[0] * scale);
        int y0 = (int) Math.round(oy + r[1] * scale);
        int x1 = (int) Math.round(ox + r[2] * scale);
        int y1 = (int) Math.round(oy + r[3] * scale);
        g.fill(x0, y0, x1, y1, fill);
        CrtGuiPrimitives.drawBorder(g, x0, y0, x1 - x0, y1 - y0, line);
    }

    private void arrow(GuiGraphicsExtractor g, int x, int y, Direction way, Direction right, int colour) {
        int dx = way == right ? 1 : way == right.getOpposite() ? -1 : 0;
        int dy = way == ahead ? -1 : way == ahead.getOpposite() ? 1 : 0;
        for (int i = -5; i <= 5; i++) {
            // A shaft, then a head that narrows to a point
            int wide = i < 1 ? 0 : 5 - i;
            g.fill(x + dx * i - Math.abs(dy) * wide, y + dy * i - Math.abs(dx) * wide,
                    x + dx * i + Math.abs(dy) * wide + 1, y + dy * i + Math.abs(dx) * wide + 1, colour);
        }
    }

    // --- Hints -----------------------------------------------------------------------------------

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        String hint = hint(mouseX, mouseY);
        if (hint != null) {
            CrtGuiPrimitives.drawTooltip(g, font, mouseX, mouseY, width, height, hint);
        }
    }

    @Nullable
    private String hint(int mouseX, int mouseY) {
        VehicleBayBlockEntity bay = menu.bay();
        if (bay == null || bay.zone() == null) {
            return null;
        }
        if (isOverCog(mouseX, mouseY)) {
            return "Build zone";
        }
        Blueprint under = listedAt(mouseX, mouseY);
        if (under != null) {
            return under.suits(bay.isOnWater()) ? null
                    : under.kind() == Blueprint.Kind.SEA ? "Needs a zone on water" : "Needs a zone on land";
        }
        if (settings) {
            return null;
        }
        List<Blueprint.Material> materials = bay.job().blueprint().materials();
        for (int i = 0; i < materials.size(); i++) {
            if (CrtGuiPrimitives.inRect(mouseX, mouseY, leftPos + MAIN_X + i % COLUMNS * CELL,
                    topPos + 34 + i / COLUMNS * 19, CELL - 2, 17)) {
                return new ItemStack(VehicleBayBlockEntity.item(materials.get(i))).getHoverName().getString();
            }
        }
        return bay.needsPower()
                && CrtGuiPrimitives.inRect(mouseX, mouseY, leftPos + GAUGE_X, topPos + GAUGE_Y, 8, GAUGE_H)
                ? menu.energy() + " / " + VehicleBayBlockEntity.ENERGY_CAPACITY + " E" : null;
    }
}
