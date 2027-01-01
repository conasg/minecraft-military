package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.core.flare.Flare;
import com.conasg.modernwarfare.core.sensing.FarTrail;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.flare.FlarePayload;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The flares in the sky: their parachutes, their smoke and the glow that shows from afar. What they light is {@link FlareLight}. */
public final class FlareSights {

    private static final double DRAWN_FROM = 400;
    private static final int COLOUR = 0xFFEBC4;
    /** On the ground it lies this high. */
    private static final double LIES = 0.4;
    /** How far the parachute swings out, for each block per second. */
    private static final float LEANS = 0.16f;

    /** @param since in ticks of the game */
    private record Burning(Flare flare, double since) {
    }

    /** One of them now. */
    record Shining(Vec3 at, double reach, double strength) {
    }

    private static final Map<Integer, Burning> ALL = new HashMap<>();
    private static final Map<Integer, Sizzle> HEARD = new HashMap<>();
    private static final RenderType PAINT = RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/flare.png"));
    @Nullable
    private static ObjEntityMesh mesh;
    @Nullable
    private static ClientLevel world;

    private FlareSights() {
    }

    static void register() {
        FlareLight.register();
        ClientPlayNetworking.registerGlobalReceiver(FlarePayload.TYPE, (one, context) -> context.client().execute(() -> {
            ClientLevel level = context.client().level;
            if (level != null) {
                enter(level);
                // The clocks of the two games are not quite in step, so the first news counts
                ALL.putIfAbsent(one.id(), new Burning(new Flare(one.kind(), Conv.core(one.from()), one.seed()), level.getGameTime() - one.age()));
            }
        }));
    }

    static void clear() {
        ALL.clear();
        HEARD.clear();
        world = null;
        FlareLight.forget();
    }

    private static void enter(ClientLevel level) {
        if (world != level) {
            clear();
            world = level;
        }
    }

    static boolean isAny() {
        return !ALL.isEmpty();
    }

    static void tick(Minecraft mc) {
        ClientLevel level = mc.level;
        if (level == null || ALL.isEmpty() || mc.isPaused()) {
            return;
        }
        enter(level);
        HEARD.values().removeIf(Sizzle::isStopped);
        ALL.values().removeIf(one -> level.getGameTime() - one.since > one.flare.kind().burns() * 20);
        if (ALL.isEmpty()) {
            FlareLight.forget();
            return;
        }
        Vec3 eye = mc.gameRenderer.mainCamera().position();
        FlareLight.tick(level, eye);
        for (Map.Entry<Integer, Burning> e : ALL.entrySet()) {
            if (!HEARD.containsKey(e.getKey())) {
                Sizzle sound = new Sizzle(level, e.getValue());
                HEARD.put(e.getKey(), sound);
                mc.getSoundManager().play(sound);
            }
        }
        for (Burning one : ALL.values()) {
            double seconds = (level.getGameTime() - one.since) / 20;
            Vec3 at = place(level, one.flare, seconds);
            if (at.closerThan(eye, FarSmoke.FADES_TO) && seconds > 0) {
                SmokePuffs.add(at.add(0, 0.3, 0).add(SmokePuffs.jitter(0.08)), new Vec3(0, 0.9, 0), 0.5f, 0.22f, 1.5f, 4.5f + SmokePuffs.RNG.nextFloat() * 2,
                        SmokePuffs.Look.grey(1.3f, 0.34f).hot(0.5f), 0, 0);
            }
        }
    }

    private static Vec3 place(ClientLevel level, Flare flare, double seconds) {
        Vec3 at = Conv.mc(flare.at(seconds));
        LevelChunk chunk = level.getChunkSource().getChunkNow(Mth.floor(at.x) >> 4, Mth.floor(at.z) >> 4);
        if (chunk == null) {
            return at;
        }
        double ground = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(at.x) & 15, Mth.floor(at.z) & 15) + 1 + LIES;
        return at.y < ground ? new Vec3(at.x, ground, at.z) : at;
    }

    static List<Shining> shining(float partialTick) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || level != world || ALL.isEmpty()) {
            return List.of();
        }
        List<Shining> found = new ArrayList<>();
        for (Burning one : ALL.values()) {
            double seconds = (level.getGameTime() + partialTick - one.since) / 20;
            double strength = one.flare.strength(seconds);
            if (strength > 0) {
                found.add(new Shining(place(level, one.flare, seconds), one.flare.kind().reach(), strength));
            }
        }
        return found;
    }

    /** As seen from far away: the point of light, and a thread of smoke above it. */
    static void fromAfar(FarSmoke smoke, ClientLevel level, Vec3 eye, double now, float partialTick) {
        if (level != world) {
            return;
        }
        for (Shining one : shining(partialTick)) {
            smoke.lamp(one.at, COLOUR, 1.5, one.strength);
            smoke.lamp(one.at, COLOUR, 5, 0.35 * one.strength);
        }
        for (Map.Entry<Integer, Burning> e : ALL.entrySet()) {
            double seconds = (level.getGameTime() + partialTick - e.getValue().since) / 20;
            smoke.trail(-1 - e.getKey(), FarTrail.Kind.ROCKET, place(level, e.getValue().flare, seconds), 0.6, 0.5 * e.getValue().flare.strength(seconds), eye, now);
        }
    }

    static void submit(LevelRenderContext ctx) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || level != world || ALL.isEmpty()) {
            return;
        }
        ObjEntityMesh whole = mesh;
        if (whole == null) {
            whole = mesh = ObjEntityMesh.load(mc.getResourceManager(), ModernWarfare.id("models/entity/flare.obj"));
        }
        Vec3 camera = mc.gameRenderer.mainCamera().position();
        float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        for (Burning one : ALL.values()) {
            double seconds = (level.getGameTime() + partialTick - one.since) / 20;
            Vec3 at = place(level, one.flare, seconds);
            boolean down = at.y > Conv.mc(one.flare.at(seconds)).y;
            if (seconds <= 0 || down || !at.closerThan(camera, DRAWN_FROM)) {
                continue;
            }
            Vec3 speed = Conv.mc(one.flare.at(seconds + 0.1).sub(one.flare.at(seconds - 0.1))).scale(5);
            float open = (float) one.flare.open(seconds);
            PoseStack pose = new PoseStack();
            pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
            pose.rotate(Axis.ZP.rotation(LEANS * (float) speed.x));
            pose.rotate(Axis.XP.rotation(-LEANS * (float) speed.z));
            pose.scale(0.25f + 0.75f * open, 1, 0.25f + 0.75f * open);
            whole.submit(pose, ctx.submitNodeCollector(), PAINT, LightCoordsUtil.FULL_BRIGHT);
        }
    }

    /** It burns as loud as it is bright, and is gone with the flare. */
    private static final class Sizzle extends AbstractTickableSoundInstance {
        private final ClientLevel level;
        private final Burning one;

        Sizzle(ClientLevel level, Burning one) {
            super(ModernWarfareSounds.FLARE_BURNS, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
            this.level = level;
            this.one = one;
            looping = true;
            delay = 0;
            tick();
            volume = Math.max(volume, 0.01f); // or the game would not start it
        }

        @Override
        public void tick() {
            double seconds = (level.getGameTime() - one.since) / 20;
            if (level != world || seconds > one.flare.kind().burns()) {
                stop();
                return;
            }
            Vec3 at = place(level, one.flare, Math.max(0, seconds));
            x = at.x;
            y = at.y;
            z = at.z;
            volume = (float) Math.clamp(one.flare.strength(seconds), 0, 1);
        }
    }
}
