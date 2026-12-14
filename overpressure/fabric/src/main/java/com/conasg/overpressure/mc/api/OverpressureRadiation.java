package com.conasg.overpressure.mc.api;

import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.mc.Overpressure;
import com.conasg.overpressure.mc.radiation.RadiationManager;
import com.conasg.overpressure.mc.radiation.RadiationSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

import java.util.Locale;

/**
 * Public inter-mod API for Overpressure's block- and item-level radiation system.
 *
 * <p>Designed for downstream mods (such as Modern Warfare / Ordnance) to:
 * <ul>
 *   <li>Register inherently radioactive blocks (e.g. mild {@code uranium_ore} at ~35 µSv/h for
 *       Geiger prospecting, or hot centrifuges / reactor cores at 50,000+ µSv/h).</li>
 *   <li>Register radioactive items (e.g. unshielded enriched uranium warhead cores that emit
 *       radiation while carried in a player's inventory).</li>
 *   <li>Make arbitrary world blocks dynamically radioactive with either a configurable half-life
 *       or permanent Chernobyl-style contamination ({@link #INFINITE_HALF_LIFE}).</li>
 * </ul>
 */
public final class OverpressureRadiation {

    /** Pass as {@code halfLifeSeconds} for permanent non-decaying Chernobyl-style radioactive blocks. */
    public static final float INFINITE_HALF_LIFE = 0.0f;

    /** Realistic Earth background radiation (~0.12 µSv/h). */
    public static final float BACKGROUND_USV_H = 0.12f;

    /** Exposure below 500 µSv/h is detectable on a Geiger Counter (e.g. Uranium Ore) without dealing tick damage. */
    public static final float DAMAGE_THRESHOLD_USV_H = 500.0f;

    /**
     * Block tag for radiation-shielded containers (e.g. lead-lined chests, drums, or nuclear waste barrels
     * added by downstream mods). Containers in this tag block 100% of radiation from radioactive items inside.
     */
    public static final TagKey<Block> RADIATION_SHIELDED_CONTAINERS =
            TagKey.create(Registries.BLOCK, Overpressure.id("radiation_shielded_containers"));

    private OverpressureRadiation() {}

    /** Registers a block type that inherently emits {@code rateUSvPerHour} whenever placed in the world. */
    public static void registerInherentBlock(Block block, float rateUSvPerHour) {
        RadiationManager.registerInherentBlock(block, rateUSvPerHour);
    }

    /** Registers a block tag whose blocks inherently emit {@code rateUSvPerHour}. */
    public static void registerInherentBlockTag(TagKey<Block> tag, float rateUSvPerHour) {
        RadiationManager.registerInherentBlockTag(tag, rateUSvPerHour);
    }

    /** Registers an item that emits {@code rateUSvPerHour} per item (diminishing stack scaling) when carried. */
    public static void registerRadioactiveItem(Item item, float rateUSvPerHour) {
        RadiationManager.registerRadioactiveItem(item, rateUSvPerHour);
    }

    /** Registers an item tag whose items emit {@code rateUSvPerHour} when carried. */
    public static void registerRadioactiveItemTag(TagKey<Item> tag, float rateUSvPerHour) {
        RadiationManager.registerRadioactiveItemTag(tag, rateUSvPerHour);
    }

    /** Marks any arbitrary block in the world as dynamically radioactive (persisted across world saves). */
    public static void irradiateBlock(ServerLevel level, BlockPos pos, float rateUSvPerHour, float halfLifeSeconds) {
        if (!level.isEmptyBlock(pos)) {
            RadiationSavedData.get(level).setBlock(pos, rateUSvPerHour, halfLifeSeconds);
        }
    }

    /**
     * Irradiates exposed surface blocks across a nuclear crater and surrounding ground-zero ring.
     * No BlockEntities or custom blocks are created; mining any block cleans it immediately.
     */
    public static int irradiateSurfaceZone(
            ServerLevel level, Vec3 center, double radiusBlocks, float peakUSvPerHour, float halfLifeSeconds) {
        return RadiationManager.irradiateSurfaceZone(level, center, radiusBlocks, peakUSvPerHour, halfLifeSeconds);
    }

    /** Removes dynamic radioactivity from a single block. */
    public static boolean clearBlock(ServerLevel level, BlockPos pos) {
        return RadiationSavedData.get(level).clearBlock(pos);
    }

    /** Clears all dynamic radioactive blocks in {@code level}. */
    public static int clearAll(ServerLevel level) {
        return RadiationSavedData.get(level).clearAll();
    }

    /** Returns the combined dynamic + inherent + unshielded-container radiation emission (µSv/h) at {@code pos}. */
    public static float getBlockEmissionUSvH(ServerLevel level, BlockPos pos) {
        return RadiationManager.getBlockEmissionUSvH(level, pos);
    }

    /** Returns the base radiation emission (µSv/h) of a single item of {@code stack}'s type (0 if non-radioactive). */
    public static float getSingleItemEmissionUSvH(ItemStack stack) {
        return RadiationManager.getSingleItemRadiationRate(stack);
    }

    /** Formats a dose rate in realistic SI units (µSv/h, mSv/h, or Sv/h). */
    public static String formatDoseRate(float uSvPerHour) {
        float total = Math.max(BACKGROUND_USV_H, uSvPerHour);
        if (total >= 1_000_000.0f) {
            return String.format(Locale.ROOT, "%.2f Sv/h", total / 1_000_000.0f);
        }
        if (total >= 1_000.0f) {
            return String.format(Locale.ROOT, "%.2f mSv/h", total / 1_000.0f);
        }
        return String.format(Locale.ROOT, "%.2f µSv/h", total);
    }
}
