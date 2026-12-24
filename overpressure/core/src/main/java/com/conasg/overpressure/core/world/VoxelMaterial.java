package com.conasg.overpressure.core.world;

/**
 * Lightweight, Minecraft-independent material properties for a single voxel.
 * Mapped from Minecraft {@code BlockState} in the integration layer, and used directly
 * by unit tests in {@code :core}.
 *
 * @param id                  human/debug label
 * @param blastResistance     crater-carving energy cost per block (0 = air, ~0.5 = dirt, ~6 = stone, ~60 = concrete, inf = bedrock)
 * @param porosity            blast-wave transmission [0..1] (1 = open air, 0.85 = fence/leaves, 0.35 = wood, 0.02 = stone, 0 = bunker)
 * @param fragileThresholdKPa overpressure (kPa) at which this block shatters/strips; 0 if not fragile
 * @param flammable           true if prompt radiative thermal pulse or incendiary gel can ignite it
 * @param ignitionFluenceJCm2 radiative thermal fluence (J/cm^2) needed to ignite this block face (0 if not flammable)
 * @param opaqueToOptical     true if this block blocks prompt flash blindness, thermal radiation, and shrapnel LOS
 * @param solid               true if this block blocks gas/fluid movement and represents physical ground/walls
 * @param collapseKPa         overpressure (kPa) that brings it down as part of a building; 0 if only a crater removes it
 * @param natural             also found in the ground, so it only counts as a building where it is thin like a wall
 */
public record VoxelMaterial(
        String id,
        float blastResistance,
        float porosity,
        float fragileThresholdKPa,
        boolean flammable,
        float ignitionFluenceJCm2,
        boolean opaqueToOptical,
        boolean solid,
        float collapseKPa,
        boolean natural) {

    /** Something that is not a wall: it collapses only if it is solid and fragile. */
    public VoxelMaterial(String id, float blastResistance, float porosity, float fragileThresholdKPa, boolean flammable,
                         float ignitionFluenceJCm2, boolean opaqueToOptical, boolean solid) {
        this(id, blastResistance, porosity, fragileThresholdKPa, flammable, ignitionFluenceJCm2, opaqueToOptical,
                solid, solid ? fragileThresholdKPa : 0.0f, false);
    }

    /** The same material as a wall that gives way at this pressure. */
    public VoxelMaterial collapsingAt(float kPa, boolean alsoNatural) {
        return new VoxelMaterial(id, blastResistance, porosity, fragileThresholdKPa, flammable, ignitionFluenceJCm2,
                opaqueToOptical, solid, kPa, alsoNatural);
    }

    /** Whether a shockwave can break it at all, by shattering it or by bringing down the wall it is in. */
    public boolean breaksUnderPressure() {
        return isFragile() || collapseKPa > 0.0f;
    }

    public boolean isAir() {
        return !solid && !isFluid() && fragileThresholdKPa <= 0.0f && blastResistance <= 0.0f;
    }

    public boolean isFluid() {
        return "water".equals(id) || "lava".equals(id);
    }

    public boolean isIndestructible() {
        return blastResistance >= 1_000_000.0f;
    }

    public boolean isFragile() {
        return fragileThresholdKPa > 0.0f;
    }

    // --- Standard Reference Materials ---

    public static final VoxelMaterial AIR = new VoxelMaterial(
            "air", 0.0f, 1.0f, 0.0f, false, 0.0f, false, false);

    public static final VoxelMaterial WATER = new VoxelMaterial(
            "water", 0.3f, 0.65f, 0.0f, false, 0.0f, false, false);

    public static final VoxelMaterial ICE = new VoxelMaterial(
            "ice", 0.5f, 0.45f, 0.0f, false, 0.0f, false, true);

    public static final VoxelMaterial PACKED_ICE = new VoxelMaterial(
            "packed_ice", 1.8f, 0.08f, 0.0f, false, 0.0f, true, true);

    public static final VoxelMaterial TALL_GRASS = new VoxelMaterial(
            "tall_grass", 0.05f, 0.98f, 3.0f, true, 8.0f, false, false);

    public static final VoxelMaterial LEAVES = new VoxelMaterial(
            "leaves", 0.2f, 0.82f, 20.0f, true, 10.0f, false, true);

    public static final VoxelMaterial GLASS_PANE = new VoxelMaterial(
            "glass_pane", 0.3f, 0.90f, 3.8f, false, 0.0f, false, true);

    public static final VoxelMaterial GLASS_BLOCK = new VoxelMaterial(
            "glass_block", 0.4f, 0.85f, 7.5f, false, 0.0f, false, true);

    public static final VoxelMaterial POTTERY = new VoxelMaterial(
            "pottery", 0.3f, 0.92f, 4.2f, false, 0.0f, false, true);

    public static final VoxelMaterial LANTERN = new VoxelMaterial(
            "lantern", 0.5f, 0.95f, 8.5f, false, 0.0f, false, true);

    public static final VoxelMaterial FENCE = new VoxelMaterial(
            "fence", 1.5f, 0.85f, 28.0f, true, 22.0f, false, true);

    public static final VoxelMaterial DIRT = new VoxelMaterial(
            "dirt", 0.6f, 0.04f, 0.0f, false, 0.0f, true, true);

    public static final VoxelMaterial SAND = new VoxelMaterial(
            "sand", 0.5f, 0.04f, 0.0f, false, 0.0f, true, true);

    public static final VoxelMaterial WOOD_PLANKS = new VoxelMaterial(
            "wood_planks", 2.0f, 0.20f, 34.0f, true, 22.0f, true, true);

    public static final VoxelMaterial WOOD_LOG = new VoxelMaterial(
            "wood_log", 2.0f, 0.25f, 0.0f, true, 20.0f, true, true).collapsingAt(45.0f, false);

    public static final VoxelMaterial CHARRED_LOG = new VoxelMaterial(
            "charred_log", 0.8f, 0.20f, 18.0f, false, 0.0f, true, true);

    public static final VoxelMaterial ASH = new VoxelMaterial(
            "ash", 0.1f, 0.90f, 6.0f, false, 0.0f, false, false);

    public static final VoxelMaterial FALLOUT_ASH = new VoxelMaterial(
            "fallout_ash", 0.1f, 0.90f, 6.0f, false, 0.0f, false, false);

    public static final VoxelMaterial BRICK = new VoxelMaterial(
            "brick", 5.5f, 0.03f, 0.0f, false, 0.0f, true, true).collapsingAt(50.0f, false);

    public static final VoxelMaterial STONE = new VoxelMaterial(
            "stone", 6.0f, 0.02f, 0.0f, false, 0.0f, true, true).collapsingAt(55.0f, true);

    /** Cobblestone, stone bricks and the like: as hard as stone, but only ever put there by a builder. */
    public static final VoxelMaterial MASONRY = new VoxelMaterial(
            "masonry", 6.0f, 0.02f, 0.0f, false, 0.0f, true, true).collapsingAt(50.0f, false);

    public static final VoxelMaterial REINFORCED_CONCRETE = new VoxelMaterial(
            "reinforced_concrete", 65.0f, 0.0f, 0.0f, false, 0.0f, true, true);

    public static final VoxelMaterial OBSIDIAN = new VoxelMaterial(
            "obsidian", 140.0f, 0.0f, 0.0f, false, 0.0f, true, true);

    public static final VoxelMaterial BEDROCK = new VoxelMaterial(
            "bedrock", 10_000_000.0f, 0.0f, 0.0f, false, 0.0f, true, true);
}
