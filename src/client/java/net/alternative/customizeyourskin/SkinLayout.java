package net.alternative.customizeyourskin;

import java.util.BitSet;

// Shared 64x64 UV layout for the mask editor and skin compositor.
final class SkinLayout {
    private static final SkinLayout WIDE = new SkinLayout(4);
    private static final SkinLayout SLIM = new SkinLayout(3);
    static final SkinLayout FACE = new SkinLayout();

    private record Part(int x, int y, int width, int depth, int height, int offset) {}
    private final Part[] parts = new Part[4096];
    private final BitSet inner = new BitSet();

    static SkinLayout body(boolean slim) { return slim ? SLIM : WIDE; }

    // The eyes tab exposes only the front 8x8 face and its overlay.
    private SkinLayout() {
        var face = new Part(8, 8, 8, 0, 8, 32);
        for (int y = 8; y < 16; y++)
            for (int x = 8; x < 16; x++) pair(y * 64 + x, face);
    }

    private SkinLayout(int armWidth) {
        register(new Part(0, 0, 8, 8, 8, 32));             // head
        register(new Part(0, 16, 4, 4, 12, 16 * 64));      // right leg
        register(new Part(16, 16, 8, 4, 12, 16 * 64));     // torso
        register(new Part(40, 16, armWidth, 4, 12, 16 * 64));
        register(new Part(16, 48, 4, 4, 12, -16));         // left leg
        register(new Part(32, 48, armWidth, 4, 12, 16));
    }

    private void register(Part part) {
        for (int y = 0; y < part.depth + part.height; y++) {
            // Top and bottom faces share a row above the four sides.
            int from = y < part.depth ? part.depth : 0;
            int end = y < part.depth ? part.depth + 2 * part.width : 2 * (part.width + part.depth);
            for (int x = from; x < end; x++) pair((part.y + y) * 64 + part.x + x, part);
        }
    }

    private void pair(int i, Part part) {
        parts[i] = parts[i + part.offset] = part;
        inner.set(i);
    }

    boolean contains(int i) { return i >= 0 && i < parts.length && parts[i] != null; }
    boolean isInner(int i) { return inner.get(i); }
    int nextInner(int from) { return inner.nextSetBit(from); }
    int overlay(int i) { return i + parts[i].offset; }
    boolean sameSurface(int a, int b) { return parts[a] == parts[b] && inner.get(a) == inner.get(b); }
}
