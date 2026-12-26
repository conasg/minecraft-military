package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.munition.MunitionConfig;
import com.conasg.modernwarfare.mc.munition.WarheadKind;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Which items go on a vehicle as what. Some of a plane's weapons are the same rounds that launchers on the ground fire. */
final class Stores {

    /** What a vehicle comes with when it is filled up at once: plain high explosive. */
    static final MunitionConfig PLAIN = new MunitionConfig(List.of(WarheadKind.HE), false, false, false, false);

    private Stores() {
    }

    @Nullable
    static ShellKind kindOf(ItemStack stack) {
        return stack.getItem() instanceof ShellBoxItem box ? box.kind()
                : stack.is(ModernWarfareRegistries.INTERCEPTOR_ROCKET_ITEM) ? ShellKind.SEEKER
                : stack.is(ModernWarfareRegistries.MISSILE_ITEM) ? ShellKind.CRUISE
                : stack.is(ModernWarfareRegistries.GRAVITY_BOMB_ITEM) ? ShellKind.BOMB : null;
    }

    /** Whether each of a kind was put together at the Assembly Bench, and has to be remembered by itself. */
    static boolean isModular(ShellKind kind) {
        return kind == ShellKind.CRUISE || kind == ShellKind.BOMB;
    }

    static ItemStack stack(ShellKind kind, int count) {
        return switch (kind) {
            case SEEKER -> new ItemStack(ModernWarfareRegistries.INTERCEPTOR_ROCKET_ITEM, count);
            case CRUISE -> new ItemStack(ModernWarfareRegistries.MISSILE_ITEM, count);
            case BOMB -> new ItemStack(ModernWarfareRegistries.GRAVITY_BOMB_ITEM, count);
            default -> new ItemStack(ShellBoxItem.of(kind), count);
        };
    }

    static ItemStack stack(ShellKind kind, MunitionConfig config) {
        ItemStack one = stack(kind, 1);
        MunitionConfig.write(one, config);
        return one;
    }
}
