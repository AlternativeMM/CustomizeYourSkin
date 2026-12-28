package net.alternative.customizeyourskin;

import java.awt.image.BufferedImage;
import java.util.BitSet;

final class GlassesFit {
    private GlassesFit() {}

    // The front of the head occupies rows 8..15 on both UV layers.
    static int eyeRow(BitSet eyes) {
        if (eyes.isEmpty()) return -1;
        int top = eyes.nextSetBit(0) / 64;
        int bottom = (eyes.length() - 1) / 64;
        return (top + bottom) / 2;
    }

    static BufferedImage align(BufferedImage source, BitSet eyes) {
        int target = eyeRow(eyes);
        if (target < 0) return source;

        int first = 16, last = 7, lensTop = 16, lensBottom = 7;
        for (int y = 8; y < 16; y++) {
            for (int x = 0; x < 64; x++) {
                // Old glasses have near-invisible stray pixels outside their frame.
                if ((source.getRGB(x, y) >>> 24) < 10) continue;
                first = Math.min(first, y);
                last = Math.max(last, y);
                if (x >= 40 && x < 48) {
                    lensTop = Math.min(lensTop, y);
                    lensBottom = Math.max(lensBottom, y);
                }
            }
        }
        if (lensTop > lensBottom) {
            // Custom frames can be painted on the inner face only.
            for (int y = 8; y < 16; y++) for (int x = 8; x < 16; x++) {
                if ((source.getRGB(x, y) >>> 24) < 10) continue;
                lensTop = Math.min(lensTop, y);
                lensBottom = Math.max(lensBottom, y);
            }
        }
        if (lensTop > lensBottom) return source;
        // Use the upper row for a single-pixel eye.
        int delta = Math.clamp(target - (lensTop + lensBottom) / 2, 8 - first, 15 - last);
        if (delta == 0) return source;

        // Move lenses, temples and rear strap together. Do not wrap into the torso.
        var result = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                int pixel = source.getRGB(x, y);
                if (y < 8 || y >= 16) result.setRGB(x, y, pixel);
                else if ((pixel >>> 24) >= 10) result.setRGB(x, y + delta, pixel);
            }
        }
        return result;
    }
}
