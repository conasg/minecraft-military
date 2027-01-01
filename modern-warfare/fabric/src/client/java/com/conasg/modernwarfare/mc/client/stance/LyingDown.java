package com.conasg.modernwarfare.mc.client.stance;

import com.conasg.modernwarfare.mc.client.FpvController;
import com.conasg.modernwarfare.mc.client.mortar.MortarSight;
import com.conasg.modernwarfare.mc.client.ragdoll.RagdollView;
import com.conasg.modernwarfare.mc.stance.Lying;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;

/** The player's own way down to the ground and up again. The same key does both, and jumping or sneaking gets them up too. */
public final class LyingDown {

    private static final KeyMapping LIE_DOWN = new KeyMapping("key.modern_warfare.lie_down", InputConstants.Type.KEYBOARD, InputConstants.KEY_Z, FpvController.KEY_CATEGORY);
    /** Ticks it takes, in which no gun can be used. */
    private static final int TAKES = 9;
    /** Blocks a tick at which the eyes go up or down. */
    private static final float SINKS = 1.22f / TAKES;
    /** Ticks until the server is told again, should it have got somebody up who still lies here. */
    private static final int TELLS_EVERY = 20;

    /** What share of the pace of sneaking is left: about 0.75 blocks a second. */
    private static final float PACE = 0.58f;

    private static boolean wasDown;
    private static int sinceChange = TAKES;
    private static int untilTold;
    /** Whether the keys that got somebody up are still held. */
    private static boolean holding;

    private LyingDown() {
    }

    public static void register() {
        KeyMappingHelper.registerKeyMapping(LIE_DOWN);
        ClientTickEvents.START_CLIENT_TICK.register(LyingDown::tick);
    }

    private static void tick(Minecraft mc) {
        boolean pressed = false;
        while (LIE_DOWN.consumeClick()) {
            pressed = true;
        }
        LocalPlayer player = mc.player;
        if (player == null) {
            wasDown = false;
            sinceChange = TAKES;
            return;
        }
        sinceChange = Math.min(TAKES, sinceChange + 1);
        boolean wanted = Lying.wants(player);
        boolean able = Lying.isAble(player) && !MortarSight.isOn();
        boolean wants = able && (pressed ? !wanted && player.onGround() : wanted);
        if (wants != wanted) {
            tell(player, wants);
        } else if (wants && --untilTold <= 0) {
            tell(player, true);
        }
        boolean down = Lying.is(player);
        if (down != wasDown) {
            wasDown = down;
            sinceChange = 0;
        }
    }

    private static void tell(LocalPlayer player, boolean down) {
        Lying.want(player, down);
        untilTold = TELLS_EVERY;
        if (ClientPlayNetworking.canSend(Lying.Lie.TYPE)) {
            ClientPlayNetworking.send(new Lying.Lie(down));
        }
    }

    /** What is left of the player's keys: whoever lies there gets up instead of jumping or sneaking. */
    public static Input keys(Input keys) {
        LocalPlayer player = Minecraft.getInstance().player;
        boolean up = keys.jump() || keys.shift();
        if (player != null && up && Lying.wants(player)) {
            tell(player, false);
            holding = true;
        }
        holding &= up;
        return holding ? new Input(keys.forward(), keys.backward(), keys.left(), keys.right(), false, false, keys.sprint()) : keys;
    }

    /** The game lets people crawl as fast as they sneak, which is a brisk walk for somebody on their elbows. */
    public static Vec2 crawl(Vec2 way) {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && Lying.wants(player) && Lying.is(player) ? way.scale(PACE) : way;
    }

    /** Whether the player is on their way down or up, with no hand free for a gun. */
    public static boolean isMoving() {
        return sinceChange < TAKES || RagdollView.isOwn();
    }

    /** How high the eyes are after another tick. The game itself would drop them in an instant. */
    public static float eyes(float before, float now) {
        return isMoving() ? before + Math.clamp(now - before, -SINKS, SINKS) : now;
    }
}
