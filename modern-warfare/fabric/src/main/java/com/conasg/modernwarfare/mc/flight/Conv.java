package com.conasg.modernwarfare.mc.flight;

/** Tiny converters between the pure-Java core's {@code Vec3} and Minecraft's {@code Vec3}
 * (same name, different packages — keep the conversion in one place). */
public final class Conv {

    private Conv() {
    }

    public static com.conasg.modernwarfare.core.math.Vec3 core(net.minecraft.world.phys.Vec3 v) {
        return new com.conasg.modernwarfare.core.math.Vec3(v.x, v.y, v.z);
    }

    public static net.minecraft.world.phys.Vec3 mc(com.conasg.modernwarfare.core.math.Vec3 v) {
        return new net.minecraft.world.phys.Vec3(v.x(), v.y(), v.z());
    }
}
