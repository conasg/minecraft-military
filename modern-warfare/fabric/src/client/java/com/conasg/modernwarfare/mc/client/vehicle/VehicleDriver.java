package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.vehicle.ArmsSpec;
import com.conasg.modernwarfare.core.vehicle.DriverInput;
import com.conasg.modernwarfare.mc.client.FpvController;
import com.conasg.modernwarfare.mc.client.ui.tablet.TabletFireApp;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.FirePayloads;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernwarfare.mc.vehicle.VehicleLauncher;
import com.conasg.modernwarfare.mc.vehicle.VehiclePayloads;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import org.jetbrains.annotations.Nullable;

/** The player at this computer: their hands on the wheel, and which way they look from their seat. */
public final class VehicleDriver implements VehicleEntity.Driver {

    private static final KeyMapping SWITCH_SEAT = new KeyMapping("key.modern_warfare.switch_seat",
            InputConstants.Type.KEYBOARD, InputConstants.KEY_Z, FpvController.KEY_CATEGORY);

    private static final KeyMapping JACKS = new KeyMapping("key.modern_warfare.vehicle_jacks",
            InputConstants.Type.KEYBOARD, InputConstants.KEY_G, FpvController.KEY_CATEGORY);

    private static final KeyMapping LIGHTS = new KeyMapping("key.modern_warfare.vehicle_lights",
            InputConstants.Type.KEYBOARD, InputConstants.KEY_H, FpvController.KEY_CATEGORY);
    private static final KeyMapping WINDOW = new KeyMapping("key.modern_warfare.vehicle_window",
            InputConstants.Type.KEYBOARD, InputConstants.KEY_B, FpvController.KEY_CATEGORY);
    private static final KeyMapping SMOKE = new KeyMapping("key.modern_warfare.vehicle_smoke",
            InputConstants.Type.KEYBOARD, InputConstants.KEY_N, FpvController.KEY_CATEGORY);

    private static final int SWING_TICKS = 5;
    /** A held key is repeated to the server this often, so that it knows the gunner is still there. */
    private static final int HOLD_TICKS = 2;

    /** The vehicle's heading when the player's own was last turned with it. */
    private float heading;
    @Nullable
    private VehicleEntity riding;
    private FirePayloads.Hold held = LET_GO;

    private static final FirePayloads.Hold LET_GO = new FirePayloads.Hold(0, 0, false);
    private static final VehicleDriver INSTANCE = new VehicleDriver();

    private VehicleDriver() {
    }

