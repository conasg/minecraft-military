package com.conasg.modernwarfare.mc.radar;

import com.conasg.modernwarfare.mc.airdefense.LayerMode;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;

/**
 * Synced representation of a friendly radar or weapon site wired into an air-defence network,
 * plotted on the Air Defence Monitor's tactical grid with coverage envelopes and live ammo/status.
 */
public record SiteAsset(
        BlockPos pos,
        AssetKind kind,
        String callsign,
        int dx,
        int dz,
        float range,
        float boresightDeg,
        float halfArcDeg,
        boolean operational,
        int ammoLoaded,
        int ammoCap,
        LayerMode siteMode
) {

    public enum AssetKind {
        RADAR_SHORT("RDR"),
        RADAR_MEDIUM("EWR"),
        RADAR_ARRAY("ARY"),
        SAM_BATTERY("SAM"),
        ABM_BATTERY("ABM"),
        LASER_TURRET("LSR"),
        CIWS_TURRET("CWS"),
        JAMMER("ECM");

        private final String prefix;

        AssetKind(String prefix) {
            this.prefix = prefix;
        }

        public String prefix() {
            return prefix;
        }

        public boolean isRadar() {
            return this == RADAR_SHORT || this == RADAR_MEDIUM || this == RADAR_ARRAY;
        }

        public boolean isWeapon() {
            return this == SAM_BATTERY || this == ABM_BATTERY
                    || this == LASER_TURRET || this == CIWS_TURRET;
        }

        public boolean isJammer() {
            return this == JAMMER;
        }

        public static AssetKind byName(String name) {
            try {
                return AssetKind.valueOf(name);
            } catch (IllegalArgumentException ignored) {
                return RADAR_SHORT;
            }
        }
    }

    public static final Codec<SiteAsset> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            BlockPos.CODEC.fieldOf("Pos").forGetter(SiteAsset::pos),
            Codec.STRING.xmap(AssetKind::byName, Enum::name).fieldOf("Kind").forGetter(SiteAsset::kind),
            Codec.STRING.optionalFieldOf("Name", "").forGetter(SiteAsset::callsign),
            Codec.INT.fieldOf("Dx").forGetter(SiteAsset::dx),
            Codec.INT.fieldOf("Dz").forGetter(SiteAsset::dz),
            Codec.FLOAT.optionalFieldOf("Rng", 160f).forGetter(SiteAsset::range),
            Codec.FLOAT.optionalFieldOf("Bore", 0f).forGetter(SiteAsset::boresightDeg),
            Codec.FLOAT.optionalFieldOf("Arc", 180f).forGetter(SiteAsset::halfArcDeg),
            Codec.BOOL.optionalFieldOf("Op", true).forGetter(SiteAsset::operational),
            Codec.INT.optionalFieldOf("Ammo", 0).forGetter(SiteAsset::ammoLoaded),
            Codec.INT.optionalFieldOf("Cap", 0).forGetter(SiteAsset::ammoCap),
            Codec.STRING.xmap(LayerMode::byId, LayerMode::id).optionalFieldOf("Mode", LayerMode.AUTO)
                    .forGetter(SiteAsset::siteMode)
    ).apply(instance, SiteAsset::new));

    public boolean isDirectional() {
        return halfArcDeg < 179.0f;
    }
}
