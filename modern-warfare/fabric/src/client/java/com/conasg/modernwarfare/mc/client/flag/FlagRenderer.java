package com.conasg.modernwarfare.mc.client.flag;

import com.conasg.modernwarfare.core.emblem.Emblem;
import com.conasg.modernwarfare.core.emblem.EmblemKind;
import com.conasg.modernwarfare.core.flag.Cloth;
import com.conasg.modernwarfare.core.flag.Wind;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.ObjEntityMesh;
import com.conasg.modernwarfare.mc.client.emblem.ClientEmblems;
import com.conasg.modernwarfare.mc.flag.FlagBlockEntity;
import com.conasg.modernwarfare.mc.flag.FlagPoleBlock;
import com.conasg.modernwarfare.mc.flag.TeamBannerBlock;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Draws the cloth of flags and banners, and the wood of banners. The poles of flags are ordinary block models. */
public final class FlagRenderer implements BlockEntityRenderer<FlagBlockEntity, FlagRenderer.FlagState> {
    private static final double TICKS = 20;
    private static final int FAR = 1024;
    private static final float THIN = 0.4f;
    private static final float INWARDS = 0.02f;

    /** Of a flag, in blocks; {@code away} is from the middle of the pole, just inside its edge. Must match {@code build_flags.py}. */
    private record Size(float wide, float tall, float top, float away, int columns, int rows) {
    }

    private static final Size SMALL = new Size(1.5f, 1, 2.8f, 0.055f, 14, 3);
    private static final Size LARGE = new Size(3, 2, 7.65f, 0.12f, 18, 4);
    /** A dot of Minecraft's own banner model, in blocks. All cloth is as thick as that. */
    private static final float DOT = 2f / 3 / 16;
    private static final float BANNER_WIDE = 20 * DOT;
    private static final float BANNER_TALL = 40 * DOT;
    private static final float BANNER_TOP = 44 * DOT;
    private static final float ON_THE_WALL = 12.5f / 16 - BANNER_TOP;
    private static final int BANNER_ROWS = 8;

    private static final Identifier WOOD = ModernWarfare.id("textures/block/flag_pole.png");

    /** Runs faster in bad weather. It only counts on, as working it out from the time would make flags jump when that changes. */
    private static double waved;
    private static double wavedBefore;

    private final ObjEntityMesh stand;
    private final ObjEntityMesh bar;

    public FlagRenderer(BlockEntityRendererProvider.Context context) {
        ResourceManager resources = Minecraft.getInstance().getResourceManager();
        stand = ObjEntityMesh.load(resources, ModernWarfare.id("models/entity/team_banner_stand.obj"));
        bar = ObjEntityMesh.load(resources, ModernWarfare.id("models/entity/team_banner_bar.obj"));
    }

    /** Once for each tick of the world. */
    public static void tick(Level level) {
        wavedBefore = waved;
        waved += Wind.haste(level.getRainLevel(1), level.getThunderLevel(1)) / TICKS;
    }

    @Override
    public FlagState createRenderState() {
        return new FlagState();
    }

    @Override
    public void extractRenderState(FlagBlockEntity flag, FlagState state, float partialTick, Vec3 cameraPos,
                                   @Nullable ModelFeatureRenderer.CrumblingOverlay crumbling) {
        BlockEntityRenderState.extractBase(flag, state, crumbling);
        state.texture = null;
        Level level = flag.getLevel();
        if (level == null) {
            return;
        }
        BlockState block = flag.getBlockState();
        BlockPos pos = flag.getBlockPos();
        state.banner = block.getBlock() instanceof TeamBannerBlock;
        state.wall = block.getBlock() instanceof TeamBannerBlock.Wall;
        Size size = block.getBlock() instanceof FlagPoleBlock.Large ? LARGE : SMALL;
        BlockPos top = state.banner ? pos.above() : pos.above(Math.round(size.top - size.tall / 2));
        double seconds = (level.getGameTime() + (double) partialTick) / TICKS;
        Wind wind = Wind.at(pos.getX(), pos.getZ(), seconds, level.getRainLevel(partialTick), level.getThunderLevel(partialTick), level.canSeeSky(top));
        double waving = Mth.lerp((double) partialTick, wavedBefore, waved);
        double shift = Math.floorMod(pos.getX() * 31L + pos.getZ() * 17L, 63) / 10.0;
        if (block.getBlock() instanceof TeamBannerBlock banner) {
            state.turn = -banner.yaw(block);
            state.cloth = Cloth.hanging(BANNER_WIDE, BANNER_TALL, BANNER_ROWS, wind.strength(), waving, shift);
        } else {
            state.turn = (float) Math.toDegrees(wind.heading());
            state.cloth = Cloth.flying(size.wide, size.tall, size.columns, size.rows, wind.strength(), waving, shift);
            state.lightCoords = LightCoordsUtil.getLightCoords(level, top);
        }
        state.top = size.top;
        state.away = size.away;

        Emblem emblem = ClientEmblems.of(flag.team(), EmblemKind.FLAG);
        Emblem plain = Emblem.standard(EmblemKind.FLAG, flag.colour());
        double distance = Math.sqrt(cameraPos.distanceToSqr(Vec3.atCenterOf(top)));
        double dot = state.banner ? BANNER_WIDE / 48 : size.wide / EmblemKind.FLAG.width();
        int halved = 0;
        while (halved < FlagTextures.SMALLEST && distance * ObjEntityMesh.dot() > dot * (1 << halved)) {
            halved++;
        }
        state.texture = emblem == null ? null : FlagTextures.get(emblem, state.banner, halved);
        if (state.texture == null) {
            state.texture = FlagTextures.get(plain, state.banner, halved);
        }
    }

