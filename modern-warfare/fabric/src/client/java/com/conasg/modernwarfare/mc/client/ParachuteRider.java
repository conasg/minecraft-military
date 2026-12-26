package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.core.vehicle.Canopy;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.parachute.Parachutes;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Input;

/** The player at this computer with a parachute: pulling the handle, and hanging under it. */
final class ParachuteRider {

    /** Falling at least this fast, in blocks per tick, and at least this far: after a mere jump nobody wants it. */
    private static final double FALLS = 0.45;
    private static final double FALLEN = 2.5;
    private static final double HINT_AT = 6;

    private ParachuteRider() {
    }

    /** Before the player moves. */
    static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || mc.isPaused()) {
            return;
        }
        boolean pressed = false;
        while (mc.options.keyJump.consumeClick()) { // the game itself only asks whether it is down, and a quick tap may be over
            pressed = true;
        }
        Parachutes.Ride ride = Parachutes.of(player);
        if (ride == null) {
            if (Parachutes.isWorn(player) && Parachutes.canOpen(player) && player.getDeltaMovement().y < -FALLS && player.fallDistance > FALLEN) {
                if (pressed) {
                    ClientPlayNetworking.send(new Parachutes.Pull());
                    player.sendOverlayMessage(Component.empty()); // in place of the hint
                } else if (player.fallDistance > HINT_AT) {
                    player.sendOverlayMessage(Component.translatable("message.modern_warfare.parachute.pull", mc.options.keyJump.getTranslatedKeyMessage()));
                }
            }
            return;
        }
        player.resetFallDistance();
        if (ride.seat() || player.onGround() || player.isPassenger()) {
            return;
        }
        Input keys = player.input.keyPresses;
        player.setDeltaMovement(Conv.mc(Canopy.ride(Conv.core(player.getDeltaMovement()), ride.age(player, 0), player.getYRot(),
                (keys.forward() ? 1 : 0) - (keys.backward() ? 1 : 0), (keys.left() ? 1 : 0) - (keys.right() ? 1 : 0))));
    }
}
