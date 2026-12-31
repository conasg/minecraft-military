package com.conasg.modernwarfare.mc.client.ui;

import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.sdl.SDLDialog;
import org.lwjgl.sdl.SDL_DialogFileCallback;
import org.lwjgl.sdl.SDL_DialogFileFilter;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.function.Consumer;

/** The computer's own window for choosing a file, here for one picture. The game runs on behind it. */
public final class PictureChooser {
    private static final Logger LOGGER = LoggerFactory.getLogger(PictureChooser.class);
    /** Both must last until the window is closed, whenever that is, so they are made once and kept. */
    private static final SDL_DialogFileCallback ANSWER = SDL_DialogFileCallback.create((user, files, filter) -> answered(files));
    private static final SDL_DialogFileFilter.Buffer PICTURES = SDL_DialogFileFilter.calloc(1);
    @Nullable
    private static Request waiting;

    static {
        PICTURES.get(0).set(MemoryUtil.memUTF8("Pictures (PNG, JPG, BMP)"), MemoryUtil.memUTF8("png;jpg;jpeg;bmp"));
    }

    private PictureChooser() {
    }

    private record Request(Consumer<Path> chosen, Runnable failed) {
    }

    /**
     * Opens it, unless it is open already. The answer comes later, on the game's own thread.
     *
     * @param chosen gets the file, and nothing if they change their mind
     * @param failed if this computer cannot show such a window
     */
    public static void open(Consumer<Path> chosen, Runnable failed) {
        if (waiting != null) {
            return;
        }
        waiting = new Request(chosen, failed);
        SDLDialog.SDL_ShowOpenFileDialog(ANSWER, MemoryUtil.NULL, Minecraft.getInstance().getWindow().handle(), PICTURES,
                (CharSequence) null, false);
    }

    /** On some computers this comes on another thread, and the names are gone once it returns. */
    private static void answered(long files) {
        boolean works = files != MemoryUtil.NULL;
        long first = works ? MemoryUtil.memGetAddress(files) : MemoryUtil.NULL;
        String name = first == MemoryUtil.NULL ? null : MemoryUtil.memUTF8(first);
        Minecraft.getInstance().execute(() -> finish(works, name));
    }

    private static void finish(boolean works, @Nullable String name) {
        Request request = waiting;
        waiting = null;
        if (request == null) {
            return;
        }
        if (!works) {
            request.failed.run();
        } else if (name != null) {
            try {
                request.chosen.accept(Path.of(name));
            } catch (InvalidPathException e) {
                LOGGER.warn("Cannot use the chosen file", e);
                request.failed.run();
            }
        }
    }
}
