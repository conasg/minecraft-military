package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;

import java.util.function.Consumer;

/** Registers all in-engine Modern Warfare GameTest functions in MC 26.3's {@link BuiltInRegistries#TEST_FUNCTION}. */
public final class ModernWarfareGameTests {

    private ModernWarfareGameTests() {
    }

    public static void register() {
        AirDefenseGameTests airDefenseGameTests = new AirDefenseGameTests();
        reg("radar_acquires_and_glows_a_target", airDefenseGameTests::radarAcquiresAndGlowsATarget);
        reg("radar_power_off_stops_tracking", airDefenseGameTests::radarPowerOffStopsTracking);
        reg("category_mask_filters_tracking", airDefenseGameTests::categoryMaskFiltersTracking);
        reg("radar_control_state_round_trips_across_disk_and_client_sync", airDefenseGameTests::radarControlStateRoundTripsAcrossDiskAndClientSync);
        reg("category_change_drops_stale_tracks_immediately", airDefenseGameTests::categoryChangeDropsStaleTracksImmediately);
        reg("radar_glow_is_shared_across_sensors", airDefenseGameTests::radarGlowIsSharedAcrossSensors);
        reg("radar_reports_installation_ammo", airDefenseGameTests::radarReportsInstallationAmmo);
        reg("battery_intercepts_a_cruise_missile", airDefenseGameTests::batteryInterceptsACruiseMissile);
        reg("guns_take_the_drone_and_save_the_rocket", airDefenseGameTests::gunsTakeTheDroneAndSaveTheRocket);
        reg("operator_can_have_every_weapon_fire", airDefenseGameTests::operatorCanHaveEveryWeaponFire);
        reg("big_threats_still_get_a_rocket", airDefenseGameTests::bigThreatsStillGetARocket);
        reg("chaff_protects_any_aircraft", airDefenseGameTests::chaffProtectsAnyAircraft);
        reg("battery_out_of_ammo_holds_fire", airDefenseGameTests::batteryOutOfAmmoHoldsFire);
        reg("networked_batteries_fire_one_rocket_per_threat", airDefenseGameTests::networkedBatteriesFireOneRocketPerThreat);
        reg("configured_aircraft_type_is_tracked", airDefenseGameTests::configuredAircraftTypeIsTracked);
        reg("best_positioned_battery_takes_the_shot", airDefenseGameTests::bestPositionedBatteryTakesTheShot);
        reg("array_radar_sees_only_its_sector", airDefenseGameTests::arrayRadarSeesOnlyItsSector);
        reg("fused_radars_extend_the_batterys_eyes", airDefenseGameTests::fusedRadarsExtendTheBatterysEyes);
        reg("iff_friendly_is_tracked_but_not_engaged", airDefenseGameTests::iffFriendlyIsTrackedButNotEngaged);
        reg("iff_wrong_code_is_engaged", airDefenseGameTests::iffWrongCodeIsEngaged);
        reg("radar_sees_a_virtual_ballistic_contact", airDefenseGameTests::radarSeesAVirtualBallisticContact);
        reg("panel_fuses_the_installation_picture", airDefenseGameTests::panelFusesTheInstallationPicture);
        reg("stamped_drone_is_tracked_but_friendly", airDefenseGameTests::stampedDroneIsTrackedButFriendly);
        reg("radar_tracks_a_flying_drone", airDefenseGameTests::radarTracksAFlyingDrone);
        reg("abm_battery_kills_a_virtual_ballistic_arc", airDefenseGameTests::abmBatteryKillsAVirtualBallisticArc);
        BallisticGameTests ballisticGameTests = new BallisticGameTests();
        reg("ballistic_arc_strikes_its_mark", ballisticGameTests::ballisticArcStrikesItsMark);
        reg("ballistic_boost_survives_save_and_reload", ballisticGameTests::ballisticBoostSurvivesSaveAndReload);
        reg("ballistic_snapshot_supports_both_persistence_formats", ballisticGameTests::ballisticSnapshotSupportsBothPersistenceFormats);
        reg("ballistic_midcourse_hands_back_to_an_entity", ballisticGameTests::ballisticMidcourseHandsBackToAnEntity);
        reg("mlrs_ripples_the_whole_rack", ballisticGameTests::mlrsRipplesTheWholeRack);
        reg("ballistic_tube_rejects_an_out_of_envelope_shot", ballisticGameTests::ballisticTubeRejectsAnOutOfEnvelopeShot);
        LaunchTubeGameTests launchTubeGameTests = new LaunchTubeGameTests();
        reg("loaded_tube_shows_its_round", launchTubeGameTests::loadedTubeShowsItsRound);
        reg("tube_works_its_own_doors", launchTubeGameTests::tubeWorksItsOwnDoors);
        reg("hatch_alone_covers_a_tube", launchTubeGameTests::hatchAloneCoversATube);
        reg("covered_tube_holds_fire", launchTubeGameTests::coveredTubeHoldsFire);
        reg("comparator_slides_the_cover_away", launchTubeGameTests::comparatorSlidesTheCoverAway);
        reg("battery_fires_through_its_hatch", launchTubeGameTests::batteryFiresThroughItsHatch);
        DroneRailGameTests droneRailGameTests = new DroneRailGameTests();
        reg("drone_launches_from_where_it_sits", droneRailGameTests::droneLaunchesFromWhereItSits);
        reg("blocked_rail_holds_fire", droneRailGameTests::blockedRailHoldsFire);
        CameraGameTests cameraGameTests = new CameraGameTests();
        reg("feed_loads_only_what_is_watched", cameraGameTests::feedLoadsOnlyWhatIsWatched);
        reg("screen_follows_a_group_and_shows_lost_cameras", cameraGameTests::screenFollowsAGroupAndShowsLostCameras);
        reg("camera_signal_needs_power_and_a_cable", cameraGameTests::cameraSignalNeedsPowerAndACable);
        reg("screen_wakes_cameras_only_for_viewers", cameraGameTests::screenWakesCamerasOnlyForViewers);
        reg("one_operator_steers_a_camera_from_its_screen", cameraGameTests::oneOperatorSteersACameraFromItsScreen);
        reg("camera_takes_a_thermal_module", cameraGameTests::cameraTakesAThermalModule);
        reg("field_camera_reaches_base_by_radio", cameraGameTests::fieldCameraReachesBaseByRadio);
        reg("relay_carries_a_picture_while_unloaded", cameraGameTests::relayCarriesAPictureWhileUnloaded);
        reg("field_camera_lives_on_its_battery", cameraGameTests::fieldCameraLivesOnItsBattery);
        reg("jammer_blinds_a_field_camera", cameraGameTests::jammerBlindsAFieldCamera);
        DroneGameTests droneGameTests = new DroneGameTests();
        reg("drone_hovers_under_neutral_input", droneGameTests::droneHoversUnderNeutralInput);
        reg("drone_flies_forward_on_stick", droneGameTests::droneFliesForwardOnStick);
        reg("released_drone_lands_and_switches_off", droneGameTests::releasedDroneLandsAndSwitchesOff);
        reg("jammed_drone_lands_and_can_be_picked_up", droneGameTests::jammedDroneLandsAndCanBePickedUp);
        reg("strike_drone_lies_in_wait", droneGameTests::strikeDroneLiesInWait);
        reg("strike_drone_can_land", droneGameTests::strikeDroneCanLand);
        reg("strike_drone_dive_explodes", droneGameTests::strikeDroneDiveExplodes);
        reg("strike_drone_is_safe_near_its_pilot", droneGameTests::strikeDroneIsSafeNearItsPilot);
        reg("strike_drone_explodes_on_whoever_is_below", droneGameTests::strikeDroneExplodesOnWhoeverIsBelow);
        reg("drone_movement_updates_velocity_telemetry", droneGameTests::droneMovementUpdatesVelocityTelemetry);
        reg("disconnected_pilot_releases_drone_ownership", droneGameTests::disconnectedPilotReleasesDroneOwnership);
        reg("drone_spools_up_before_takeoff", droneGameTests::droneSpoolsUpBeforeTakeoff);
        reg("drone_loses_link_beyond_range", droneGameTests::droneLosesLinkBeyondRange);
        reg("strike_drone_detonates_front_on", droneGameTests::strikeDroneDetonatesFrontOn);
        reg("explosive_cargo_cooks_off_when_shot", droneGameTests::explosiveCargoCooksOffWhenShot);
        reg("drone_cook_off_does_not_recurse", droneGameTests::droneCookOffDoesNotRecurse);
        reg("off_switch_kills_airborne_drone", droneGameTests::offSwitchKillsAirborneDrone);
        reg("off_switch_detonates_a_strike_drone", droneGameTests::offSwitchDetonatesAStrikeDrone);
        reg("bomber_drop_fragments_but_spares_terrain", droneGameTests::bomberDropFragmentsButSparesTerrain);
        reg("drone_payload_and_battery_survive_save_and_reload", droneGameTests::dronePayloadAndBatterySurviveSaveAndReload);
        reg("dead_battery_drops_the_drone", droneGameTests::deadBatteryDropsTheDrone);
        reg("thermal_helmet_and_fpv_thermal_module_round_trip", droneGameTests::thermalHelmetAndFpvThermalModuleRoundTrip);
        FlightGameTests flightGameTests = new FlightGameTests();
        reg("cruise_missile_strikes_target", flightGameTests::cruiseMissileStrikesTarget);
        reg("cruise_missile_survives_save_and_reload", flightGameTests::cruiseMissileSurvivesSaveAndReload);
        reg("terrain_sampler_reads_heightmap", flightGameTests::terrainSamplerReadsHeightmap);
        InfrastructureGameTests infrastructureGameTests = new InfrastructureGameTests();
        reg("panel_mid_run_does_not_break_the_link", infrastructureGameTests::panelMidRunDoesNotBreakTheLink);
        reg("channel_mismatch_severs_the_link", infrastructureGameTests::channelMismatchSeversTheLink);
        reg("radar_accepts_and_drains_energy", infrastructureGameTests::radarAcceptsAndDrainsEnergy);
        reg("cable_links_distant_battery_to_radar", infrastructureGameTests::cableLinksDistantBatteryToRadar);
        reg("touching_batteries_share_the_network", infrastructureGameTests::touchingBatteriesShareTheNetwork);
        reg("console_salvo_fires_wired_tube", infrastructureGameTests::consoleSalvoFiresWiredTube);
        reg("salvo_ripples_across_tubes", infrastructureGameTests::salvoRipplesAcrossTubes);
        reg("designator_locks_and_uploads_to_console", infrastructureGameTests::designatorLocksAndUploadsToConsole);
        reg("wire_bridges_distant_networks", infrastructureGameTests::wireBridgesDistantNetworks);
        reg("siren_wails_while_hostiles_are_tracked", infrastructureGameTests::sirenWailsWhileHostilesAreTracked);
        reg("generator_burns_coal_and_charges_the_radar", infrastructureGameTests::generatorBurnsCoalAndChargesTheRadar);
        reg("control_session_is_bound_to_player_block_and_screen", infrastructureGameTests::controlSessionIsBoundToPlayerBlockAndScreen);
        reg("monitor_multiblock_merges_and_splits_cleanly", infrastructureGameTests::monitorMultiblockMergesAndSplitsCleanly);
        reg("monitor_isolated_tile_stays_separate", infrastructureGameTests::monitorIsolatedTileStaysSeparate);
        reg("monitor_strike_mode_launches_wired_launchers", infrastructureGameTests::monitorStrikeModeLaunchesWiredLaunchers);
        reg("monitor_uav_mode_tracks_nearby_drones", infrastructureGameTests::monitorUavModeTracksNearbyDrones);
        reg("weapons_tight_holds_auto_fire_until_manual_engage", infrastructureGameTests::weaponsTightHoldsAutoFireUntilManualEngage);
        reg("engage_all_spreads_across_multiple_threats", infrastructureGameTests::engageAllSpreadsAcrossMultipleThreats);
        reg("site_callsigns_and_assets_sync_to_monitor", infrastructureGameTests::siteCallsignsAndAssetsSyncToMonitor);
        reg("coasted_track_persists_after_contact_lost", infrastructureGameTests::coastedTrackPersistsAfterContactLost);
        reg("laser_burns_down_uav_with_clear_los", infrastructureGameTests::laserBurnsDownUavWithClearLos);
        reg("laser_holds_fire_when_los_blocked", infrastructureGameTests::laserHoldsFireWhenLosBlocked);
        reg("crippled_missile_tumbles_and_crashes", infrastructureGameTests::crippledMissileTumblesAndCrashes);
        reg("ciws_shreds_in_range_uav_and_consumes_ammo", infrastructureGameTests::ciwsShredsInRangeUavAndConsumesAmmo);
        reg("ciws_out_of_ammo_holds_fire", infrastructureGameTests::ciwsOutOfAmmoHoldsFire);
        reg("ciws_asset_and_layer_sync_to_monitor", infrastructureGameTests::ciwsAssetAndLayerSyncToMonitor);
        reg("ciws_shreds_phantoms_and_sweeps_multiple", infrastructureGameTests::ciwsShredsPhantomsAndSweepsMultiple);
        reg("assembly_bench_configures_modular_mirv_and_cruise", infrastructureGameTests::assemblyBenchConfiguresModularMirvAndCruise);
        reg("em_jammer_disrupts_unhardened_uav_and_syncs_monitor", infrastructureGameTests::emJammerDisruptsUnhardenedUavAndSyncsMonitor);
        reg("stealth_drone_evades_radar_at_mid_range", infrastructureGameTests::stealthDroneEvadesRadarAtMidRange);
        reg("mirv_splits_at_apogee_and_empty_ballistic_holds_fire", infrastructureGameTests::mirvSplitsAtApogeeAndEmptyBallisticHoldsFire);
        reg("power_monitor_reads_real_generator_over_data", infrastructureGameTests::powerMonitorReadsRealGeneratorOverData);
        reg("vlan_isolates_shared_trunk_and_mute_cuts_link", infrastructureGameTests::vlanIsolatesSharedTrunkAndMuteCutsLink);
        reg("emp_blacks_out_screens_drains_batteries_and_trips_breakers", infrastructureGameTests::empBlacksOutScreensDrainsBatteriesAndTripsBreakers);
        reg("blast_severs_overhead_cable_and_breaks_link", infrastructureGameTests::blastSeversOverheadCableAndBreaksLink);
        reg("reinforced_concrete_blocks_standard_bunker_buster_but_not_du", infrastructureGameTests::reinforcedConcreteBlocksStandardBunkerBusterButNotDu);
        reg("lockable_blast_doors_enforce_pin_and_tamper_proof_switch", infrastructureGameTests::lockableBlastDoorsEnforcePinAndTamperProofSwitch);
        reg("electric_lights_wall_switch_and_emergency_red_lights", infrastructureGameTests::electricLightsWallSwitchAndEmergencyRedLights);
        reg("satcom_dish_enforces_sky_clearance_and_global_uav_uplink", infrastructureGameTests::satcomDishEnforcesSkyClearanceAndGlobalUavUplink);
        reg("assembly_bench_loads_warhead_and_mutually_exclusive_comms_on_uav", infrastructureGameTests::assemblyBenchLoadsWarheadAndMutuallyExclusiveCommsOnUav);
        reg("tactical_map_teams_comms_and_hardware_iff", infrastructureGameTests::tacticalMapTeamsCommsAndHardwareIff);
        reg("nether_and_end_scramble_all_systems", infrastructureGameTests::netherAndEndScrambleAllSystems);
        WarheadGameTests warheadGameTests = new WarheadGameTests();
        reg("cruise_rounds_carry_their_warhead", warheadGameTests::cruiseRoundsCarryTheirWarhead);
        reg("ballistic_rounds_carry_their_warhead", warheadGameTests::ballisticRoundsCarryTheirWarhead);
        reg("he_blast_blows_out_line_of_sight_windows", warheadGameTests::heBlastBlowsOutLineOfSightWindows);
        reg("he_blast_blows_out_a_pane_in_a_wall", warheadGameTests::heBlastBlowsOutAPaneInAWall);
        reg("bomblet_shatters_a_nearby_window", warheadGameTests::bombletShattersANearbyWindow);
        reg("bomblet_detonates_on_its_fuse", warheadGameTests::bombletDetonatesOnItsFuse);
        reg("emp_pulse_disables_radar_and_laser", warheadGameTests::empPulseDisablesRadarAndLaser);
        reg("smoke_plume_blinds_laser_turret", warheadGameTests::smokePlumeBlindsLaserTurret);
        reg("uranium_ore_and_enriched_items_emit_radiation", warheadGameTests::uraniumOreAndEnrichedItemsEmitRadiation);
        reg("nuclear_enrichment_facility_end_to_end", warheadGameTests::nuclearEnrichmentFacilityEndToEnd);
        reg("nuclear_warheads_mount_and_trigger_emp", warheadGameTests::nuclearWarheadsMountAndTriggerEmp);
        reg("unarmed_airframes_detonate_with_fuel_fire", warheadGameTests::unarmedAirframesDetonateWithFuelFire);
    }

    private static void reg(String name, Consumer<GameTestHelper> test) {
        Registry.register(BuiltInRegistries.TEST_FUNCTION, ModernWarfare.id(name), test);
    }
}
