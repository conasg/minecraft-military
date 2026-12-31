package com.conasg.modernwarfare.mc.client;

import com.conasg.modernengineering.mc.client.display.IrisRenderGuard;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

import java.util.Arrays;
import java.util.Random;

/**
 * Billowing smoke that hangs in the air: rocket trails, launch exhaust, burning wreckage. Each puff
 * shoots out, slows, swells, drifts with the wind and thins away. Trails drop every other puff as they
 * swell, so a long old trail costs no more than a short fresh one.
 */
final class SmokePuffs {

    private static final Identifier TEXTURE = ModernWarfare.id("dynamic/smoke_puff");
    private static final int CAPACITY = 6000;
    private static final double VIEW_DISTANCE = FarSmoke.FADES_TO;
    private static final double WIND_X = 0.75;
    private static final double WIND_Z = 0.40;
    private static final double RISE = 0.35;
    private static final float SWELL_RATE = 1.15f;
    private static final float PACK_BRIGHTNESS = 0.45f;
    private static final float PACK_OPACITY = 1.45f;
    /** Darker than this, a puff cannot show on a glowing layer. */
    private static final float DARK = 0.42f;

    static final Random RNG = new Random();

    private static final class Puff {
        double x;
        double y;
        double z;
        double vx;
        double vy;
        double vz;
        float drag;
        float age;
        float life;
        float startRadius;
        float endRadius;
        float alpha;
        float red;
        float green;
        float blue;
        float heat;
        float spin;
        int variant;
        int trailIndex;
    }

    private static final Puff[] PUFFS = new Puff[CAPACITY];
    private static final long[] ORDER = new long[CAPACITY];
    private static int next;
    private static boolean textureRegistered;

    private SmokePuffs() {
    }

    static void clear() {
        Arrays.fill(PUFFS, null);
    }

    /** What a puff looks like. {@code heat} makes it glow orange when it is new. */
    record Look(float red, float green, float blue, float alpha, float heat) {
        static Look grey(float shade, float alpha) {
            return new Look(shade, shade, shade, alpha, 0f);
        }

        Look hot(float amount) {
            return new Look(red, green, blue, alpha, amount);
        }
    }

    /**
     * @param age        seconds old already, so puffs along a frame's worth of trail age evenly
     * @param trailIndex running number along a trail, or 0 for a puff that is never thinned out
     */
    static void add(Vec3 pos, Vec3 velocity, float drag, float startRadius, float endRadius, float life,
                    Look look, float age, int trailIndex) {
        Puff p = new Puff();
        p.x = pos.x;
        p.y = pos.y;
        p.z = pos.z;
        p.vx = velocity.x;
        p.vy = velocity.y;
        p.vz = velocity.z;
        p.drag = drag;
        p.age = age;
        p.life = life;
        p.startRadius = startRadius;
        p.endRadius = endRadius;
        p.alpha = look.alpha;
        p.red = look.red;
        p.green = look.green;
        p.blue = look.blue;
        p.heat = look.heat;
        p.spin = RNG.nextFloat() * Mth.TWO_PI;
        p.variant = RNG.nextInt(4);
        p.trailIndex = trailIndex;
        PUFFS[next] = p;
        next = (next + 1) % CAPACITY;
    }

    static Vec3 jitter(double amount) {
        return new Vec3(RNG.nextGaussian() * amount, RNG.nextGaussian() * amount, RNG.nextGaussian() * amount);
    }

    static void update(double dt) {
        if (dt <= 0.0) {
            return;
        }
        for (int i = 0; i < CAPACITY; i++) {
            Puff p = PUFFS[i];
            if (p == null) {
                continue;
            }
            p.age += (float) dt;
            if (p.age >= p.life || thinning(p) <= 0f) {
                PUFFS[i] = null;
                continue;
            }
            double keep = Math.exp(-p.drag * dt);
            p.vx *= keep;
            p.vy *= keep;
            p.vz *= keep;
            double caught = Math.min(1.0, p.age * 0.6); // the wind takes hold as the jet dies down
            p.x += (p.vx + WIND_X * caught) * dt;
            p.y += (p.vy + RISE * caught) * dt;
            p.z += (p.vz + WIND_Z * caught) * dt;
        }
    }

