package com.conasg.modernwarfare.mc.client.gun;

import com.conasg.modernwarfare.core.gun.GunKind;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.ObjEntityMesh;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.NoDataSpecialModelRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderers;
import net.minecraft.util.LightCoordsUtil;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** The models of guns and their magazines, or the covers over the ends of a launcher, and how the game draws them in other people's hands and on the ground. */
public final class GunMeshes {

    /**
     * The models are as large as the real guns. The players' heads and arms are two to three times as thick as real ones, next to
     * which that looks like a toy.
     */
    public static final float SIZE = 1.2f;

    /** These must match {@code build_machine_gun.py}. */
    private static final float COVER_HINGE_Y = 0.084f;
    private static final float COVER_HINGE_Z = -0.175f;
    private static final float BIPOD_HINGE_Y = 0.022f;
    private static final float BIPOD_HINGE_Z = -0.425f;
    private static final float LEGS_OUT = 98;

    private static final Map<GunKind, GunMeshes> ALL = new ConcurrentHashMap<>();

    private final ObjEntityMesh gun;
    private final ObjEntityMesh magazine;
    /** Of a gun fed from a belt only. */
    @Nullable
    private final ObjEntityMesh cover;
    @Nullable
    private final ObjEntityMesh bipod;
    /** Of a jammer only: what shines on it while it is on. */
    @Nullable
    private final ObjEntityMesh lamps;
    /** Of a gun that takes one only: the thermal camera in front of its scope. */
    @Nullable
    private final ObjEntityMesh thermal;
    private final RenderType paint;
    private final RenderType glow;

    private GunMeshes(GunKind kind) {
        var files = Minecraft.getInstance().getResourceManager();
        gun = ObjEntityMesh.load(files, ModernWarfare.id("models/entity/" + kind.id() + ".obj"));
        magazine = ObjEntityMesh.load(files, ModernWarfare.id("models/entity/" + kind.id() + "_magazine.obj"));
        cover = kind.isBeltFed() ? ObjEntityMesh.load(files, ModernWarfare.id("models/entity/" + kind.id() + "_cover.obj")) : null;
        bipod = kind.isBeltFed() ? ObjEntityMesh.load(files, ModernWarfare.id("models/entity/" + kind.id() + "_bipod.obj")) : null;
        lamps = kind.jams() ? ObjEntityMesh.load(files, ModernWarfare.id("models/entity/" + kind.id() + "_lamps.obj")) : null;
        thermal = kind.takesThermalOptics() ? ObjEntityMesh.load(files, ModernWarfare.id("models/entity/" + kind.id() + "_thermal.obj")) : null;
        glow = RenderTypes.eyes(ModernWarfare.id("textures/entity/" + kind.id() + ".png"));
        paint = RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/" + kind.id() + ".png"));
    }

    public static GunMeshes of(GunKind kind) {
        return ALL.computeIfAbsent(kind, GunMeshes::new);
    }

    /** How far the end of the barrel is in front of the grip, in blocks. These must match {@code MUZZLE} in the scripts of the models. */
    public static float barrel(GunKind kind) {
        return SIZE * switch (kind) {
            case ASSAULT_RIFLE -> 0.60f;
            case MARKSMAN_RIFLE -> 0.80f;
            case LIGHT_MACHINE_GUN -> 0.72f;
            case ANTI_TANK_LAUNCHER, JAVELIN, STINGER -> 0.55f;
            case DRONE_JAMMER -> 0.61f;
        };
    }

    static void register() {
        SpecialModelRenderers.ID_MAPPER.put(ModernWarfare.id("gun"), Unbaked.CODEC);
    }

    /**
     * @param opened how far the cover over the belt stands open, in degrees
     * @param legs   how far the bipod is folded out, up to 1
     */
    void submitGun(PoseStack pose, SubmitNodeCollector out, int light, float opened, float legs) {
        gun.submitWhole(pose, out, paint, light);
        if (cover != null) {
            hinged(cover, COVER_HINGE_Y, COVER_HINGE_Z, -opened, pose, out, light);
        }
        if (bipod != null) {
            hinged(bipod, BIPOD_HINGE_Y, BIPOD_HINGE_Z, LEGS_OUT * legs, pose, out, light);
        }
    }

    private void hinged(ObjEntityMesh part, float y, float z, float degrees, PoseStack pose, SubmitNodeCollector out, int light) {
        pose.pushPose();
        pose.translate(0, y, z);
        pose.rotate(Axis.XP.rotationDegrees(degrees));
        pose.translate(0, -y, -z);
        part.submitWhole(pose, out, paint, light);
        pose.popPose();
    }

    public void submitLamps(PoseStack pose, SubmitNodeCollector out) {
        if (lamps != null) {
            lamps.submitWhole(pose, out, glow, LightCoordsUtil.FULL_BRIGHT);
        }
    }

    void submitThermal(PoseStack pose, SubmitNodeCollector out, int light) {
        if (thermal != null) {
            thermal.submitWhole(pose, out, paint, light);
        }
    }

    void submitMagazine(PoseStack pose, SubmitNodeCollector out, int light) {
        magazine.submitWhole(pose, out, paint, light);
    }

    /** What an item's file asks for with the type {@code modern_warfare:gun}. */
    record Unbaked(GunKind kind, boolean empty, boolean thermal) implements NoDataSpecialModelRenderer.Unbaked {
        static final MapCodec<Unbaked> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.STRING.xmap(id -> GunKind.valueOf(id.toUpperCase(java.util.Locale.ROOT)), GunKind::id).fieldOf("kind").forGetter(Unbaked::kind),
                Codec.BOOL.optionalFieldOf("empty", false).forGetter(Unbaked::empty),
                Codec.BOOL.optionalFieldOf("thermal", false).forGetter(Unbaked::thermal)).apply(i, Unbaked::new));

        @Override
        public MapCodec<Unbaked> type() {
            return CODEC;
        }

        @Override
        public SpecialModelRenderer<Void> bake(SpecialModelRenderer.BakingContext context) {
            ALL.clear(); // the files may have changed
            return new Held(kind, empty, thermal);
        }
    }

    /** The whole gun, its grip in the middle of the item's box. */
    private record Held(GunKind kind, boolean empty, boolean thermal) implements NoDataSpecialModelRenderer {
        @Override
        public void submit(PoseStack pose, SubmitNodeCollector out, int light, int overlay, boolean foil, int outline) {
            pose.pushPose();
            pose.translate(0.5f, 0.5f, 0.5f);
            pose.scale(SIZE, SIZE, SIZE);
            of(kind).submitGun(pose, out, light, 0, 0);
            if (thermal) {
                of(kind).submitThermal(pose, out, light);
            }
            if (!empty) {
                of(kind).submitMagazine(pose, out, light);
            }
            pose.popPose();
        }

        @Override
        public void getExtents(Consumer<Vector3fc> out) {
            out.accept(new Vector3f(-0.06f, -0.17f, -0.72f).mul(SIZE).add(0.5f, 0.5f, 0.5f));
            out.accept(new Vector3f(0.05f, 0.18f, 0.36f).mul(SIZE).add(0.5f, 0.5f, 0.5f));
        }
    }
}
