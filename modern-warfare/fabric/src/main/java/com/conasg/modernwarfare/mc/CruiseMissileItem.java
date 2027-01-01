package com.conasg.modernwarfare.mc;

import com.conasg.modernwarfare.core.vehicle.Filling;
import com.conasg.modernwarfare.core.vehicle.PodKind;
import com.conasg.modernwarfare.mc.mortar.MortarEntity;
import com.conasg.modernwarfare.mc.vehicle.VehicleHowitzer;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.warhead.HighExplosiveWarhead;
import com.conasg.modernwarfare.core.warhead.MarkerWarhead;
import com.conasg.modernwarfare.core.warhead.Warhead;
import com.conasg.modernwarfare.mc.munition.MunitionConfig;
import com.conasg.modernwarfare.mc.munition.WarheadKind;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * A loadable cruise-missile round. The item <i>is</i> the warhead choice: each variant carries a
 * factory for its core {@link Warhead}, and a launch tube fires whichever round is loaded. New
 * warhead types are new items + a recipe — the launcher, entity, and guidance never change (the
 * warhead seam from design note D4, surfaced as craftable ammo).
 */
public class CruiseMissileItem extends Item {

    /**
     * Storm Shadow / SCALP-EG flight profile: ~4x drone cruise speed (80 blocks/s),
     * low nap-of-the-earth terrain-following clearance (9 blocks), crisp high-G pop-up & terminal dive.
     */
    public static final com.conasg.modernwarfare.core.MissileConfig STORM_SHADOW_CONFIG =
            com.conasg.modernwarfare.core.MissileConfig.builder()
                    .gravity(20.0)
                    .maxThrustAccel(44.8).dragCoeff(0.007)          // terminal speed = 80 blocks/s (4x drone)
                    .aeroTurnCoeff(0.12).maxLateralG(15.0)          // nimble terrain-hugging turns at 80 b/s
                    .ejectSpeed(20.0).ignitionDelay(3.0)            // thrown clear, slows, then lights
                    .clearanceHeight(100.0).tipOverTime(1.6)
                    .acquisitionExitSpeed(36.0)
                    .cruiseClearance(9.0).lookAhead(42.0)           // low-level nap-of-the-earth cruise
                    .maxClimbAngleRad(Math.toRadians(35))
                    .maxDescentAngleRad(Math.toRadians(25))
                    .terminalRange(110.0).popUpHeight(24.0).commitRange(28.0)
                    .hitRadius(2.2).maxFlightTime(90.0)
                    .build();

    private final Supplier<Warhead> warheadFactory;

    public CruiseMissileItem(Properties properties, Supplier<Warhead> warheadFactory) {
        super(properties);
        this.warheadFactory = warheadFactory;
    }

    /** A fresh warhead instance for this round. */
    public Warhead createWarhead() {
        return warheadFactory.get();
    }

    /** The airframe this round flies — Storm Shadow profile by default, overridden by slow airframes (OWA). */
    public com.conasg.modernwarfare.core.MissileConfig airframeConfig() {
        return STORM_SHADOW_CONFIG;
    }

    /** The entity this round spawns — overridden so a tube can fire airframe variants. */
    public CruiseMissileEntity spawnAirframe(net.minecraft.server.level.ServerLevel level) {
        return new CruiseMissileEntity(ModernWarfareRegistries.CRUISE_MISSILE, level);
    }

    /** The warhead a loaded round should detonate with (modular config overrides item default). */
    public static Warhead warheadOf(ItemStack stack) {
        MunitionConfig cfg = MunitionConfig.of(stack);
        WarheadKind primary = cfg.primaryWarheadKind();
        if (primary != null) {
            WarheadKind.AirframeKind airframe = MunitionConfig.airframeOf(stack);
            return primary.createWarhead(airframe == null ? WarheadKind.AirframeKind.CRUISE : airframe);
        }
        if (stack.is(ModernWarfareRegistries.GUIDED_ROCKET)) {
            return new HighExplosiveWarhead(PodKind.ROCKETS.power(), PodKind.ROCKETS.radius(), true);
        } else if (stack.is(ModernWarfareRegistries.TACTICAL_MISSILE)) {
            return new HighExplosiveWarhead(PodKind.MISSILE.power(), PodKind.MISSILE.radius(), true);
        } else if (stack.is(ModernWarfareRegistries.ARTILLERY_INCENDIARY_ROCKET)) {
            return Filling.INCENDIARY.rocket();
        } else if (stack.is(ModernWarfareRegistries.ARTILLERY_MINE_ROCKET)) {
            return Filling.MINES.rocket();
        } else if (stack.is(ModernWarfareRegistries.HOWITZER_SHELL)) {
            return VehicleHowitzer.warhead(ShellKind.HOWITZER);
        } else if (stack.is(ModernWarfareRegistries.MORTAR_ROUND)) {
            return MortarEntity.warhead(false);
        } else if (stack.is(ModernWarfareRegistries.MORTAR_INCENDIARY_ROUND)) {
            return MortarEntity.warhead(true);
        } else if (stack.is(ModernWarfareRegistries.HOWITZER_INCENDIARY_SHELL)) {
            return VehicleHowitzer.warhead(ShellKind.THERMITE);
        } else if (stack.is(ModernWarfareRegistries.HOWITZER_MINE_SHELL)) {
            return VehicleHowitzer.warhead(ShellKind.MINES);
        }
        return stack.getItem() instanceof CruiseMissileItem missile ? missile.createWarhead() : new MarkerWarhead();
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        WarheadKind.AirframeKind airframe = MunitionConfig.airframeOf(stack);
        if (airframe != null) {
            MunitionConfig.appendModularTooltip(stack, tooltip, airframe);
        } else {
            tooltip.accept(Component.translatable("tooltip.modern_warfare.missile.warhead",
                    Component.translatable(getDescriptionId() + ".warhead")));
        }
    }
}
