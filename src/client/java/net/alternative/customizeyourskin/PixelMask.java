package net.alternative.customizeyourskin;

import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.Deque;

// Indices use the original 64 x 64 PNG coordinates, independent of preview zoom.
final class PixelMask {
    enum Tool { BRUSH, ERASER, FILL, PICK }
    enum Layer { BOTH, INNER, OUTER }
    private final BufferedImage base;
    private final SkinLayout layout;
    private final Deque<BitSet> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private BitSet pixels, before;
    private int previous = -1;
    private boolean erase;

    private PixelMask(BufferedImage base, BitSet saved, SkinLayout layout) {
        this.layout = layout;
        this.base = base;
        pixels = (BitSet)saved.clone();
    }

    static PixelMask eyes(BufferedImage base, BitSet saved) {
        var mask = new PixelMask(base, saved, SkinLayout.FACE);
        for (int i = mask.pixels.nextSetBit(0); i >= 0; i = mask.pixels.nextSetBit(i + 1))
            if (!mask.valid(i)) mask.pixels.clear(i);
        return mask;
    }

    PixelMask(BufferedImage base, boolean slim, BitSet saved) {
        this(base, saved, SkinLayout.body(slim));
    }

    boolean visible(int i, Layer layer) {
        return layout.contains(i) && (layer == Layer.BOTH || layout.isInner(i) == (layer == Layer.INNER));
    }

    private int color(int i) { return base.getRGB(i % 64, i / 64); }
    private boolean valid(int i) { return layout.contains(i) && (color(i) >>> 24) != 0; }
    boolean selected(int i) { return pixels.get(i); }
    int count() { return pixels.cardinality(); }
    BitSet snapshot() { return (BitSet)pixels.clone(); }
    BufferedImage extract() {
        var image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        for (int i = pixels.nextSetBit(0); i >= 0; i = pixels.nextSetBit(i + 1))
            if (valid(i)) image.setRGB(i % 64, i / 64, color(i));
        return image;
    }
    boolean canUndo() { return !undo.isEmpty(); }
    boolean canRedo() { return !redo.isEmpty(); }

    void begin(int i, Tool tool, Layer layer) {
        finish();
        if (!valid(i) || !visible(i, layer)) return;
        before = snapshot();
        if (tool == Tool.FILL || tool == Tool.PICK) {
            selectColor(i, tool == Tool.FILL);
            finish();
        } else {
            erase = tool == Tool.ERASER;
            drag(i, layer);
        }
    }

    // Interpolate across fast mouse movements so strokes have no skipped pixels.
    void drag(int i, Layer layer) {
        if (before == null) return;
        if (i < 0) { previous = -1; return; }
        if (previous < 0) previous = i;
        int x = previous % 64, y = previous / 64;
        int dx = i % 64 - x, dy = i / 64 - y;
        int n = Math.max(1, Math.max(Math.abs(dx), Math.abs(dy)));
        for (int k = 0; k <= n; k++) {
            int p = (y + Math.round((float)dy * k / n)) * 64 + x + Math.round((float)dx * k / n);
            if (valid(p) && visible(p, layer)) pixels.set(p, !erase);
        }
        previous = i;
    }

    private void selectColor(int start, boolean connected) {
        // Don't cross UV seams into a different limb or layer.
        var pending = new ArrayDeque<Integer>();
        var visited = new BitSet();
        if (connected) pending.add(start);
        else for (int i = 0; i < 4096; i++) if (layout.sameSurface(i, start)) pending.add(i);
        while (!pending.isEmpty()) {
            int i = pending.remove();
            if (i < 0 || i >= 4096 || visited.get(i)) continue;
            visited.set(i);
            if (!layout.sameSurface(i, start) || color(i) != color(start)) continue;
            pixels.set(i);
            if (connected) {
                if (i % 64 != 0) pending.add(i - 1);
                if (i % 64 != 63) pending.add(i + 1);
                pending.add(i - 64);
                pending.add(i + 64);
            }
        }
    }

    void finish() {
        if (before != null && !pixels.equals(before)) {
            if (undo.size() >= 100) undo.removeLast();
            undo.push(before);
            redo.clear();
        }
        before = null;
        previous = -1;
    }

    void clear() {
        finish();
        before = snapshot();
        pixels.clear();
        finish();
    }

    void history(boolean forward) {
        finish();
        var from = forward ? redo : undo;
        if (from.isEmpty()) return;
        (forward ? undo : redo).push(pixels);
        pixels = from.pop();
    }

    // An inner strand must also be visible through the jacket/second skin layer.
    BitSet protectedPixels() {
        var result = new BitSet();
        for (int i = pixels.nextSetBit(0); i >= 0; i = pixels.nextSetBit(i + 1)) {
            if (!valid(i)) continue;
            result.set(i);
            if (layout.isInner(i)) result.set(layout.overlay(i));
        }
        return result;
    }

    BufferedImage highlighted() {
        var image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < 4096; i++) {
            int rgb = color(i);
            if (selected(i) && valid(i))
                rgb = 0xff000000 | (((rgb & 0xfefefe) >>> 1) + 0x007f75);
            image.setRGB(i % 64, i / 64, rgb);
        }
        return image;
    }
}
