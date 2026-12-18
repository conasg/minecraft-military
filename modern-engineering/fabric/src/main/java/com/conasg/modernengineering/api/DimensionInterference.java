package com.conasg.modernengineering.api;

import com.conasg.modernengineering.core.DimensionSignalPolicy;
import com.conasg.modernengineering.mc.ModernEngineeringConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * Minecraft adapter around {@link DimensionSignalPolicy}. Any dimension that is the Nether, The End,
 * or has a dimension ceiling suffers total RF/guidance/display scrambling across Modern Engineering
 * and Modern Warfare.
 */
public final class DimensionInterference {

    public static final String SHORT_TAG = "SIGNAL SCRAMBLED";

    private DimensionInterference() {
    }

    public static boolean isScrambled(@Nullable Level level) {
        if (level == null || !ModernEngineeringConfig.enableDimensionScrambling()) {
            return false;
        }
        return DimensionSignalPolicy.isScrambled(
                level.dimension().identifier().toString(),
                level.dimensionType().hasCeiling());
    }

    public static boolean isScrambled(@Nullable ResourceKey<Level> dimension) {
        if (dimension == null || !ModernEngineeringConfig.enableDimensionScrambling()) {
            return false;
        }
        return DimensionSignalPolicy.isScrambledDimensionId(dimension.identifier().toString());
    }

    public static boolean isScrambled(@Nullable String dimensionId) {
        if (!ModernEngineeringConfig.enableDimensionScrambling()) {
            return false;
        }
        return DimensionSignalPolicy.isScrambledDimensionId(dimensionId);
    }

    public static String detailWarning(@Nullable Level level) {
        if (level == null) {
            return "DIMENSIONAL INTERFERENCE";
        }
        return DimensionSignalPolicy.detailLabel(
                level.dimension().identifier().toString(),
                level.dimensionType().hasCeiling());
    }

    public static String detailWarning(@Nullable String dimensionId) {
        return DimensionSignalPolicy.detailLabel(dimensionId, false);
    }

    public static Component scrambledMessage(@Nullable Level level, String systemTag) {
        String detail = detailWarning(level);
        return Component.literal("[" + systemTag + "] " + SHORT_TAG + " — " + detail)
                .withStyle(ChatFormatting.RED);
    }
}
