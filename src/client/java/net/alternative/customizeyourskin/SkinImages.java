package net.alternative.customizeyourskin;

import java.awt.AlphaComposite;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.BitSet;
import java.util.EnumMap;
import net.alternative.customizeyourskin.Wardrobe.Category;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

final class SkinImages {
    // Inspect dimensions before allocating pixels for a user-selected file.
    static BufferedImage read(InputStream stream) throws IOException {
        try (var input = new MemoryCacheImageInputStream(stream)) {
            var reader = ImageIO.getImageReadersByFormatName("png").next();
            try {
                reader.setInput(input, true, true);
                if (reader.getWidth(0) != 64 || reader.getHeight(0) != 64)
                    throw new IOException("Expected a 64x64 PNG");
                return reader.read(0);
            } finally {
                reader.dispose();
            }
        }
    }

    static BufferedImage compose(BufferedImage base, EnumMap<Category, BufferedImage> layers, BitSet hair, boolean slim) {
        var layout = SkinLayout.body(slim);
        var image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            graphics.setComposite(AlphaComposite.Src);
            graphics.drawImage(base, 0, 0, null);
            graphics.setComposite(AlphaComposite.SrcOver);
            for (var entry : layers.entrySet()) {
                var layer = entry.getValue();
                var slot = entry.getKey();
                // The suit hood and head accessories retain priority over hair.
                int protectFrom = switch (slot) {
                    case ACCESSORIES, GLASSES, HATS -> 4096;
                    case SUITS -> 16 * 64;
                    default -> 0;
                };
                layer = keepHair(layer, hair, protectFrom);
                clearCoveredOverlay(image, layer, layout, hair, protectFrom);
                graphics.drawImage(layer, 0, 0, null);
            }
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static BufferedImage keepHair(BufferedImage layer, BitSet hair, int protectFrom) {
        int first = hair.nextSetBit(protectFrom);
        if (first < 0) return layer;
        var copy = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        int[] data = layer.getRGB(0, 0, 64, 64, null, 0, 64);
        for (int i = first; i >= 0; i = hair.nextSetBit(i + 1)) data[i] = 0;
        copy.setRGB(0, 0, 64, 64, data, 0, 64);
        return copy;
    }

    // The outer surface sits above every inner layer, regardless of drawing order.
    // Clear only old details, then draw the incoming garment with its own trim.
    private static void clearCoveredOverlay(BufferedImage result, BufferedImage layer,
                                            SkinLayout layout, BitSet hair, int protectFrom) {
        for (int i = layout.nextInner(0); i >= 0; i = layout.nextInner(i + 1)) {
            // Some otherwise solid seams in the bundled PNGs have alpha 254.
            if ((layer.getRGB(i % 64, i / 64) >>> 24) < 254) continue;
            int outer = layout.overlay(i);
            if (outer >= protectFrom && hair.get(outer)) continue;
            result.setRGB(outer % 64, outer / 64, 0);
        }
    }

    static byte[] png(BufferedImage image) throws IOException {
        var output = new ByteArrayOutputStream();
        if (!ImageIO.write(image, "png", output)) throw new IOException("No PNG encoder");
        return output.toByteArray();
    }
}
