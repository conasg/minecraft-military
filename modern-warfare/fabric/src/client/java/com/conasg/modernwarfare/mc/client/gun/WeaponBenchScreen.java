package com.conasg.modernwarfare.mc.client.gun;

import com.conasg.modernengineering.mc.client.display.CrtGuiPrimitives;
import com.conasg.modernwarfare.core.gun.Attachment;
import com.conasg.modernwarfare.core.gun.Attachment.Place;
import com.conasg.modernwarfare.core.gun.GunFittings;
import com.conasg.modernwarfare.core.gun.GunSetup;
import com.conasg.modernwarfare.core.gun.Support;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.gun.AttachmentItem;
import com.conasg.modernwarfare.mc.gun.GunItem;
import com.conasg.modernwarfare.mc.gun.WeaponBenchMenu;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A gun from the side, with a field above or below it for each place something can go. At the bottom is what fits there. Whatever the mouse is over is
 * shown on the gun at once, with what it would change; a click puts it on.
 */
public final class WeaponBenchScreen extends AbstractContainerScreen<WeaponBenchMenu> {

    private static final int WIDTH = 316;
    private static final int HEIGHT = 234;
    private static final int TAB = 20;
    private static final int TABS_Y = 2;
    private static final int HEADER_H = 21;
    /** The fields above the gun, and the ones below it. */
    private static final List<Place> ABOVE = List.of(Place.SIGHT, Place.FRONT, Place.SIDE_RAIL, Place.MUZZLE);
    private static final List<Place> BELOW = List.of(Place.STOCK, Place.REAR_GRIP, Place.MAGAZINE, Place.LOWER_RAIL);
    private static final int ABOVE_Y = 25;
    private static final int BELOW_Y = 152;
    private static final int FIELD_W = 74;
    private static final int FIELD_H = 18;
    private static final int FIELD_GAP = 2;
    /** The picture of a gun. Its size, scale and edges must match {@code build_gun_attachments.py}. */
    private static final int PICTURE_X = 8;
    private static final int PICTURE_Y = 47;
    private static final int PICTURE_W = 300;
    private static final int PICTURE_H = 98;
    private static final double SCALE = 212;
    private static final double BEHIND = 6;
    private static final double TOP = 0.205;
    private static final int LIST_Y = 174;
    private static final int LIST_W = 160;
    private static final int ROW = 14;
    /** What the gun can do, in two columns. */
    private static final int NUMBERS_X = 173;
    private static final int NUMBERS_W = 65;
    private static final int NUMBERS_GAP = 7;
    private static final int NUMBERS = 4;
    /** As many as leave room for the name of the gun. */
    private static final int MOST_TABS = 9;
    private static final int TICKS = 20;
    /** From how far away a gun is heard, with and without a suppressor. */
    private static final int LOUD = 400;
    private static final int QUIET = 60;

    /** Where in the inventory the gun is that is being worked on, or -1. */
    private int gun;
    private Place chosen = Place.SIGHT;

    /** A line of the list: what it would fit, or nothing at all, and whether it can be clicked. */
    private record Option(@Nullable Attachment attachment, boolean fitted, boolean carried, boolean takes) {
        boolean isOpen() {
            return !fitted && carried && takes;
        }
    }

