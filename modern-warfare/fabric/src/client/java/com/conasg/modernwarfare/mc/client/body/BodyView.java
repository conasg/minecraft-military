package com.conasg.modernwarfare.mc.client.body;

import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.body.Bodies;
import com.conasg.modernwarfare.mc.body.BodyEntity;
import com.conasg.modernwarfare.mc.client.ragdoll.RagdollView;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/** What the player sees of bodies, and how they look for what is on one. */
public final class BodyView {

    /** The bodies of those who have not respawned yet, by the number of the player. */
    private static final Map<Integer, BodyEntity> FRESH = new HashMap<>();

    private BodyView() {
    }

    public static void register() {
        EntityRenderers.register(ModernWarfareRegistries.BODY, BodyRenderer::new);
        MenuScreens.register(ModernWarfareRegistries.BODY_MENU, BodyScreen::new);
        ClientTickEvents.END_CLIENT_TICK.register(BodyView::tick);
    }

    private static void tick(Minecraft mc) {
        FRESH.clear();
        if (mc.level == null) {
            return;
        }
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof BodyEntity body && body.ownerId() >= 0) {
                FRESH.put(body.ownerId(), body);
            }
        }
    }

    /** The body of a dead player who still looks at their screen, or null. */
    @Nullable
    public static BodyEntity of(Entity player) {
        BodyEntity body = player.isAlive() ? null : FRESH.get(player.getId());
        return body == null || body.isRemoved() || body.lies() == null ? null : body;
    }

    /** Somebody dead is drawn as their body. Only through their own eyes they still are themself, without a head in the way. */
    public static boolean isReplaced(Entity entity) {
        return entity instanceof Player && of(entity) != null && !isOwnEyes(entity.getId());
    }

    static boolean isOwnEyes(int owner) {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.getId() == owner && !mc.player.isAlive() && mc.getCameraEntity() == mc.player && mc.options.getCameraType().isFirstPerson();
    }

    /** @return whether the click was for a body */
    public static boolean press() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !player.isAlive() || player.isSpectator() || player.isPassenger() || player.isShiftKeyDown() || player.isUsingItem()
                || RagdollView.isOwn() || mc.getCameraEntity() != player) {
            return false;
        }
        BodyEntity body = Bodies.aimedAt(player);
        if (body == null || !body.isSearchable()) {
            return false;
        }
        ClientPlayNetworking.send(new Bodies.Search(body.getId()));
        return true;
    }
}
