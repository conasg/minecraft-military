package com.conasg.modernwarfare.mc.client.gun;

import com.conasg.modernwarfare.core.gun.Attachment;
import com.conasg.modernwarfare.core.gun.Attachment.Place;
import com.conasg.modernwarfare.core.gun.GunFittings;
import com.conasg.modernwarfare.core.gun.GunKind;
import com.conasg.modernwarfare.core.gun.GunSetup;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.ObjEntityMesh;
import com.conasg.modernwarfare.mc.gun.GunItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.properties.select.SelectItemModelProperties;
import net.minecraft.client.renderer.item.properties.select.SelectItemModelProperty;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderers;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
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
    private static final float LEGS_OUT = 98;

    private static final Map<GunKind, GunMeshes> ALL = new ConcurrentHashMap<>();
    /** The same on every gun. */
    private static final Map<Attachment, ObjEntityMesh> ATTACHMENTS = new ConcurrentHashMap<>();
    private static final RenderType ATTACHED = RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/gun_attachments.png"));

    private final ObjEntityMesh gun;
    private final ObjEntityMesh magazine;
    /** Of a gun fed from a belt only. */
    @Nullable
    private final ObjEntityMesh cover;
    /** Of a jammer only: what shines on it while it is on. */
    @Nullable
    private final ObjEntityMesh lamps;
    /** Of a gun that takes attachments only: what is used without a sight on top. */
    @Nullable
    private final ObjEntityMesh ironSights;
    /** Of the same guns: what is there until something else is fitted. */
    @Nullable
    private final ObjEntityMesh stock;
    @Nullable
    private final ObjEntityMesh rearGrip;
    private final RenderType paint;
    private final RenderType glow;

    private GunMeshes(GunKind kind) {
        gun = load(kind, "");
        magazine = load(kind, "_magazine");
        cover = kind.isBeltFed() ? load(kind, "_cover") : null;
        lamps = kind.jams() ? load(kind, "_lamps") : null;
        boolean open = GunSetup.isOpen(kind);
        ironSights = open ? load(kind, "_iron_sights") : null;
        stock = open ? load(kind, "_stock") : null;
        rearGrip = open ? load(kind, "_rear_grip") : null;
        glow = RenderTypes.eyes(ModernWarfare.id("textures/entity/" + kind.id() + ".png"));
        paint = RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/" + kind.id() + ".png"));
    }

    private static ObjEntityMesh load(GunKind kind, String part) {
        return ObjEntityMesh.load(Minecraft.getInstance().getResourceManager(), ModernWarfare.id("models/entity/" + kind.id() + part + ".obj"));
    }

    public static GunMeshes of(GunKind kind) {
        return ALL.computeIfAbsent(kind, GunMeshes::new);
    }

    /** How far the end of the barrel is in front of the grip, in blocks, with whatever is on it. */
    public static float barrel(GunSetup gun) {
        return SIZE * (float) GunFittings.barrel(gun);
    }

    private static ObjEntityMesh attachment(Attachment which) {
        return ATTACHMENTS.computeIfAbsent(which, a -> ObjEntityMesh.load(Minecraft.getInstance().getResourceManager(), ModernWarfare.id("models/entity/" + (a.place() == Place.MAGAZINE ? "" : "gun_") + a.id() + ".obj")));
    }

    static void register() {
        SpecialModelRenderers.ID_MAPPER.put(ModernWarfare.id("gun"), Unbaked.CODEC);
        SelectItemModelProperties.ID_MAPPER.put(ModernWarfare.id("gun_setup"), Picture.TYPE);
    }

    /**
     * @param opened how far the cover over the belt stands open, in degrees
     * @param legs   how far the bipod is folded out, up to 1
     */
    void submitGun(GunSetup setup, PoseStack pose, SubmitNodeCollector out, int light, float opened, float legs) {
        gun.submitWhole(pose, out, paint, light);
        GunKind kind = setup.kind();
        part(setup.at(Place.STOCK), stock, GunFittings.stockAt(kind), pose, out, light);
        part(setup.at(Place.REAR_GRIP), rearGrip, 0, pose, out, light);
        if (setup.hasBipod()) {
            double[] pin = GunFittings.bipodAt(kind);
            pose.pushPose();
            pose.translate(0, pin[0], pin[1]);
            pose.rotate(Axis.XP.rotationDegrees(LEGS_OUT * legs));
            attach(Attachment.BIPOD, 0, 0, pose, out, light);
            pose.popPose();
        } else if (setup.at(Place.LOWER_RAIL) != null) {
            attach(setup.at(Place.LOWER_RAIL), GunFittings.lowerRail(kind)[0], GunFittings.lowerRail(kind)[1], pose, out, light);
        }
        if (setup.at(Place.SIDE_RAIL) != null) {
            double[] side = GunFittings.sideRail(kind);
            pose.pushPose();
            pose.translate(side[0], 0, 0);
            attach(setup.at(Place.SIDE_RAIL), side[1], side[2], pose, out, light);
            pose.popPose();
        }
        if (setup.suppressed()) {
            attach(Attachment.SUPPRESSOR, GunFittings.BORE, -GunFittings.muzzle(kind), pose, out, light);
        }
        pose.pushPose();
        if (cover != null) { // whatever sight there is sits on it and opens with it
            hinge(pose, COVER_HINGE_Y, COVER_HINGE_Z, -opened);
            cover.submitWhole(pose, out, paint, light);
        }
        double rail = GunFittings.railHeight(kind);
        if (setup.sight() != null) {
            attach(setup.sight(), rail, GunFittings.railAt(kind), pose, out, light);
        } else if (ironSights != null) {
            ironSights.submitWhole(pose, out, paint, light);
        }
        if (setup.thermal()) {
            attach(Attachment.THERMAL_OPTICS, rail, GunFittings.thermalAt(setup), pose, out, light);
        }
        pose.popPose();
    }

    /** What has been fitted in place of the gun's own part, or that part. */
    private void part(@Nullable Attachment fitted, @Nullable ObjEntityMesh own, double z, PoseStack pose, SubmitNodeCollector out, int light) {
        if (fitted != null) {
            attach(fitted, 0, z, pose, out, light);
        } else if (own != null) {
            own.submitWhole(pose, out, paint, light);
        }
    }

    private static void attach(Attachment which, double y, double z, PoseStack pose, SubmitNodeCollector out, int light) {
        pose.pushPose();
        pose.translate(0, y, z);
        attachment(which).submitWhole(pose, out, ATTACHED, light);
        pose.popPose();
    }

    private static void hinge(PoseStack pose, float y, float z, float degrees) {
        pose.translate(0, y, z);
        pose.rotate(Axis.XP.rotationDegrees(degrees));
        pose.translate(0, -y, -z);
    }

    public void submitLamps(PoseStack pose, SubmitNodeCollector out) {
        if (lamps != null) {
            lamps.submitWhole(pose, out, glow, LightCoordsUtil.FULL_BRIGHT);
        }
    }

    void submitMagazine(GunSetup setup, PoseStack pose, SubmitNodeCollector out, int light) {
        Attachment fitted = setup.at(Place.MAGAZINE);
        (fitted == null ? magazine : attachment(fitted)).submitWhole(pose, out, paint, light);
    }

    /** Which picture a gun has in the inventory, by {@link GunSetup#id}: the property {@code modern_warfare:gun_setup}. */
    record Picture() implements SelectItemModelProperty<String> {
        static final SelectItemModelProperty.Type<Picture, String> TYPE = SelectItemModelProperty.Type.create(MapCodec.unit(new Picture()), Codec.STRING);

        @Override
        @Nullable
        public String get(ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity owner, int seed, ItemDisplayContext where) {
            GunSetup setup = GunItem.setup(stack);
            return setup == null ? null : setup.id();
        }

        @Override
        public Codec<String> valueCodec() {
            return Codec.STRING;
        }

        @Override
        public SelectItemModelProperty.Type<Picture, String> type() {
            return TYPE;
        }
    }

    /** What an item's file asks for with the type {@code modern_warfare:gun}. */
    record Unbaked(GunKind kind, boolean empty) implements SpecialModelRenderer.Unbaked<GunSetup> {
        static final MapCodec<Unbaked> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.STRING.xmap(id -> GunKind.valueOf(id.toUpperCase(java.util.Locale.ROOT)), GunKind::id).fieldOf("kind").forGetter(Unbaked::kind),
                Codec.BOOL.optionalFieldOf("empty", false).forGetter(Unbaked::empty)).apply(i, Unbaked::new));

        @Override
        public MapCodec<Unbaked> type() {
            return CODEC;
        }

        @Override
        public SpecialModelRenderer<GunSetup> bake(SpecialModelRenderer.BakingContext context) {
            ALL.clear(); // the files may have changed
            ATTACHMENTS.clear();
            return new Held(kind, empty);
        }
    }

    /** The whole gun, its grip in the middle of the item's box. */
    private record Held(GunKind kind, boolean empty) implements SpecialModelRenderer<GunSetup> {
        @Override
        public GunSetup extractArgument(ItemStack stack) {
            return GunItem.setup(kind, stack);
        }

        @Override
        public void submit(@Nullable GunSetup setup, PoseStack pose, SubmitNodeCollector out, int light, int overlay, boolean foil, int outline) {
            pose.pushPose();
            pose.translate(0.5f, 0.5f, 0.5f);
            pose.scale(SIZE, SIZE, SIZE);
            GunSetup gun = setup == null ? GunSetup.of(kind) : setup;
            of(kind).submitGun(gun, pose, out, light, 0, 0);
            if (!empty) {
                of(kind).submitMagazine(gun, pose, out, light);
            }
            pose.popPose();
        }

        @Override
        public void getExtents(Consumer<Vector3fc> out) {
            out.accept(new Vector3f(-0.06f, -0.25f, -0.97f).mul(SIZE).add(0.5f, 0.5f, 0.5f));
            out.accept(new Vector3f(0.05f, 0.18f, 0.37f).mul(SIZE).add(0.5f, 0.5f, 0.5f));
        }
    }
}
