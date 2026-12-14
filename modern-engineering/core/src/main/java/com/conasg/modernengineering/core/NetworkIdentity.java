package com.conasg.modernengineering.core;

/**
 * Logical isolation and optional authentication for devices sharing a physical {@link CableDomain#DATA}
 * network:
 * <ul>
 *   <li>{@code vlan}: named logical network (defaults to {@code "default"}) to prevent crosstalk
 *       between unrelated subsystems (e.g., {@code "perimeter-cams"} vs {@code "air-defense"}).</li>
 *   <li>{@code networkKey}: optional passkey/encryption secret (empty by default = unencrypted).</li>
 * </ul>
 */
public record NetworkIdentity(String vlan, String networkKey) {

    public static final String DEFAULT_VLAN = "default";
    public static final NetworkIdentity OPEN = new NetworkIdentity(DEFAULT_VLAN, "");

    public NetworkIdentity {
        vlan = (vlan == null || vlan.isBlank()) ? DEFAULT_VLAN : vlan.trim();
        networkKey = (networkKey == null) ? "" : networkKey.trim();
    }

    public boolean isEncrypted() {
        return !networkKey.isEmpty();
    }

    /** True if two physically connected data devices are allowed to exchange traffic. */
    public boolean canCommunicateWith(NetworkIdentity other) {
        if (other == null) {
            return false;
        }
        return this.vlan.equals(other.vlan) && this.networkKey.equals(other.networkKey);
    }
}
