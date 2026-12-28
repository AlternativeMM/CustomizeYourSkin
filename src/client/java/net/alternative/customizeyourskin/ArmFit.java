package net.alternative.customizeyourskin;

import java.awt.image.BufferedImage;
import java.util.BitSet;

// Work only from the original PNG. The same source coordinates drive the hair mask.
final class ArmFit {
    private static final int[] ORIGINS = {16 * 64 + 40, 32 * 64 + 40, 48 * 64 + 32, 48 * 64 + 48};
    record Result(BufferedImage image, BitSet mask) {}

    static boolean wide(BufferedImage source) {
        // The last two texels on the ends and on the back are unused on Alex.
        // A few exported PNGs have nearly transparent noise in the padding.
        for (int origin : ORIGINS) {
            for (int y = 0; y < 16; y++) {
                int x = origin % 64 + (y < 4 ? 10 : 14);
                int row = origin / 64 + y;
                if ((source.getRGB(x, row) >>> 24) >= 16 || (source.getRGB(x + 1, row) >>> 24) >= 16)
                    return true;
            }
        }
        return false;
    }

    static BufferedImage fit(BufferedImage source, CustomStore.Model model, boolean slim) {
        if (!slim || model == CustomStore.Model.SLIM || model == CustomStore.Model.BOTH && !wide(source))
            return source;
        return narrow(source, new BitSet()).image();
    }

    private final int[] source, pixels;
    private final BitSet marked, mask;

    private ArmFit(BufferedImage image, BitSet marked) {
        source = image.getRGB(0, 0, 64, 64, null, 0, 64);
        pixels = source.clone();
        this.marked = marked;
        mask = (BitSet)marked.clone();
    }

    static Result narrow(BufferedImage image, BitSet marked) {
        var fit = new ArmFit(image, marked);
        for (int origin : ORIGINS) fit.arm(origin);
        var result = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        result.setRGB(0, 0, 64, 64, fit.pixels, 0, 64);
        return new Result(result, fit.mask);
    }

    private void arm(int origin) {
        boolean left = origin / 64 == 48;
        for (int y = 0; y < 16; y++) {
            int row = origin + y * 64;
            int end;
            if (y < 4) {
                face(row + 4, row + 4, left); // top
                face(row + 8, row + 7, left); // bottom
                end = row + 10;
            } else {
                // The first side is unchanged. Move the opposite side intact.
                face(row + 4, row + 4, left);
                for (int i = 0; i < 4; i++) copy(row + 8 + i, row + 7 + i);
                face(row + 12, row + 11, !left);
                end = row + 14;
            }
            pixels[end] = pixels[end + 1] = 0;
            mask.clear(end, end + 2);
        }
    }

    private void copy(int from, int to) {
        pixels[to] = source[from];
        mask.set(to, marked.get(from));
    }

    // Keep both seams. Prefer a marked strand, then visible detail, then the
    // higher-contrast middle texel. Mirror ties to keep symmetrical sleeves.
    private void face(int from, int to, boolean preferRight) {
        int a = from + 1, b = from + 2;
        int l = detail(a, from), r = detail(b, from + 3);
        copy(from, to);
        copy(r > l || r == l && preferRight ? b : a, to + 1);
        copy(from + 3, to + 2);
    }

    private int detail(int i, int edge) {
        int color = source[i], adjacent = source[edge];
        int alpha = color >>> 24;
        int score = marked.get(i) ? 4096 : 0;
        if (alpha < 16) return score + alpha;
        score += 1024 + Math.abs(alpha - (adjacent >>> 24));
        if ((adjacent >>> 24) >= 16)
            for (int shift = 0; shift < 24; shift += 8)
                score += Math.abs((color >> shift & 255) - (adjacent >> shift & 255));
        return score;
    }
}
