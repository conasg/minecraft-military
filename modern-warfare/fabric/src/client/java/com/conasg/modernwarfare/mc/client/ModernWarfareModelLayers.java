package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.cctv.SecurityCameraRenderer;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.model.geom.ModelLayerLocation;

/** Vanilla {@link ModelLayerLocation}s replacing the old GeckoLib placeholder models. */
public final class ModernWarfareModelLayers {

    public static final ModelLayerLocation CRUISE_MISSILE = layer("cruise_missile");
    public static final ModelLayerLocation BALLISTIC_MISSILE = layer("ballistic_missile");
    public static final ModelLayerLocation OWA_DRONE = layer("owa_drone");
    public static final ModelLayerLocation DRONE = layer("drone");
    public static final ModelLayerLocation RADAR_SHORT = layer("radar");
    public static final ModelLayerLocation RADAR_MEDIUM = layer("radar_medium");
    public static final ModelLayerLocation LASER_TURRET = layer("laser_turret");
    public static final ModelLayerLocation CIWS = layer("ciws");
    public static final ModelLayerLocation JAMMER = layer("jammer");
    public static final ModelLayerLocation SECURITY_CAMERA = layer("security_camera");
    public static final ModelLayerLocation FPV_GOGGLES = layer("fpv_goggles");
    public static final ModelLayerLocation FPV_CONTROLLER = layer("fpv_controller");
    public static final ModelLayerLocation THERMAL_HELMET = layer("thermal_helmet");

    private ModernWarfareModelLayers() {
    }

    private static ModelLayerLocation layer(String name) {
        return new ModelLayerLocation(ModernWarfare.id(name), "main");
    }

    public static void register() {
        ModelLayerRegistry.registerModelLayer(CRUISE_MISSILE, MissileModel::createCruiseLayer);
        ModelLayerRegistry.registerModelLayer(BALLISTIC_MISSILE, MissileModel::createBallisticLayer);
        ModelLayerRegistry.registerModelLayer(OWA_DRONE, MissileModel::createOwaLayer);
        ModelLayerRegistry.registerModelLayer(DRONE, DroneModel::createLayer);
        ModelLayerRegistry.registerModelLayer(RADAR_SHORT, RadarModel::createShortLayer);
        ModelLayerRegistry.registerModelLayer(RADAR_MEDIUM, RadarModel::createMediumLayer);
        ModelLayerRegistry.registerModelLayer(LASER_TURRET, LaserTurretModel::createLayer);
        ModelLayerRegistry.registerModelLayer(CIWS, CiwsModel::createLayer);
        ModelLayerRegistry.registerModelLayer(JAMMER, JammerModel::createLayer);
        ModelLayerRegistry.registerModelLayer(SECURITY_CAMERA, SecurityCameraRenderer::createLayer);
        ModelLayerRegistry.registerModelLayer(FPV_GOGGLES, FpvPilotLayer::createGoggles);
        ModelLayerRegistry.registerModelLayer(FPV_CONTROLLER, FpvPilotLayer::createController);
        ModelLayerRegistry.registerModelLayer(THERMAL_HELMET,
                com.conasg.modernwarfare.mc.client.thermal.ThermalHelmetModel::createLayer);
    }
}
