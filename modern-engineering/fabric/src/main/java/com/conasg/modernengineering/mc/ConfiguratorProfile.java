package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.core.NetworkIdentity;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Active preset armed on a {@link NetworkConfiguratorItem} stack so players can rapid-stamp a
 * saved VLAN + Encryption Key onto multiple devices via Sneak + Right-Click without retyping keys.
 */
public record ConfiguratorProfile(String presetName, String vlan, String key) {

    public static final ConfiguratorProfile DEFAULT =
            new ConfiguratorProfile("DEFAULT", NetworkIdentity.DEFAULT_VLAN, "");

    public static final Codec<ConfiguratorProfile> CODEC = RecordCodecBuilder.create(instance ->
            instance.group(
                    Codec.STRING.fieldOf("name").forGetter(ConfiguratorProfile::presetName),
                    Codec.STRING.fieldOf("vlan").forGetter(ConfiguratorProfile::vlan),
                    Codec.STRING.optionalFieldOf("key", "").forGetter(ConfiguratorProfile::key)
            ).apply(instance, ConfiguratorProfile::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, ConfiguratorProfile> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.STRING_UTF8, ConfiguratorProfile::presetName,
                    ByteBufCodecs.STRING_UTF8, ConfiguratorProfile::vlan,
                    ByteBufCodecs.STRING_UTF8, ConfiguratorProfile::key,
                    ConfiguratorProfile::new);

    public ConfiguratorProfile {
        presetName = (presetName == null || presetName.isBlank()) ? "PRESET" : presetName.trim();
        vlan = (vlan == null || vlan.isBlank()) ? NetworkIdentity.DEFAULT_VLAN : vlan.trim();
        key = (key == null) ? "" : key.trim();
    }

    public NetworkIdentity toIdentity() {
        return new NetworkIdentity(vlan, key);
    }

    public boolean hasKey() {
        return !key.isEmpty();
    }
}
