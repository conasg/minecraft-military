package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.flag.Flags;
import com.conasg.modernwarfare.mc.client.flag.FlagTextures;
import com.conasg.modernwarfare.mc.client.flag.FlagRenderer;
import com.conasg.modernwarfare.mc.client.emblem.ClientEmblems;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.core.vehicle.WingSpec;
import com.conasg.modernwarfare.mc.client.gun.GunTubeLayer;
import com.conasg.modernwarfare.mc.client.ui.tablet.TabletFireApp;
import com.conasg.modernwarfare.mc.client.vehicle.BoatSound;
import com.conasg.modernwarfare.mc.client.vehicle.JetSound;
import com.conasg.modernwarfare.mc.client.vehicle.RocketPodRenderer;
import com.conasg.modernwarfare.mc.client.vehicle.VehicleBayMarker;
import com.conasg.modernwarfare.mc.client.vehicle.VehicleBayRenderer;
import com.conasg.modernwarfare.mc.client.vehicle.VehicleBayScreen;
import com.conasg.modernwarfare.mc.client.vehicle.Headlights;
import com.conasg.modernwarfare.mc.client.vehicle.GunnerSight;
import com.conasg.modernwarfare.mc.client.vehicle.LauncherSound;
import com.conasg.modernwarfare.mc.client.vehicle.FanSound;
import com.conasg.modernwarfare.mc.client.vehicle.RotorSound;
import com.conasg.modernwarfare.mc.client.vehicle.TrackSound;
import com.conasg.modernwarfare.mc.client.vehicle.VehicleDriver;
import com.conasg.modernwarfare.mc.client.vehicle.VehicleRenderer;
import com.conasg.modernwarfare.mc.client.vehicle.VehicleSound;
import com.conasg.modernwarfare.mc.vehicle.HunterMissileEntity;
import com.conasg.modernwarfare.mc.vehicle.TowMissileEntity;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.mc.client.display.WallDisplayRenderer;
import com.conasg.modernwarfare.mc.BallisticMissileEntity;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.GravityBombEntity;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.OwaDroneEntity;
import com.conasg.modernwarfare.mc.PanelBlockEntity;
import com.conasg.modernwarfare.mc.client.cctv.CameraFeeds;
import com.conasg.modernwarfare.mc.client.cctv.CctvMonitorRenderer;
import com.conasg.modernwarfare.mc.client.cctv.SecurityCameraRenderer;
import com.conasg.modernwarfare.mc.client.monitor.MonitorAppRenderer;
import com.conasg.modernwarfare.mc.client.monitor.MonitorFocusScreen;
import com.conasg.modernwarfare.mc.client.monitor.MonitorPresenceTracker;
import com.conasg.modernwarfare.mc.client.thermal.EnvgState;
import com.conasg.modernwarfare.mc.client.vision.ClientVision;
import com.conasg.modernwarfare.mc.network.FpvEndPayload;
import com.conasg.modernwarfare.mc.network.FpvStartPayload;
import com.conasg.modernwarfare.mc.network.MonitorPresencePayload;
import com.conasg.modernwarfare.mc.network.OpenConsolePayload;
import com.conasg.modernwarfare.mc.network.OpenRadarPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;

/** Client-side entrypoint for ModernWarfare on Fabric 26.3. */
public final class ModernWarfareClient implements ClientModInitializer {