    public static void register() {
        VehicleEntity.setDriver(INSTANCE);
        KeyMappingHelper.registerKeyMapping(SWITCH_SEAT);
        KeyMappingHelper.registerKeyMapping(JACKS);
        KeyMappingHelper.registerKeyMapping(LIGHTS);
        KeyMappingHelper.registerKeyMapping(WINDOW);
        KeyMappingHelper.registerKeyMapping(SMOKE);
        GunnerSight.register();
        LoaderHands.register();
        CockpitHands.register();
        ClientTickEvents.END_CLIENT_TICK.register(ThreatHud::tick);
        ClientTickEvents.END_CLIENT_TICK.register(PilotAlarms::tick);
        SensorHud.register();
        ClientTickEvents.END_CLIENT_TICK.register(PilotLook::tick);
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            boolean pressed = false;
            while (SWITCH_SEAT.consumeClick()) {
                pressed = true;
            }
            if (pressed && mc.player != null && mc.player.getVehicle() instanceof VehicleEntity) {
                ClientPlayNetworking.send(new VehiclePayloads.SwitchSeat());
            }
            boolean jacks = false;
            while (JACKS.consumeClick()) {
                jacks = true;
            }
            if (jacks && mc.player != null && mc.player.getVehicle() instanceof VehicleEntity vehicle
                    && (vehicle.launcher() != null || vehicle.spec().ramp().isPresent())) {
                ClientPlayNetworking.send(new FirePayloads.Jacks());
            } else if (jacks && mc.player != null && mc.player.getVehicle() instanceof VehicleEntity vehicle && vehicle.spec().wing().isPresent()) {
                ClientPlayNetworking.send(new VehiclePayloads.Work(VehiclePayloads.Control.GEAR));
            }
            work(mc, LIGHTS, VehiclePayloads.Control.HEADLIGHTS);
            work(mc, WINDOW, hasRadar(mc) ? VehiclePayloads.Control.RADAR : VehiclePayloads.Control.WINDOW);
            work(mc, SMOKE, VehiclePayloads.Control.SMOKE);
            Headlights.tick(mc);
            INSTANCE.workLauncher(mc);
            mineWreck(mc);
            if (mc.player == null || mc.player.getVehicle() == null) {
                INSTANCE.riding = null;
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(FirePayloads.Status.TYPE,
                (payload, context) -> TabletFireApp.receive(payload));
        ClientPlayNetworking.registerGlobalReceiver(VehiclePayloads.Move.TYPE, (payload, context) -> {
            if (context.player().level().getEntity(payload.vehicle()) instanceof VehicleEntity vehicle) {
                vehicle.receive(payload.state(), payload.jump());
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(VehiclePayloads.Push.TYPE, (payload, context) -> {
            if (context.player().level().getEntity(payload.vehicle()) instanceof VehicleEntity vehicle) {
                vehicle.push(Conv.mc(payload.impulse()), Conv.mc(vehicle.state().toWorld(payload.at())));
            }
        });
    }

    /** A plane's cockpit has no window to open, so that key works its radar. */
    private static boolean hasRadar(Minecraft mc) {
        return mc.player != null && mc.player.getVehicle() instanceof VehicleEntity vehicle
                && vehicle.spec().arms().flatMap(ArmsSpec::radar).isPresent();
    }

    static Component radarKey() {
        return WINDOW.getTranslatedKeyMessage();
    }

    private static void work(Minecraft mc, KeyMapping key, VehiclePayloads.Control control) {
        boolean pressed = false;
        while (key.consumeClick()) {
            pressed = true;
        }
        if (pressed && mc.player != null && mc.player.getVehicle() instanceof VehicleEntity) {
            ClientPlayNetworking.send(new VehiclePayloads.Work(control));
        }
    }

    /** In the gunner's seat the movement keys turn and raise the launcher, and jump fires. */
    private void workLauncher(Minecraft mc) {
        LocalPlayer player = mc.player;
        FirePayloads.Hold now = LET_GO;
        if (player != null && player.getVehicle() instanceof VehicleEntity vehicle
                && vehicle.isGunner(player) && !GunnerSight.isOn()) {
            Input keys = player.input.keyPresses;
            now = new FirePayloads.Hold((keys.left() ? 1 : 0) - (keys.right() ? 1 : 0),
                    (keys.forward() ? 1 : 0) - (keys.backward() ? 1 : 0), keys.jump());
        }
        if (player != null && (!now.equals(held) || (!now.equals(LET_GO) && player.tickCount % HOLD_TICKS == 0))) {
            ClientPlayNetworking.send(now);
        }
        held = now;
    }

    /** Holding the attack button mines a wreck, as it would a block. The game itself strikes a creature only once. */
    private static void mineWreck(Minecraft mc) {
        if (mc.player == null || mc.gameMode == null || mc.gui.screen() != null || !mc.options.keyAttack.isDown()
                || mc.player.tickCount % SWING_TICKS != 0 || mc.player.isHandsBusy()
                || !(mc.hitResult instanceof EntityHitResult hit)
                || !(hit.getEntity() instanceof VehicleEntity vehicle) || !vehicle.damage().isWreck()) {
            return;
        }
        ItemStack held = mc.player.getMainHandItem();
        if (held.is(ItemTags.PICKAXES)) {
            mc.gameMode.attack(mc.player, vehicle);
            mc.player.swing(InteractionHand.MAIN_HAND, held.getAttackAnimation(), true);
        }
    }

    public static boolean isDriving() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && player.getVehicle() instanceof VehicleEntity vehicle
                && vehicle.driverSeat() == player;
    }

    /** Which way the vehicle headed when the player's own look was last turned with it. */
    static float heading() {
        return INSTANCE.heading;
    }

    static Component smokeKey() {
        return SMOKE.getTranslatedKeyMessage();
    }

    static Component gearKey() {
        return JACKS.getTranslatedKeyMessage();
    }

    /** Which way the player is looking, in degrees from straight ahead. */
    public static float lookYaw(LocalPlayer player) {
        return player.getYRot() - INSTANCE.heading;
    }

    @Override
    @Nullable
    public DriverInput input(VehicleEntity vehicle) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || vehicle.driverSeat() != player) {
            return null;
        }
        Input keys = player.input.keyPresses;
        double throttle = (keys.forward() ? 1 : 0) - (keys.backward() ? 1 : 0);
        double steer = (keys.left() ? 1 : 0) - (keys.right() ? 1 : 0);
        if (vehicle.spec().rotor().isPresent()) {
            double climb = (keys.jump() ? 1 : 0) - (keys.shift() ? 1 : 0);
            return keys.sprint() ? new DriverInput(throttle, AirSight.steer(vehicle, 0), true, climb, steer)
                    : new DriverInput(throttle, AirSight.steer(vehicle, steer), true, climb, 0);
        }
        if (vehicle.spec().wing().isPresent()) {
            return DriverInput.flying(throttle, steer, keys.jump(), PilotLook.aim(player));
        }
        if (vehicle.isBraced()) {
            VehicleLauncher launcher = vehicle.launcher();
            boolean hasCrane = launcher != null && launcher.rack().crane() != null;
            if (throttle != 0) {
                player.sendOverlayMessage(Component.translatable(hasCrane ? "message.modern_warfare.crane.working" : "message.modern_warfare.launcher.raise_jacks",
                        JACKS.getTranslatedKeyMessage()));
            }
            return new DriverInput(0, steer, true);
        }
        return new DriverInput(throttle, steer, keys.jump());
    }

    @Override
    public void report(VehicleEntity vehicle) {
        ClientPlayNetworking.send(new VehiclePayloads.Drive(vehicle.getId(), vehicle.state()));
    }

    @Override
    public void moved(VehicleEntity vehicle, double turned) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        if (player.getVehicle() != vehicle) {
            if (!player.isPassenger() && !player.isSpectator() && !player.getAbilities().flying) {
                vehicle.keepOut(player);
            }
            return;
        }
        if (riding != vehicle) {
            riding = vehicle;
            heading = vehicle.getYRot();
            if (vehicle.spec().rotor().isPresent() && vehicle.driverSeat() == player) {
                var keys = Minecraft.getInstance().options;
                player.sendOverlayMessage(Component.translatable("message.modern_warfare.helicopter.keys", keys.keyJump.getTranslatedKeyMessage(),
                        keys.keyShift.getTranslatedKeyMessage(), keys.keySprint.getTranslatedKeyMessage()));
            }
            if (vehicle.spec().wing().isPresent() && vehicle.driverSeat() == player) {
                var keys = Minecraft.getInstance().options;
                player.sendOverlayMessage(Component.translatable("message.modern_warfare.plane.keys", keys.keyUp.getTranslatedKeyMessage(),
                        keys.keyDown.getTranslatedKeyMessage(), JACKS.getTranslatedKeyMessage(), radarKey(), keys.keySprint.getTranslatedKeyMessage()));
            }
            float ahead = heading + (float) vehicle.seatFacing(Math.max(0, vehicle.seatOf(player)));
            player.setYRot(ahead);
            player.yRotO = ahead;
            // The gunner looks down a little, at the panel
            float down = vehicle.isGunner(player) ? 18.0f : 8.0f;
            player.setXRot(down);
            player.xRotO = down;
        } else {
            heading += (float) turned;
            if (GunnerSight.isOn(vehicle) || AirSight.isSteady(vehicle) || PilotLook.isSteady(vehicle)) {
                return; // the sight does not turn with the vehicle
            }
            float swung = (float) (turned + vehicle.seatTurned(Math.max(0, vehicle.seatOf(player))));
            player.setYRot(player.getYRot() + swung);
            player.yRotO += swung;
        }
        player.yHeadRot = player.getYRot();
    }
}