    /** Fades out half the puffs of a trail, then half of those left, as the survivors swell into the gaps. */
    private static float thinning(Puff p) {
        if (p.trailIndex == 0) {
            return 1f;
        }
        if ((p.trailIndex & 1) == 1) {
            return 1f - ramp(p.age, 1.0f, 2.0f);
        }
        if ((p.trailIndex & 2) == 2) {
            return 1f - ramp(p.age, 2.6f, 4.0f);
        }
        return 1f;
    }

    private static float ramp(float x, float from, float to) {
        return Mth.clamp((x - from) / (to - from), 0f, 1f);
    }

    /**
     * @param brightness how light white smoke looks right now. The game's own lighting would shade each puff
     *                   as a flat card, so the glow layer is used instead and dimmed to suit.
     */
    static void submit(SubmitNodeCollector collector, Vec3 camera, float brightness) {
        Minecraft mc = Minecraft.getInstance();
        if (!textureRegistered) {
            textureRegistered = true;
            mc.getTextureManager().register(TEXTURE, new DynamicTexture(() -> "mw_smoke_puff", buildTexture(128, new Random(71L))));
        }
        Vector3fc look = mc.gameRenderer.mainCamera().forwardVector();
        int count = 0;
        for (int i = 0; i < CAPACITY; i++) {
            Puff p = PUFFS[i];
            if (p == null) {
                continue;
            }
            double dx = p.x - camera.x;
            double dy = p.y - camera.y;
            double dz = p.z - camera.z;
            double distSq = dx * dx + dy * dy + dz * dz;
            if (distSq > VIEW_DISTANCE * VIEW_DISTANCE
                    || dx * look.x() + dy * look.y() + dz * look.z() < -p.endRadius) {
                continue;
            }
            // far to near: sort key is the negated distance, with the index in the low bits
            ORDER[count++] = ((long) (-distSq * 16.0) << 13) | i;
        }
        if (count == 0) {
            return;
        }
        Arrays.sort(ORDER, 0, count);
        int[] drawn = new int[count];
        for (int i = 0; i < count; i++) {
            drawn[i] = (int) (ORDER[i] & 0x1FFF);
        }
        // Shader packs boost this layer, so white smoke has to start darker there, and thicker to still show
        boolean pack = IrisRenderGuard.isShaderPackInUse();
        float shade = pack ? brightness * PACK_BRIGHTNESS : brightness;
        float opacity = pack ? PACK_OPACITY : 1f;
        if (pack) {
            // A glow can only brighten what is behind it there, so dark smoke needs the ordinary layer
            submit(collector, RenderTypes.entityTranslucent(TEXTURE), drawn, true, camera, brightness, 1f);
        }
        submit(collector, RenderTypes.entityTranslucentEmissive(TEXTURE), drawn, !pack, camera, shade, opacity);
    }

    /** @param dark whether to draw the dark puffs; the ordinary layer draws nothing else */
    private static void submit(SubmitNodeCollector collector, RenderType layer, int[] drawn, boolean dark, Vec3 camera,
                               float shade, float opacity) {
        boolean onlyDark = dark && IrisRenderGuard.isShaderPackInUse();
        collector.submitCustomGeometry(new PoseStack(), layer, (entry, vc) -> {
            for (int index : drawn) {
                Puff p = PUFFS[index];
                if (p == null) {
                    continue;
                }
                boolean isDark = p.red < DARK && p.heat * Math.exp(-p.age * 7f) < 0.15;
                if (isDark ? dark : !onlyDark) {
                    draw(p, entry, vc, camera, shade, opacity);
                }
            }
        });
    }