    public static final net.minecraft.client.KeyMapping RADIO_PTT_KEY = new net.minecraft.client.KeyMapping(
            "key.modern_warfare.radio_ptt",
            com.mojang.blaze3d.platform.InputConstants.Type.KEYBOARD,
            com.mojang.blaze3d.platform.InputConstants.KEY_V,
            FpvController.KEY_CATEGORY);
    public static final net.minecraft.client.KeyMapping TACTICAL_WORKSPACE_KEY = new net.minecraft.client.KeyMapping(
            "key.modern_warfare.tactical_workspace",
            com.mojang.blaze3d.platform.InputConstants.Type.KEYBOARD,
            com.mojang.blaze3d.platform.InputConstants.KEY_TAB,
            FpvController.KEY_CATEGORY);
    public static final net.minecraft.client.KeyMapping THERMAL_TOGGLE_KEY = new net.minecraft.client.KeyMapping(
            "key.modern_warfare.thermal_toggle",
            com.mojang.blaze3d.platform.InputConstants.Type.KEYBOARD,
            com.mojang.blaze3d.platform.InputConstants.KEY_N,
            FpvController.KEY_CATEGORY);
    public static final net.minecraft.client.KeyMapping ENVG_THERMAL_MODE_KEY = new net.minecraft.client.KeyMapping(
            "key.modern_warfare.envg_thermal_mode",
            com.mojang.blaze3d.platform.InputConstants.Type.KEYBOARD,
            com.mojang.blaze3d.platform.InputConstants.KEY_M,
            FpvController.KEY_CATEGORY);
    public static final net.minecraft.client.KeyMapping ENVG_GAIN_DOWN_KEY = new net.minecraft.client.KeyMapping(
            "key.modern_warfare.envg_gain_down",
            com.mojang.blaze3d.platform.InputConstants.Type.KEYBOARD,
            com.mojang.blaze3d.platform.InputConstants.KEY_LBRACKET,
            FpvController.KEY_CATEGORY);
    public static final net.minecraft.client.KeyMapping ENVG_GAIN_UP_KEY = new net.minecraft.client.KeyMapping(
            "key.modern_warfare.envg_gain_up",
            com.mojang.blaze3d.platform.InputConstants.Type.KEYBOARD,
            com.mojang.blaze3d.platform.InputConstants.KEY_RBRACKET,
            FpvController.KEY_CATEGORY);

    private static boolean radioPttDown;
    private static boolean radioPttKeyWasDown;

