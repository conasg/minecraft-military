package com.conasg.modernwarfare.mc.client.gun;

import com.conasg.modernwarfare.core.gun.GunKind;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.ObjEntityMesh;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.MapCodec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.NoDataSpecialModelRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderers;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** The models of guns and their magazines, and how the game draws them in other people's hands and on the ground. */
public final class GunMeshes {

    private static final Map<GunKind, GunMeshes> ALL = new ConcurrentHashMap<>();

    private final ObjEntityMesh gun;
    private final ObjEntityMesh magazine;
    private final RenderType paint;

    private GunMeshes(GunKind kind) {
        var files = Minecraft.getInstance().getResourceManager();
        gun = ObjEntityMesh.load(files, ModernWarfare.id("models/entity/" + kind.id() + ".obj"));
        magazine = ObjEntityMesh.load(files, ModernWarfare.id("models/entity/" + kind.id() + "_magazine.obj"));
        paint = RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/" + kind.id() + ".png"));
    }

    static GunMeshes of(GunKind kind) {
        return ALL.computeIfAbsent(kind, GunMeshes::new);
    }

    static void register() {
        SpecialModelRenderers.ID_MAPPER.put(ModernWarfare.id("gun"), Unbaked.CODEC);
    }

    void submitGun(PoseStack pose, SubmitNodeCollector out, int light) {
        gun.submitWhole(pose, out, paint, light);
    }

    void submitMagazine(PoseStack pose, SubmitNodeCollector out, int light) {
        magazine.submitWhole(pose, out, paint, light);
    }

    /** What an item's file asks for with the type {@code modern_warfare:gun}. */
    record Unbaked(GunKind kind) implements NoDataSpecialModelRenderer.Unbaked {
        static final MapCodec<Unbaked> CODEC = com.mojang.serialization.Codec.STRING
                .xmap(id -> GunKind.valueOf(id.toUpperCase(java.util.Locale.ROOT)), GunKind::id).fieldOf("kind").xmap(Unbaked::new, Unbaked::kind);

        @Override
        public MapCodec<Unbaked> type() {
            return CODEC;
        }

        @Override
        public SpecialModelRenderer<Void> bake(SpecialModelRenderer.BakingContext context) {
            ALL.clear(); // the files may have changed
            return new Held(kind);
        }
    }

    /** The whole gun, its grip in the middle of the item's box. */
    private record Held(GunKind kind) implements NoDataSpecialModelRenderer {
        @Override
        public void submit(PoseStack pose, SubmitNodeCollector out, int light, int overlay, boolean foil, int outline) {
            pose.pushPose();
            pose.translate(0.5f, 0.5f, 0.5f);
            of(kind).submitGun(pose, out, light);
            of(kind).submitMagazine(pose, out, light);
            pose.popPose();
        }

        @Override
        public void getExtents(Consumer<Vector3fc> out) {
            out.accept(new Vector3f(0.47f, 0.33f, -0.10f));
            out.accept(new Vector3f(0.53f, 0.64f, 0.81f));
        }
    }
}