    @Override
    public void submit(FlagState state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        Identifier texture = state.texture;
        Cloth cloth = state.cloth;
        if (texture == null || cloth == null) {
            return;
        }
        int light = state.lightCoords;
        poses.pushPose();
        poses.translate(0.5f, 0, 0.5f);
        poses.rotate(Axis.YP.rotationDegrees(state.turn));
        if (state.banner) {
            if (state.wall) {
                poses.translate(0, ON_THE_WALL, -0.5f + DOT * 1.1f);
            }
            (state.wall ? bar : stand).submit(poses, collector, RenderTypes.entityCutoutCull(WOOD), light);
            poses.translate(-BANNER_WIDE / 2, BANNER_TOP, DOT * 1.55f);
        } else {
            poses.translate(state.away, state.top, 0);
        }
        float half = DOT / 2;
        collector.submitCustomGeometry(poses, RenderTypes.entityCutoutCull(texture), (pose, out) -> draw(cloth, half, pose, out, light));
        poses.popPose();
    }

    /**
     * Both sides, each with light of its own, and the four edges between them. From behind one sees the picture the other way
     * round, as through real cloth.
     */
    private static void draw(Cloth cloth, float half, PoseStack.Pose pose, VertexConsumer out, int light) {
        int right = cloth.columns();
        int bottom = cloth.rows();
        for (int row = 0; row < bottom; row++) {
            for (int column = 0; column < right; column++) {
                side(cloth, column, row, half, pose, out, light);
                side(cloth, column, row, -half, pose, out, light);
            }
            edge(cloth, 0, row, 0, row + 1, half, pose, out, light);
            edge(cloth, right, row + 1, right, row, half, pose, out, light);
        }
        for (int column = 0; column < right; column++) {
            edge(cloth, column + 1, 0, column, 0, half, pose, out, light);
            edge(cloth, column, bottom, column + 1, bottom, half, pose, out, light);
        }
    }

    /** One face of the front, or of the back if {@code half} is negative. */
    private static void side(Cloth cloth, int column, int row, float half, PoseStack.Pose pose, VertexConsumer out, int light) {
        int first = half > 0 ? row + 1 : row;
        int last = half > 0 ? row : row + 1;
        lit(cloth, column, first, half, pose, out, light);
        lit(cloth, column + 1, first, half, pose, out, light);
        lit(cloth, column + 1, last, half, pose, out, light);
        lit(cloth, column, last, half, pose, out, light);
    }

    /**
     * The light on it is that of cloth turned some way toward the sky, as real cloth lets the light through and is never as
     * dark as a wall on the side away from the sun.
     */
    private static void lit(Cloth cloth, int column, int row, float half, PoseStack.Pose pose, VertexConsumer out, int light) {
        float side = Math.signum(half);
        corner(cloth, column, row, half, side * cloth.normal(column, row, 0), side * cloth.normal(column, row, 1) + THIN,
                side * cloth.normal(column, row, 2), 0, pose, out, light);
    }

    /** From one corner to the next, going round so that the cloth is on the left as seen from the front. */
    private static void edge(Cloth cloth, int c0, int r0, int c1, int r1, float half, PoseStack.Pose pose, VertexConsumer out, int light) {
        float ax = cloth.x(c1, r1) - cloth.x(c0, r0);
        float ay = cloth.y(c1, r1) - cloth.y(c0, r0);
        float az = cloth.z(c1, r1) - cloth.z(c0, r0);
        float bx = cloth.normal(c0, r0, 0);
        float by = cloth.normal(c0, r0, 1);
        float bz = cloth.normal(c0, r0, 2);
        float x = ay * bz - az * by;
        float y = az * bx - ax * bz;
        float z = ax * by - ay * bx;
        corner(cloth, c0, r0, half, x, y, z, INWARDS, pose, out, light);
        corner(cloth, c0, r0, -half, x, y, z, INWARDS, pose, out, light);
        corner(cloth, c1, r1, -half, x, y, z, INWARDS, pose, out, light);
        corner(cloth, c1, r1, half, x, y, z, INWARDS, pose, out, light);
    }

    /** @param inwards how far from the edge its colour is taken, so that an edge has that of the cloth beside it */
    private static void corner(Cloth cloth, int column, int row, float half, float x, float y, float z, float inwards,
                               PoseStack.Pose pose, VertexConsumer out, int light) {
        float length = Math.max(1e-6f, (float) Math.sqrt(x * x + y * y + z * z));
        out.addVertex(pose, cloth.x(column, row) + half * cloth.normal(column, row, 0), cloth.y(column, row) + half * cloth.normal(column, row, 1),
                        cloth.z(column, row) + half * cloth.normal(column, row, 2)).setColor(0xFFFFFFFF)
                .setUv(Math.clamp((float) column / cloth.columns(), inwards, 1 - inwards), Math.clamp((float) row / cloth.rows(), inwards, 1 - inwards))
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, x / length, y / length, z / length);
    }

    /** It reaches far out of its block. */
    @Override
    public boolean shouldRenderOffScreen() {
        return true;
    }

    @Override
    public int getViewDistance() {
        return FAR;
    }

    public static final class FlagState extends BlockEntityRenderState {
        private boolean banner;
        private boolean wall;
        private float turn;
        private float top;
        private float away;
        @Nullable
        private Cloth cloth;
        @Nullable
        private Identifier texture;
    }
}