    /**
     * Suppresses vanilla's Tab player-list overlay when {@link #TACTICAL_WORKSPACE_KEY} shares the
     * same key and the player is carrying an accessible Tactical Tablet or Radio (or while the
     * Tactical Workspace screen is open).
     */
    public static boolean shouldSuppressVanillaTabList() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return false;
        }
        if (mc.gui.screen() instanceof com.conasg.modernwarfare.mc.client.ui.TacticalWorkspaceScreen) {
            return true;
        }
        if (!TACTICAL_WORKSPACE_KEY.same(mc.options.keyPlayerList)) {
            return false;
        }
        return !com.conasg.modernwarfare.mc.map.TacticalTabletItem.findAccessibleTablet(mc.player).isEmpty()
                || !com.conasg.modernwarfare.mc.comms.TacticalRadioItem.findAccessibleRadio(mc.player).isEmpty();
    }

    @Override
    public void onInitializeClient() {
        com.conasg.modernengineering.mc.client.model.ObjModelLoadingPlugin.register(
                com.conasg.modernwarfare.mc.ModernWarfare.MOD_ID);
        ModernWarfareRenderTypes.register();
        UavPostEffect.register();
        com.conasg.modernwarfare.mc.client.thermal.ThermalEntityMaskRenderer.register();
        com.conasg.modernwarfare.mc.client.thermal.ThermalPostEffect.register();
        ClientVision.register(FpvController::vision);
        ClientVision.register(GunnerSight::vision);
        ClientVision.register(com.conasg.modernwarfare.mc.client.gun.GunHands::vision);
        ClientVision.register(EnvgState::vision);
        com.conasg.overpressure.mc.client.BlastPostEffect.setThermalActiveSupplier(ClientVision::isActive);
        ModernWarfareModelLayers.register();
        com.conasg.modernwarfare.mc.client.uniform.UniformLook.register();
        FpvController.register();
        FpvPilotLayer.register();
        ParachuteLayer.register();
        GunTubeLayer.register();
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.START_CLIENT_TICK.register(ParachuteRider::tick);
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(ParachuteRenderer::tick);
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(FlareSights::tick);
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(MineSweeping::tick);
        MineSweeping.register();
        TungstenSights.register();
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level != null && !mc.isPaused()) {
                FlagRenderer.tick(mc.level);
            }
        });
        CameraFeeds.register();
        HiddenThings.register();
        com.conasg.modernwarfare.mc.client.ui.RadioChannelBridge.setLabelSupplier(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null) {
                return "NO COMMS";
            }
            if (DimensionInterference.isScrambled(mc.level)) {
                return "SCRAMBLED";
            }
            net.minecraft.world.item.ItemStack radio =
                    com.conasg.modernwarfare.mc.comms.TacticalRadioItem.findAccessibleRadio(mc.player);
            if (!radio.isEmpty()) {
                var ch = com.conasg.modernwarfare.mc.comms.TacticalRadioItem.channelOf(radio);
                if (!ch.poweredOn()) {
                    return "RADIO OFF";
                }
                String lbl = ch.shortLabel();
                return radioPttDown ? ("TX " + lbl) : lbl;
            }
            net.minecraft.world.item.ItemStack comms =
                    com.conasg.modernwarfare.mc.comms.CommsSlotContainer.getCommsItem(mc.player);
            if (!comms.isEmpty()) {
                return "IFF ONLY";
            }
            return "NO RADIO";
        });
        net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(RADIO_PTT_KEY);
        net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(TACTICAL_WORKSPACE_KEY);
        net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(THERMAL_TOGGLE_KEY);
        net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(ENVG_THERMAL_MODE_KEY);
        net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(ENVG_GAIN_DOWN_KEY);
        net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(ENVG_GAIN_UP_KEY);
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            SirenSound.tick(mc);
            VehicleBayMarker.tick(mc);
            if (mc.level != null && mc.player != null && !mc.isPaused()) {
                VehicleSmoke.tick(mc.level, mc.player);
                GrenadeSights.tick(mc, mc.level, mc.player);
                Hearing.tick(mc);
                JetEffects.tick(mc.level, mc.player);
                BoatEffects.tick(mc.level, mc.player);
            }
            while (THERMAL_TOGGLE_KEY.consumeClick()) {
                if (mc.gui.screen() == null && mc.player != null) {
                    boolean inFpv = FpvController.active();
                    boolean hasHelmet = com.conasg.modernwarfare.mc.thermal.ThermalHelmetItem
                            .isWearingThermalHelmet(mc.player);
                    if (inFpv || hasHelmet) {
                        ClientPlayNetworking.send(
                                com.conasg.modernwarfare.mc.network.ThermalTogglePayload.INSTANCE);
                    }
                }
            }
            while (ENVG_THERMAL_MODE_KEY.consumeClick()) {
                if (mc.gui.screen() == null && EnvgState.isActive(mc)) {
                    EnvgState.toggleThermalOverlay();
                }
            }
            while (ENVG_GAIN_DOWN_KEY.consumeClick()) {
                if (mc.gui.screen() == null && EnvgState.isActive(mc)) {
                    EnvgState.adjustGain(-1);
                }
            }
            while (ENVG_GAIN_UP_KEY.consumeClick()) {
                if (mc.gui.screen() == null && EnvgState.isActive(mc)) {
                    EnvgState.adjustGain(1);
                }
            }
            while (TACTICAL_WORKSPACE_KEY.consumeClick()) {
                if (mc.gui.screen() == null && mc.player != null && !FpvController.active() && !com.conasg.modernwarfare.mc.client.medic.LastView.isOn()) {
                    boolean hasTablet = !com.conasg.modernwarfare.mc.map.TacticalTabletItem.findAccessibleTablet(mc.player).isEmpty();
                    boolean hasRadio = !com.conasg.modernwarfare.mc.comms.TacticalRadioItem.findAccessibleRadio(mc.player).isEmpty();
                    if (hasTablet || hasRadio) {
                        mc.gui.setScreen(com.conasg.modernwarfare.mc.client.ui.TacticalWorkspaceScreen.openUnified());
                    } else if (!TACTICAL_WORKSPACE_KEY.same(mc.options.keyPlayerList)) {
                        mc.player.sendOverlayMessage(net.minecraft.network.chat.Component.literal(
                                "Equip a Tactical Tablet or Radio in your equipment slots to open the Tactical Workspace"));
                    }
                }
            }
            if (mc.player != null) {
                boolean hasRadio = !com.conasg.modernwarfare.mc.comms.TacticalRadioItem.findAccessibleRadio(mc.player).isEmpty();
                boolean scrambled = DimensionInterference.isScrambled(mc.level);
                boolean rawDown = hasRadio && !com.conasg.modernwarfare.mc.client.medic.LastView.isOn() && RADIO_PTT_KEY.isDown() && mc.gui.screen() == null;
                boolean nowDown = !scrambled && rawDown;
                if (scrambled && rawDown && !radioPttKeyWasDown) {
                    mc.player.sendOverlayMessage(DimensionInterference.scrambledMessage(mc.level, "RADIO"));
                }
                radioPttKeyWasDown = rawDown;
                if (nowDown != radioPttDown) {
                    radioPttDown = nowDown;
                    ClientPlayNetworking.send(new com.conasg.modernwarfare.mc.comms.RadioControlPayload(
                            nowDown ? com.conasg.modernwarfare.mc.comms.RadioControlPayload.ACTION_PTT_START
                                    : com.conasg.modernwarfare.mc.comms.RadioControlPayload.ACTION_PTT_STOP));
                }
            } else {
                radioPttDown = false;
                radioPttKeyWasDown = false;
            }
        });

        VehicleDriver.register();
        ShellEffects.register();
        com.conasg.modernwarfare.mc.client.gun.GunClient.register();
        com.conasg.modernwarfare.mc.client.mortar.MortarSight.register();
        Hearing.register();
        com.conasg.modernwarfare.mc.client.vehicle.ThreatHud.register();
        registerEntityRenderers();
        registerBlockEntityRenderers();
        registerScreens();
        registerNetworkReceivers();
        registerWorldEvents();
    }

    private static void registerEntityRenderers() {
        EntityRenderers.register(ModernWarfareRegistries.CRUISE_MISSILE, CruiseMissileRenderer::new);
        EntityRenderers.register(ModernWarfareRegistries.BALLISTIC_MISSILE, CruiseMissileRenderer::new);
        EntityRenderers.register(ModernWarfareRegistries.OWA_DRONE, OwaDroneRenderer::new);
        EntityRenderers.register(ModernWarfareRegistries.DRONE, DroneRenderer::new);
        EntityRenderers.register(ModernWarfareRegistries.UTILITY_TRUCK,
                ctx -> new VehicleRenderer(ctx, Vehicles.UTILITY_TRUCK));
        EntityRenderers.register(ModernWarfareRegistries.LARS,
                ctx -> new VehicleRenderer(ctx, Vehicles.LARS));
        EntityRenderers.register(ModernWarfareRegistries.HIMARS,
                ctx -> new VehicleRenderer(ctx, Vehicles.HIMARS));
        EntityRenderers.register(ModernWarfareRegistries.BRADLEY,
                ctx -> new VehicleRenderer(ctx, Vehicles.BRADLEY));
        EntityRenderers.register(ModernWarfareRegistries.LEOPARD,
                ctx -> new VehicleRenderer(ctx, Vehicles.LEOPARD));
        EntityRenderers.register(ModernWarfareRegistries.PZH,
                ctx -> new VehicleRenderer(ctx, Vehicles.PZH));
        EntityRenderers.register(ModernWarfareRegistries.GEPARD,
                ctx -> new VehicleRenderer(ctx, Vehicles.GEPARD));
        EntityRenderers.register(ModernWarfareRegistries.A400M,
                ctx -> new VehicleRenderer(ctx, Vehicles.A400M));
        EntityRenderers.register(ModernWarfareRegistries.CHINOOK,
                ctx -> new VehicleRenderer(ctx, Vehicles.CHINOOK));
        EntityRenderers.register(ModernWarfareRegistries.APACHE,
                ctx -> new VehicleRenderer(ctx, Vehicles.APACHE));
        EntityRenderers.register(ModernWarfareRegistries.TB2, ctx -> new VehicleRenderer(ctx, Vehicles.TB2));
        EntityRenderers.register(ModernWarfareRegistries.GUIDED_BOMB_ENTITY, context -> new HunterRenderer<>(context, "guided_bomb", "tb2"));
        EntityRenderers.register(ModernWarfareRegistries.VBAT, ctx -> new VehicleRenderer(ctx, Vehicles.VBAT));
        EntityRenderers.register(ModernWarfareRegistries.RIB, ctx -> new VehicleRenderer(ctx, Vehicles.RIB));
        EntityRenderers.register(ModernWarfareRegistries.GRIPEN,
                ctx -> new VehicleRenderer(ctx, Vehicles.GRIPEN));
        EntityRenderers.register(ModernWarfareRegistries.FALLING_TREE, FallingTreeRenderer::new);
        EntityRenderers.register(ModernWarfareRegistries.ROCKET_POD_ENTITY, RocketPodRenderer::new);
        EntityRenderers.register(ModernWarfareRegistries.BOMBLET, ThrownItemRenderer::new);
        EntityRenderers.register(ModernWarfareRegistries.SMOKE_GRENADE, ThrownItemRenderer::new);
        EntityRenderers.register(ModernWarfareRegistries.GRENADE, GrenadeRenderer::new);
        EntityRenderers.register(ModernWarfareRegistries.DROPPED_PAYLOAD, DroppedPayloadRenderer::new);
        EntityRenderers.register(ModernWarfareRegistries.CHARGE, ChargeRenderer::new);
        EntityRenderers.register(ModernWarfareRegistries.MORTAR_ENTITY, com.conasg.modernwarfare.mc.client.mortar.MortarRenderer::new);
        EntityRenderers.register(ModernWarfareRegistries.TOW_MISSILE_ENTITY, TowRenderer::new);
        EntityRenderers.register(ModernWarfareRegistries.HUNTER_MISSILE_ENTITY, context -> new HunterRenderer<>(context, "hunter_missile", "apache"));
        EntityRenderers.register(ModernWarfareRegistries.RADAR_MISSILE_ENTITY, context -> new HunterRenderer<>(context, "radar_missile", "gripen"));
        EntityRenderers.register(ModernWarfareRegistries.JAVELIN_MISSILE_ENTITY, context -> new HunterRenderer<>(context, "hunter_missile", "apache"));
        EntityRenderers.register(ModernWarfareRegistries.GRAVITY_BOMB, CruiseMissileRenderer::new);
        Headlights.register();
    }

    private static void registerBlockEntityRenderers() {
        BlockEntityRenderers.register(ModernWarfareRegistries.RADAR_BE,
                ctx -> new RadarBlockRenderer(
                        ctx, ModernWarfareModelLayers.RADAR_SHORT, RadarBlockRenderer.SHORT_TEXTURE, 80.0));
        BlockEntityRenderers.register(ModernWarfareRegistries.RADAR_MEDIUM_BE,
                ctx -> new RadarBlockRenderer(
                        ctx, ModernWarfareModelLayers.RADAR_MEDIUM, RadarBlockRenderer.MEDIUM_TEXTURE, 120.0));
        BlockEntityRenderers.register(ModernWarfareRegistries.PANEL_BE,
                ctx -> new WallDisplayRenderer<>(ctx, MonitorAppRenderer.CACHE));
        BlockEntityRenderers.register(ModernWarfareRegistries.CCTV_MONITOR_BE, CctvMonitorRenderer::new);
        BlockEntityRenderers.register(ModernWarfareRegistries.COMBAT_DRONE_MONITOR_BE, com.conasg.modernwarfare.mc.client.strike.StrikeWallRenderer::new);
        BlockEntityRenderers.register(ModernWarfareRegistries.DRONE_TERMINAL_BE, com.conasg.modernwarfare.mc.client.survey.DroneWallRenderer::new);
        BlockEntityRenderers.register(ModernWarfareRegistries.SECURITY_CAMERA_BE, SecurityCameraRenderer::new);
        BlockEntityRenderers.register(ModernWarfareRegistries.FIELD_CAMERA_BE, SecurityCameraRenderer::new);
        BlockEntityRenderers.register(ModernWarfareRegistries.CONSOLE_BE, ConsoleBlockRenderer::new);
        BlockEntityRenderers.register(ModernWarfareRegistries.LASER_TURRET_BE, LaserTurretRenderer::new);
        BlockEntityRenderers.register(ModernWarfareRegistries.CIWS_BE, CiwsRenderer::new);
        BlockEntityRenderers.register(ModernWarfareRegistries.JAMMER_BE, JammerRenderer::new);
        BlockEntityRenderers.register(ModernWarfareRegistries.DRONE_RAIL_BE, DroneRailRenderer::new);
        BlockEntityRenderers.register(Flags.BLOCK_ENTITY, FlagRenderer::new);
        BlockEntityRenderers.register(ModernWarfareRegistries.VEHICLE_BAY_BE, VehicleBayRenderer::new);
        BlockEntityRenderers.register(ModernWarfareRegistries.SILO_HATCH_BE, SiloHatchRenderer::new);
        BlockEntityRenderers.register(ModernWarfareRegistries.RUNWAY_LIGHT_BE, AirfieldLights.RunwayLight::new);
    }

    private static void registerScreens() {
        MenuScreens.register(ModernWarfareRegistries.BATTERY_MENU, BatteryScreen::new);
        MenuScreens.register(ModernWarfareRegistries.VEHICLE_BAY_MENU, VehicleBayScreen::new);
        MenuScreens.register(ModernWarfareRegistries.LAUNCHER_MENU, LauncherScreen::new);
        MenuScreens.register(ModernWarfareRegistries.ASSEMBLY_BENCH_MENU, AssemblyBenchScreen::new);
        MenuScreens.register(ModernWarfareRegistries.WEAPON_BENCH_MENU, com.conasg.modernwarfare.mc.client.gun.WeaponBenchScreen::new);
    }

    private static void registerNetworkReceivers() {
        ClientPlayNetworking.registerGlobalReceiver(OpenRadarPayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    Minecraft mc = context.client();
                    if (mc.level != null && mc.level.getBlockEntity(payload.pos()) instanceof PanelBlockEntity panel) {
                        PanelBlockEntity master = panel.master();
                        mc.gui.setScreen(new MonitorFocusScreen(master != null ? master.getBlockPos() : payload.pos()));
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(com.conasg.modernwarfare.mc.strike.StrikePayloads.Shows.TYPE, (payload, context) ->
                context.client().execute(() -> com.conasg.modernwarfare.mc.client.strike.StrikeScreen.receive(payload)));
        ClientPlayNetworking.registerGlobalReceiver(com.conasg.modernwarfare.mc.survey.SurveyPayloads.Shows.TYPE, (payload, context) ->
                context.client().execute(() -> com.conasg.modernwarfare.mc.client.survey.DroneTerminalScreen.receive(payload)));
        ClientPlayNetworking.registerGlobalReceiver(OpenConsolePayload.TYPE, (payload, context) ->
                context.client().execute(() -> context.client().gui.setScreen(new ConsoleScreen(payload.pos()))));

        ClientPlayNetworking.registerGlobalReceiver(FpvStartPayload.TYPE, (payload, context) ->
                context.client().execute(() -> FpvController.begin(payload.droneId())));

        ClientPlayNetworking.registerGlobalReceiver(FpvEndPayload.TYPE, (payload, context) ->
                context.client().execute(() -> FpvController.end(payload.reasonKey())));

        ClientPlayNetworking.registerGlobalReceiver(MonitorPresencePayload.TYPE, (payload, context) ->
                context.client().execute(() -> MonitorPresenceTracker.update(
                        payload.pos(), payload.nx(), payload.ny(), payload.active(), payload.operatorName())));

        ClientEmblems.register();
        ClientPlayNetworking.registerGlobalReceiver(
                com.conasg.modernwarfare.mc.team.TeamSyncPayload.TYPE,
                (payload, context) -> context.client().execute(() -> ClientTeamState.apply(payload)));

        ClientPlayNetworking.registerGlobalReceiver(
                com.conasg.modernwarfare.mc.map.MapTilesPayload.TYPE,
                (payload, context) -> context.client().execute(
                        () -> com.conasg.modernwarfare.mc.client.map.ClientMapStore.applyTiles(payload)));

        ClientPlayNetworking.registerGlobalReceiver(
                com.conasg.modernwarfare.mc.map.MapOverlayPayload.TYPE,
                (payload, context) -> context.client().execute(
                        () -> com.conasg.modernwarfare.mc.client.map.ClientMapStore.applyOverlay(payload)));

        ClientPlayNetworking.registerGlobalReceiver(
                com.conasg.modernwarfare.mc.comms.CommsSlotSyncPayload.TYPE,
                (payload, context) -> context.client().execute(() -> {
                    Minecraft mc = context.client();
                    if (mc.player instanceof com.conasg.modernwarfare.mc.comms.CommsSlotHolder holder) {
                        holder.mw$setCommsItem(payload.commsStack());
                        holder.mw$setTabletItem(payload.tabletStack());
                        holder.mw$setParachute(payload.parachute());
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(
                com.conasg.modernwarfare.mc.comms.RadioMessagePayload.TYPE,
                (payload, context) -> context.client().execute(() -> {
                    ClientRadioInbox.add(payload);
                    Minecraft mc = context.client();
                    if (!payload.outgoing() && mc.player != null) {
                        mc.player.playSound(com.conasg.modernwarfare.mc.ModernWarfareSounds.CONSOLE_CLICK, 0.22f, 1.45f);
                    }
                }));
    }

    private static void registerWorldEvents() {
        ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) ->
                mc.execute(() -> ClientPlayNetworking.send(
                        new com.conasg.modernwarfare.mc.team.TeamActionPayload(
                                com.conasg.modernwarfare.mc.team.TeamActionPayload.ACTION_REQUEST_SYNC,
                                "", "", "", false))));

        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) ->
                mc.execute(() -> {
                    MonitorAppRenderer.CACHE.clearAll();
                    MonitorPresenceTracker.clear();
                    ClientTeamState.clear();
                    ClientEmblems.clear();
                    FlagTextures.clear();
                    ClientRadioInbox.clear();
                    com.conasg.modernwarfare.mc.client.map.ClientMapStore.clear();
                    com.conasg.modernwarfare.mc.client.map.TacticalTabletHandOverlay.clear();
                    CiwsTracerRenderer.clear();
                    SirenSound.clear();
                    GrenadeSights.clear();
                    Hearing.clear();
                    BallisticReentryRenderer.clear();
                    LaunchEffects.clear();
                    ShellEffects.clear();
                    com.conasg.modernwarfare.mc.client.mortar.MortarStance.clear();
                    ParachuteRenderer.clear();
                    FlareSights.clear();
                    TowEffects.clear();
                    LaserTurretRenderer.clearSlewCache();
                    ConsoleBlockRenderer.clearAll();
                    TabletFireApp.clear();
                    com.conasg.modernwarfare.mc.client.thermal.ClientThermalWorld.clear();
                }));

        FarFlightsRenderer.register();
        FlareSights.register();
        ClientPlayNetworking.registerGlobalReceiver(com.conasg.modernwarfare.mc.network.InterceptDebrisPayload.TYPE,
                (payload, ctx) -> ctx.client().execute(() -> WreckageEffects.burst(payload)));

        ClientEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            Minecraft mc = Minecraft.getInstance();
            if (entity instanceof VehicleEntity vehicle) {
                VehicleSound.start(mc.getSoundManager(), vehicle);
                if (vehicle.spec().tracks().isPresent()) {
                    mc.getSoundManager().play(new TrackSound(vehicle));
                }
                if (vehicle.spec().boat().isPresent()) {
                    mc.getSoundManager().play(new BoatSound(vehicle));
                }
                if (vehicle.spec().fan().isPresent()) {
                    FanSound.start(mc.getSoundManager(), vehicle);
                }
                if (vehicle.spec().rotor().isPresent()) {
                    RotorSound.start(mc.getSoundManager(), vehicle);
                }
                if (vehicle.spec().wing().isPresent() && vehicle.spec().seats().isEmpty()) {
                    FanSound.startPropeller(mc.getSoundManager(), vehicle);
                } else if (vehicle.spec().wing().filter(w -> !w.isJet()).isPresent()) {
                    FanSound.startTurboprops(mc.getSoundManager(), vehicle);
                }
                if (vehicle.spec().wing().filter(WingSpec::isJet).isPresent()) {
                    JetSound.start(mc.getSoundManager(), vehicle);
                }
                if (vehicle.launcher() != null) {
                    mc.getSoundManager().play(new LauncherSound(vehicle, vehicle.launcher()::effort));
                }
                if (vehicle.turret() != null) {
                    mc.getSoundManager().play(new LauncherSound(vehicle, vehicle.turret()::effort));
                }
            }
            if (entity instanceof GravityBombEntity bomb) {
                mc.getSoundManager().play(MissileSoundInstance.incoming(bomb));
            } else if (entity instanceof CruiseMissileEntity missile) {
                mc.getSoundManager().play(new MissileSoundInstance(missile));
                if (missile instanceof BallisticMissileEntity ballistic) {
                    mc.getSoundManager().play(MissileSoundInstance.incoming(ballistic));
                } else if (missile instanceof OwaDroneEntity owa) {
                    mc.getSoundManager().play(MissileSoundInstance.owaDive(owa));
                } else if (!missile.isInterceptor()) {
                    mc.getSoundManager().play(MissileSoundInstance.cruiseDistant(missile));
                }
            } else if (entity instanceof TowMissileEntity tow) {
                mc.getSoundManager().play(new TowEffects.Rush(tow, tow::isBurning));
            } else if (entity instanceof HunterMissileEntity hunter) {
                mc.getSoundManager().play(new TowEffects.Rush(hunter, hunter::isBurning));
            } else if (entity instanceof DroneEntity drone) {
                mc.getSoundManager().play(new DroneSoundInstance(drone));
            }
        });

        LevelRenderEvents.COLLECT_SUBMITS.register(ctx -> {
            if (com.conasg.modernengineering.mc.client.display.IrisRenderGuard.isShadowPass()) {
                return;
            }
            LaserBeamRenderer.submit(ctx);
            com.conasg.modernwarfare.mc.client.gun.GunLights.submit(ctx);
            CiwsTracerRenderer.submit(ctx);
            ShellEffects.submit(ctx);
            TowEffects.submit(ctx);
            BallisticReentryRenderer.submit(ctx);
            AirframeEffectsRenderer.submit(ctx);
            JetEffects.submit(ctx);
            BoatEffects.submit(ctx);
            AirfieldLights.submit(ctx);
            ParachuteRenderer.submit(ctx);
            FlareSights.submit(ctx);
            LaunchEffects.submit(ctx);
            BomberSightRenderer.submit(ctx);
            VehicleBayMarker.submit(ctx);
        });
    }
}
