package com.conasg.overpressure.mc.client;

import com.conasg.overpressure.mc.network.GasVolumePayload;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side cache of live 3D voxel gas &amp; tactical smoke plumes synced from the server's
 * door-exact {@code GasPlumeSolver}, driving indoor/outdoor volumetric raymarching in {@code blast.fsh}.
 */
public final class ClientGasVolumeManager {

    public static final class ClientGasVolume {
        public final int plumeId;
        public final int minX, minY, minZ;
        public final int sizeX, sizeY, sizeZ;
        public final float colorR, colorG, colorB;
        public float fade;
        public byte[] voxels; // VOL_X * VOL_Y * VOL_Z
        public long revision;
        public int ticksSinceUpdate;

        ClientGasVolume(GasVolumePayload p, long rev) {
            this.plumeId = p.plumeId();
            this.minX = p.minX();
            this.minY = p.minY();
            this.minZ = p.minZ();
            this.sizeX = Math.max(1, p.sizeX());
            this.sizeY = Math.max(1, p.sizeY());
            this.sizeZ = Math.max(1, p.sizeZ());
            int rgb = p.colorRgb();
            this.colorR = ((rgb >> 16) & 0xFF) / 255.0f;
            this.colorG = ((rgb >> 8) & 0xFF) / 255.0f;
            this.colorB = (rgb & 0xFF) / 255.0f;
            this.fade = p.fade();
            this.voxels = GasVolumePayload.rleDecode(p.rleVoxels(), GasVolumePayload.VOL_TOTAL);
            this.revision = rev;
            this.ticksSinceUpdate = 0;
        }

        double centerDistSq(Vec3 camPos) {
            double cx = minX + sizeX * 0.5 - camPos.x;
            double cy = minY + sizeY * 0.5 - camPos.y;
            double cz = minZ + sizeZ * 0.5 - camPos.z;
            return cx * cx + cy * cy + cz * cz;
        }
    }

    private static final Map<Integer, ClientGasVolume> VOLUMES = new ConcurrentHashMap<>();
    private static long revisionCounter = 1L;
    private static final boolean FAR_LAND = FabricLoader.getInstance().isModLoaded("voxy") || FabricLoader.getInstance().isModLoaded("distanthorizons");

    private ClientGasVolumeManager() {}

    public static void handlePayload(GasVolumePayload p) {
        if (p.remove()) {
            VOLUMES.remove(p.plumeId());
            return;
        }
        long rev = revisionCounter++;
        VOLUMES.put(p.plumeId(), new ClientGasVolume(p, rev));
    }

    public static void tick() {
        if (VOLUMES.isEmpty()) {
            return;
        }
        VOLUMES.values().removeIf(v -> {
            v.ticksSinceUpdate++;
            return v.ticksSinceUpdate > 100; // auto-expire if out of range / server stopped syncing
        });
    }

    public static void clear() {
        VOLUMES.clear();
    }

    public static boolean isEmpty() {
        return VOLUMES.isEmpty();
    }

    /**
     * How strongly to draw a cloud. It hugs the land, so it fades out where that ends for this player, unless another mod goes on
     * drawing it. What burns is told by a number above 1, and stays so.
     */
    static float strength(ClientGasVolume v, Vec3 camPos) {
        if (FAR_LAND) {
            return v.fade;
        }
        double end = Minecraft.getInstance().options.getEffectiveRenderDistance() * 16.0;
        double away = Math.hypot(v.minX + v.sizeX * 0.5 - camPos.x, v.minZ + v.sizeZ * 0.5 - camPos.z);
        float shows = (float) Math.clamp((end - away) / Math.max(16, end * 0.15), 0.0, 1.0);
        return v.fade > GasVolumePayload.BURNING ? GasVolumePayload.BURNING + (v.fade - GasVolumePayload.BURNING) * shows : v.fade * shows;
    }

    /** Returns up to {@code maxCount} nearest visible 3D voxel gas/smoke volumes sorted far-to-near. */
    public static List<ClientGasVolume> nearestVisible(Vec3 camPos, int maxCount) {
        if (VOLUMES.isEmpty()) {
            return List.of();
        }
        List<ClientGasVolume> list = new ArrayList<>(VOLUMES.values());
        list.removeIf(v -> v.centerDistSq(camPos) > Mth.square(GasVolumePayload.SEEN_FROM + 10));
        if (list.size() > maxCount) {
            list.sort(Comparator.comparingDouble(v -> v.centerDistSq(camPos)));
            list = new ArrayList<>(list.subList(0, maxCount));
        }
        list.sort(Comparator.comparingDouble((ClientGasVolume v) -> -v.centerDistSq(camPos)));
        return list;
    }
}
