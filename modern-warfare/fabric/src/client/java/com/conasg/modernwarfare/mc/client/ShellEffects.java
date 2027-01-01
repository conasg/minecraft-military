package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.core.gun.GunKind;
import com.conasg.modernwarfare.core.gun.BackBlast;
import com.conasg.modernwarfare.mc.client.gun.GunMeshes;
import com.conasg.modernwarfare.mc.client.gun.GunHands;
import com.conasg.modernwarfare.mc.client.gun.GunStance;
import com.conasg.modernwarfare.mc.gun.GunItem;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.OnFoot;
import com.conasg.modernwarfare.mc.vehicle.ShellPayloads;
import com.conasg.modernwarfare.mc.vehicle.VehicleArms;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernwarfare.mc.vehicle.VehicleTurret;
import com.conasg.overpressure.mc.client.ClientTraumaState;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** Cannon and machine-gun fire as seen and heard: the flash, the glowing shells, and what they do where they land. */
public final class ShellEffects {

    private static final double SPEED_OF_SOUND = 343.0;
    /** From here on the crack is gone and only the thump is left. */
    private static final double FAR = 110.0;
    /** From further away than this nobody hears a gun with a suppressor. */
    private static final double QUIET = 60.0;
    private static final double FLASH_SECONDS = 0.055;
    private static final double BURST_SECONDS = 0.10;
    /** The same for a tank's gun, whose fireball is as big as a car, and how far off it shakes the ground. */
    private static final double BIG_FLASH_SECONDS = 0.13;
    private static final float BIG_FLASH = 3.4f;
    private static final double SHAKES = 40.0;
    private static final double LONGEST = 2.0;
    private static final double STREAK = 7.0;
    private static final double ROCKET_FLAME = 2.6;
    /** Blocks between puffs of a rocket's trail. */
    private static final double TRAIL = 1.8;
    /** How square on a shell can strike and still be flung off, as a cosine, and for how many seconds it is seen. */
    private static final double GLANCING = 0.85;
    private static final double FLUNG = 0.35;
    /** Only one bullet in this many glows. */
    private static final int GLOWING = 5;
    private static final float WHITE = 1.3f;

    private static final Map<Integer, Tracer> TRACERS = new HashMap<>();
    private static final List<Flash> FLASHES = new ArrayList<>();
    private static long lastFrameNanos;
    /** Numbers below 0 are not used by the server. */
    private static int flungOff;

    private ShellEffects() {
    }

    private static final class Tracer {
        Vec3 at;
        Vec3 velocity;
        double age;
        double flown;
        /** How far it gets, once that is known. */
        double end = Double.POSITIVE_INFINITY;
        final ShellKind kind;
        final double longest;

        Tracer(Vec3 at, Vec3 velocity, ShellKind kind, double longest) {
            this.at = at;
            this.velocity = velocity;
            this.kind = kind;
            this.longest = longest;
        }
    }

    /** Where the end of the barrel of somebody's gun is. */
    public static Vec3 barrelOf(LivingEntity shooter, float partialTick) {
        return Conv.mc(Muzzle.of(shooter).at(partialTick));
    }

    /** The end of a barrel, which moves while the flash lasts. */
    private interface Muzzle {
        com.conasg.modernwarfare.core.math.Vec3 at(float partialTick);

        com.conasg.modernwarfare.core.math.Vec3 way(float partialTick);

        static Muzzle of(VehicleTurret gun, boolean beside) {
            return of(gun, beside, 0);
        }

        /** {@code side} is 1 for the left one of a pair, -1 for the right. */
        static Muzzle of(VehicleTurret gun, boolean beside, int side) {
            return new Muzzle() {
                @Override
                public com.conasg.modernwarfare.core.math.Vec3 at(float partialTick) {
                    return beside ? gun.port(partialTick) : gun.muzzle(partialTick, side);
                }

                @Override
                public com.conasg.modernwarfare.core.math.Vec3 way(float partialTick) {
                    return gun.direction(partialTick);
                }
            };
        }

        /** A gun at one of the doors. */
        static Muzzle of(VehicleArms arms, int door) {
            return new Muzzle() {
                @Override
                public com.conasg.modernwarfare.core.math.Vec3 at(float partialTick) {
                    return arms.doorMuzzle(door, partialTick);
                }

                @Override
                public com.conasg.modernwarfare.core.math.Vec3 way(float partialTick) {
                    return arms.doorDirection(door, partialTick);
                }
            };
        }

        /** In front of somebody's shoulder, or straight ahead of an eye that looks down the sight. */
        static Muzzle of(LivingEntity shooter) {
            return new Muzzle() {
                @Override
                public com.conasg.modernwarfare.core.math.Vec3 at(float partialTick) {
                    Vec3 look = shooter.getViewVector(partialTick);
                    Vec3 right = look.cross(OnFoot.tilt(shooter, new Vec3(0, 1, 0))).normalize();
                    Vec3 eye = shooter.getEyePosition(partialTick);
                    Minecraft mc = Minecraft.getInstance();
                    float barrel = shooter.getMainHandItem().getItem() instanceof GunItem gun ? GunMeshes.barrel(GunItem.setup(gun.kind(), shooter.getMainHandItem())) : 0.6f;
                    if (shooter != mc.player || !mc.options.getCameraType().isFirstPerson()) {
                        // As GunStance holds it: at the end of an arm, which hangs from a shoulder below the eyes. That is
                        // further ahead for somebody crouching or lying down
                        double side = shooter.getMainArm() == HumanoidArm.RIGHT ? 0.27 : -0.27;
                        return Conv.core(eye.add(0, -0.2 * shooter.getEyeHeight(), 0).add(look.scale((shooter.getEyeHeight() > 1.5f ? 0.59 : 0.78) + 0.98 * barrel))
                                .add(right.scale(side)).add(right.cross(look).scale(0.23)));
                    }
                    float hip = 1 - GunHands.aimed(partialTick);
                    return Conv.core(eye.add(look.scale(Mth.lerp(hip, 0.85, 0.42 + barrel)))
                            .add(right.scale(0.135 * hip)).add(right.cross(look).scale(-0.085 - 0.06 * hip)));
                }

                @Override
                public com.conasg.modernwarfare.core.math.Vec3 way(float partialTick) {
                    return Conv.core(shooter.getViewVector(partialTick));
                }
            };
        }

