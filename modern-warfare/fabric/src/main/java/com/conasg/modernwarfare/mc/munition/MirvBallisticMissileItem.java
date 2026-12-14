package com.conasg.modernwarfare.mc.munition;

import com.conasg.modernwarfare.core.warhead.InertWarhead;
import com.conasg.modernwarfare.mc.BallisticMissileItem;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.function.Consumer;

/**
 * Modular MIRV (Multiple Independently-targetable Reentry Vehicle) ballistic missile airframe.
 * Accepts up to 6 RV warheads (mixing live payloads with cheap Dummy decoys) plus an optional MaRV
 * terminal evasion module at the ModernWarfare Assembly Bench.
 */
public final class MirvBallisticMissileItem extends BallisticMissileItem {

    public MirvBallisticMissileItem(Properties properties) {
        super(properties, InertWarhead::new);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        MunitionConfig.appendModularTooltip(stack, tooltip, WarheadKind.AirframeKind.MIRV);
    }
}
