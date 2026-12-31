package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.vehicle.DriverInput;
import com.conasg.modernwarfare.mc.client.ui.tablet.TabletFireApp;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.FirePayloads;
import com.conasg.modernwarfare.mc.vehicle.OnFoot;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernwarfare.mc.vehicle.VehicleLauncher;
import com.conasg.modernwarfare.mc.vehicle.VehiclePayloads;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import org.jetbrains.annotations.Nullable;

/** The player at this computer: their hands on the wheel, and which way they look from their seat. */
public final class VehicleDriver implements VehicleEntity.Driver {

    private static final int SWING_TICKS = 5;
    /** A held key is repeated to the server this often, so that it knows the gunner is still there. */
    private static final int HOLD_TICKS = 2;

    /** The vehicle's heading when the player's own was last turned with it. */
    private float heading;
    /** How far the vehicle turned beneath eyes that stayed on the world, in the last tick. */
    private float slid;
    @Nullable
    private VehicleEntity riding;
    /** Whether they were on their feet in a vehicle a tick ago. */
    private static boolean stood;
    /** The seat they were in a tick ago. */
    private int sat = -1;
    /** Whether the player flew a plane a tick ago. */
    private boolean hadControls;
    private FirePayloads.Hold held = LET_GO;

    private static final FirePayloads.Hold LET_GO = new FirePayloads.Hold(0, 0, false);
    private static final VehicleDriver INSTANCE = new VehicleDriver();

    private VehicleDriver() {
    }

    public static void register() {
        VehicleEntity.setDriver(INSTANCE);
        VehicleKeys.register();
        ClientTickEvents.END_CLIENT_TICK.register(VehicleKeys::tick); // before anything that asks for a key
        GunnerSight.register();
        LoaderHands.register();
        CockpitHands.register();
        ClientTickEvents.END_CLIENT_TICK.register(ThreatHud::tick);
        ClientTickEvents.END_CLIENT_TICK.register(PilotAlarms::tick);
        SensorHud.register();
        ClientTickEvents.END_CLIENT_TICK.register(PilotLook::tick);
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            work(mc);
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
        ClientPlayNetworking.registerGlobalReceiver(VehiclePayloads.Standing.TYPE, (payload, context) -> payload.show(context.player().level()));
        ClientTickEvents.END_CLIENT_TICK.register(VehicleDriver::tellWhereIStand);
        ClientPlayNetworking.registerGlobalReceiver(VehiclePayloads.Push.TYPE, (payload, context) -> {
            if (context.player().level().getEntity(payload.vehicle()) instanceof VehicleEntity vehicle) {
                vehicle.push(Conv.mc(payload.impulse()), Conv.mc(vehicle.state().toWorld(payload.at())));
            }
        });
    }

    private static void tellWhereIStand(Minecraft mc) {
        VehicleEntity.setSwaying(mc.options.screenEffectScale().get());
        OnFoot place = OnFoot.of(mc.player);
        if (place != null) {
            ClientPlayNetworking.send(new VehiclePayloads.Stand(place.vehicle().getId(), place.feet(), place.leaning(), place.turned(), place.isInside()));
        } else if (stood && mc.player != null) {
            ClientPlayNetworking.send(VehiclePayloads.Stand.nowhere());
        }
        stood = place != null;
    }

    /** Everything that takes one press of a key. */
    private static void work(Minecraft mc) {
        press(mc, VehicleKeys.LIGHTS, VehiclePayloads.Control.HEADLIGHTS);
        press(mc, VehicleKeys.WINDOW, VehiclePayloads.Control.WINDOW);
        press(mc, VehicleKeys.RADAR, VehiclePayloads.Control.RADAR);
        press(mc, VehicleKeys.TURRET_RADAR, VehiclePayloads.Control.RADAR);
        press(mc, VehicleKeys.FLAK_MODE, VehiclePayloads.Control.FLAK_MODE);
        press(mc, VehicleKeys.FLAK_LOCK, VehiclePayloads.Control.FLAK_LOCK);
        press(mc, VehicleKeys.GEAR, VehiclePayloads.Control.GEAR);
        press(mc, VehicleKeys.PLANE_RAMP, VehiclePayloads.Control.RAMP);
        press(mc, VehicleKeys.SMOKE, VehiclePayloads.Control.SMOKE);
        press(mc, VehicleKeys.DECOYS, VehiclePayloads.Control.SMOKE);
        press(mc, VehicleKeys.TAKE_CONTROLS, VehiclePayloads.Control.TAKE_CONTROLS);
        press(mc, VehicleKeys.GET_OUT, VehiclePayloads.Control.GET_OUT);
        boolean held = VehicleKeys.EJECT_HOLD.isDown();
        if (VehicleKeys.pressed(VehicleKeys.EJECT) && isAboard(mc)) {
            if (held) {
                ClientPlayNetworking.send(new VehiclePayloads.Work(VehiclePayloads.Control.EJECT));
            } else if (mc.player != null) {
                mc.player.sendOverlayMessage(Component.translatable("gui.modern_warfare.plane.eject", VehicleKeys.eject()));
            }
        }
        if (VehicleKeys.pressed(VehicleKeys.SWITCH_SEAT) && isAboard(mc)) {
            ClientPlayNetworking.send(new VehiclePayloads.SwitchSeat());
        }
        if (VehicleKeys.pressed(VehicleKeys.JACKS) && isAboard(mc)) {
            ClientPlayNetworking.send(new FirePayloads.Jacks());
        }
        // Everywhere else in the game this gets you out
        if (mc.player != null && isAboard(mc) && mc.options.keyShift.isDown()) {
            mc.player.sendOverlayMessage(Component.translatable("message.modern_warfare.vehicle.get_out", VehicleKeys.name(VehicleKeys.GET_OUT)));
        }
    }

