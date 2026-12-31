package com.conasg.modernwarfare.mc.effects;

import com.conasg.overpressure.mc.world.LoadedLand;
import com.conasg.modernwarfare.mc.DelayedEffects;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Shared blast acoustics (shockwave-delayed per observer) and line-of-sight-aware window damage. */
public final class BlastEffects {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final double WINDOW_EDGE_JITTER = 0.25;

    private BlastEffects() {
    }

    public static void blastBoom(ServerLevel level, double x, double y, double z, double power) {
        blastBoom(level, x, y, z, power, 0.0);
    }

    public static void blastBoom(ServerLevel level, double x, double y, double z,
                                 double power, double fireballRadiusBlocks) {
        float volume = Math.min(ModernWarfareSounds.IMPACT_VOLUME_MAX,
                ModernWarfareSounds.IMPACT_VOLUME_BASE + (float) power * ModernWarfareSounds.IMPACT_VOLUME_PER_POWER);
        float pitch = Math.max(0.5f,
                ModernWarfareSounds.IMPACT_PITCH_BASE - (float) power * ModernWarfareSounds.IMPACT_PITCH_PER_POWER);
        impactSound(level, x, y, z, ModernWarfareSounds.IMPACT, volume, pitch, fireballRadiusBlocks);
    }

    /** Play an impact sound at a point, delayed per player at ambient speed of sound (343 blocks/s). */
    public static void impactSound(ServerLevel level, double x, double y, double z,
                                   SoundEvent sound, float volume, float pitch) {
        impactSound(level, x, y, z, sound, volume, pitch, 0.0);
    }

    /**
     * Play an impact sound at {@code (x, y, z)}, delayed per player using the exact shockwave travel
     * time ({@link BlastPhysics#shockwaveArrivalTicks(double, double)}) so the sound hits each player
     * the exact tick the Overpressure shockwave reaches them.
     */
    public static void impactSound(ServerLevel level, double x, double y, double z,
                                   SoundEvent sound, float volume, float pitch, double fireballRadiusBlocks) {
        double maxRange = Math.max(16.0, volume * 16.0);
        Holder<SoundEvent> holder = BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound);
        long seed = level.getRandom().nextLong();
        for (ServerPlayer player : level.players()) {
            if (player.connection == null) {
                continue;
            }
            double dx = player.getX() - x;
            double dy = player.getEyeY() - y;
            double dz = player.getZ() - z;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist > maxRange) {
                continue;
            }
            int arrivalTicks = BlastPhysics.shockwaveArrivalTicks(fireballRadiusBlocks, dist);
            float distFrac = (float) Math.min(1.0, dist / maxRange);
            float distantPitch = Math.max(0.35f, pitch * (1.0f - 0.28f * distFrac));
            if (arrivalTicks <= 0) {
                player.connection.send(new ClientboundSoundPacket(
                        holder, SoundSource.BLOCKS, x, y, z, volume, distantPitch, seed));
            } else {
                // DelayedEffects fires at END_SERVER_TICK after (ticksLeft + 1) ticks; delay - 1 lands on exact tick T.
                DelayedEffects.schedule(arrivalTicks - 1, () -> {
                    if (!player.isRemoved() && player.level() == level && player.connection != null) {
                        player.connection.send(new ClientboundSoundPacket(
                                holder, SoundSource.BLOCKS, x, y, z, volume, distantPitch, seed));
                    }
                });
            }
        }
    }

    public static void shatterWindows(ServerLevel level, Vec3 blast, double radius) {
        RandomSource random = level.getRandom();
        int r = Mth.ceil(radius);
        BlockPos centre = BlockPos.containing(blast);
        int minY = Math.max(level.getMinY(), centre.getY() - r);
        int maxY = Math.min(level.getMaxY() + 1 - 1, centre.getY() + r);
        Map<Integer, List<BlockPos>> rings = new HashMap<>();
        int seen = 0;
        int shattered = 0;
        for (BlockPos pos : BlockPos.betweenClosed(
                centre.getX() - r, minY, centre.getZ() - r,
                centre.getX() + r, maxY, centre.getZ() + r)) {
            double distance = Math.sqrt(pos.distToCenterSqr(blast.x, blast.y, blast.z));
            if (distance > radius * (1 - WINDOW_EDGE_JITTER * random.nextDouble())
                    || !LoadedLand.has(level, pos.getX() >> 4, pos.getZ() >> 4)) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (!isGlass(state)) {
                continue;
            }
            seen++;
            if (!blastCanSee(level, blast, pos)) {
                continue;
            }
            int delay = Math.max(0, BlastPhysics.acousticArrivalTicks(distance) - 1);
            rings.computeIfAbsent(delay, ignored -> new ArrayList<>())
                    .add(pos.immutable());
            shattered++;
        }
        LOGGER.debug("Window sweep at {}: radius {}, {} glass in range, {} with line of sight",
                centre.toShortString(), String.format("%.1f", radius), seen, shattered);
        rings.forEach((delay, panes) -> DelayedEffects.schedule(delay, () -> {
            for (BlockPos pane : panes) {
                if (isGlass(level.getBlockState(pane))) {
                    level.destroyBlock(pane, false);
                }
            }
        }));
    }

    private static boolean blastCanSee(ServerLevel level, Vec3 blast, BlockPos pane) {
        Vec3 centre = Vec3.atCenterOf(pane);
        Vec3 towardBlast = blast.subtract(centre).normalize();
        Vec3[] probes = {
                centre.add(towardBlast.scale(0.45)),
                centre,
                centre.add(0, 0.35, 0),
                centre.add(0, -0.35, 0),
        };
        for (Vec3 probe : probes) {
            if (rayReaches(level, blast, probe, pane)) {
                return true;
            }
        }
        return false;
    }

    private static boolean rayReaches(ServerLevel level, Vec3 from, Vec3 to, BlockPos pane) {
        Vec3 direction = to.subtract(from).normalize();
        Vec3 cursor = from;
        for (int hops = 0; hops < 16; hops++) {
            BlockHitResult hit = level.clip(new ClipContext(cursor, to,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (hit.getType() != HitResult.Type.BLOCK || hit.getBlockPos().equals(pane)) {
                return true;
            }
            if (!isGlass(level.getBlockState(hit.getBlockPos()))) {
                return false;
            }
            cursor = hit.getLocation().add(direction.scale(0.26));
        }
        return false;
    }

    private static boolean isGlass(BlockState state) {
        return state.is(ConventionalBlockTags.GLASS_BLOCKS) || state.is(ConventionalBlockTags.GLASS_PANES);
    }
}
