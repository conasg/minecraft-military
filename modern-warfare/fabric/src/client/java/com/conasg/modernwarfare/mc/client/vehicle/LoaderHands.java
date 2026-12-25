package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.mc.vehicle.ShellPayloads;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernwarfare.mc.vehicle.VehicleTurret;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import org.jetbrains.annotations.Nullable;

/** The player in the seat of a gun's loader. Holding the attack button puts the next round in faster. */
public final class LoaderHands {

    /** When the breech falls open, the round goes home and the breech shuts, as shares of the whole. */
    private static final double OPENS = 0.06;
    private static final double RAMMED = 0.80;
    private static final double SHUTS = 0.93;

    @Nullable
    private static VehicleTurret near;
    private static double before;

    private LoaderHands() {
    }

    static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(LoaderHands::tick);
    }

    /** The turret that this player loads for, or null. */
    @Nullable
    private static VehicleTurret mine() {
        LocalPlayer player = Minecraft.getInstance().player;
        VehicleTurret its = player != null && player.getVehicle() instanceof VehicleEntity ridden ? ridden.turret() : null;
        return its != null && its.isLoader(its.vehicle().seatOf(player)) && !its.isBroken() ? its : null;
    }

    /** Whether the attack button belongs to the gun now. */
    public static boolean isAtWork() {
        return mine() != null;
    }

    private static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        VehicleTurret its = player != null && player.getVehicle() instanceof VehicleEntity ridden ? ridden.turret() : null;
        if (player == null || its == null || its.spec().loader().isEmpty()) {
            near = null;
            return;
        }
        if (mine() != null && mc.gui.screen() == null && mc.options.keyAttack.isDown()) {
            ClientPlayNetworking.send(new ShellPayloads.Load());
        }
        double now = its.gun().loaded();
        if (its == near && now > before) {
            // Dull and heavy, and heard only by the crew
            sound(player, now, OPENS, SoundEvents.IRON_TRAPDOOR_OPEN, 0.5f);
            sound(player, now, RAMMED, SoundEvents.IRON_DOOR_OPEN, 0.55f);
            sound(player, now, SHUTS, SoundEvents.IRON_DOOR_CLOSE, 0.6f);
        }
        near = its;
        before = now;
    }

    private static void sound(LocalPlayer player, double now, double at, SoundEvent what, float pitch) {
        if (before < at && now >= at) {
            player.playSound(what, 0.45f, pitch);
        }
    }

    /** What the loader needs to know: which round is wanted, how far it is, and which button. */
    public static void draw(GuiGraphicsExtractor g, float partialTick) {
        VehicleTurret its = mine();
        Minecraft mc = Minecraft.getInstance();
        if (its == null || CockpitHands.isLooking() || !mc.options.getCameraType().isFirstPerson()) {
            return;
        }
        int x = g.guiWidth() / 2;
        int y = g.guiHeight() / 2 + 12;
        if (its.gun().rounds(its.gun().chosen()) == 0) {
            g.centeredText(mc.font, Component.translatable("gui.modern_warfare.sight.empty"), x, y, 0xFFFF5A46);
            return;
        }
        SightHud.drawLoading(g, mc, its, x, y, partialTick);
        if (its.loaded(partialTick) < 1) {
            g.centeredText(mc.font, Component.translatable("gui.modern_warfare.sight.load_hint", mc.options.keyAttack.getTranslatedKeyMessage()),
                    x, y + 20, 0xFF7DFF8C);
        }
    }
}
