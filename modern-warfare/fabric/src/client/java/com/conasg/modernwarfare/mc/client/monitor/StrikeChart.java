package com.conasg.modernwarfare.mc.client.monitor;

import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.PanelBlockEntity;
import com.conasg.modernwarfare.mc.client.map.StrikeRouteDraft;
import com.conasg.modernwarfare.mc.monitor.StrikeState;
import com.conasg.modernwarfare.mc.network.StrikeRoutePayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.core.BlockPos;

import java.util.List;

/** The map of a Strike Monitor, for drawing routes on. */
record StrikeChart(PanelBlockEntity panel, MonitorViewState state) implements StrikeRouteDraft.Chart {

    @Override
    public int x(double wx, double wz) {
        return (int) Math.round(state.worldToScreenX(wx - panel.getBlockPos().getX(), wz - panel.getBlockPos().getZ()));
    }

    @Override
    public int y(double wx, double wz) {
        return (int) Math.round(state.worldToScreenY(wx - panel.getBlockPos().getX(), wz - panel.getBlockPos().getZ()));
    }

    @Override
    public BlockPos under(int cx, int cy) {
        BlockPos origin = panel.getBlockPos();
        return new BlockPos((int) Math.round(origin.getX() + state.screenToRelX(cx, cy)), 0, (int) Math.round(origin.getZ() + state.screenToRelZ(cx, cy)));
    }

    @Override
    public double scale() {
        return state.mapPixelsPerBlock;
    }

    @Override
    public boolean has(int cx, int cy) {
        return state.isInMap(cx, cy);
    }

    @Override
    public Vec3 start() {
        return new Vec3(panel.getBlockPos().getX(), 0, panel.getBlockPos().getZ());
    }

    @Override
    public BlockPos target() {
        return new BlockPos(state.parseX(panel), 0, state.parseZ(panel));
    }

    @Override
    public void aim(int cx, int cy) {
        StrikeMonitorApp.aimAtCanvasPoint(panel, state, cx, cy);
    }

    /** The missiles, or the drones if there are only those. */
    @Override
    public MissileConfig flier() {
        StrikeState strike = panel.strikeState();
        return (strike.cruiseReady() == 0 && strike.owaReady() > 0
                ? ModernWarfareRegistries.OWA_DRONE_ITEM : ModernWarfareRegistries.MISSILE_ITEM).airframeConfig();
    }

    @Override
    public List<BlockPos> known() {
        return panel.strikeState().route();
    }

    @Override
    public void send(List<BlockPos> corners) {
        ClientPlayNetworking.send(new StrikeRoutePayload(panel.getBlockPos(), corners));
    }
}