    private static void draw(Puff p, PoseStack.Pose entry, VertexConsumer vc, Vec3 camera, float brightness,
                             float opacity) {
        float swell = 1f - (float) Math.exp(-p.age * SWELL_RATE);
        float radius = p.startRadius + (p.endRadius - p.startRadius) * swell;
        float left = 1f - p.age / p.life;
        // thinner as it spreads, but the puffs that stay behind cover for the ones that went
        float alpha = opacity * p.alpha * Math.min(1f, p.age * 30f) * left * (0.45f + 0.55f * left) * thinning(p);
        alpha = Math.min(alpha, 0.92f);
        if (alpha < 0.012f) {
            return;
        }
        Vec3 centre = new Vec3(p.x - camera.x, p.y - camera.y, p.z - camera.z);
        double distance = centre.length();
        alpha *= Mth.clamp((float) (distance / (radius * 1.6)), 0f, 1f); // don't wall off the view inside it
        alpha *= 1f - ramp((float) distance, (float) FarSmoke.FADES_FROM, (float) FarSmoke.FADES_TO); // farther away it is a ribbon
        Vec3 view = distance > 1.0e-3 ? centre.scale(-1.0 / distance) : new Vec3(0, 0, 1);
        Vec3 reference = Math.abs(view.y) < 0.95 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 right = reference.cross(view).normalize();
        Vec3 up = view.cross(right);

        float heat = p.heat * (float) Math.exp(-p.age * 7f);
        float u0 = (p.variant & 1) * 0.5f;
        float v0 = (p.variant >> 1) * 0.5f;
        float angle = p.spin + p.age * 0.12f * ((p.variant & 1) == 0 ? 1f : -1f);
        float cos = Mth.cos(angle) * radius;
        float sin = Mth.sin(angle) * radius;
        for (int corner = 0; corner < 4; corner++) {
            float sx = corner == 0 || corner == 3 ? -1f : 1f;
            float sy = corner < 2 ? -1f : 1f;
            float a = sx * cos - sy * sin;
            float b = sx * sin + sy * cos;
            Vec3 at = centre.add(right.scale(a)).add(up.scale(b));
            // lit from above, so the underside of a cloud is darker
            float shade = brightness * (0.80f + 0.20f * Mth.clamp((float) (up.y * b + right.y * a) / radius, -1f, 1f));
            vc.addVertex(entry.pose(), (float) at.x, (float) at.y, (float) at.z)
                    .setColor(Mth.clamp(p.red * shade + heat, 0f, 1f),
                            Mth.clamp(p.green * shade + heat * 0.52f, 0f, 1f),
                            Mth.clamp(p.blue * shade + heat * 0.16f, 0f, 1f), alpha)
                    .setUv(u0 + (sx * 0.5f + 0.5f) * 0.5f, v0 + (0.5f - sy * 0.5f) * 0.5f)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT)
                    .setNormal(entry, 0f, 1f, 0f);
        }
    }

    /** Four lumpy puffs in a 2 by 2 sheet, each a cluster of soft blobs. */
    private static NativeImage buildTexture(int size, Random random) {
        NativeImage image = new NativeImage(NativeImage.Format.RGBA, size, size, false);
        int half = size / 2;
        for (int variant = 0; variant < 4; variant++) {
            float[][] blobs = new float[16][3];
            for (float[] blob : blobs) {
                double angle = random.nextDouble() * Math.PI * 2.0;
                double out = Math.sqrt(random.nextDouble()) * 0.50;
                blob[0] = (float) (Math.cos(angle) * out);
                blob[1] = (float) (Math.sin(angle) * out);
                blob[2] = 0.20f + random.nextFloat() * 0.22f;
            }
            for (int y = 0; y < half; y++) {
                for (int x = 0; x < half; x++) {
                    float nx = (x + 0.5f) / half * 2f - 1f;
                    float ny = (y + 0.5f) / half * 2f - 1f;
                    float density = 0f;
                    float relief = 0f;
                    for (float[] blob : blobs) {
                        float dx = nx - blob[0];
                        float dy = ny - blob[1];
                        float weight = (float) Math.exp(-(dx * dx + dy * dy) / (blob[2] * blob[2]));
                        density += weight * 0.42f;
                        relief += weight * -dy / blob[2];
                    }
                    float edge = 1f - ramp(Mth.sqrt(nx * nx + ny * ny), 0.62f, 0.98f);
                    float alpha = (1f - (float) Math.exp(-density * 1.6f)) * edge;
                    int shade = Math.round(Mth.clamp(0.88f + relief * 0.09f, 0.70f, 1f) * 255f);
                    image.setPixel((variant & 1) * half + x, (variant >> 1) * half + y,
                            Math.round(alpha * 255f) << 24 | shade << 16 | shade << 8 | shade);
                }
            }
        }
        return image;
    }
}
