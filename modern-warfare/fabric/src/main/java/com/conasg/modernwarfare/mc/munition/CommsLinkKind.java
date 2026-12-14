package com.conasg.modernwarfare.mc.munition;

import com.conasg.modernengineering.core.RadioPropagation;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Mutually-exclusive UAV datalink tier installed in the Assembly Bench's {@code LINK} bay:
 * <ul>
 *   <li>{@link #SHORT}: Built-in default (150 m handheld / Short Antenna RF)</li>
 *   <li>{@link #RADIO}: Long-Range Radio Datalink Module (850 m with Long-Range Mast, affordable)</li>
 *   <li>{@link #SATCOM}: SATCOM Orbital Uplink Module (unlimited range with Satellite Dish, ~70% jam resistant)</li>
 * </ul>
 */
public enum CommsLinkKind {
    SHORT("short", "Built-in Short RF (150m)", "RF-S",
            RadioPropagation.AntennaTier.SHORT, 0.0),
    RADIO("radio", "Long-Range Radio Link (850m)", "RF-L",
            RadioPropagation.AntennaTier.LONG, 0.0),
    SATCOM("satcom", "SATCOM Orbital Uplink (Global)", "SAT",
            RadioPropagation.AntennaTier.SATELLITE, RadioPropagation.SATCOM_JAM_RESISTANCE);

    public static final Codec<CommsLinkKind> CODEC =
            Codec.STRING.xmap(CommsLinkKind::byId, CommsLinkKind::id);

    public static final StreamCodec<ByteBuf, CommsLinkKind> STREAM_CODEC =
            ByteBufCodecs.STRING_UTF8.map(CommsLinkKind::byId, CommsLinkKind::id);

    private final String id;
    private final String displayName;
    private final String shortCode;
    private final RadioPropagation.AntennaTier antennaTier;
    private final double jamResistance;

    CommsLinkKind(String id, String displayName, String shortCode,
                  RadioPropagation.AntennaTier antennaTier, double jamResistance) {
        this.id = id;
        this.displayName = displayName;
        this.shortCode = shortCode;
        this.antennaTier = antennaTier;
        this.jamResistance = jamResistance;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public String shortCode() {
        return shortCode;
    }

    public RadioPropagation.AntennaTier antennaTier() {
        return antennaTier;
    }

    public double jamResistance() {
        return jamResistance;
    }

    @Nullable
    public Item item() {
        return switch (this) {
            case SHORT -> null;
            case RADIO -> ModernWarfareRegistries.MOD_RADIO_LINK;
            case SATCOM -> ModernWarfareRegistries.MOD_SATCOM_LINK;
        };
    }

    public static boolean fitsAirframe(@Nullable WarheadKind.AirframeKind airframe) {
        return airframe == WarheadKind.AirframeKind.FPV_DRONE || airframe == WarheadKind.AirframeKind.OWA;
    }

    public static CommsLinkKind byId(@Nullable String id) {
        if (id == null || id.isBlank()) {
            return SHORT;
        }
        String norm = id.trim().toLowerCase(Locale.ROOT);
        for (CommsLinkKind kind : values()) {
            if (kind.id.equals(norm)) {
                return kind;
            }
        }
        return SHORT;
    }

    @Nullable
    public static CommsLinkKind fromModuleStack(ItemStack stack) {
        MunitionModuleKind mod = MunitionModuleKind.fromStack(stack);
        if (mod == MunitionModuleKind.RADIO_LINK) {
            return RADIO;
        }
        if (mod == MunitionModuleKind.SATCOM_LINK) {
            return SATCOM;
        }
        return null;
    }
}
