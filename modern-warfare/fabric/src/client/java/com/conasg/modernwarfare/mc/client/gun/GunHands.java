package com.conasg.modernwarfare.mc.client.gun;

import com.conasg.modernwarfare.mc.stance.Lying;
import com.conasg.modernwarfare.mc.client.stance.LyingDown;
import com.conasg.modernwarfare.core.gun.BackBlast;
import com.conasg.modernwarfare.core.gun.Breath;
import com.conasg.modernwarfare.core.gun.GunKind;
import com.conasg.modernwarfare.core.gun.GunMotion;
import com.conasg.modernwarfare.core.gun.GunSetup;
import com.conasg.modernwarfare.core.gun.GunSway;
import com.conasg.modernwarfare.core.gun.Recoil;
import com.conasg.modernwarfare.core.gun.ReloadStep;
import com.conasg.modernwarfare.core.gun.Support;
import com.conasg.modernwarfare.core.gun.Trigger;
import com.conasg.modernwarfare.core.vision.VisionProfile;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.client.FpvController;
import com.conasg.modernwarfare.mc.client.ShellEffects;
import com.conasg.modernwarfare.mc.gun.BlastRoom;
import com.conasg.modernwarfare.mc.gun.GunHandling;
import com.conasg.modernwarfare.mc.gun.GunItem;
import com.conasg.modernwarfare.mc.gun.GunRest;
import com.conasg.modernwarfare.mc.jammer.DroneJamming;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The player's own hands on a gun. The shot is seen, heard and felt here at once; the server sends the bullet off. The
 * recoil turns the player's eyes for real, so that it has to be held down with the mouse.
 */
public final class GunHands {

    private static final KeyMapping RELOAD = key("gun_reload", InputConstants.KEY_R);
    private static final KeyMapping MODE = key("gun_mode", InputConstants.KEY_B);
    private static final KeyMapping INSPECT = key("gun_inspect", InputConstants.KEY_U);
    private static final KeyMapping THERMAL = key("gun_thermal", InputConstants.KEY_C);
    private static final KeyMapping LIGHT = key("gun_light", InputConstants.KEY_H);
    /** Ticks in which the game itself puts away what was held before. */
    private static final int PUT_AWAY = 3;
    /** Ticks after a reload in which news of the full magazine may still be on its way. */
    private static final int NEWS = 20;
    /** Ticks after a shot in which somebody who runs keeps the gun pointed ahead. */
    private static final int RAISED = 14;

    private static final Trigger TRIGGER = new Trigger();
    private static final Recoil RECOIL = new Recoil();
    private static final GunSway SWAY = new GunSway();
    private static final Breath BREATH = new Breath();
    /** From here on the eye is at the scope and sees nothing but what that shows. */
    private static final float AT_THE_SCOPE = 0.82f;
    @Nullable
    private static GunKind held;
    /** The same gun with what is on it. */
    @Nullable
    private static GunSetup setup;
    private static int slot;
    private static float aim;
    private static float aimBefore;
    private static float run;
    private static float runBefore;
    /** Ticks since the reload began, or -1. */
    private static int reload = -1;
    private static boolean empty;
    private static int awaited;
    private static int sinceShot = RAISED;
    /** Ticks since the gun was taken in hand, and since somebody began to look it over, or -1. */
    private static int drawn;
    private static int inspected = -1;
    private static Support support = Support.STANDING;
    private static float rest;
    private static float restBefore;
    /** What the sight of each gun is set to. */
    private static final int[] SETTINGS = new int[GunKind.values().length];
    /** With a wall nearer than this behind the tube, a launcher says so. */
    private static final double NEEDS_ROOM = BackBlast.ROOM;
    /** See {@link #trouble()}. */
    @Nullable
    private static String trouble;
    /** Whether the player's jammer is on, and ticks until the server is told so again. */
    private static boolean transmitting;
    private static int tellAgain;
    private static final int TELLS_EVERY = 10;
    /** Whether a thermal camera on the gun is on. It is, until somebody turns it off. */
    private static boolean thermal = true;
    private static long lastFrame;

