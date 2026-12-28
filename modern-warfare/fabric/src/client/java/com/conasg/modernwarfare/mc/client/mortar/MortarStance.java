package com.conasg.modernwarfare.mc.client.mortar;

import com.conasg.modernwarfare.mc.mortar.MortarEntity;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;

import java.util.HashMap;
import java.util.Map;

/** Whoever is at a mortar's sight bends down to it with both hands on the wheels. */
public final class MortarStance {

    private static final RenderStateDataKey<Boolean> POSE = RenderStateDataKey.create(() -> "modern_warfare mortar stance");
    /** Which players work a mortar, and when it was last seen. */
    private static final Map<Integer, Long> AT_WORK = new HashMap<>();

    private MortarStance() {
    }

    static void works(MortarEntity mortar) {
        if (mortar.gunner() >= 0) {
            AT_WORK.put(mortar.gunner(), mortar.level().getGameTime());
        }
    }

    public static void clear() {
        AT_WORK.clear();
    }

    public static void mark(Avatar avatar, AvatarRenderState state) {
        Long seen = AT_WORK.get(avatar.getId());
        long now = avatar.level().getGameTime();
        boolean busy = seen != null && Math.abs(now - seen) <= 2;
        if (seen != null && !busy) {
            AT_WORK.remove(avatar.getId());
        }
        state.setData(POSE, busy);
        if (busy) {
            state.isCrouching = true;
            state.rightHandItemState.clear();
            state.leftHandItemState.clear();
        }
    }

    public static void pose(PlayerModel model, AvatarRenderState state) {
        if (!state.getDataOrDefault(POSE, false)) {
            return;
        }
        float turns = Mth.sin(state.ageInTicks * 0.25f) * 0.08f;
        model.rightArm.xRot = -0.95f + turns;
        model.leftArm.xRot = -0.95f - turns;
        model.rightArm.yRot = -0.25f;
        model.leftArm.yRot = 0.25f;
        model.rightArm.zRot = 0;
        model.leftArm.zRot = 0;
    }
}
