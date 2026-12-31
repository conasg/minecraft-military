package com.conasg.modernwarfare.mc.client.uniform;

import com.conasg.modernwarfare.core.uniform.CamoPattern;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.ObjEntityMesh;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

/** The models of {@code build_uniform.py}, one for each limb, and their paint in each pattern. */
final class UniformMeshes {
    @Nullable
    private static UniformMeshes all;

    final ObjEntityMesh helmet = load("helmet");
    final ObjEntityMesh helmetTape = load("helmet_tape");
    final ObjEntityMesh mount = load("nvg_mount");
    final ObjEntityMesh goggles = load("goggles");
    final ObjEntityMesh vest = load("vest");
    final ObjEntityMesh radio = load("radio");
    final ObjEntityMesh hood = load("hood");
    final ObjEntityMesh respirator = load("respirator");
    final ObjEntityMesh hem = load("hem");
    final Pair gloves = new Pair("glove");
    final Pair overboots = new Pair("overboot");
    final Pair sleeves = new Pair("sleeve");
    final Pair sleeveTapes = new Pair("sleeve_tape");
    final Pair legs = new Pair("leg");
    final Pair boots = new Pair("boot");
    private final Map<CamoPattern, RenderType> paint = new EnumMap<>(CamoPattern.class);

    /** One for each side of the body. */
    static final class Pair {
        private final ObjEntityMesh right;
        private final ObjEntityMesh left;

        private Pair(String name) {
            right = load(name + "_right");
            left = load(name + "_left");
        }

        ObjEntityMesh of(boolean rightSide) {
            return rightSide ? right : left;
        }
    }

    private UniformMeshes() {
        for (CamoPattern pattern : CamoPattern.values()) {
            paint.put(pattern, RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/uniform_" + pattern.id() + ".png")));
        }
    }

    static UniformMeshes get() {
        UniformMeshes known = all;
        if (known == null) {
            known = new UniformMeshes();
            all = known;
        }
        return known;
    }

    RenderType paint(CamoPattern pattern) {
        return paint.getOrDefault(pattern, paint.get(CamoPattern.WOODLAND));
    }

    private static ObjEntityMesh load(String name) {
        return ObjEntityMesh.load(Minecraft.getInstance().getResourceManager(), ModernWarfare.id("models/entity/uniform_" + name + ".obj"));
    }
}