    private GunHands() {
    }

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.modern_warfare." + name, InputConstants.Type.KEYBOARD, code, FpvController.KEY_CATEGORY);
    }

    public static void register() {
        KeyMappingHelper.registerKeyMapping(RELOAD);
        KeyMappingHelper.registerKeyMapping(MODE);
        KeyMappingHelper.registerKeyMapping(INSPECT);
        KeyMappingHelper.registerKeyMapping(THERMAL);
        KeyMappingHelper.registerKeyMapping(LIGHT);
        // Before the game looks at the buttons itself: with a gun in hand the left one is only its trigger
        ClientTickEvents.START_CLIENT_TICK.register(GunHands::tick);
    }

    /** Whether two bindings may sit on one key, as nobody flies a drone with a rifle in hand. */
    public static boolean areApart(KeyMapping one, KeyMapping other) {
        return (isOurs(one) && FpvController.isKey(other)) || (isOurs(other) && FpvController.isKey(one));
    }

    private static boolean isOurs(KeyMapping key) {
        return key == RELOAD || key == MODE || key == INSPECT || key == THERMAL || key == LIGHT;
    }

    /** The gun in the player's hands, or null if there is none or they are busy with something else. */
    @Nullable
    public static GunKind held() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && !FpvController.active() && GunItem.isReadyIn(player)
                && player.getMainHandItem().getItem() instanceof GunItem gun ? gun.kind() : null;
    }

    /** Whether the attack button is a trigger now. */
    public static boolean hasTrigger() {
        return held() != null;
    }

    /** Whether the jammer in the player's hands is on. */
    public static boolean isTransmitting() {
        return transmitting;
    }

    static boolean isReloading() {
        return reload >= 0;
    }

    /** From 0 to 1, or -1 without a reload. */
    static float reloaded(float partialTick) {
        GunSetup gun = setup;
        return reload < 0 || held == null || gun == null ? -1 : Math.min(1, (reload + partialTick) / gun.reloadTicks(empty));
    }

    /** Whether the gun lies on something. */
    static boolean isRested() {
        return support == Support.RESTED;
    }

    /** How far the bipod is folded out. */
    static float rested(float partialTick) {
        return Mth.smoothstep(Mth.lerp(partialTick, restBefore, rest));
    }

    /** Whether there is anything in the gun. */
    static boolean isLoaded() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && GunItem.rounds(player.getMainHandItem()) > 0;
    }

    /** Whether a tube is to be seen against the sight, or in the hand on its way there. */
    static boolean hasTube(double share) {
        return isLoaded() || awaited > 0 || (reload >= 0 && held != null && GunMotion.of(held).isMagazineThere(share));
    }

    /** The thermal camera of a sight, as a {@link com.conasg.modernwarfare.mc.client.vision.ClientVision.Source}. */
    @Nullable
    public static VisionProfile vision(Minecraft mc) {
        return held != null && (held.hasThermalCamera() || isThermal()) && atScope(1.0f) > 0.5f
                ? VisionProfile.of(VisionProfile.Sensor.THERMAL_WHITE_HOT, VisionProfile.Display.SCREEN) : null;
    }

    /** What is on the gun in the player's hands, if there is one: see {@link #held()}. */
    static GunSetup setup() {
        LocalPlayer player = Minecraft.getInstance().player;
        GunSetup now = player == null ? null : GunItem.setup(player.getMainHandItem());
        return now == null ? GunSetup.of(GunKind.ASSAULT_RIFLE) : now;
    }

    /** Whether the scope shows the picture of a thermal camera in front of it. */
    static boolean isThermal() {
        return thermal && setup != null && setup.thermal();
    }

    static boolean wasEmpty() {
        return empty;
    }

    /** 0 with the gun at the hip, 1 with the sight at the eye. */
    public static float aimed(float partialTick) {
        return Mth.smoothstep(Mth.lerp(partialTick, aimBefore, aim));
    }

    static float running(float partialTick) {
        return Mth.smoothstep(Mth.lerp(partialTick, runBefore, run));
    }

    static Recoil recoil() {
        return RECOIL;
    }

    static GunSway sway() {
        return SWAY;
    }

    /** Seconds since the gun came into view. */
    static double drawn(float partialTick) {
        return (drawn - PUT_AWAY + partialTick) / 20;
    }

    /** Seconds into looking the gun over, or 0. */
    static double inspected(float partialTick) {
        return inspected < 0 ? 0 : (inspected + partialTick) / 20;
    }

    /** How much larger things look. */
    public static double magnification() {
        if (setup == null || (aim <= 0 && aimBefore <= 0)) {
            return 1;
        }
        return 1 + (zoom() - 1) * aimed(Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true));
    }

    /** What the scope is set to. */
    static double zoom() {
        return setup == null ? 1 : setup.zoom(SETTINGS[setup.kind().ordinal()]);
    }

    /** For which distance the sight is set. */
    static double range() {
        return setup == null ? 0 : setup.range(SETTINGS[setup.kind().ordinal()]);
    }

    /** Why a launcher should not be fired just now, as the last part of the key of a text, or null. */
    @Nullable
    static String trouble() {
        return trouble;
    }

    @Nullable
    private static String lookForTrouble(LocalPlayer player, GunKind kind) {
        if (!kind.isLauncher() || aim < 1) {
            return null;
        }
        if (Lying.is(player)) {
            return "lying";
        }
        Vec3 look = player.getLookAngle();
        if (kind.locksOn()) {
            return BackBlast.comesBackSoftly(BlastRoom.gap(player, look)) > 0 ? "wall_behind" : null;
        }
        if (BlastRoom.gap(player, look) < NEEDS_ROOM) {
            return "wall_behind";
        } else if (BackBlast.comesBack(BackBlast.REACH, BlastRoom.open(player)) > 0) {
            return "indoors";
        }
        return null;
    }

    /**
     * How far the player has got into looking through a scope: 0 while the gun is on its way up, 1 with the eye right behind
     * it.
     */
    public static float atScope(float partialTick) {
        return setup == null || !setup.fillsTheEye() || !Minecraft.getInstance().options.getCameraType().isFirstPerson() ? 0
                : Math.max(0, (aimed(partialTick) - AT_THE_SCOPE) / (1 - AT_THE_SCOPE));
    }

    /** The mouse wheel has turned. Returns whether that was meant for the sight. */
    public static boolean scroll(double by) {
        GunSetup gun = setup;
        LocalPlayer player = Minecraft.getInstance().player;
        if (by == 0 || gun == null || player == null || aim <= 0.5f || (gun.settings() == 1 && !gun.fillsTheEye())) {
            return false;
        }
        // With a scope that does not zoom the wheel does nothing, or it would put the gun away
        // Another scope may have been set to more than this one has
        int set = Math.min(SETTINGS[gun.kind().ordinal()], gun.settings() - 1);
        int next = Math.clamp(set + (by > 0 ? 1 : -1), 0, gun.settings() - 1);
        if (next != set) {
            SETTINGS[gun.kind().ordinal()] = next;
            player.playSound(ModernWarfareSounds.RIFLE_EMPTY, 0.2f, 1.6f);
        }
        return true;
    }

    private static boolean drain(KeyMapping key) {
        boolean pressed = false;
        while (key.consumeClick()) {
            pressed = true;
        }
        return pressed;
    }

    private static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        GunKind kind = held();
        boolean wantsReload = drain(RELOAD);
        boolean wantsMode = drain(MODE);
        boolean wantsLook = drain(INSPECT);
        boolean wantsThermal = drain(THERMAL);
        boolean wantsLight = drain(LIGHT);
        aimBefore = aim;
        runBefore = run;
        restBefore = rest;
        sinceShot = Math.min(RAISED, sinceShot + 1);
        awaited = Math.max(0, awaited - 1);
        int now = player == null ? -1 : player.getInventory().getSelectedSlot();
        if (kind != held || now != slot) {
            held = kind;
            slot = now;
            reload = -1;
            awaited = 0;
            aim = 0;
            drawn = 0;
            inspected = -1;
            SWAY.settle();
            TRIGGER.release();
            RECOIL.settle();
            GunCamera.reset();
            transmit(false);
        }
        setup = player == null || kind == null ? null : GunItem.setup(player.getMainHandItem());
        if (kind == null || player == null || setup == null) {
            run = 0;
            rest = 0;
            support = Support.STANDING;
            trouble = null;
            return;
        }
        if (++drawn == PUT_AWAY) {
            player.playSound(ModernWarfareSounds.RIFLE_RUSTLE, 0.5f, 1.0f);
        }
        Vec3 moves = player.getDeltaMovement();
        double yaw = Math.toRadians(player.getYRot());
        SWAY.tick(-moves.x * Math.cos(yaw) - moves.z * Math.sin(yaw), moves.horizontalDistance(), moves.y, player.onGround());
        boolean tapped = drain(mc.options.keyAttack) && mc.gui.screen() == null;
        ItemStack stack = player.getMainHandItem();
        boolean choice = stack.getOrDefault(ModernWarfareRegistries.GUN_AUTOMATIC, true);
        boolean automatic = GunItem.isAutomatic(stack);
        if (wantsThermal && setup.thermal()) {
            thermal = !thermal;
            player.playSound(ModernWarfareSounds.RIFLE_EMPTY, 0.2f, 1.6f);
        }
        if (wantsLight && GunItem.toggle(stack)) {
            ClientPlayNetworking.send(new GunHandling.Shine(GunItem.isShining(stack)));
            player.playSound(ModernWarfareSounds.RIFLE_EMPTY, 0.2f, 1.6f);
        }
        if (wantsMode && kind.hasChoice()) {
            choice = !choice;
            stack.set(ModernWarfareRegistries.GUN_AUTOMATIC, choice);
            automatic = kind.goesOn(choice);
            ClientPlayNetworking.send(new GunHandling.Handle(false));
            player.playSound(ModernWarfareSounds.RIFLE_EMPTY, 0.35f, 1.25f);
        }
        if (reload >= 0) {
            ReloadStep step = setup.stepAt(++reload, empty);
            if (step != null) {
                player.playSound(GunHandling.sound(kind, step), 0.7f, 1.0f);
            }
            if (reload >= setup.reloadTicks(empty)) {
                reload = -1;
                awaited = NEWS;
            }
        }
        int rounds = GunItem.rounds(stack);
        if (rounds > 0) {
            awaited = 0;
        }
        if (wantsMode && kind.hasTwoRounds()) {
            reload(player, kind, rounds, true);
        } else if (wantsReload && !kind.isThrownAway() && rounds < setup.magazine()) {
            reload(player, kind, rounds);
        }
        boolean lowered = kind.isLauncher() && aim < 1;
        if (tapped && lowered && rounds > 0) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.gun.aim_first", Component.keybind("key.use")));
        }
        boolean flat = kind.isLauncher() && Lying.is(player);
        if (tapped && flat && !lowered && rounds > 0) {
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.gun.get_up"));
        }
        boolean ready = rounds > 0 && reload < 0 && !lowered && !flat && !LyingDown.isMoving();
        boolean trigger = mc.gui.screen() == null && mc.options.keyAttack.isDown();
        if (kind.jams()) {
            transmit(ready && trigger);
            sinceShot = transmitting ? 0 : sinceShot;
            if (tapped && rounds == 0 && reload < 0 && awaited == 0) {
                reload(player, kind, rounds);
            }
        } else if (TRIGGER.tick(kind, automatic, trigger, tapped, ready)) {
            fire(player, kind, stack, rounds);
        } else if (tapped && rounds == 0 && !kind.isThrownAway() && reload < 0 && awaited == 0) {
            player.playSound(ModernWarfareSounds.RIFLE_EMPTY, 0.6f, 1.0f);
            reload(player, kind, rounds);
        }
        boolean aiming = reload < 0 && !LyingDown.isMoving() && player.isUsingItem() && player.getUseItem().getItem() instanceof GunItem;
        if (aiming && aim <= 0) {
            player.playSound(ModernWarfareSounds.RIFLE_RUSTLE, 0.3f, 1.25f);
        }
        aim = Math.clamp(aim + (aiming ? 1f : -1f) / (float) setup.aimTicks(), 0, 1);
        trouble = lookForTrouble(player, kind);
        support = GunRest.supportOf(player, aim >= 1, moves.horizontalDistance());
        rest = Math.clamp(rest + (isRested() ? 0.2f : -0.25f), 0, 1);
        inspected = inspected < 0 || inspected >= GunMotion.of(kind).inspect().end() * 20 || trigger || aiming || reload >= 0 || player.isSprinting() ? -1 : inspected + 1;
        if (wantsLook && inspected < 0 && reload < 0 && !aiming && !trigger && !player.isSprinting()) {
            inspected = 0;
        }
        if (inspected == 0 || inspected == 38) {
            player.playSound(ModernWarfareSounds.RIFLE_RUSTLE, 0.5f, 1.0f);
        }
        run = Math.clamp(run + ((player.isSprinting() || LyingDown.isMoving()) && !aiming && sinceShot >= RAISED && reload < 0 ? 0.2f : -0.34f), 0, 1);
        GunCamera.tickAudio();
    }

    private static void transmit(boolean on) {
        tellAgain = on && transmitting ? tellAgain - 1 : 0;
        if (on != transmitting || (on && tellAgain <= 0)) {
            tellAgain = TELLS_EVERY;
            if (ClientPlayNetworking.canSend(DroneJamming.Transmit.TYPE)) {
                ClientPlayNetworking.send(new DroneJamming.Transmit(on));
            }
        }
        transmitting = on;
    }

    /** Applies launch recoil when the server confirms a Javelin shot. */
    public static void kickedByLaunch(LocalPlayer player) {
        if (held != null && held.locksOn()) {
            RECOIL.shot(setup(), player.getRandom().nextDouble() * 2 - 1, aim >= 1, support);
            sinceShot = 0;
        }
    }

    private static void fire(LocalPlayer player, GunKind kind, ItemStack stack, int rounds) {
        if (kind.locksOn()) {
            if (!GunCamera.isLocked()) {
                player.playSound(ModernWarfareSounds.RIFLE_EMPTY, 0.5f, 1.0f);
                return;
            }
            ClientPlayNetworking.send(new GunHandling.Fire(player.getYRot(), player.getXRot(), SETTINGS[kind.ordinal()]));
            return;
        }
        stack.set(ModernWarfareRegistries.GUN_ROUNDS, rounds - 1);
        ClientPlayNetworking.send(new GunHandling.Fire(player.getYRot(), player.getXRot(), SETTINGS[kind.ordinal()]));
        ShellEffects.firedByMe(player);
        RECOIL.shot(setup(), player.getRandom().nextDouble() * 2 - 1, aim >= 1, support);
        sinceShot = 0;
    }

    private static void reload(LocalPlayer player, GunKind kind, int rounds) {
        reload(player, kind, rounds, false);
    }

    /** @param other whether to change to the other kind of round */
    private static void reload(LocalPlayer player, GunKind kind, int rounds, boolean other) {
        if (reload >= 0 || awaited > 0) {
            return;
        }
        ItemStack gun = player.getMainHandItem();
        if (!GunHandling.changes(player, kind, gun, other) && (other || !GunHandling.hasMore(player, kind, gun))) {
            if (kind.jams()) {
                player.sendOverlayMessage(Component.translatable("message.modern_warfare.jammer.no_battery"));
                return;
            }
            player.sendOverlayMessage(Component.translatable("message.modern_warfare.gun.no_rounds",
                    Component.translatable(GunItem.ammunition(kind, GunItem.isPiercing(gun) != other).getDescriptionId())));
            return;
        }
        reload = 0;
        empty = rounds == 0;
        ClientPlayNetworking.send(new GunHandling.Handle(!other));
    }

    /** Turns the eye by the recoil. Called every frame, as steps of a tick would be seen. */
    public static void frame(LocalPlayer player) {
        long now = System.nanoTime();
        double seconds = Math.clamp((now - lastFrame) * 1e-9, 0, 0.1);
        lastFrame = now;
        Recoil.Turn turn = RECOIL.after(seconds);
        GunSetup gun = setup;
        if (gun == null || !gun.hasScope()) {
            BREATH.settle();
        } else {
            Recoil.Turn drift = BREATH.after(seconds, gun.wanders(support) * aimed(1.0f));
            turn = new Recoil.Turn(turn.up() + drift.up(), turn.right() + drift.right());
        }
        if (gun == null || (Math.abs(turn.up()) < 1e-7 && Math.abs(turn.right()) < 1e-7)) {
            return;
        }
        float pitch = Math.clamp(player.getXRot() - (float) turn.up(), -90f, 90f);
        player.xRotO += pitch - player.getXRot();
        player.setXRot(pitch);
        player.yRotO += (float) turn.right();
        player.setYRot(player.getYRot() + (float) turn.right());
    }
}
