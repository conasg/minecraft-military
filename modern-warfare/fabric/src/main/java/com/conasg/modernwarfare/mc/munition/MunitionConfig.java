package com.conasg.modernwarfare.mc.munition;

import com.conasg.modernwarfare.mc.BallisticMissileItem;
import com.conasg.modernwarfare.mc.CruiseMissileItem;
import com.conasg.modernwarfare.mc.DroneItem;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.OwaDroneItem;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Per-ItemStack modular payload & upgrade configuration stored on modular airframes
 * (Cruise Missiles, Ballistic Missiles, MIRV Ballistic Missiles, Kamikaze Drones, and FPV Drones).
 */
public record MunitionConfig(
        List<WarheadKind> warheads,
        boolean eccm,
        boolean stealth,
        boolean chaff,
        boolean marv,
        CommsLinkKind comms,
        String iffCode,
        boolean thermal
) {
    public static final int MAX_MIRV_SLOTS = 6;

    public static final MunitionConfig EMPTY =
            new MunitionConfig(List.of(), false, false, false, false, CommsLinkKind.SHORT, "", false);

    public MunitionConfig(List<WarheadKind> warheads, boolean eccm, boolean stealth, boolean chaff, boolean marv) {
        this(warheads, eccm, stealth, chaff, marv, CommsLinkKind.SHORT, "", false);
    }

    public MunitionConfig(List<WarheadKind> warheads, boolean eccm, boolean stealth, boolean chaff, boolean marv,
                          CommsLinkKind comms) {
        this(warheads, eccm, stealth, chaff, marv, comms, "", false);
    }

    public MunitionConfig(List<WarheadKind> warheads, boolean eccm, boolean stealth, boolean chaff, boolean marv,
                          CommsLinkKind comms, String iffCode) {
        this(warheads, eccm, stealth, chaff, marv, comms, iffCode, false);
    }

    public static final Codec<MunitionConfig> CODEC = RecordCodecBuilder.create(instance ->
            instance.group(
                    WarheadKind.CODEC.listOf().optionalFieldOf("warheads", List.of()).forGetter(MunitionConfig::warheads),
                    Codec.BOOL.optionalFieldOf("eccm", false).forGetter(MunitionConfig::eccm),
                    Codec.BOOL.optionalFieldOf("stealth", false).forGetter(MunitionConfig::stealth),
                    Codec.BOOL.optionalFieldOf("chaff", false).forGetter(MunitionConfig::chaff),
                    Codec.BOOL.optionalFieldOf("marv", false).forGetter(MunitionConfig::marv),
                    CommsLinkKind.CODEC.optionalFieldOf("comms", CommsLinkKind.SHORT).forGetter(MunitionConfig::comms),
                    Codec.STRING.optionalFieldOf("iff_code", "").forGetter(MunitionConfig::iffCode),
                    Codec.BOOL.optionalFieldOf("thermal", false).forGetter(MunitionConfig::thermal)
            ).apply(instance, MunitionConfig::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, MunitionConfig> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public MunitionConfig decode(RegistryFriendlyByteBuf buf) {
                    int count = Math.min(MAX_MIRV_SLOTS, Math.max(0, buf.readVarInt()));
                    List<WarheadKind> list = new ArrayList<>(count);
                    for (int i = 0; i < count; i++) {
                        list.add(WarheadKind.byId(buf.readUtf()));
                    }
                    boolean eccm = buf.readBoolean();
                    boolean stealth = buf.readBoolean();
                    boolean chaff = buf.readBoolean();
                    boolean marv = buf.readBoolean();
                    CommsLinkKind comms = CommsLinkKind.byId(buf.readUtf());
                    String iff = buf.readUtf();
                    boolean thermal = buf.readBoolean();
                    return new MunitionConfig(list, eccm, stealth, chaff, marv, comms, iff, thermal);
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, MunitionConfig cfg) {
                    buf.writeVarInt(cfg.warheads.size());
                    for (WarheadKind wk : cfg.warheads) {
                        buf.writeUtf(wk.id());
                    }
                    buf.writeBoolean(cfg.eccm);
                    buf.writeBoolean(cfg.stealth);
                    buf.writeBoolean(cfg.chaff);
                    buf.writeBoolean(cfg.marv);
                    buf.writeUtf(cfg.comms.id());
                    buf.writeUtf(cfg.iffCode);
                    buf.writeBoolean(cfg.thermal);
                }
            };

    public MunitionConfig {
        warheads = warheads == null ? List.of() : List.copyOf(warheads.subList(0, Math.min(MAX_MIRV_SLOTS, warheads.size())));
        comms = comms == null ? CommsLinkKind.SHORT : comms;
        iffCode = iffCode == null ? "" : iffCode.trim();
    }

    public boolean isEmpty() {
        return warheads.isEmpty() && !eccm && !stealth && !chaff && !marv && !thermal
                && comms == CommsLinkKind.SHORT && iffCode.isEmpty();
    }

    public boolean hasIff() {
        return !iffCode.isEmpty();
    }

    public boolean hasWarhead() {
        return !warheads.isEmpty();
    }

    @Nullable
    public WarheadKind primaryWarheadKind() {
        return warheads.isEmpty() ? null : warheads.getFirst();
    }

    /** Radar cross-section multiplier applied to the airframe's base radar signature. */
    public double stealthSignatureMultiplier(boolean isOwa) {
        if (!stealth) {
            return 1.0;
        }
        return isOwa ? 0.35 : 0.30;
    }

    /** Fractional EM jam rejection probability (ECCM 85%, SATCOM 70%, stacked ~95.5%). */
    public double ewResistance() {
        double eccmRes = eccm ? 0.85 : 0.0;
        double satRes = comms.jamResistance();
        return 1.0 - (1.0 - eccmRes) * (1.0 - satRes);
    }

    public static MunitionConfig of(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return EMPTY;
        }
        MunitionConfig cfg = stack.get(ModernWarfareRegistries.MUNITION_CONFIG);
        return cfg != null ? cfg : EMPTY;
    }

    public static void write(ItemStack stack, MunitionConfig cfg) {
        if (cfg == null || cfg.isEmpty()) {
            stack.remove(ModernWarfareRegistries.MUNITION_CONFIG);
        } else {
            stack.set(ModernWarfareRegistries.MUNITION_CONFIG, cfg);
        }
    }

    @Nullable
    public static WarheadKind.AirframeKind airframeOf(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        if (stack.getItem() instanceof GravityBombItem) {
            return WarheadKind.AirframeKind.BOMB;
        }
        if (stack.getItem() instanceof MirvBallisticMissileItem) {
            return WarheadKind.AirframeKind.MIRV;
        }
        if (stack.getItem() instanceof BallisticMissileItem) {
            return stack.is(ModernWarfareRegistries.BALLISTIC_MISSILE_ITEM) ? WarheadKind.AirframeKind.BALLISTIC : null;
        }
        if (stack.getItem() instanceof OwaDroneItem) {
            return WarheadKind.AirframeKind.OWA;
        }
        if (stack.getItem() instanceof CruiseMissileItem) {
            return stack.is(ModernWarfareRegistries.MISSILE_ITEM) ? WarheadKind.AirframeKind.CRUISE : null;
        }
        if (stack.getItem() instanceof DroneItem) {
            return WarheadKind.AirframeKind.FPV_DRONE;
        }
        return null;
    }

    public static int maxWarheadSlots(WarheadKind.AirframeKind airframe) {
        return switch (airframe) {
            case MIRV -> MAX_MIRV_SLOTS;
            case CRUISE, BALLISTIC, OWA, BOMB -> 1;
            case FPV_DRONE -> 0;
        };
    }

    public static void appendModularTooltip(ItemStack stack, Consumer<Component> tooltip,
                                            WarheadKind.AirframeKind airframe) {
        MunitionConfig cfg = of(stack);
        if (airframe == WarheadKind.AirframeKind.MIRV) {
            if (cfg.warheads.isEmpty()) {
                tooltip.accept(Component.literal("Payload: EMPTY (load 1-6 RVs at Assembly Bench)")
                        .withStyle(ChatFormatting.RED));
            } else {
                List<String> codes = new ArrayList<>();
                for (WarheadKind wk : cfg.warheads) {
                    codes.add(wk.shortCode());
                }
                tooltip.accept(Component.literal("MIRV Bus (" + cfg.warheads.size() + "/6 RVs): "
                        + String.join(" · ", codes)).withStyle(ChatFormatting.YELLOW));
            }
        } else if (airframe == WarheadKind.AirframeKind.BALLISTIC) {
            WarheadKind primary = cfg.primaryWarheadKind();
            if (primary == null) {
                tooltip.accept(Component.literal("Warhead: NONE (install warhead or Dummy at Assembly Bench)")
                        .withStyle(ChatFormatting.RED));
            } else {
                tooltip.accept(Component.literal("Warhead: " + primary.displayName())
                        .withStyle(primary == WarheadKind.DUMMY ? ChatFormatting.GRAY : ChatFormatting.YELLOW));
            }
        } else if (airframe == WarheadKind.AirframeKind.CRUISE || airframe == WarheadKind.AirframeKind.OWA || airframe == WarheadKind.AirframeKind.BOMB) {
            WarheadKind primary = cfg.primaryWarheadKind();
            if (primary == null) {
                tooltip.accept(Component.literal("Warhead: Dummy / Inert (configure at Assembly Bench)")
                        .withStyle(ChatFormatting.GRAY));
            } else {
                tooltip.accept(Component.literal("Warhead: " + primary.displayName())
                        .withStyle(ChatFormatting.YELLOW));
            }
        }

        List<String> mods = new ArrayList<>();
        if (cfg.eccm) {
            mods.add("ECCM");
        }
        if (cfg.stealth) {
            mods.add("STEALTH");
        }
        if (cfg.chaff) {
            mods.add("CHAFF");
        }
        if (cfg.marv) {
            mods.add("MaRV");
        }
        if (cfg.thermal) {
            mods.add("FLIR");
        }
        if (CommsLinkKind.fitsAirframe(airframe)) {
            ChatFormatting linkColor = switch (cfg.comms) {
                case SATCOM -> ChatFormatting.GOLD;
                case RADIO -> ChatFormatting.GREEN;
                case SHORT -> ChatFormatting.GRAY;
            };
            tooltip.accept(Component.literal("Comms: " + cfg.comms.displayName()).withStyle(linkColor));
        }
        if (cfg.hasIff()) {
            String iffLabel = (com.conasg.modernwarfare.mc.TransponderItem.TEAM_IFF_MARKER.equals(cfg.iffCode)
                    || cfg.iffCode.startsWith("t_")) ? "TEAM TRANSPONDER" : cfg.iffCode;
            tooltip.accept(Component.literal("IFF: " + iffLabel).withStyle(ChatFormatting.GREEN));
        }
        if (!mods.isEmpty()) {
            tooltip.accept(Component.literal("Modules: " + String.join(" · ", mods))
                    .withStyle(ChatFormatting.AQUA));
        } else if (airframe != WarheadKind.AirframeKind.FPV_DRONE && airframe != WarheadKind.AirframeKind.BOMB) {
            tooltip.accept(Component.literal("Modules: None").withStyle(ChatFormatting.DARK_GRAY));
        }
    }
}
