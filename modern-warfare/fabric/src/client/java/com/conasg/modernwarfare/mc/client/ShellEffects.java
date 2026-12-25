package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.ShellPayloads;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernwarfare.mc.vehicle.VehicleTurret;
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
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** Autocannon and machine-gun fire as seen and heard: the flash, the glowing shells, and what they do where they land. */
final class ShellEffects {

    private static final double SPEED_OF_SOUND = 343.0;
    /** From here on the crack is gone and only the thump is left. */
    private static final double FAR = 110.0;
    private static final double FLASH_SECONDS = 0.055;
    private static final double BURST_SECONDS = 0.10;
    private static final double LONGEST = 2.0;
    private static final double STREAK = 7.0;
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

    /** A moment of light: at a muzzle if it has a gun, else where a shell struck. */
    private static final class Flash {
        @Nullable
        final VehicleTurret gun;
        final Vec3 at;
        final float size;
        final boolean beside;
        final long seed = SmokePuffs.RNG.nextLong();
        double age;

        Flash(@Nullable VehicleTurret gun, Vec3 at, float size, boolean beside) {
            this.gun = gun;
            this.at = at;
            this.size = size;
            this.beside = beside;
        }

        double life() {
            return gun != null ? FLASH_SECONDS : BURST_SECONDS;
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
        if (shot.kind() == ShellKind.MISSILE) {
            Entity rides = mc.player.getVehicle();
            TowEffects.launch(shot, rides != null && rides.getId() == shot.vehicle() && mc.options.getCameraType().isFirstPerson(),
                    ears(mc).distanceTo(shot.muzzle()));
            return;
        }
        boolean bullet = shot.kind() == ShellKind.BULLET;
        if (!bullet || shot.id() % GLOWING == 0) {
            TRACERS.put(shot.id(), new Tracer(shot.muzzle(), shot.velocity(), shot.kind(), LONGEST));
        }
        boolean inside = false;
        VehicleTurret gun = mc.level.getEntity(shot.vehicle()) instanceof VehicleEntity vehicle ? vehicle.turret() : null;
        if (gun != null && bullet) {
            gun.rattle();
            FLASHES.add(new Flash(gun, shot.muzzle(), 0.38f, true));
            if (shot.id() % 3 == 0) {
                SmokePuffs.add(shot.muzzle(), shot.velocity().normalize().scale(2.5).add(SmokePuffs.jitter(0.3)).add(0, 0.4, 0),
                        3.0f, 0.08f, 0.4f, 0.6f, SmokePuffs.Look.grey(WHITE, 0.12f), 0f, 0);
            }
            MachineGunSound.heard(gun, ears(mc).distanceTo(shot.muzzle()));
            return;
        }
        if (gun != null) {
            gun.kick();
            FLASHES.add(new Flash(gun, shot.muzzle(), 1.0f, false));
            inside = mc.player.getVehicle() == gun.vehicle() && mc.options.getCameraType().isFirstPerson();
            Vec3 way = shot.velocity().normalize();
            for (int i = 0; i < 2; i++) {
                SmokePuffs.add(shot.muzzle().add(way.scale(0.3 + i * 0.5)),
                        way.scale(5 - 2.5 * i).add(SmokePuffs.jitter(0.5)).add(0, 0.4, 0), 3.0f, 0.16f, 0.75f,
                        0.7f + SmokePuffs.RNG.nextFloat() * 0.5f, SmokePuffs.Look.grey(WHITE, 0.22f), 0f, 0);
            }
        }
        if (inside) {
            // Through the armour, and with the breech working beside your ear
            play(ModernWarfareSounds.CANNON_INSIDE, shot.muzzle(), 0.9f, 0);
            return;
        }
        double away = ears(mc).distanceTo(shot.muzzle());
        float near = (float) Mth.clamp(1.4 - away / FAR, 0.0, 1.0);
        if (near > 0.02f) {
            play(ModernWarfareSounds.CANNON_FIRE, shot.muzzle(), near, away);
        }
        if (near < 0.98f) {
            play(ModernWarfareSounds.CANNON_FAR, shot.muzzle(), 1 - 0.8f * near, away);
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
        double away = ears(mc).distanceTo(burst.at());
        BlockState block = Block.stateById(burst.block());
        boolean steel = block.isAir() && !burst.flesh();
        Vec3 out = burst.out();
        if (burst.kind().bursts()) {
            FLASHES.add(new Flash(null, burst.at().add(out.scale(0.1)), 1.5f, false));
            play(ModernWarfareSounds.SHELL_BURST, burst.at(), 1.0f, away);
        } else if (burst.kind() == ShellKind.BULLET) {
            if (steel) {
                FLASHES.add(new Flash(null, burst.at().add(out.scale(0.05)), 0.3f, false));
            }
            play(steel ? ModernWarfareSounds.SHELL_CLANG : ModernWarfareSounds.SHELL_THUD, burst.at(), 0.35f, 1.7f, away);
        } else {
            FLASHES.add(new Flash(null, burst.at().add(out.scale(0.05)), steel ? 1.1f : 0.45f, false));
            play(steel ? ModernWarfareSounds.SHELL_CLANG : ModernWarfareSounds.SHELL_THUD, burst.at(), 1.0f, away);
        }
        if (burst.kind() == ShellKind.MISSILE) {
            TowEffects.brokeUp(burst.at(), out);
        } else if (steel && burst.kind() != ShellKind.EXPLOSIVE) {
            onSteel(burst, tracer);
        }
        if (!block.isAir()) {
            dust(level, block, burst);
        } else if (steel) {
            for (int i = 0; i < (burst.kind() == ShellKind.BULLET ? 2 : 6); i++) {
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
            for (int i = 0; i < (burst.kind() == ShellKind.BULLET ? 1 : 4); i++) {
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
        int puffs = burst.kind().bursts() ? 5 : burst.kind() == ShellKind.BULLET ? 1 : 3;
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
                double back = Math.min(STREAK, t.flown);
                Vec3 head = t.at.subtract(camera);
                Vec3 tail = head.subtract(way.scale(back));
                // Far off it would be thinner than a dot on the screen
                float wide = (float) Math.max(0.05, head.length() * 0.0011 / com.conasg.modernwarfare.mc.client.vehicle.GunnerSight.magnification())
                        * (t.kind == ShellKind.BULLET ? 0.5f : 1);
                float green = t.kind == ShellKind.EXPLOSIVE ? 0.40f : 0.18f;
                CiwsTracerRenderer.drawStreak(vc, entry.pose(), (float) tail.x, (float) tail.y, (float) tail.z,
                        (float) head.x, (float) head.y, (float) head.z, wide * 1.9f, 1.0f, green, 0.06f, 0.5f);
                CiwsTracerRenderer.drawStreak(vc, entry.pose(), (float) tail.x, (float) tail.y, (float) tail.z,
                        (float) head.x, (float) head.y, (float) head.z, wide * 0.8f, 1.0f, 0.88f, 0.62f, 0.95f);
            }
        });
        for (Flash flash : FLASHES) {
            float left = (float) (1 - flash.age / flash.life());
            VehicleTurret gun = flash.gun;
            boolean muzzle = gun != null;
            Vec3 at = gun != null ? Conv.mc(flash.beside ? gun.port(partialTick) : gun.muzzle(partialTick)) : flash.at;
            Vec3 way = gun != null ? Conv.mc(gun.direction(partialTick)) : new Vec3(0, 1, 0);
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
            t.at = t.at.add(t.velocity.scale(step / speed));
            t.flown += step;
            t.age += dt;
            t.velocity = t.velocity.add(0, -ShellKind.GRAVITY * dt, 0);
        }
        FLASHES.removeIf(flash -> (flash.age += dt) >= flash.life());
    }
}
