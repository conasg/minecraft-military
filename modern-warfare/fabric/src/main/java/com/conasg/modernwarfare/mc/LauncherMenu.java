package com.conasg.modernwarfare.mc;

import com.conasg.modernwarfare.mc.inventory.AbstractMagazineMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** Container menu for cruise and ballistic launch tubes. */
public class LauncherMenu extends AbstractMagazineMenu {

    private static final int AMMO_SLOTS = 1;

    public LauncherMenu(int containerId, Inventory playerInventory, BlockPos pos) {
        super(ModernWarfareRegistries.LAUNCHER_MENU, containerId, playerInventory, pos,
                magazine(playerInventory.player.level(), pos), AMMO_SLOTS, 80);
    }

    @Override
    public boolean stillValid(Player player) {
        return access.evaluate((level, pos) ->
                level.getBlockState(pos).getBlock() instanceof LauncherBlock
                        && player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 64.0,
                true);
    }

    @Nullable
    private static Container magazine(Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof LauncherBlockEntity tube
                ? tube.magazine() : null;
    }
}
