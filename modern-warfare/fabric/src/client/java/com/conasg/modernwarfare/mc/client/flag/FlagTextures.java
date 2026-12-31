package com.conasg.modernwarfare.mc.client.flag;

import com.conasg.modernwarfare.core.emblem.BannerCloth;
import com.conasg.modernwarfare.core.emblem.Emblem;
import com.conasg.modernwarfare.core.emblem.EmblemKind;
import com.conasg.modernwarfare.core.emblem.Picture;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.emblem.ClientEmblems;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/** Flags on the graphics card, made when first seen. Each also in smaller sizes, or it would flicker when far away. */
public final class FlagTextures {
    /** Halved this often at most. */
    public static final int SMALLEST = 3;
    private static final long UNUSED_MS = 60_000;

    private record Key(Emblem emblem, boolean banner, int halved) {
    }

    private static final class Entry {
        private final Identifier id;
        private long lastUsed;

        private Entry(Identifier id) {
            this.id = id;
        }
    }

    private static final Map<Key, Entry> ENTRIES = new HashMap<>();
    private static int made;

    private FlagTextures() {
    }

    /** Null while the picture is on its way. */
    @Nullable
    public static Identifier get(Emblem emblem, boolean banner, int halved) {
        Key key = new Key(emblem, banner, halved);
        Entry entry = ENTRIES.get(key);
        long now = System.currentTimeMillis();
        if (entry == null) {
            Picture picture = picture(emblem, banner);
            if (picture == null) {
                return null;
            }
            forget(now - UNUSED_MS);
            entry = new Entry(upload(halved == 0 ? picture : picture.scaled(picture.width() >> halved)));
            ENTRIES.put(key, entry);
        }
        entry.lastUsed = now;
        return entry.id;
    }

    @Nullable
    private static Picture picture(Emblem emblem, boolean banner) {
        if (banner && emblem instanceof Emblem.Design design) {
            return BannerCloth.of(design);
        }
        Picture flag = ClientEmblems.picture(EmblemKind.FLAG, emblem);
        return flag == null || !banner ? flag : BannerCloth.of(flag);
    }

    private static Identifier upload(Picture picture) {
        NativeImage image = new NativeImage(picture.width(), picture.height(), false);
        for (int i = 0; i < picture.dots().length; i++) {
            image.setPixel(i % picture.width(), i / picture.width(), picture.dots()[i]);
        }
        Identifier id = ModernWarfare.id("dynamic/flag_" + made++);
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, image));
        return id;
    }

    private static void forget(long before) {
        ENTRIES.values().removeIf(entry -> {
            if (entry.lastUsed >= before) {
                return false;
            }
            Minecraft.getInstance().getTextureManager().release(entry.id);
            return true;
        });
    }

    public static void clear() {
        forget(Long.MAX_VALUE);
    }
}
