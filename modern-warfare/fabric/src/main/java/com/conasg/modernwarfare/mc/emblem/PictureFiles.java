package com.conasg.modernwarfare.mc.emblem;

import com.conasg.modernwarfare.core.emblem.Picture;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;

/** Reads PNG, JPG and BMP files: what a player drops onto the tablet, or the server's owner puts in its folder. */
public final class PictureFiles {
    /** As Java names them. It goes by what is in the file, not by the name of it. */
    private static final Set<String> KINDS = Set.of("png", "jpeg", "bmp");
    private static final long LARGEST_FILE = 32L << 20;
    private static final int LARGEST_SIDE = 16_384;
    /** Anything much larger only takes memory, as it ends up small. */
    private static final int ENOUGH = 1024;

    private PictureFiles() {
    }

    /** @throws IOException with a message that can be shown, if that is no picture or too large */
    public static Picture read(Path file) throws IOException {
        if (!Files.isRegularFile(file)) {
            throw new IOException("That is not a file");
        }
        if (Files.size(file) > LARGEST_FILE) {
            throw new IOException("That file is too large");
        }
        try (ImageInputStream in = ImageIO.createImageInputStream(file.toFile())) {
            Iterator<ImageReader> readers = in == null ? Collections.emptyIterator() : ImageIO.getImageReaders(in);
            while (readers.hasNext()) {
                ImageReader reader = readers.next();
                if (KINDS.contains(reader.getFormatName().toLowerCase(Locale.ROOT))) {
                    return read(reader, in);
                }
                reader.dispose();
            }
            throw new IOException("Use a PNG, JPG or BMP picture");
        }
    }

    private static Picture read(ImageReader reader, ImageInputStream in) throws IOException {
        BufferedImage image = null;
        try {
            reader.setInput(in, true, true);
            int width = reader.getWidth(0);
            int height = reader.getHeight(0);
            if (width <= LARGEST_SIDE && height <= LARGEST_SIDE) {
                ImageReadParam how = reader.getDefaultReadParam();
                int skip = Math.max(1, Math.min(width, height) / ENOUGH);
                how.setSourceSubsampling(skip, skip, 0, 0);
                image = reader.read(0, how);
            }
        } catch (IOException | RuntimeException e) {
            throw new IOException("That picture cannot be read", e); // What Java says of it is of no use to a player
        } finally {
            reader.dispose();
        }
        if (image == null) {
            throw new IOException("That picture is too large");
        }
        return new Picture(image.getWidth(), image.getHeight(),
                image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth()));
    }
}
