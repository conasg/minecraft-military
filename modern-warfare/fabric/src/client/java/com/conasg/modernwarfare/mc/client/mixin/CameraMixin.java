package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.vehicle.RampSpec;
import com.conasg.modernwarfare.core.vehicle.RotorSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.client.FpvController;
import com.conasg.modernwarfare.mc.client.mortar.MortarSight;
import com.conasg.modernwarfare.mc.client.ragdoll.RagdollView;
import com.conasg.modernwarfare.mc.client.stance.LyingDown;
import com.conasg.modernwarfare.mc.client.vehicle.AirSight;
import com.conasg.modernwarfare.mc.client.vehicle.GunnerSight;
import com.conasg.modernwarfare.mc.client.vehicle.PilotLook;
import com.conasg.modernwarfare.mc.client.vehicle.VehicleDriver;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.parachute.Parachutes;
import com.conasg.modernwarfare.mc.vehicle.OnFoot;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Overrides the camera orientation while in FPV so the goggles look along the drone's
 * front/belly camera rather than the drone entity's body rotation, and puts it in the seat of a vehicle.
 */
@Mixin(Camera.class)
public abstract class CameraMixin {

    @Shadow
    private Entity entity;

    @Shadow
    private boolean detached;

    @Shadow
    private float eyeHeight;

    @Shadow
    private Vec3 position;

    @Shadow
    private float eyeHeightOld;

    @Shadow
    private float xRot;

    @Shadow
    private float yRot;

    @Shadow
    @Final
    private Quaternionf rotation;

    @Shadow
    @Final
    private Vector3f forwards;

    @Shadow
    @Final
    private Vector3f up;

    @Shadow
    @Final
    private Vector3f left;

    @Shadow
    @Final
    private static Vector3fc FORWARDS;

    @Shadow
    @Final
    private static Vector3fc UP;

    @Shadow
    @Final
    private static Vector3fc LEFT;

    @Shadow
    @Final
    private Minecraft minecraft;

    @Unique
    private static final float FOLLOW_DISTANCE = 8.5f;
    @Unique
    private static final float FOLLOW_ON_FOOT = 4.0f;
    @Unique
    private static final float FOLLOW_A_BIG_ONE = 25.0f;
    @Unique
    private static final double A_LONG_ONE = 25;
    @Unique
    private static final float FOLLOW_A_LONG_ONE = 46.0f;
    @Unique
    private static final double FOLLOW_HEIGHT = 2.2;
    @Unique
    private static final double OVER_THE_TOP = 7.0;
    @Unique
    private static final double OVER_A_PLANE = 4.5;
    @Unique
    private static final float FOLLOW_A_PLANE = 19.0f;
    @Unique
    private static final double UNDER_A_CANOPY = 3.6;
    @Unique
    private static final float FOLLOW_A_CANOPY = 11.0f;

    @Shadow
    protected abstract void setRotation(float yaw, float pitch);

    @Shadow
    protected abstract void setPosition(Vec3 position);

    @Shadow
    protected abstract void move(float forwards, float up, float left);

    @Shadow
    private float getMaxZoom(float wanted) {
        throw new AssertionError();
    }

