package com.conasg.modernwarfare.mc.client.jammer;

import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.client.gun.GunHands;
import com.conasg.modernwarfare.mc.jammer.DroneJamming;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** The quiet hum of a jammer that is on. It swells and dies away, so that a quick pull is no click. */
public final class JammerSound extends AbstractTickableSoundInstance {

    private static final float LOUD = 0.34f;
    private static final float SWELLS = 1 / 5f;
    private static final float SINKS = 1 / 7f;
    private static final Map<UUID, JammerSound> PLAYING = new HashMap<>();

    private final Player player;
    private float level;

    private JammerSound(Player player) {
        super(ModernWarfareSounds.JAMMER_HUM, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
        this.player = player;
        looping = true;
        delay = 0;
        volume = 0.01f;
        pitch = 0.94f;
        follow();
    }

    /** Whether this player's jammer is on. The one in our own hands answers at once. */
    public static boolean isOn(Player player) {
        return player == Minecraft.getInstance().player ? GunHands.isTransmitting() : DroneJamming.isOn(player);
    }

    public static void tick(Minecraft mc) {
        PLAYING.values().removeIf(JammerSound::isStopped);
        if (mc.level == null) {
            return;
        }
        for (Player player : mc.level.players()) {
            if (isOn(player) && !PLAYING.containsKey(player.getUUID())) {
                JammerSound sound = new JammerSound(player);
                PLAYING.put(player.getUUID(), sound);
                mc.getSoundManager().play(sound);
            }
        }
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    @Override
    public void tick() {
        level = player.isRemoved() ? 0 : Math.clamp(level + (isOn(player) ? SWELLS : -SINKS), 0f, 1f);
        if (level <= 0) {
            stop();
            return;
        }
        volume = LOUD * level;
        pitch = 0.94f + 0.06f * level;
        follow();
    }

    private void follow() {
        x = player.getX();
        y = player.getEyeY() - 0.2;
        z = player.getZ();
    }
}
