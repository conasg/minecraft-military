package com.conasg.modernwarfare.mc.client.uniform;

import com.conasg.modernwarfare.core.emblem.Emblem;
import com.conasg.modernwarfare.core.emblem.EmblemKind;
import com.conasg.modernwarfare.core.team.TeamRank;
import com.conasg.modernwarfare.core.uniform.CamoPattern;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.emblem.ClientEmblems;
import com.conasg.modernwarfare.mc.client.flag.FlagTextures;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/** What is stuck on a uniform: the rank on the chest and the flag on the shoulders. Places are in blocks, as in {@code build_uniform.py}. */
final class Patches {
    private static final float PX = 1 / 16f;
    /** The rank on the chest: its middle, how far it is from the body, and half its size. */
    private static final float RANK_Y = -2.85f * PX;
    private static final float RANK_Z = -3.70f * PX;
    private static final float RANK_WIDE = 1.10f * PX;
    private static final float RANK_TALL = RANK_WIDE * (TeamRank.SYMBOL_HEIGHT + 2) / (TeamRank.SYMBOL_WIDTH + 2);
    /** The flag on the outside of the upper arm. */
    private static final float FLAG_X = 3.37f * PX;
    private static final float FLAG_Y = 0.45f * PX;
    private static final float FLAG_WIDE = 1.80f * PX;
    private static final float FLAG_TALL = FLAG_WIDE * 2 / 3;

    private record Rank(TeamRank rank, CamoPattern pattern) {
    }

    private static final Map<Rank, Identifier> RANKS = new HashMap<>();

    private Patches() {
    }

    static void submitRank(PoseStack pose, SubmitNodeCollector out, int light, TeamRank rank, CamoPattern pattern) {
        Identifier picture = RANKS.computeIfAbsent(new Rank(rank, pattern), Patches::sew);
        // Whoever looks at it from the front has the wearer's right on their left
        submit(pose, out, light, picture, new Vector3f(RANK_WIDE, RANK_Y + RANK_TALL, RANK_Z), new Vector3f(-2 * RANK_WIDE, 0, 0),
                new Vector3f(0, -2 * RANK_TALL, 0));
    }

    /** @param distance how far off the eye is, in blocks */
    static void submitFlag(PoseStack pose, SubmitNodeCollector out, int light, String team, boolean right, double distance) {
        Emblem emblem = ClientEmblems.of(team, EmblemKind.FLAG);
        if (emblem == null) {
            return;
        }
        Identifier picture = FlagTextures.get(emblem, false, distance < 5 ? 1 : distance < 12 ? 2 : FlagTextures.SMALLEST);
        if (picture == null) {
            return;
        }
        int side = right ? 1 : -1;
        submit(pose, out, light, picture, new Vector3f(side * FLAG_X, FLAG_Y + FLAG_TALL, side * FLAG_WIDE), new Vector3f(0, 0, -2 * side * FLAG_WIDE),
                new Vector3f(0, -2 * FLAG_TALL, 0));
    }

    /** A flat picture from its top left corner, along its top and down its side. */
    private static void submit(PoseStack pose, SubmitNodeCollector out, int light, Identifier picture, Vector3f corner, Vector3f across, Vector3f down) {
        Vector3f normal = new Vector3f(down).cross(across).normalize();
        out.submitCustomGeometry(pose, RenderTypes.entityCutoutCull(picture), (at, vc) -> {
            for (int i = 0; i < 4; i++) {
                float u = i == 2 || i == 3 ? 1 : 0;
                float v = i == 1 || i == 2 ? 1 : 0;
                vc.addVertex(at, corner.x + across.x * u + down.x * v, corner.y + across.y * u + down.y * v, corner.z + across.z * u + down.z * v)
                        .setColor(0xFFFFFFFF).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(at, normal.x, normal.y, normal.z);
            }
        });
    }

    private static Identifier sew(Rank patch) {
        int cloth = switch (patch.pattern) {
            case WOODLAND -> 0xFF3B4431;
            case DESERT -> 0xFF86704A;
            case ARCTIC -> 0xFF8E9899;
        };
        int thread = switch (patch.pattern) {
            case WOODLAND -> 0xFFF0E3AE;
            case DESERT -> 0xFF2A2318;
            case ARCTIC -> 0xFF1D2224;
        };
        int width = TeamRank.SYMBOL_WIDTH + 2;
        int height = TeamRank.SYMBOL_HEIGHT + 2;
        NativeImage image = new NativeImage(width, height, false);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                boolean inside = x > 0 && y > 0 && x < width - 1 && y < height - 1;
                image.setPixel(x, y, inside && patch.rank.hasDot(x - 1, y - 1) ? thread : cloth);
            }
        }
        Identifier id = ModernWarfare.id("dynamic/rank_" + patch.rank.name().toLowerCase(java.util.Locale.ROOT) + "_" + patch.pattern.id());
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, image));
        return id;
    }
}