    private static boolean isAboard(Minecraft mc) {
        return mc.player != null && mc.player.getVehicle() instanceof VehicleEntity;
    }

    private static void press(Minecraft mc, KeyMapping key, VehiclePayloads.Control control) {
        if (VehicleKeys.pressed(key) && isAboard(mc)) {
            ClientPlayNetworking.send(new VehiclePayloads.Work(control));
        }
    }

    /** In the gunner's seat the movement keys turn and raise the launcher, and jump fires. */
    private void workLauncher(Minecraft mc) {
        LocalPlayer player = mc.player;
        FirePayloads.Hold now = LET_GO;
        if (player != null && player.getVehicle() instanceof VehicleEntity vehicle
                && vehicle.isGunner(player) && !GunnerSight.isOn()) {
            now = new FirePayloads.Hold(VehicleKeys.axis(VehicleKeys.AIM_LEFT, VehicleKeys.AIM_RIGHT),
                    VehicleKeys.axis(VehicleKeys.AIM_UP, VehicleKeys.AIM_DOWN), VehicleKeys.SECOND_TRIGGER.isDown());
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

    /** Which way the player is looking, in degrees from straight ahead of the vehicle as it is drawn in this frame. */
    public static float lookYaw(LocalPlayer player, float partialTick) {
        return player.getYRot() - INSTANCE.heading + INSTANCE.slid * (1 - partialTick);
    }

    @Override
    @Nullable
    public DriverInput input(VehicleEntity vehicle) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || vehicle.driverSeat() != player) {
            return null;
        }
        if (vehicle.spec().rotor().isPresent()) {
            return new DriverInput(VehicleKeys.axis(VehicleKeys.FLY_FORWARD, VehicleKeys.FLY_BACK),
                    AirSight.steer(vehicle, VehicleKeys.axis(VehicleKeys.TURN_LEFT, VehicleKeys.TURN_RIGHT)), true,
                    VehicleKeys.axis(VehicleKeys.CLIMB, VehicleKeys.SINK), VehicleKeys.axis(VehicleKeys.SLIDE_LEFT, VehicleKeys.SLIDE_RIGHT));
        }
        if (vehicle.spec().wing().isPresent()) {
            return DriverInput.flying(VehicleKeys.axis(VehicleKeys.THROTTLE_UP, VehicleKeys.THROTTLE_DOWN),
                    VehicleKeys.axis(VehicleKeys.ROLL_LEFT, VehicleKeys.ROLL_RIGHT), VehicleKeys.WHEEL_BRAKE.isDown(), PilotLook.aim(player));
        }
        double throttle = VehicleKeys.axis(VehicleKeys.FORWARD, VehicleKeys.BACK);
        double steer = VehicleKeys.axis(VehicleKeys.LEFT, VehicleKeys.RIGHT);
        if (vehicle.isBraced()) {
            VehicleLauncher launcher = vehicle.launcher();
            boolean hasCrane = launcher != null && launcher.rack().crane() != null;
            if (throttle != 0) {
                player.sendOverlayMessage(Component.translatable(hasCrane ? "message.modern_warfare.crane.working" : "message.modern_warfare.launcher.raise_jacks",
                        VehicleKeys.name(VehicleKeys.JACKS)));
            }
            return new DriverInput(0, steer, true);
        }
        return new DriverInput(throttle, steer, VehicleKeys.HANDBRAKE.isDown());
    }

    @Override
    public void report(VehicleEntity vehicle) {
        ClientPlayNetworking.send(new VehiclePayloads.Drive(vehicle.getId(), vehicle.state()));
    }

    @Override
    @Nullable
    public net.minecraft.world.entity.player.Player self() {
        return Minecraft.getInstance().player;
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
        boolean flies = vehicle.spec().wing().isPresent() && vehicle.driverSeat() == player;
        boolean takesOver = flies && !(hadControls && riding == vehicle) && vehicle.isFlying();
        hadControls = flies;
        int seat = vehicle.seatOf(player);
        // Each door gun looks another way, and so does whoever goes to it
        boolean turns = seat >= 0 && seat != sat && vehicle.spec().arms().filter(a -> !a.doors().isEmpty()).isPresent();
        sat = seat;
        slid = 0;
        if (takesOver) {
            // A plane goes where its pilot looks, so they begin with where it is going
            riding = vehicle;
            heading = vehicle.getYRot();
            var way = vehicle.state().velocity();
            float yaw = (float) -Math.toDegrees(Math.atan2(way.x(), way.z()));
            float pitch = (float) -Math.toDegrees(Math.atan2(way.y(), way.horizontalLength()));
            player.setYRot(yaw);
            player.yRotO = yaw;
            player.setXRot(pitch);
            player.xRotO = pitch;
        } else if (riding != vehicle || turns) {
            riding = vehicle;
            heading = vehicle.getYRot();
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
                slid = (float) turned;
                return; // the sight does not turn with the vehicle
            }
            float swung = (float) (turned + vehicle.seatTurned(Math.max(0, vehicle.seatOf(player))));
            player.setYRot(player.getYRot() + swung);
            player.yRotO += swung;
        }
        player.yHeadRot = player.getYRot();
    }
}
