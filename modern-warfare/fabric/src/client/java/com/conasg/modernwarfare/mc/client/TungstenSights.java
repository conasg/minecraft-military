package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.core.warhead.PelletStorm;
import com.conasg.modernwarfare.mc.effects.TungstenPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** A tungsten warhead seen from nearby: the ground all round it jumps up in thousands of spurts, from the middle outwards. */
public final class TungstenSights {

    private static final int RAYS = 1500;
    /** Blocks that the ring of spurts grows in a tick. Really it is over in less than one. */
    private static final double GROWS = 16;

    private record Spurt(Vec3 at, BlockState struck, boolean hard) {
    }

    private static final class Storm {
        private final List<List<Spurt>> rings = new ArrayList<>();
        private int age;
    }

    private static final List<Storm> STORMS = new ArrayList<>();

    private TungstenSights() {
    }

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(TungstenPayload.TYPE, (one, context) -> context.client().execute(() -> begin(context.client(), one.at())));
        ClientTickEvents.END_CLIENT_TICK.register(TungstenSights::tick);
    }

    private static void begin(Minecraft mc, Vec3 from) {
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }
        Storm storm = new Storm();
        RandomSource random = level.getRandom();
        for (int i = 0; i < RAYS; i++) {
            double round = random.nextDouble() * 2 * Math.PI;
            double down = 0.03 + 0.97 * random.nextDouble();
            double flat = Math.sqrt(1 - down * down);
            BlockHitResult hit = level.clip(new ClipContext(from, from.add(new Vec3(Math.cos(round) * flat, -down, Math.sin(round) * flat).scale(PelletStorm.REACH)),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, CollisionContext.empty()));
            if (hit.getType() == HitResult.Type.MISS) {
                continue;
            }
            BlockState struck = level.getBlockState(hit.getBlockPos());
            int ring = (int) (hit.getLocation().distanceTo(from) / GROWS);
            while (storm.rings.size() <= ring) {
                storm.rings.add(new ArrayList<>());
            }
            Vec3 out = Vec3.atLowerCornerOf(hit.getDirection().getUnitVec3i());
            storm.rings.get(ring).add(new Spurt(hit.getLocation().add(out.scale(0.06)), struck, struck.requiresCorrectToolForDrops()));
        }
        STORMS.add(storm);
    }

    private static void tick(Minecraft mc) {
        ClientLevel level = mc.level;
        if (level == null) {
            STORMS.clear();
            return;
        }
        if (mc.isPaused()) {
            return;
        }
        for (Iterator<Storm> all = STORMS.iterator(); all.hasNext(); ) {
            Storm storm = all.next();
            if (storm.age < storm.rings.size()) {
                storm.rings.get(storm.age).forEach(spurt -> show(level, spurt));
            }
            if (++storm.age > storm.rings.size()) {
                all.remove();
            }
        }
    }

    private static void show(ClientLevel level, Spurt spurt) {
        RandomSource random = level.getRandom();
        Vec3 at = spurt.at;
        if (!spurt.struck.getFluidState().isEmpty()) {
            for (int i = 0; i < 3; i++) {
                level.addParticle(ParticleTypes.SPLASH, true, true, at.x, at.y + 0.1, at.z, 0, 0.4, 0);
            }
            return;
        }
        BlockParticleOption bits = new BlockParticleOption(ParticleTypes.BLOCK, spurt.struck);
        level.addParticle(bits, true, true, at.x, at.y + 0.05, at.z, (random.nextDouble() - 0.5) * 0.2, 0.15 + 0.2 * random.nextDouble(),
                (random.nextDouble() - 0.5) * 0.2);
        if (random.nextInt(5) < 3) { // a low brown sheet of dust, which the wind takes
            int colour = (spurt.struck.is(BlockTags.DIRT) || spurt.struck.is(Blocks.GRASS_BLOCK) ? Blocks.DIRT.defaultBlockState() : spurt.struck)
                    .getMapColor(level, BlockPos.containing(at)).col;
            SmokePuffs.add(at.add(0, 0.1, 0), new Vec3((random.nextDouble() - 0.5) * 0.8, 1.2 + 2.2 * random.nextDouble(), (random.nextDouble() - 0.5) * 0.8), 2.6f,
                    0.15f, 0.8f + 0.7f * random.nextFloat(), 1.8f + 1.8f * random.nextFloat(),
                    new SmokePuffs.Look(lighter(colour >> 16), lighter(colour >> 8), lighter(colour), 0.42f, 0), 0, 0);
        }
        level.addParticle(new BlockParticleOption(ParticleTypes.DUST_PILLAR, spurt.struck), true, true, at.x, at.y, at.z, 0, 0.25 + 0.3 * random.nextDouble(), 0);
        if (spurt.hard) {
            level.addParticle(ParticleTypes.CRIT, true, true, at.x, at.y + 0.05, at.z, (random.nextDouble() - 0.5) * 0.8, 0.5, (random.nextDouble() - 0.5) * 0.8);
        }
    }

    /** Dust is paler than what it comes from. */
    private static float lighter(int colour) {
        return 0.15f + 0.75f * (colour & 0xFF) / 255f;
    }
}
