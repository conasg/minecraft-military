package com.conasg.modernwarfare.mc;

import com.conasg.modernwarfare.mc.munition.MunitionConfig;
import com.conasg.modernwarfare.mc.munition.WarheadKind;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.Vec3;

import java.util.function.Consumer;

/**
 * A packed FPV quadcopter: use on the ground to deploy the airframe (rotors off, waiting for a
 * controller). Sneak-click the deployed drone with an empty hand to pack it back up.
 */
public class DroneItem extends Item {

    private final DroneType type;
    public DroneItem(Properties properties, DroneType type) {
        super(properties);
        this.type = type;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (!(context.getLevel() instanceof ServerLevel server)) {
            return InteractionResult.SUCCESS;
        }
        BlockPos above = context.getClickedPos().relative(context.getClickedFace());
        DroneEntity drone = new DroneEntity(ModernWarfareRegistries.DRONE, server);
        drone.setDroneType(type);
        MunitionConfig cfg = MunitionConfig.of(context.getItemInHand());
        drone.setEccmHardened(cfg.eccm());
        drone.setCommsLink(cfg.comms());
        drone.setHasThermalOptics(cfg.thermal());
        String deployerTeam = context.getPlayer() != null
                ? com.conasg.modernwarfare.mc.team.TeamManager.teamIdOf(context.getPlayer())
                : "";
        if (!deployerTeam.isEmpty()) {
            drone.setOwnerTeamId(deployerTeam);
        }
        if (cfg.hasIff()) {
            String code = cfg.iffCode();
            if ((TransponderItem.TEAM_IFF_MARKER.equals(code) || code.startsWith("t_")) && !deployerTeam.isEmpty()) {
                drone.setIffCode(deployerTeam);
            } else {
                drone.setIffCode(code);
            }
        }
        Vec3 at = Vec3.atBottomCenterOf(above);
        drone.setPos(at.x, at.y, at.z);
        server.addFreshEntity(drone);
        if (context.getPlayer() == null || !context.getPlayer().getAbilities().instabuild) {
            context.getItemInHand().shrink(1);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("tooltip.modern_warfare.drone.role."
                + type.name().toLowerCase(java.util.Locale.ROOT)));
        MunitionConfig.appendModularTooltip(stack, tooltip, WarheadKind.AirframeKind.FPV_DRONE);
        tooltip.accept(Component.translatable("tooltip.modern_warfare.drone.instructions"));
    }
}