        static Muzzle of(VehicleArms arms) {
            return new Muzzle() {
                @Override
                public com.conasg.modernwarfare.core.math.Vec3 at(float partialTick) {
                    return arms.muzzle(partialTick);
                }

                @Override
                public com.conasg.modernwarfare.core.math.Vec3 way(float partialTick) {
                    return arms.direction(partialTick);
                }
            };
        }
    }

    /** A moment of light: at a muzzle if it has a gun, else where a shell struck. */
    private static final class Flash {
        @Nullable
        final Muzzle gun;
        final Vec3 at;
        final float size;
        final long seed = SmokePuffs.RNG.nextLong();
        double age;
        /** Not yet, for a new one. However slow the frames come, every flash is drawn once. */
        boolean shown;

        Flash(@Nullable Muzzle gun, Vec3 at, float size) {
            this.gun = gun;
            this.at = at;
            this.size = size;
        }

        double life() {
            return gun == null ? BURST_SECONDS : size > 2 ? BIG_FLASH_SECONDS : FLASH_SECONDS;
        }
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(ShellPayloads.Shot.TYPE, (payload, ctx) -> shot(payload));
        ClientPlayNetworking.registerGlobalReceiver(ShellPayloads.Burst.TYPE, (payload, ctx) -> burst(payload));
        ClientTickEvents.END_CLIENT_TICK.register(MachineGunSound::tick);
    }

    static void clear() {
        TRACERS.clear();
        FLASHES.clear();
        MachineGunSound.clear();
    }

    // --- News from the server ------------------------------------------------------------------

