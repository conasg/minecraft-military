package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.vehicle.DriverInput;
import com.conasg.modernwarfare.mc.client.FpvController;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernwarfare.mc.vehicle.VehiclePayloads;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Input;
import org.jetbrains.annotations.Nullable;

/** The player at this computer: their hands on the wheel, and which way they look from their seat. */
public final class VehicleDriver implements VehicleEntity.Driver {

    private static final KeyMapping SWITCH_SEAT = new KeyMapping("key.modern_warfare.switch_seat",
            InputConstants.Type.KEYBOARD, InputConstants.KEY_Z, FpvController.KEY_CATEGORY);

    /** The vehicle's heading when the player's own was last turned with it. */
    private float heading;
    @Nullable
    private VehicleEntity riding;

    private static final VehicleDriver INSTANCE = new VehicleDriver();

    private VehicleDriver() {
    }

    public static void register() {
        VehicleEntity.setDriver(INSTANCE);
        KeyMappingHelper.registerKeyMapping(SWITCH_SEAT);
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            boolean pressed = false;
            while (SWITCH_SEAT.consumeClick()) {
                pressed = true;
            }
            if (pressed && mc.player != null && mc.player.getVehicle() instanceof VehicleEntity) {
                ClientPlayNetworking.send(new VehiclePayloads.SwitchSeat());
            }
            if (mc.player == null || mc.player.getVehicle() == null) {
                INSTANCE.riding = null;
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(VehiclePayloads.Move.TYPE, (payload, context) -> {
            if (context.player().level().getEntity(payload.vehicle()) instanceof VehicleEntity vehicle) {
                vehicle.receive(payload.state(), payload.jump());
            }
        });
    }

    public static boolean isDriving() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && player.getVehicle() instanceof VehicleEntity vehicle
                && vehicle.driverSeat() == player;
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
            player.setYRot(heading);
            player.yRotO = heading;
            player.setXRot(8.0f);
            player.xRotO = 8.0f;
        } else {
            heading += (float) turned;
            player.setYRot(player.getYRot() + (float) turned);
            player.yRotO += (float) turned;
        }
        player.yHeadRot = player.getYRot();
    }
}