    /** The gunner's sight magnifies. */
    @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
    private void modernWarfare$zoomSight(float partialTick, CallbackInfoReturnable<Float> cir) {
        if (GunnerSight.magnification() > 1) {
            cir.setReturnValue(GunnerSight.narrowed(cir.getReturnValueF()));
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void modernWarfare$sinkSlowly(CallbackInfo ci) {
        if (entity instanceof LocalPlayer player) {
            float fallen = RagdollView.eyeHeight(player, eyeHeightOld);
            if (fallen > 0) {
                eyeHeight = fallen;
                eyeHeightOld = fallen;
            } else {
                eyeHeight = LyingDown.eyes(eyeHeightOld, eyeHeight);
            }
        }
    }

    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void ordnance$applyFpvOrientation(float partialTick, CallbackInfo ci) {
        if (FpvController.active() && entity instanceof DroneEntity) {
            setRotation(FpvController.cameraYaw(), FpvController.cameraPitch());
        } else if (entity instanceof LocalPlayer player && !player.isPassenger() && RagdollView.eyes(player, partialTick, rotation) instanceof RagdollView.Eyes eyes) {
            modernWarfare$fallAlong(player, eyes, partialTick);
        } else if (entity instanceof LocalPlayer player && MortarSight.isOn()) {
            MortarSight.hold(player, partialTick);
            if (!detached) {
                setRotation(player.getYRot(), player.getXRot());
                setPosition(MortarSight.eye(partialTick));
            }
        } else if (entity instanceof LocalPlayer player && player.getVehicle() instanceof VehicleEntity vehicle) {
            modernWarfare$rideAlong(player, vehicle, partialTick);
        } else if (entity instanceof LocalPlayer player && OnFoot.of(player) instanceof OnFoot place) {
            modernWarfare$standAlong(player, place, partialTick);
        } else if (detached && entity instanceof LocalPlayer player && Parachutes.of(player) != null) {
            // Far enough back to see the canopy too
            setPosition(player.getPosition(partialTick).add(0.0, UNDER_A_CANOPY, 0.0));
            move(-getMaxZoom(FOLLOW_A_CANOPY), 0.0f, 0.0f);
        } else if (!detached && entity instanceof LocalPlayer player && LyingDown.nod(player, partialTick) > 0) {
            setRotation(player.getViewYRot(partialTick), Math.min(90.0f, player.getViewXRot(partialTick) + LyingDown.nod(player, partialTick)));
        }
    }

    /** Their eyes tumble with their head. From outside the view stays level and follows the body. */
    @Unique
    private void modernWarfare$fallAlong(LocalPlayer player, RagdollView.Eyes eyes, float partialTick) {
        if (detached) {
            setPosition(player.getPosition(partialTick).add(0, eyeHeight, 0).lerp(eyes.middle().add(0, 0.7, 0), eyes.weight()));
            move(-getMaxZoom(FOLLOW_ON_FOOT), 0.0f, 0.0f);
            return;
        }
        rotation.slerp(eyes.turn(), eyes.weight());
        modernWarfare$turnAxes();
        yRot = (float) Math.toDegrees(Math.atan2(-forwards.x, forwards.z));
        xRot = (float) -Math.toDegrees(Math.asin(Math.clamp(forwards.y, -1.0f, 1.0f)));
        setPosition(position.lerp(eyes.at(), eyes.weight()));
    }

    /**
     * On their feet inside, the view tilts with the floor and with the way they sway. From behind them it stays in the room, or
     * it would only show the vehicle from outside.
     */
    @Unique
    private void modernWarfare$standAlong(LocalPlayer player, OnFoot place, float partialTick) {
        boolean mirrored = detached && minecraft.options.getCameraType().isMirrored();
        float look = player.getYRot() - (float) place.vehicle().state().yawDegrees();
        setRotation(mirrored ? look + 180.0f : look, mirrored ? -player.getXRot() : player.getXRot());
        modernWarfare$tilt(place.stance(partialTick));
        double height = eyeHeightOld + (eyeHeight - eyeHeightOld) * partialTick;
        com.conasg.modernwarfare.core.math.Vec3 eye = place.eye(partialTick, height);
        setPosition(Conv.mc(eye));
        if (detached) {
            float wanted = getMaxZoom(FOLLOW_ON_FOOT);
            RampSpec door = place.vehicle().spec().ramp().orElse(null);
            if (door != null && door.whole() && place.isInside()) { // in a small one there is only room for the back of their head
                VehicleState state = place.vehicle().state(partialTick);
                wanted = (float) Math.min(wanted, door.lookBack(state.toLocal(eye),
                        state.rotation().inverse().rotate(new com.conasg.modernwarfare.core.math.Vec3(-forwards.x, -forwards.y, -forwards.z))));
            }
            move(-wanted, 0.0f, 0.0f);
        }
    }

    @Unique
    private void modernWarfare$tilt(Quat q) {
        rotation.premul(new Quaternionf((float) q.x(), (float) q.y(), (float) q.z(), (float) q.w()));
        modernWarfare$turnAxes();
        yRot = (float) Math.toDegrees(Math.atan2(-forwards.x, forwards.z));
        xRot = (float) -Math.toDegrees(Math.asin(Math.clamp(forwards.y, -1.0f, 1.0f)));
    }

    /** In first person, looks from the seat and tilts with the vehicle. Otherwise follows from further back. */
    @Unique
    private void modernWarfare$rideAlong(LocalPlayer player, VehicleEntity vehicle, float partialTick) {
        if (GunnerSight.isOn() && !detached && vehicle.turret() != null) {
            GunnerSight.hold(player, partialTick);
            setRotation(player.getYRot(), player.getXRot());
            setPosition(Conv.mc(vehicle.turret().sight(partialTick)));
            return;
        }
        if (AirSight.isOn() && !detached && vehicle.arms() != null) {
            AirSight.hold(player, vehicle, partialTick);
            setRotation(player.getYRot(), player.getXRot());
            setPosition(Conv.mc(vehicle.arms().sight(partialTick)));
            return;
        }
        VehicleState state = vehicle.state(partialTick);
        if (vehicle.spec().wing().isPresent() && vehicle.driverSeat() == player) {
            modernWarfare$flyAlong(player, vehicle, state, partialTick);
            return;
        }
        int seat = Math.max(0, vehicle.seatOf(player));
        float look = VehicleDriver.lookYaw(player, partialTick) + (float) vehicle.seatTurned(seat) * (partialTick - 1.0f);
        if (detached) {
            boolean mirrored = minecraft.options.getCameraType().isMirrored();
            float yaw = (float) state.yawDegrees() + look;
            setRotation(mirrored ? yaw + 180.0f : yaw, mirrored ? -player.getXRot() : player.getXRot());
            boolean flies = vehicle.spec().flies();
            // Over the top of an aircraft, as its crew aim at what is in the middle of the screen
            setPosition(Conv.mc(state.position()).add(0.0, flies ? OVER_THE_TOP : FOLLOW_HEIGHT, 0.0));
            boolean tandem = vehicle.spec().rotor().filter(RotorSpec::tandem).isPresent();
            VehicleEntity room = vehicle.hold().room();
            move(room != null ? -modernWarfare$roomBehind(room, state.position().add(0, FOLLOW_HEIGHT, 0), partialTick) : -getMaxZoom(modernWarfare$isLong(vehicle) ? FOLLOW_A_LONG_ONE : tandem ? FOLLOW_A_BIG_ONE : flies ? FOLLOW_DISTANCE * 2 : FOLLOW_DISTANCE), 0.0f, 0.0f);
            return;
        }
        setRotation(look, player.getXRot());
        modernWarfare$tilt(state.rotation());
        setPosition(Conv.mc(state.toWorld(vehicle.atSeat(seat, vehicle.spec().seats().get(seat).eyes(), partialTick))));
    }

    /**
     * In a plane the eyes stay on the place in the world that the pilot looks at, and the cockpit turns round them. They
     * lean with it a little, but not so far that moving the mouse sideways would no longer go sideways.
     */
    @Unique
    private void modernWarfare$flyAlong(LocalPlayer player, VehicleEntity vehicle, VehicleState state, float partialTick) {
        boolean steady = PilotLook.isSteady(vehicle);
        float yaw = steady ? player.getYRot(partialTick) : (float) state.yawDegrees() + VehicleDriver.lookYaw(player, partialTick);
        float pitch = player.getXRot(partialTick);
        if (detached) {
            boolean mirrored = minecraft.options.getCameraType().isMirrored();
            setRotation(mirrored ? yaw + 180.0f : yaw, mirrored ? -pitch : pitch);
            setPosition(Conv.mc(state.position()).add(0.0, OVER_A_PLANE, 0.0));
            move(-getMaxZoom(modernWarfare$isLong(vehicle) ? FOLLOW_A_LONG_ONE : FOLLOW_A_PLANE), 0.0f, 0.0f);
            return;
        }
        setRotation(yaw, pitch);
        rotation.rotateZ((float) PilotLook.lean(state));
        modernWarfare$turnAxes();
        setPosition(Conv.mc(state.toWorld(vehicle.spec().seats().getFirst().eyes())));
    }

    /** Between the walls of the plane that carries it. */
    @Unique
    private float modernWarfare$roomBehind(VehicleEntity room, com.conasg.modernwarfare.core.math.Vec3 from, float partialTick) {
        VehicleState around = room.state(partialTick);
        return (float) Math.min(FOLLOW_DISTANCE, room.spec().ramp().orElseThrow().lookBack(around.toLocal(from), around.rotation().inverse().rotate(new com.conasg.modernwarfare.core.math.Vec3(-forwards.x, -forwards.y, -forwards.z))));
    }

    @Unique
    private static boolean modernWarfare$isLong(VehicleEntity vehicle) {
        return vehicle.spec().bounds().maxZ() - vehicle.spec().bounds().minZ() > A_LONG_ONE;
    }

    @Unique
    private void modernWarfare$turnAxes() {
        FORWARDS.rotate(rotation, forwards);
        UP.rotate(rotation, up);
        LEFT.rotate(rotation, left);
    }
}