    public WeaponBenchScreen(WeaponBenchMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, WIDTH, HEIGHT);
        List<Integer> guns = guns(inventory);
        gun = guns.contains(inventory.getSelectedSlot()) ? inventory.getSelectedSlot() : guns.isEmpty() ? -1 : guns.getFirst();
    }

    private static List<Integer> guns(Inventory inventory) {
        List<Integer> found = new ArrayList<>();
        for (int i = 0; i < Inventory.INVENTORY_SIZE && found.size() < MOST_TABS; i++) {
            GunSetup setup = GunItem.setup(inventory.getItem(i));
            if (setup != null && GunSetup.isOpen(setup.kind())) {
                found.add(i);
            }
        }
        return found;
    }

    private Player player() {
        return java.util.Objects.requireNonNull(minecraft.player);
    }

    /** The gun as it is, or null without one. */
    @Nullable
    private GunSetup setup() {
        List<Integer> guns = guns(player().getInventory());
        if (!guns.contains(gun)) {
            gun = guns.isEmpty() ? -1 : guns.getFirst();
        }
        return gun < 0 ? null : GunItem.setup(player().getInventory().getItem(gun));
    }

    private static List<Place> places(GunSetup setup) {
        return Arrays.stream(Place.values()).filter(place -> Arrays.stream(Attachment.values()).anyMatch(a -> a.place() == place && a.fits(setup.kind()))).toList();
    }

    private List<Option> options(GunSetup setup) {
        List<Option> all = new ArrayList<>();
        all.add(new Option(null, setup.at(chosen) == null, true, true));
        for (Attachment attachment : Attachment.values()) {
            if (attachment.place() == chosen && attachment.fits(setup.kind())) {
                all.add(new Option(attachment, setup.at(chosen) == attachment, WeaponBenchMenu.has(player(), attachment), setup.takes(attachment)));
            }
        }
        return all;
    }

    /** Short, as the gun and the place are known here. */
    private static Component name(Place place, @Nullable Attachment attachment) {
        return Component.translatable("gui.modern_warfare.weapon_bench." + (attachment != null ? "part." + attachment.shortId() : switch (place) {
            case SIGHT -> "iron_sights";
            case FRONT, MUZZLE, LOWER_RAIL, SIDE_RAIL -> "nothing";
            case STOCK, REAR_GRIP, MAGAZINE -> "standard";
        }), attachment == null ? 0 : attachment.rounds());
    }

    /** Where the field of a place is, or null if this gun has no such place. */
    private int @Nullable [] field(List<Place> places, Place place) {
        List<Place> row = (ABOVE.contains(place) ? ABOVE : BELOW).stream().filter(places::contains).toList();
        int i = row.indexOf(place);
        int all = row.size() * (FIELD_W + FIELD_GAP) - FIELD_GAP;
        return i < 0 ? null : new int[] {leftPos + (WIDTH - all) / 2 + i * (FIELD_W + FIELD_GAP), topPos + (ABOVE.contains(place) ? ABOVE_Y : BELOW_Y)};
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        // All of it is drawn with the background
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
        super.extractBackground(g, mouseX, mouseY, partial);
        CrtGuiPrimitives.drawFrame(g, leftPos, topPos, WIDTH, HEIGHT);
        g.fill(leftPos + 1, topPos + 1, leftPos + WIDTH - 1, topPos + HEADER_H, CrtGuiPrimitives.HEADER);
        GunSetup setup = setup();
        if (setup == null) {
            Component none = Component.translatable("gui.modern_warfare.weapon_bench.no_gun");
            g.text(font, none, leftPos + (WIDTH - font.width(none)) / 2, topPos + HEIGHT / 2 - 4, CrtGuiPrimitives.DIM, false);
            return;
        }
        List<Place> places = places(setup);
        if (!places.contains(chosen)) {
            chosen = Place.SIGHT;
        }
        List<Option> options = options(setup);
        int over = optionAt(options, mouseX, mouseY);
        Attachment pointed = over < 0 ? null : options.get(over).attachment;
        tabs(g, pointed, mouseX, mouseY);
        // What can not be fitted yet is shown too, so that somebody sees what it is worth
        GunSetup shown = over < 0 || !options.get(over).takes ? setup : setup.with(chosen, options.get(over).attachment);
        picture(g, shown);
        fields(g, setup, shown, places, mouseX, mouseY);
        list(g, options, over);
        numbers(g, setup, shown);
    }

    /** @param pointed what the mouse is over in the list. What it does is said in place of the name of the gun */
    private void tabs(GuiGraphicsExtractor g, @Nullable Attachment pointed, int mouseX, int mouseY) {
        Inventory inventory = player().getInventory();
        List<Integer> guns = guns(inventory);
        for (int i = 0; i < guns.size(); i++) {
            int x = leftPos + 10 + i * (TAB + 1);
            int y = topPos + TABS_Y + 2;
            ItemStack stack = inventory.getItem(guns.get(i));
            boolean on = guns.get(i) == gun;
            CrtGuiPrimitives.drawSlotFrame(g, x, y, on ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.SLOT_BORDER);
            g.item(stack, x, y);
            if (CrtGuiPrimitives.inRect(mouseX, mouseY, x - 1, y - 1, TAB - 2, TAB - 2)) {
                g.setTooltipForNextFrame(font, stack.getHoverName(), mouseX, mouseY);
            }
        }
        Component name = pointed == null ? inventory.getItem(gun).getHoverName()
                : Component.translatable("tooltip.modern_warfare.attachment." + pointed.shortId(), pointed.rounds());
        String text = shorten(name, WIDTH - 24 - guns.size() * (TAB + 1));
        g.text(font, text, leftPos + WIDTH - 10 - font.width(text), topPos + 7, pointed == null ? CrtGuiPrimitives.WHITE : CrtGuiPrimitives.AMBER, false);
    }

    private void fields(GuiGraphicsExtractor g, GunSetup setup, GunSetup shown, List<Place> places, int mouseX, int mouseY) {
        for (Place place : places) {
            int[] corner = field(places, place);
            if (corner == null) {
                continue;
            }
            int x = corner[0];
            int y = corner[1];
            Attachment fitted = setup.at(place);
            boolean on = place == chosen;
            boolean over = CrtGuiPrimitives.inRect(mouseX, mouseY, x, y, FIELD_W, FIELD_H);
            int colour = on ? CrtGuiPrimitives.GREEN : over ? CrtGuiPrimitives.WHITE : CrtGuiPrimitives.BORDER;
            g.fill(x, y, x + FIELD_W, y + FIELD_H, on ? CrtGuiPrimitives.HEADER : CrtGuiPrimitives.PANEL_BG);
            CrtGuiPrimitives.drawBorder(g, x, y, FIELD_W, FIELD_H, colour);
            if (fitted != null) {
                small(g, fitted, x + 3, y + 3);
            }
            g.text(font, Component.translatable("gui.modern_warfare.weapon_bench.place." + place.id()), x + 18, y + 5, fitted == null ? CrtGuiPrimitives.DIM : CrtGuiPrimitives.WHITE, false);
            if (over && !on) {
                g.setTooltipForNextFrame(font, name(place, fitted), mouseX, mouseY);
            }
            // A line to where it goes on the gun
            double[] at = GunFittings.middle(shown, place);
            int px = leftPos + PICTURE_X + (int) Math.round((GunFittings.stock(setup.kind()) - at[1]) * SCALE + BEHIND);
            int py = topPos + PICTURE_Y + (int) Math.round((TOP - at[0]) * SCALE);
            boolean above = ABOVE.contains(place);
            int edge = above ? y + FIELD_H : y - 1;
            // Those below turn off one above the other, or they would run together
            int bend = above ? edge + 3 : edge - 3 * Math.max(1, BELOW.indexOf(place));
            int from = Math.clamp(px, x + 6, x + FIELD_W - 7);
            g.fill(from, Math.min(edge, bend), from + 1, Math.max(edge, bend) + 1, colour);
            g.fill(Math.min(from, px), bend, Math.max(from, px) + 1, bend + 1, colour);
            g.fill(px, Math.min(bend, py), px + 1, Math.max(bend, py) + 1, colour);
            g.fill(px - 1, py - 1, px + 2, py + 2, colour);
        }
    }

    /** The picture of an attachment, three quarters of its usual size. */
    private static void small(GuiGraphicsExtractor g, Attachment attachment, int x, int y) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(0.75f, 0.75f);
        g.item(new ItemStack(AttachmentItem.of(attachment)), 0, 0);
        g.pose().popMatrix();
    }

    private String shorten(Component text, int room) {
        String all = text.getString();
        return font.width(all) <= room ? all : font.plainSubstrByWidth(all, room - font.width("…")) + "…";
    }

    private void picture(GuiGraphicsExtractor g, GunSetup setup) {
        int x = leftPos + PICTURE_X;
        int y = topPos + PICTURE_Y;
        g.fill(leftPos + 6, topPos + ABOVE_Y + FIELD_H, leftPos + WIDTH - 6, topPos + BELOW_Y, 0xFF18231E);
        String kind = setup.kind().id();
        layer(g, kind, x, y);
        for (Place place : Place.values()) {
            Attachment fitted = setup.at(place);
            String shown = fitted == null ? switch (place) {
                case SIGHT -> "iron_sights";
                case STOCK, REAR_GRIP, MAGAZINE -> place.id();
                case FRONT, MUZZLE, LOWER_RAIL, SIDE_RAIL -> null;
            } : place == Place.FRONT ? java.util.Objects.requireNonNull(setup.sight()).id() + "_thermal" : fitted.shortId();
            if (shown != null) {
                layer(g, kind + "_" + shown, x, y);
            }
        }
    }

    private static void layer(GuiGraphicsExtractor g, String name, int x, int y) {
        Identifier file = ModernWarfare.id("textures/gui/gun_bench/" + name + ".png");
        g.blit(RenderPipelines.GUI_TEXTURED, file, x, y, 0, 0, PICTURE_W, PICTURE_H, PICTURE_W, PICTURE_H);
    }

    private int optionAt(List<Option> options, int mouseX, int mouseY) {
        int row = Math.floorDiv(mouseY - topPos - LIST_Y, ROW);
        return CrtGuiPrimitives.inRect(mouseX, mouseY, leftPos + 8, topPos + LIST_Y, LIST_W, options.size() * ROW) ? row : -1;
    }

    private void list(GuiGraphicsExtractor g, List<Option> options, int over) {
        for (int i = 0; i < options.size(); i++) {
            Option option = options.get(i);
            int x = leftPos + 8;
            int y = topPos + LIST_Y + i * ROW;
            g.fill(x, y, x + LIST_W, y + ROW - 1, option.fitted ? CrtGuiPrimitives.HEADER : CrtGuiPrimitives.PANEL_BG);
            CrtGuiPrimitives.drawBorder(g, x, y, LIST_W, ROW - 1, option.fitted ? CrtGuiPrimitives.GREEN : i == over && option.isOpen() ? CrtGuiPrimitives.WHITE : CrtGuiPrimitives.BORDER_DIM);
            if (option.attachment != null) {
                small(g, option.attachment, x + 3, y + 1);
            }
            String state = option.fitted ? "fitted" : !option.takes ? "needs_scope" : option.carried ? null : "not_carried";
            int room = LIST_W - 24;
            if (state != null) {
                Component text = Component.translatable("gui.modern_warfare.weapon_bench." + state);
                room -= font.width(text) + 6;
                g.text(font, text, x + LIST_W - 5 - font.width(text), y + 3, option.fitted ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.AMBER_DIM, false);
            }
            g.text(font, shorten(name(chosen, option.attachment), room), x + 20, y + 3, option.fitted || option.isOpen() ? CrtGuiPrimitives.WHITE : CrtGuiPrimitives.MUTED, false);
        }
    }

    /** What the gun can do, and in green or red whatever the mouse is over would change. */
    private void numbers(GuiGraphicsExtractor g, GunSetup now, GunSetup then) {
        if (chosen == Place.SIDE_RAIL) {
            number(g, 0, "hip", percent(then.hip(true)), -now.hip(true), -then.hip(true));
        } else {
            number(g, 0, "zoom", zoom(then), now.zoom(9), then.zoom(9));
        }
        number(g, 1, "aim", seconds(then.aimTicks()), -now.aimTicks(), -then.aimTicks());
        number(g, 2, "rounds", Component.literal(Integer.toString(then.magazine())), now.magazine(), then.magazine());
        number(g, 3, "reload", seconds(then.reloadTicks(false)), -now.reloadTicks(false), -then.reloadTicks(false));
        GunSetup made = GunSetup.of(now.kind());
        number(g, 4, "kick", percent(then.kick() / made.kick()), -now.kick(), -then.kick());
        number(g, 5, "sway", percent(then.strays(Support.STANDING) / made.strays(Support.STANDING)), -now.strays(Support.STANDING), -then.strays(Support.STANDING));
        number(g, 6, "rested", percent(then.strays(Support.RESTED) / made.strays(Support.STANDING)), -now.strays(Support.RESTED), -then.strays(Support.RESTED));
        number(g, 7, "heard", Component.translatable("gui.modern_warfare.weapon_bench.blocks", then.suppressed() ? QUIET : LOUD), now.suppressed() ? 1 : 0, then.suppressed() ? 1 : 0);
    }

    private static Component seconds(double ticks) {
        return Component.translatable("gui.modern_warfare.weapon_bench.seconds", String.format(java.util.Locale.ROOT, "%.2f", ticks / TICKS));
    }

    /** Compared with the gun as it is made and held by somebody who stands. */
    private static Component percent(double share) {
        return Component.literal(Math.round(100 * share) + "%");
    }

    private static Component zoom(GunSetup setup) {
        int least = (int) setup.zoom(0);
        int most = (int) setup.zoom(setup.settings() - 1);
        return setup.hasScope() ? Component.literal((least == most ? "" : least + "–") + most + "×") : Component.literal(String.format(java.util.Locale.ROOT, "%.2f×", setup.zoom(0)));
    }

    private void number(GuiGraphicsExtractor g, int i, String what, Component value, double before, double after) {
        int x = leftPos + NUMBERS_X + i / NUMBERS * (NUMBERS_W + NUMBERS_GAP);
        int y = topPos + LIST_Y + 3 + i % NUMBERS * ROW;
        int colour = after > before + 1e-6 ? CrtGuiPrimitives.GREEN : after < before - 1e-6 ? CrtGuiPrimitives.RED : CrtGuiPrimitives.WHITE;
        g.text(font, Component.translatable("gui.modern_warfare.weapon_bench." + what), x, y, CrtGuiPrimitives.DIM, false);
        g.text(font, value, x + NUMBERS_W - font.width(value), y, colour, false);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        GunSetup setup = setup();
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT || setup == null) {
            return super.mouseClicked(event, twice);
        }
        int mx = (int) event.x();
        int my = (int) event.y();
        List<Integer> guns = guns(player().getInventory());
        for (int i = 0; i < guns.size(); i++) {
            if (CrtGuiPrimitives.inRect(mx, my, leftPos + 9 + i * (TAB + 1), topPos + TABS_Y + 1, TAB - 2, TAB - 2)) {
                gun = guns.get(i);
                return true;
            }
        }
        List<Place> places = places(setup);
        for (Place place : places) {
            int[] corner = field(places, place);
            if (corner != null && CrtGuiPrimitives.inRect(mx, my, corner[0], corner[1], FIELD_W, FIELD_H)) {
                chosen = place;
                return true;
            }
        }
        List<Option> options = options(setup);
        int over = optionAt(options, mx, my);
        if (over >= 0 && options.get(over).isOpen() && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, WeaponBenchMenu.button(gun, chosen, options.get(over).attachment));
            return true;
        }
        return super.mouseClicked(event, twice);
    }
}
