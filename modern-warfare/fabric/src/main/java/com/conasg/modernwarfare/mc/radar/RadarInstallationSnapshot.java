package com.conasg.modernwarfare.mc.radar;

import com.conasg.modernwarfare.core.intercept.WeaponPriority;
import com.conasg.modernwarfare.mc.AbmBatteryBlockEntity;
import com.conasg.modernwarfare.mc.BatteryBlockEntity;
import com.conasg.modernwarfare.mc.CiwsBlockEntity;
import com.conasg.modernwarfare.mc.JammerBlockEntity;
import com.conasg.modernwarfare.mc.LaserTurretBlockEntity;
import com.conasg.modernwarfare.mc.RadarBlockEntity;
import com.conasg.modernwarfare.mc.airdefense.FireDoctrine;
import com.conasg.modernwarfare.mc.airdefense.LayerMode;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Immutable client-facing picture fused from every radar and battery in one installation. */
public record RadarInstallationSnapshot(
        List<ScopeBlip> blips,
        double displayRange,
        int radarCount,
        boolean anyOperational,
        boolean primaryActive,
        int categoryMask,
        String iffCode,
        int ammoLoaded,
        int ammoCapacity,
        boolean requiresPower,
        int energyStored,
        int energyCapacity,
        FireDoctrine doctrine,
        LayerMode samMode,
        LayerMode abmMode,
        LayerMode laserMode,
        LayerMode ciwsMode,
        boolean jammerEnabled,
        WeaponPriority weaponPriority,
        List<SiteAsset> assets,
        List<CoastedBlip> coasted,
        List<HeardBlip> heard) {

    public static final double FALLBACK_RANGE = 160.0;
    private static final float SAM_DISPLAY_ENVELOPE = 180.0f;
    private static final float ABM_DISPLAY_ENVELOPE = 420.0f;

    public RadarInstallationSnapshot {
        blips = List.copyOf(blips);
        iffCode = iffCode == null ? "" : iffCode;
        doctrine = doctrine != null ? doctrine : FireDoctrine.FREE;
        samMode = samMode != null ? samMode : LayerMode.AUTO;
        abmMode = abmMode != null ? abmMode : LayerMode.AUTO;
        laserMode = laserMode != null ? laserMode : LayerMode.AUTO;
        ciwsMode = ciwsMode != null ? ciwsMode : LayerMode.AUTO;
        assets = assets != null ? List.copyOf(assets) : List.of();
        coasted = coasted != null ? List.copyOf(coasted) : List.of();
        heard = List.copyOf(heard);
    }

    public static RadarInstallationSnapshot empty() {
        return new RadarInstallationSnapshot(
                List.of(), FALLBACK_RANGE, 0, false, true, TargetCategory.defaultMask(),
                "", 0, 0, false, 0, 0,
                FireDoctrine.FREE, LayerMode.AUTO, LayerMode.AUTO, LayerMode.AUTO, LayerMode.AUTO, true,
                WeaponPriority.SMART, List.of(), List.of(), List.of());
    }

    public RadarInstallationSnapshot withCoasted(List<CoastedBlip> nextCoasted) {
        return new RadarInstallationSnapshot(
                blips, displayRange, radarCount, anyOperational, primaryActive, categoryMask,
                iffCode, ammoLoaded, ammoCapacity, requiresPower, energyStored, energyCapacity,
                doctrine, samMode, abmMode, laserMode, ciwsMode, jammerEnabled, weaponPriority, assets, nextCoasted, heard);
    }

    public static RadarInstallationSnapshot capture(ServerLevel level, BlockPos panelPos,
                                                      List<RadarBlockEntity> radars,
                                                      List<BlockPos> radarPositions) {
        double bestOperationalRange = 0;
        double bestRange = 0;
        boolean anyOperational = false;
        Map<Long, ScopeBlip> fused = new LinkedHashMap<>();
        List<SiteAsset> assets = new ArrayList<>();
        Map<SiteAsset.AssetKind, Integer> counts = new EnumMap<>(SiteAsset.AssetKind.class);

        for (RadarBlockEntity radar : radars) {
            bestRange = Math.max(bestRange, radar.range());
            SiteAsset.AssetKind kind = classifyRadar(radar);
            int seq = counts.merge(kind, 1, Integer::sum);
            String callsign = !radar.callsign().isEmpty() ? radar.callsign() : (kind.prefix() + "-" + seq);
            float halfArc = radar.spec().directional()
                    ? (float) Math.toDegrees(radar.spec().beamHalfWidthRad())
                    : 180.0f;
            int dx = radar.getBlockPos().getX() - panelPos.getX();
            int dz = radar.getBlockPos().getZ() - panelPos.getZ();
            assets.add(new SiteAsset(
                    radar.getBlockPos().immutable(), kind, callsign, dx, dz,
                    (float) radar.range(), radar.boresightDeg(), halfArc,
                    radar.operational(), 0, 0, LayerMode.AUTO));

            if (!radar.operational()) {
                continue;
            }
            anyOperational = true;
            bestOperationalRange = Math.max(bestOperationalRange, radar.range());
            float offsetX = dx;
            float offsetZ = dz;
            for (ScopeBlip blip : radar.scopeBlips()) {
                ScopeBlip rebased = new ScopeBlip(
                        blip.id(), blip.dx() + offsetX, blip.dz() + offsetZ, blip.vx(), blip.vz(),
                        blip.confidence(), blip.engaged(), blip.interceptor(), blip.friendly());
                fused.merge(blip.id(), rebased,
                        (current, candidate) -> candidate.confidence() > current.confidence()
                                ? candidate : current);
            }
        }

        int loaded = 0;
        int capacity = 0;
        for (BatteryBlockEntity battery : BatteryBlockEntity.activeBatteries()) {
            if (battery.getLevel() == level
                    && radarPositions.stream().anyMatch(battery::isLinkedTo)) {
                loaded += battery.loadedCount();
                capacity += BatteryBlockEntity.CAPACITY;
                boolean isAbm = battery instanceof AbmBatteryBlockEntity;
                SiteAsset.AssetKind kind = isAbm
                        ? SiteAsset.AssetKind.ABM_BATTERY
                        : SiteAsset.AssetKind.SAM_BATTERY;
                int seq = counts.merge(kind, 1, Integer::sum);
                String callsign = !battery.callsign().isEmpty()
                        ? battery.callsign() : (kind.prefix() + "-" + seq);
                int dx = battery.getBlockPos().getX() - panelPos.getX();
                int dz = battery.getBlockPos().getZ() - panelPos.getZ();
                boolean op = battery.loadedCount() > 0 && battery.siteMode() != LayerMode.OFF;
                assets.add(new SiteAsset(
                        battery.getBlockPos().immutable(), kind, callsign, dx, dz,
                        isAbm ? ABM_DISPLAY_ENVELOPE : SAM_DISPLAY_ENVELOPE,
                        0f, 180f, op, battery.loadedCount(), BatteryBlockEntity.CAPACITY,
                        battery.siteMode()));
            }
        }

        for (LaserTurretBlockEntity laser : LaserTurretBlockEntity.activeLasers()) {
            if (laser.getLevel() == level
                    && radarPositions.stream().anyMatch(laser::isLinkedTo)) {
                SiteAsset.AssetKind kind = SiteAsset.AssetKind.LASER_TURRET;
                int seq = counts.merge(kind, 1, Integer::sum);
                String callsign = !laser.callsign().isEmpty()
                        ? laser.callsign() : (kind.prefix() + "-" + seq);
                int dx = laser.getBlockPos().getX() - panelPos.getX();
                int dz = laser.getBlockPos().getZ() - panelPos.getZ();
                boolean op = laser.siteMode() != LayerMode.OFF;
                assets.add(new SiteAsset(
                        laser.getBlockPos().immutable(), kind, callsign, dx, dz,
                        (float) LaserTurretBlockEntity.RANGE,
                        0f, 180f, op, laser.isFiring() ? 1 : 0, 0,
                        laser.siteMode()));
            }
        }

        for (CiwsBlockEntity ciws : CiwsBlockEntity.activeCiws()) {
            if (ciws.getLevel() == level
                    && radarPositions.stream().anyMatch(ciws::isLinkedTo)) {
                SiteAsset.AssetKind kind = SiteAsset.AssetKind.CIWS_TURRET;
                int seq = counts.merge(kind, 1, Integer::sum);
                String callsign = !ciws.callsign().isEmpty()
                        ? ciws.callsign() : (kind.prefix() + "-" + seq);
                int dx = ciws.getBlockPos().getX() - panelPos.getX();
                int dz = ciws.getBlockPos().getZ() - panelPos.getZ();
                boolean op = ciws.ammoRounds() > 0 && ciws.siteMode() != LayerMode.OFF;
                assets.add(new SiteAsset(
                        ciws.getBlockPos().immutable(), kind, callsign, dx, dz,
                        (float) CiwsBlockEntity.RANGE,
                        0f, 180f, op, ciws.ammoRounds(), CiwsBlockEntity.MAX_AMMO,
                        ciws.siteMode()));
            }
        }

        for (JammerBlockEntity jammer : JammerBlockEntity.activeJammers()) {
            if (jammer.getLevel() == level
                    && radarPositions.stream().anyMatch(jammer::isLinkedTo)) {
                SiteAsset.AssetKind kind = SiteAsset.AssetKind.JAMMER;
                int seq = counts.merge(kind, 1, Integer::sum);
                String callsign = !jammer.callsign().isEmpty()
                        ? jammer.callsign() : (kind.prefix() + "-" + seq);
                int dx = jammer.getBlockPos().getX() - panelPos.getX();
                int dz = jammer.getBlockPos().getZ() - panelPos.getZ();
                assets.add(new SiteAsset(
                        jammer.getBlockPos().immutable(), kind, callsign, dx, dz,
                        (float) JammerBlockEntity.RANGE,
                        0f, 180f, jammer.isEmitting(), jammer.jamCount(), 0,
                        jammer.siteMode()));
            }
        }

        RadarBlockEntity primary = radars.isEmpty() ? null : radars.getFirst();
        double displayRange = bestOperationalRange > 0
                ? bestOperationalRange : (bestRange > 0 ? bestRange : FALLBACK_RANGE);
        return new RadarInstallationSnapshot(
                List.copyOf(fused.values()),
                displayRange,
                radars.size(),
                anyOperational,
                primary == null || primary.isActive(),
                primary != null ? primary.categoryMask() : TargetCategory.defaultMask(),
                primary != null ? primary.iffCode() : "",
                loaded,
                capacity,
                primary != null && primary.requiresPower(),
                primary != null ? primary.energyStored() : 0,
                primary != null ? primary.energyCapacity() : 0,
                primary != null ? primary.doctrine() : FireDoctrine.FREE,
                primary != null ? primary.samMode() : LayerMode.AUTO,
                primary != null ? primary.abmMode() : LayerMode.AUTO,
                primary != null ? primary.laserMode() : LayerMode.AUTO,
                primary != null ? primary.ciwsMode() : LayerMode.AUTO,
                primary == null || primary.jammerEnabled(),
                primary != null ? primary.weaponPriority() : WeaponPriority.SMART,
                assets,
                List.of(),
                HeardBlip.of(panelPos, radars, fused.keySet()));
    }

    private static SiteAsset.AssetKind classifyRadar(RadarBlockEntity radar) {
        if (radar.spec().directional()) {
            return SiteAsset.AssetKind.RADAR_ARRAY;
        }
        return radar.spec().range() >= 300.0
                ? SiteAsset.AssetKind.RADAR_MEDIUM
                : SiteAsset.AssetKind.RADAR_SHORT;
    }

    public void save(ValueOutput out) {
        out.putDouble("Range", displayRange);
        out.putInt("RadarCount", radarCount);
        out.putBoolean("AnyOp", anyOperational);
        out.putBoolean("Active", primaryActive);
        out.putInt("Mask", categoryMask);
        out.putString("Iff", iffCode);
        out.putInt("Ammo", ammoLoaded);
        out.putInt("AmmoCap", ammoCapacity);
        out.putBoolean("NeedsPower", requiresPower);
        out.putInt("Energy", energyStored);
        out.putInt("EnergyCap", energyCapacity);
        out.putString("Doctrine", doctrine.id());
        out.putString("SamMode", samMode.id());
        out.putString("AbmMode", abmMode.id());
        out.putString("LaserMode", laserMode.id());
        out.putString("CiwsMode", ciwsMode.id());
        out.putBoolean("JammerOn", jammerEnabled);
        out.putString("WeaponPriority", weaponPriority.id());
        ScopeBlip.saveAll(out, "Blips", blips);
        out.store("Assets", SiteAsset.CODEC.listOf(), assets);
        out.store("Coasted", CoastedBlip.CODEC.listOf(), coasted);
        out.store("Heard", HeardBlip.CODEC.listOf(), heard);
    }

    public static RadarInstallationSnapshot load(ValueInput in) {
        return new RadarInstallationSnapshot(
                ScopeBlip.loadAll(in, "Blips"),
                in.getDoubleOr("Range", FALLBACK_RANGE),
                in.getIntOr("RadarCount", 0),
                in.getBooleanOr("AnyOp", false),
                in.getBooleanOr("Active", true),
                in.getIntOr("Mask", TargetCategory.defaultMask()),
                in.getStringOr("Iff", ""),
                in.getIntOr("Ammo", 0),
                in.getIntOr("AmmoCap", 0),
                in.getBooleanOr("NeedsPower", false),
                in.getIntOr("Energy", 0),
                in.getIntOr("EnergyCap", 0),
                FireDoctrine.byId(in.getStringOr("Doctrine", FireDoctrine.FREE.id())),
                LayerMode.byId(in.getStringOr("SamMode", LayerMode.AUTO.id())),
                LayerMode.byId(in.getStringOr("AbmMode", LayerMode.AUTO.id())),
                LayerMode.byId(in.getStringOr("LaserMode", LayerMode.AUTO.id())),
                LayerMode.byId(in.getStringOr("CiwsMode", LayerMode.AUTO.id())),
                in.getBooleanOr("JammerOn", true),
                WeaponPriority.byId(in.getStringOr("WeaponPriority", "")),
                in.read("Assets", SiteAsset.CODEC.listOf()).orElse(List.of()),
                in.read("Coasted", CoastedBlip.CODEC.listOf()).orElse(List.of()),
                in.read("Heard", HeardBlip.CODEC.listOf()).orElse(List.of()));
    }
}