    private static void shot(ShellPayloads.Shot shot) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        if (shot.kind() == ShellKind.JAVELIN || shot.kind() == ShellKind.STINGER) {
            Entity shooter = mc.level.getEntity(shot.vehicle());
            if (shooter instanceof LivingEntity body) {
                GunStance.fired(body);
            }
            if (shooter == mc.player) {
                GunHands.kickedByLaunch(mc.player);
            }
            launchedSoftly(mc, shot.muzzle(), shot.velocity().normalize());
            return;
        }
        if (shot.kind().isHandheld() || shot.kind() == ShellKind.ANTI_TANK_ROCKET) {
            byHand(mc, shot);
            return;
        }
        if (shot.kind() == ShellKind.MISSILE) {
            Entity rides = mc.player.getVehicle();
            TowEffects.launch(shot, rides != null && rides.getId() == shot.vehicle() && mc.options.getCameraType().isFirstPerson(),
                    ears(mc).distanceTo(shot.muzzle()));
            return;
        }
        VehicleArms arms = mc.level.getEntity(shot.vehicle()) instanceof VehicleEntity aircraft ? aircraft.arms() : null;
        if (arms != null) {
            fromAircraft(mc, shot, arms);
            return;
        }
        boolean bullet = shot.kind() == ShellKind.BULLET;
        if (shot.id() != ShellPayloads.LOBBED && (!bullet || shot.id() % GLOWING == 0)) {
            TRACERS.put(shot.id(), new Tracer(shot.muzzle(), shot.velocity(), shot.kind(), LONGEST));
        }
        boolean inside = false;
        VehicleTurret gun = mc.level.getEntity(shot.vehicle()) instanceof VehicleEntity vehicle ? vehicle.turret() : null;
        if (gun != null && bullet) {
            gun.rattle();
            FLASHES.add(new Flash(Muzzle.of(gun, true), shot.muzzle(), 0.38f));
            if (shot.id() % 3 == 0) {
                SmokePuffs.add(shot.muzzle(), shot.velocity().normalize().scale(2.5).add(SmokePuffs.jitter(0.3)).add(0, 0.4, 0),
                        3.0f, 0.08f, 0.4f, 0.6f, SmokePuffs.Look.grey(WHITE, 0.12f), 0f, 0);
            }
            MachineGunSound.heard(gun, ears(mc).distanceTo(shot.muzzle()));
            return;
        }
        double away = ears(mc).distanceTo(shot.muzzle());
        boolean big = shot.kind().recoil() > 0;
        boolean howitzer = shot.kind().isHowitzer();
        if (gun != null && big) {
            gun.kick(Conv.core(shot.muzzle()));
            inside = mc.player.getVehicle() == gun.vehicle() && mc.options.getCameraType().isFirstPerson();
            FLASHES.add(new Flash(Muzzle.of(gun, false), shot.muzzle(), BIG_FLASH));
            muzzleBlast(mc.level, shot.muzzle(), shot.velocity().normalize());
            if (howitzer) { // its brake throws half of it out to the sides
                brakeBlast(shot.muzzle(), shot.velocity().normalize());
            }
            if (away < SHAKES) {
                ClientTraumaState.addGroundRumble((float) (0.55 * (1 - away / SHAKES)), 0.7f);
            }
        } else if (gun != null) {
            int side = gun.kick(Conv.core(shot.muzzle()));
            FLASHES.add(new Flash(Muzzle.of(gun, false, side), shot.muzzle(), 1.0f));
            inside = mc.player.getVehicle() == gun.vehicle() && mc.options.getCameraType().isFirstPerson();
            Vec3 way = shot.velocity().normalize();
            if (side != 0) { // twenty a second, so only a wisp from each
                if (shot.id() % 2 == 0) {
                    SmokePuffs.add(shot.muzzle().add(way.scale(0.4)), way.scale(5).add(SmokePuffs.jitter(0.5)).add(0, 0.4, 0), 3.0f, 0.16f, 0.8f,
                            0.6f + SmokePuffs.RNG.nextFloat() * 0.5f, SmokePuffs.Look.grey(WHITE, 0.16f), 0f, 0);
                }
                MachineGunSound.heardPair(gun, away);
                return;
            }
            for (int i = 0; i < 2; i++) {
                SmokePuffs.add(shot.muzzle().add(way.scale(0.3 + i * 0.5)),
                        way.scale(5 - 2.5 * i).add(SmokePuffs.jitter(0.5)).add(0, 0.4, 0), 3.0f, 0.16f, 0.75f,
                        0.7f + SmokePuffs.RNG.nextFloat() * 0.5f, SmokePuffs.Look.grey(WHITE, 0.22f), 0f, 0);
            }
        }
        if (inside) {
            // Through the armour, and with the breech working beside your ear
            play(howitzer ? ModernWarfareSounds.HOWITZER_INSIDE : big ? ModernWarfareSounds.TANK_GUN_INSIDE : ModernWarfareSounds.CANNON_INSIDE, shot.muzzle(), 0.9f, 0);
            return;
        }
        float near = (float) Mth.clamp(1.4 - away / (big ? 1.8 * FAR : FAR), 0.0, 1.0);
        if (near > 0.02f) {
            play(howitzer ? ModernWarfareSounds.HOWITZER_FIRE : big ? ModernWarfareSounds.TANK_GUN_FIRE : ModernWarfareSounds.CANNON_FIRE, shot.muzzle(), near, away);
        }
        if (near < 0.98f) {
            play(howitzer ? ModernWarfareSounds.HOWITZER_FAR : big ? ModernWarfareSounds.TANK_GUN_FAR : ModernWarfareSounds.CANNON_FAR, shot.muzzle(), 1 - 0.8f * near, away);
        }
    }

    /** From a gun in somebody's hands. The player at this computer has seen and heard their own already. */
    private static void byHand(Minecraft mc, ShellPayloads.Shot shot) {
        Entity shooter = mc.level == null ? null : mc.level.getEntity(shot.vehicle());
        boolean mine = shooter != null && shooter == mc.player;
        Vec3 from = shooter instanceof LivingEntity body ? Conv.mc(Muzzle.of(body).at(1.0f)) : shot.muzzle();
        if (shot.id() % GLOWING == 0 || shot.kind() == ShellKind.ANTI_TANK_ROCKET) {
            TRACERS.put(shot.id(), new Tracer(from, shot.velocity(), shot.kind(), LONGEST));
        }
        if (!mine) {
            fired(mc, shooter instanceof LivingEntity body ? body : null, shot.kind(), from, shot.velocity().normalize(), shot.quiet());
        }
    }

    /** The player at this computer has pulled the trigger. */
    public static void firedByMe(LocalPlayer player) {
        fired(Minecraft.getInstance(), player, player.getMainHandItem().getItem() instanceof GunItem gun ? GunItem.loaded(gun.kind(), player.getMainHandItem()) : ShellKind.RIFLE_ROUND, Conv.mc(Muzzle.of(player).at(1.0f)), player.getLookAngle(),
                player.getMainHandItem().getItem() instanceof GunItem gun && GunItem.setup(gun.kind(), player.getMainHandItem()).suppressed());
    }

    private static void fired(Minecraft mc, @Nullable LivingEntity shooter, ShellKind kind, Vec3 muzzle, Vec3 way, boolean quiet) {
        if (shooter != null) {
            GunStance.fired(shooter);
        }
        if (kind == ShellKind.ANTI_TANK_ROCKET) {
            launched(mc, muzzle, way);
            return;
        }
        // Magnified by a scope, they would hide everything for a moment
        if (shooter != mc.player || GunHands.atScope(1.0f) <= 0) {
            if (!quiet) {
                FLASHES.add(new Flash(shooter == null ? null : Muzzle.of(shooter), muzzle, 0.30f));
            }
            SmokePuffs.add(muzzle.add(way.scale(0.1)), way.scale(2.2).add(SmokePuffs.jitter(0.25)).add(0, 0.35, 0),
                    3.0f, 0.05f, 0.32f, 0.5f, SmokePuffs.Look.grey(WHITE, 0.10f), 0f, 0);
        }
        double away = ears(mc).distanceTo(muzzle);
        if (shooter != null && shooter.getMainHandItem().getItem() instanceof GunItem gun && gun.kind().soundsAsOne()) {
            Muzzle end = Muzzle.of(shooter);
            MachineGunSound.heard(shooter, () -> end.at(1.0f), away, quiet);
            return;
        }
        boolean big = shooter != null && shooter.getMainHandItem().getItem() instanceof GunItem gun && gun.kind() == GunKind.MARKSMAN_RIFLE;
        if (quiet) {
            if (away < QUIET) {
                play(big ? ModernWarfareSounds.MARKSMAN_RIFLE_SUPPRESSED : ModernWarfareSounds.RIFLE_SUPPRESSED, muzzle, 1, away);
            }
            return;
        }
        float near = (float) Mth.clamp(1.4 - away / (big ? 1.4 * FAR : FAR), 0.0, 1.0);
        if (near > 0.02f) {
            play(big ? ModernWarfareSounds.MARKSMAN_RIFLE_FIRE : ModernWarfareSounds.RIFLE_FIRE, muzzle, near, away);
        }
        if (near < 0.98f) {
            play(big ? ModernWarfareSounds.MARKSMAN_RIFLE_FAR : ModernWarfareSounds.RIFLE_FAR, muzzle, 1 - 0.8f * near, away);
        }
    }

    /** A launcher: a little in front, and a long cone of flame, smoke and dust behind. */
    private static void launched(Minecraft mc, Vec3 muzzle, Vec3 way) {
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }
        Vec3 tail = muzzle.subtract(way.scale(1.5));
        BlockHitResult wall = level.clip(new ClipContext(tail, tail.subtract(way.scale(BackBlast.REACH)), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, CollisionContext.empty()));
        double room = wall.getType() == HitResult.Type.MISS ? BackBlast.REACH : wall.getLocation().distanceTo(tail);
        FLASHES.add(new Flash(null, tail.subtract(way.scale(Math.min(0.8, room / 2))), 2.2f));
        for (int i = 0; i < 4; i++) {
            SmokePuffs.add(muzzle.add(way.scale(0.4)), way.scale(3 + 3 * SmokePuffs.RNG.nextDouble()).add(SmokePuffs.jitter(0.8)), 3.0f, 0.12f, 0.7f,
                    0.6f + SmokePuffs.RNG.nextFloat() * 0.4f, SmokePuffs.Look.grey(0.85f, 0.22f), 0f, 0);
        }
        // Slowed by the air, a puff gets about a third of its speed far
        for (int i = 0; i < 34; i++) {
            double far = SmokePuffs.RNG.nextDouble();
            Vec3 back = way.scale(-(3 + 25 * far)).add(SmokePuffs.jitter(1.2 + 3.2 * far)).add(0, 0.4, 0);
            SmokePuffs.add(tail.subtract(way.scale(Math.min(room * 0.8, 0.2 + 2.5 * far))), back.scale(Math.min(1, 0.15 + room / BackBlast.REACH)), 3.0f, 0.30f,
                    1.3f + 1.2f * (float) far, 1.2f + SmokePuffs.RNG.nextFloat() * 1.6f, SmokePuffs.Look.grey(0.80f, 0.34f).hot(0.5f * (1 - (float) far)), 0f, 0);
        }
        dustBehind(level, tail, way, room);
        double away = ears(mc).distanceTo(muzzle);
        if (away < SHAKES) {
            ClientTraumaState.addGroundRumble((float) (0.35 * (1 - away / SHAKES)), 0.5f);
        }
        float near = (float) Mth.clamp(1.4 - away / (1.4 * FAR), 0.0, 1.0);
        if (near > 0.02f) {
            play(ModernWarfareSounds.ANTI_TANK_LAUNCHER_FIRE, muzzle, near, away);
        }
        if (near < 0.98f) {
            play(ModernWarfareSounds.ANTI_TANK_LAUNCHER_FAR, muzzle, 1 - 0.8f * near, away);
        }
    }

    /** A soft-launch missile: a smaller puff of smoke behind and in front, and its own launch sound. */
    private static void launchedSoftly(Minecraft mc, Vec3 muzzle, Vec3 way) {
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }
        Vec3 tail = muzzle.subtract(way.scale(1.5));
        BlockHitResult wall = level.clip(new ClipContext(tail, tail.subtract(way.scale(BackBlast.REACH / 2)), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, CollisionContext.empty()));
        double room = wall.getType() == HitResult.Type.MISS ? BackBlast.REACH / 2 : wall.getLocation().distanceTo(tail);
        FLASHES.add(new Flash(null, tail.subtract(way.scale(Math.min(0.6, room / 2))), 1.0f));
        for (int i = 0; i < 3; i++) {
            SmokePuffs.add(muzzle.add(way.scale(0.4)), way.scale(2 + 2 * SmokePuffs.RNG.nextDouble()).add(SmokePuffs.jitter(0.5)), 3.0f, 0.10f, 0.5f,
                    0.5f + SmokePuffs.RNG.nextFloat() * 0.3f, SmokePuffs.Look.grey(0.85f, 0.18f), 0f, 0);
        }
        for (int i = 0; i < 12; i++) {
            double far = SmokePuffs.RNG.nextDouble();
            Vec3 back = way.scale(-(2 + 10 * far)).add(SmokePuffs.jitter(0.8 + 1.6 * far)).add(0, 0.3, 0);
            SmokePuffs.add(tail.subtract(way.scale(Math.min(room * 0.8, 0.2 + 1.2 * far))), back.scale(Math.min(1, 0.2 + room / (BackBlast.REACH / 2))), 3.0f, 0.22f,
                    0.8f + 0.7f * (float) far, 0.9f + SmokePuffs.RNG.nextFloat() * 1.0f, SmokePuffs.Look.grey(0.82f, 0.26f).hot(0.25f * (1 - (float) far)), 0f, 0);
        }
        double away = ears(mc).distanceTo(muzzle);
        if (away < SHAKES) {
            ClientTraumaState.addGroundRumble((float) (0.18 * (1 - away / SHAKES)), 0.35f);
        }
        float near = (float) Mth.clamp(1.4 - away / (1.4 * FAR), 0.0, 1.0);
        if (near > 0.02f) {
            play(ModernWarfareSounds.JAVELIN_FIRE, muzzle, near, away);
        }
        if (near < 0.98f) {
            play(ModernWarfareSounds.JAVELIN_FAR, muzzle, 1 - 0.8f * near, away);
        }
    }

    /** A round has left a mortar: a short tongue of fire, a ring of smoke that rises, and a hollow thump. */
    public static void mortar(Vec3 muzzle, Vec3 way) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        FLASHES.add(new Flash(null, muzzle.add(way.scale(0.25)), 0.75f));
        for (int i = 0; i < 9; i++) {
            double far = SmokePuffs.RNG.nextDouble();
            SmokePuffs.add(muzzle.add(way.scale(0.2 + 0.7 * far)), way.scale(1.5 + 5 * far).add(SmokePuffs.jitter(0.5)).add(0, 0.4, 0), 3.0f, 0.10f,
                    0.5f + 0.4f * (float) far, 0.7f + SmokePuffs.RNG.nextFloat() * 0.8f, SmokePuffs.Look.grey(0.85f, 0.26f).hot(0.2f * (1 - (float) far)), 0f, 0);
        }
        double away = ears(mc).distanceTo(muzzle);
        if (away < SHAKES / 2) {
            ClientTraumaState.addGroundRumble((float) (0.22 * (1 - 2 * away / SHAKES)), 0.35f);
        }
        float near = (float) Mth.clamp(1.4 - away / (1.4 * FAR), 0.0, 1.0);
        if (near > 0.02f) {
            play(ModernWarfareSounds.MORTAR_FIRE, muzzle, near, away);
        }
        if (near < 0.98f) {
            play(ModernWarfareSounds.MORTAR_FAR, muzzle, 1 - 0.8f * near, away);
        }
    }

    /** What the back blast lifts off the ground, in the colour of the ground. */
    private static void dustBehind(ClientLevel level, Vec3 tail, Vec3 way, double room) {
        for (double far = 1; far < Math.min(room, 6); far += 0.6) {
            Vec3 at = tail.subtract(way.scale(far));
            BlockPos under = BlockPos.containing(at);
            for (int down = 0; down < 3; down++) {
                BlockState ground = level.getBlockState(under.below(down));
                if (ground.isAir() || !ground.isSolid()) {
                    continue;
                }
                int colour = ground.getMapColor(level, under.below(down)).col;
                SmokePuffs.Look dust = new SmokePuffs.Look(0.62f + 0.12f * (colour >> 16 & 0xFF) / 255f, 0.56f + 0.12f * (colour >> 8 & 0xFF) / 255f,
                        0.47f + 0.12f * (colour & 0xFF) / 255f, 0.36f / (1 + 0.4f * down), 0f);
                Vec3 out = way.scale(-6).add(SmokePuffs.jitter(2.5));
                SmokePuffs.add(new Vec3(at.x, under.getY() - down + 1.15, at.z), new Vec3(out.x, 0.6 + SmokePuffs.RNG.nextDouble(), out.z), 2.6f, 0.35f, 1.6f,
                        1.6f + SmokePuffs.RNG.nextFloat() * 1.4f, dust, 0f, 0);
                break;
            }
        }
    }

    private static void fromDoor(ShellPayloads.Shot shot, VehicleArms arms, double away, Vec3 way) {
        int door = arms.doorFired(Conv.core(shot.muzzle()));
        if (door < 0) {
            return;
        }
        if (shot.id() % GLOWING == 0) {
            TRACERS.put(shot.id(), new Tracer(shot.muzzle(), shot.velocity(), shot.kind(), LONGEST));
        }
        FLASHES.add(new Flash(Muzzle.of(arms, door), shot.muzzle(), 0.34f));
        if (shot.id() % 3 == 0) {
            SmokePuffs.add(shot.muzzle(), way.scale(2.5).add(SmokePuffs.jitter(0.3)).add(0, 0.4, 0), 3.0f, 0.08f, 0.4f, 0.6f, SmokePuffs.Look.grey(WHITE, 0.12f), 0f, 0);
        }
        MachineGunSound.heardAtDoor(arms, door, away);
    }

    /** The gun under the nose, or something that leaves a pod or a rail. */
    private static void fromAircraft(Minecraft mc, ShellPayloads.Shot shot, VehicleArms arms) {
        boolean inside = mc.player != null && mc.player.getVehicle() == arms.vehicle() && mc.options.getCameraType().isFirstPerson();
        double away = ears(mc).distanceTo(shot.muzzle());
        Vec3 way = shot.velocity().normalize();
        if (shot.kind() == ShellKind.HUNTER || shot.kind() == ShellKind.HARM) {
            boolean big = shot.kind() == ShellKind.HARM;
            FLASHES.add(new Flash(null, shot.muzzle().subtract(way.scale(big ? 1.7 : 0.8)), big ? 2.6f : 1.8f));
            play(inside ? ModernWarfareSounds.TOW_LAUNCH_INSIDE : ModernWarfareSounds.TOW_LAUNCH, shot.muzzle(), 1.0f, big ? 0.75f : 0.9f, inside ? 0 : away);
            return;
        }
        if (shot.kind() == ShellKind.SEEKER) { // LaunchEffects sees its motor light, and does the rest
            if (inside) {
                play(ModernWarfareSounds.TOW_LAUNCH_INSIDE, shot.muzzle(), 1.0f, 1.1f, 0);
            }
            return;
        }
        if (shot.kind().isDropped()) { // only the hooks that let go of it
            if (inside) {
                play(SoundEvents.PISTON_EXTEND, shot.muzzle(), 0.7f, 0.55f, 0);
            }
            return;
        }
        if (shot.kind() == ShellKind.BULLET) {
            fromDoor(shot, arms, away, way);
            return;
        }
        TRACERS.put(shot.id(), new Tracer(shot.muzzle(), shot.velocity(), shot.kind(), LONGEST));
        if (shot.kind() == ShellKind.FIGHTER_GUN) {
            FLASHES.add(new Flash(Muzzle.of(arms), shot.muzzle(), 0.9f));
            if (shot.id() % 3 == 0) { // the wind tears it away at once
                SmokePuffs.add(shot.muzzle(), way.scale(12).add(SmokePuffs.jitter(0.6)), 3.0f, 0.16f, 0.8f, 0.5f, SmokePuffs.Look.grey(WHITE, 0.14f), 0f, 0);
            }
            MachineGunSound.heard(arms, away);
            return;
        }
        if (shot.kind() == ShellKind.ROCKET) {
            Vec3 back = shot.muzzle().subtract(way.scale(1.7));
            FLASHES.add(new Flash(null, back, 1.2f));
            for (int i = 0; i < 5; i++) {
                SmokePuffs.add(back, way.scale(-3 - 7 * SmokePuffs.RNG.nextDouble()).add(SmokePuffs.jitter(0.7)), 3.0f, 0.15f, 0.9f,
                        0.9f + SmokePuffs.RNG.nextFloat() * 0.8f, SmokePuffs.Look.grey(0.88f, 0.30f).hot(0.6f), 0f, 0);
            }
            play(inside ? ModernWarfareSounds.TOW_LAUNCH_INSIDE : ModernWarfareSounds.TOW_LAUNCH, shot.muzzle(), 0.6f, 1.5f, inside ? 0 : away);
            return;
        }
        arms.kick();
        FLASHES.add(new Flash(Muzzle.of(arms), shot.muzzle(), 0.8f));
        SmokePuffs.add(shot.muzzle().add(way.scale(0.3)), way.scale(3).add(SmokePuffs.jitter(0.5)).add(0, 0.4, 0), 3.0f, 0.14f, 0.6f,
                0.6f + SmokePuffs.RNG.nextFloat() * 0.4f, SmokePuffs.Look.grey(WHITE, 0.16f), 0f, 0);
        if (inside) {
            play(ModernWarfareSounds.CANNON_INSIDE, shot.muzzle(), 0.7f, 0.92f, 0);
            return;
        }
        float near = (float) Mth.clamp(1.4 - away / FAR, 0.0, 1.0);
        if (near > 0.02f) {
            play(ModernWarfareSounds.CANNON_FIRE, shot.muzzle(), 0.85f * near, 0.92f, away);
        }
        if (near < 0.98f) {
            play(ModernWarfareSounds.CANNON_FAR, shot.muzzle(), 0.85f * (1 - 0.8f * near), 0.92f, away);
        }
    }

    /** The cloud in front of a tank's gun, thrown ahead and out to both sides, and the dust its breath lifts off the ground. */
    private static void muzzleBlast(ClientLevel level, Vec3 muzzle, Vec3 way) {
        Vec3 right = way.cross(new Vec3(0, 1, 0)).normalize();
        for (int i = 0; i < 16; i++) {
            double ahead = SmokePuffs.RNG.nextDouble();
            double aside = SmokePuffs.RNG.nextGaussian() * 2.4;
            SmokePuffs.add(muzzle.add(way.scale(0.4 + 2.2 * ahead)), way.scale(4 + 13 * ahead).add(right.scale(aside)).add(SmokePuffs.jitter(1.2)).add(0, 0.5, 0),
                    3.2f, 0.45f, 2.3f, 1.5f + SmokePuffs.RNG.nextFloat() * 1.6f, SmokePuffs.Look.grey(0.80f, 0.34f).hot(0.35f), 0f, 0);
        }
        BlockPos under = BlockPos.containing(muzzle);
        for (int down = 0; down < 5; down++) {
            BlockState ground = level.getBlockState(under.below(down));
            if (!ground.isAir() && ground.isSolid()) {
                int colour = ground.getMapColor(level, under.below(down)).col;
                SmokePuffs.Look dust = new SmokePuffs.Look(0.62f + 0.12f * (colour >> 16 & 0xFF) / 255f, 0.56f + 0.12f * (colour >> 8 & 0xFF) / 255f,
                        0.47f + 0.12f * (colour & 0xFF) / 255f, 0.42f / (1 + 0.35f * down), 0f);
                Vec3 at = new Vec3(muzzle.x, under.getY() - down + 1.2, muzzle.z);
                for (int i = 0; i < 26; i++) {
                    double turn = SmokePuffs.RNG.nextDouble() * Math.PI * 2;
                    Vec3 out = new Vec3(Math.cos(turn), 0, Math.sin(turn)).scale(3 + 6 * SmokePuffs.RNG.nextDouble()).add(way.scale(3));
                    SmokePuffs.add(at.add(out.scale(0.12)), out.add(0, 0.8 + SmokePuffs.RNG.nextDouble(), 0), 2.6f, 0.4f, 1.9f,
                            1.6f + SmokePuffs.RNG.nextFloat() * 1.8f, dust, 0f, 0);
                }
                return;
            }
        }
    }

    private static void brakeBlast(Vec3 muzzle, Vec3 way) {
        Vec3 right = way.cross(new Vec3(0, 1, 0)).normalize();
        for (int i = 0; i < 18; i++) {
            Vec3 aside = right.scale((i % 2 == 0 ? 1 : -1) * (6 + 9 * SmokePuffs.RNG.nextDouble()));
            SmokePuffs.add(muzzle.subtract(way.scale(0.9 * SmokePuffs.RNG.nextDouble())), aside.subtract(way.scale(3)).add(SmokePuffs.jitter(1.2)),
                    3.4f, 0.4f, 2.4f, 1.6f + SmokePuffs.RNG.nextFloat() * 1.6f, SmokePuffs.Look.grey(0.78f, 0.32f).hot(0.3f), 0f, 0);
        }
    }

    private static void burst(ShellPayloads.Burst burst) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }
        Tracer tracer = TRACERS.get(burst.id());
        if (tracer != null && burst.stopped()) {
            tracer.end = tracer.flown + burst.at().subtract(tracer.at).dot(tracer.velocity.normalize());
        }
        if (burst.kind().blasts() && !burst.kind().isMissile()) {
            return; // its explosion has its own sights and sounds
        }
        double away = ears(mc).distanceTo(burst.at());
        BlockState block = Block.stateById(burst.block());
        boolean steel = block.isAir() && !burst.flesh();
        Vec3 out = burst.out();
        if (burst.kind().bursts()) {
            FLASHES.add(new Flash(null, burst.at().add(out.scale(0.1)), 1.5f));
            play(ModernWarfareSounds.SHELL_BURST, burst.at(), 1.0f, away);
        } else if (burst.kind().isBullet()) {
            if (steel) {
                FLASHES.add(new Flash(null, burst.at().add(out.scale(0.05)), 0.3f));
            }
            play(steel ? ModernWarfareSounds.SHELL_CLANG : ModernWarfareSounds.SHELL_THUD, burst.at(), 0.35f, 1.7f, away);
        } else {
            FLASHES.add(new Flash(null, burst.at().add(out.scale(0.05)), steel ? 1.1f : 0.45f));
            if (burst.kind() == ShellKind.SABOT && steel) {
                FLASHES.add(new Flash(null, burst.at().add(out.scale(0.3)), 2.4f));
            }
            play(steel ? ModernWarfareSounds.SHELL_CLANG : ModernWarfareSounds.SHELL_THUD, burst.at(), 1.0f, away);
        }
        if (burst.kind() == ShellKind.MISSILE) {
            TowEffects.brokeUp(burst.at(), out);
        } else if (steel && !burst.kind().bursts()) {
            onSteel(burst, tracer);
        }
        if (!block.isAir()) {
            dust(level, block, burst);
        } else if (steel) {
            for (int i = 0; i < (burst.kind().isBullet() ? 2 : 6); i++) {
                Vec3 way = out.add(SmokePuffs.jitter(0.5)).scale(0.35);
                level.addParticle(ParticleTypes.ELECTRIC_SPARK, true, true, burst.at().x, burst.at().y, burst.at().z, way.x, way.y, way.z);
            }
        }
        if (burst.kind().bursts()) {
            for (int i = 0; i < 4; i++) {
                SmokePuffs.add(burst.at().add(out.scale(0.2)).add(SmokePuffs.jitter(0.15)),
                        out.scale(1.6).add(SmokePuffs.jitter(1.3)).add(0, 0.6, 0), 2.2f, 0.18f, 0.95f,
                        1.1f + SmokePuffs.RNG.nextFloat() * 0.9f, SmokePuffs.Look.grey(0.28f, 0.42f).hot(0.5f), 0f, 0);
            }
        }
    }

    /** One that gets through leaves a dark puff at the hole. One that comes in flat and does not is flung off again. */
    private static void onSteel(ShellPayloads.Burst burst, @Nullable Tracer tracer) {
        if (burst.through()) {
            for (int i = 0; i < (burst.kind().isBullet() ? 1 : 4); i++) {
                SmokePuffs.add(burst.at().add(burst.out().scale(0.1)), burst.out().scale(1.4).add(SmokePuffs.jitter(0.5)).add(0, 0.5, 0),
                        2.4f, 0.12f, 0.7f, 1.0f + SmokePuffs.RNG.nextFloat() * 0.6f, SmokePuffs.Look.grey(0.16f, 0.5f).hot(0.7f), 0f, 0);
            }
        } else if (tracer != null) {
            Vec3 way = tracer.velocity.normalize();
            double into = way.dot(burst.out());
            if (into < 0 && into > -GLANCING) {
                Vec3 off = way.subtract(burst.out().scale(1.7 * into)).add(SmokePuffs.jitter(0.12)).normalize();
                TRACERS.put(--flungOff, new Tracer(burst.at(), off.scale(tracer.velocity.length() * 0.3), tracer.kind, FLUNG));
            }
        }
    }

    /** The colour of whatever was struck, thrown out of the hole. */
    private static void dust(ClientLevel level, BlockState block, ShellPayloads.Burst burst) {
        int colour = block.getMapColor(level, BlockPos.containing(burst.at())).col;
        float red = 0.35f + 0.65f * ((colour >> 16) & 0xFF) / 255f;
        float green = 0.35f + 0.65f * ((colour >> 8) & 0xFF) / 255f;
        float blue = 0.35f + 0.65f * (colour & 0xFF) / 255f;
        int puffs = burst.kind().bursts() ? 5 : burst.kind().isBullet() ? 1 : 3;
        for (int i = 0; i < puffs; i++) {
            SmokePuffs.add(burst.at().add(burst.out().scale(0.15)),
                    burst.out().scale(2.6 + SmokePuffs.RNG.nextDouble() * 2).add(SmokePuffs.jitter(0.9)).add(0, 0.5, 0),
                    2.6f, 0.14f, 0.9f, 1.3f + SmokePuffs.RNG.nextFloat(), new SmokePuffs.Look(red, green, blue, 0.40f, 0f), 0f, 0);
        }
        BlockParticleOption chips = new BlockParticleOption(ParticleTypes.BLOCK, block);
        for (int i = 0; i < 3 * puffs; i++) {
            Vec3 way = burst.out().scale(0.25).add(SmokePuffs.jitter(0.12)).add(0, 0.1, 0);
            Vec3 from = burst.at().add(burst.out().scale(0.1));
            level.addParticle(chips, true, true, from.x, from.y, from.z, way.x, way.y, way.z);
        }
    }

    // --- Sound ---------------------------------------------------------------------------------

    private static Vec3 ears(Minecraft mc) {
        return mc.getSoundManager().getListenerTransform().position();
    }

    /** It reaches you as late as it would in life. */
    static void play(SoundEvent sound, Vec3 at, float volume, double away) {
        play(sound, at, volume, 1, away);
    }

    private static void play(SoundEvent sound, Vec3 at, float volume, float pitch, double away) {
        SoundInstance instance = new SimpleSoundInstance(sound, SoundSource.NEUTRAL, volume,
                pitch * (0.97f + SmokePuffs.RNG.nextFloat() * 0.06f), SoundInstance.createUnseededRandom(), at.x, at.y, at.z);
        int late = (int) Math.round(away / SPEED_OF_SOUND * 20);
        if (late == 0) {
            Minecraft.getInstance().getSoundManager().play(instance);
        } else {
            Minecraft.getInstance().getSoundManager().playDelayed(instance, late);
        }
    }

    // --- Drawing -------------------------------------------------------------------------------

    static void submit(LevelRenderContext ctx) {
        Minecraft mc = Minecraft.getInstance();
        long now = System.nanoTime();
        double dt = lastFrameNanos == 0L || mc.isPaused() ? 0 : Math.min(0.1, Math.max(0, (now - lastFrameNanos) * 1.0E-9));
        lastFrameNanos = now;
        move(dt);
        if (TRACERS.isEmpty() && FLASHES.isEmpty()) {
            return;
        }
        Vec3 camera = mc.gameRenderer.mainCamera().position();
        float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        PoseStack poseStack = new PoseStack();
        List<Tracer> tracers = List.copyOf(TRACERS.values());
        ctx.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.lightning(), (entry, vc) -> {
            for (Tracer t : tracers) {
                Vec3 way = t.velocity.normalize();
                boolean rocket = t.kind == ShellKind.ROCKET || t.kind == ShellKind.ANTI_TANK_ROCKET;
                double back = Math.min(rocket ? ROCKET_FLAME : STREAK, t.flown);
                Vec3 head = t.at.subtract(camera);
                Vec3 tail = head.subtract(way.scale(back));
                // Far off it would be thinner than a dot on the screen
                float wide = (float) Math.max(0.05, head.length() * 0.0011 / com.conasg.modernwarfare.mc.client.vehicle.GunnerSight.magnification())
                        * (t.kind.isBullet() ? 0.5f : t.kind.recoil() > 0 ? 1.7f : rocket ? 1.5f : 1);
                float green = t.kind.bursts() || rocket ? 0.40f : 0.18f;
                CiwsTracerRenderer.drawStreak(vc, entry.pose(), (float) tail.x, (float) tail.y, (float) tail.z,
                        (float) head.x, (float) head.y, (float) head.z, wide * 1.9f, 1.0f, green, 0.06f, 0.5f);
                CiwsTracerRenderer.drawStreak(vc, entry.pose(), (float) tail.x, (float) tail.y, (float) tail.z,
                        (float) head.x, (float) head.y, (float) head.z, wide * 0.8f, 1.0f, 0.88f, 0.62f, 0.95f);
            }
        });
        for (Flash flash : FLASHES) {
            float left = (float) (1 - flash.age / flash.life());
            Muzzle gun = flash.gun;
            boolean muzzle = gun != null;
            Vec3 at = gun != null ? Conv.mc(gun.at(partialTick)) : flash.at;
            Vec3 way = gun != null ? Conv.mc(gun.way(partialTick)) : new Vec3(0, 1, 0);
            poseStack.pushPose();
            poseStack.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
            ctx.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.lightning(), (entry, vc) -> {
                if (muzzle) {
                    CiwsTracerRenderer.drawMuzzleFlash(vc, entry.pose(), (float) way.x, (float) way.y, (float) way.z,
                            1.35f * flash.size * (0.5f + 0.5f * left), (flash.seed & 1023) / 163f);
                } else {
                    if (flash.size > 0.4f) {
                        CiwsTracerRenderer.drawAirburstStar(vc, entry.pose(), 0, 0, 0, flash.seed, left);
                    }
                }
            });
            poseStack.popPose();
        }
        List<Flash> flashes = List.copyOf(FLASHES);
        BallisticReentryRenderer.ensureTexturesRegistered();
        ctx.submitNodeCollector().submitCustomGeometry(new PoseStack(),
                RenderTypes.entityTranslucentEmissive(BallisticReentryRenderer.REENTRY_GLOW_TEX), (entry, vc) -> {
                    for (Flash flash : flashes) {
                        float left = (float) (1 - flash.age / flash.life());
                        BallisticReentryRenderer.drawSoftHalo(vc, entry, entry.pose(), camera, flash.at,
                                flash.size * (flash.gun != null ? 1.25f : 0.9f), 1.0f, 0.72f, 0.34f, 0.85f * left);
                    }
                });
    }

    private static void move(double dt) {
        for (Iterator<Tracer> it = TRACERS.values().iterator(); it.hasNext();) {
            Tracer t = it.next();
            if (t.flown >= t.end || t.age > t.longest) {
                it.remove();
                continue;
            }
            double speed = t.velocity.length();
            double step = Math.min(speed * dt, t.end - t.flown);
            boolean light = t.kind == ShellKind.ANTI_TANK_ROCKET;
            if (t.kind == ShellKind.ROCKET || light) {
                for (double along = TRAIL * SmokePuffs.RNG.nextDouble(); along < step; along += light ? 1.2 * TRAIL : TRAIL) {
                    SmokePuffs.add(t.at.add(t.velocity.scale(along / speed)), SmokePuffs.jitter(0.5), 2.4f, light ? 0.12f : 0.14f, light ? 0.55f : 0.7f,
                            (light ? 1.0f : 1.2f) + SmokePuffs.RNG.nextFloat(), SmokePuffs.Look.grey(0.88f, light ? 0.22f : 0.26f), 0f, 0);
                }
            }
            t.at = t.at.add(t.velocity.scale(step / speed));
            t.flown += step;
            t.age += dt;
            t.velocity = t.velocity.add(0, -ShellKind.GRAVITY * dt, 0);
        }
        FLASHES.removeIf(flash -> {
            flash.age += flash.shown ? dt : 0;
            flash.shown = true;
            return flash.age >= flash.life();
        });
    }
}
