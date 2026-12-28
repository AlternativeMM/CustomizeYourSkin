package net.alternative.customizeyourskin;

import java.awt.image.BufferedImage;
import net.alternative.customizeyourskin.Wardrobe.Category;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.rendertype.RenderTypes;

// Use the same model, UVs, outer layers and lighting as PlayerSkinWidget.
final class GarmentIcon implements AutoCloseable {
    private final SkinTexture texture;
    private Model.Simple model;
    private float span, yaw;

    GarmentIcon(String name) { texture = new SkinTexture(name); }

    void update(BufferedImage layer, Category category, boolean slim) {
        var layout = SkinLayout.body(slim);
        int legTop = category == Category.SHOES ? shoeTop(layer) : 12;
        texture.update(mannequin(layer, layout, legTop), slim);

        var root = Minecraft.getInstance().getEntityModels().bakeLayer(
                slim ? ModelLayers.PLAYER_SLIM : ModelLayers.PLAYER);
        boolean full = category == Category.SUITS;
        boolean head = full || category == Category.HATS || category == Category.GLASSES;
        boolean body = full || category == Category.OUTERWEAR || category == Category.SHIRTS;
        boolean leftArm = body, rightArm = body;
        boolean legs = full || category == Category.PANTS || category == Category.SHOES;
        if (category == Category.ACCESSORIES) {
            // Frame a chain on the torso and a watch on the arms, without the whole player.
            for (int i = layout.nextInner(0); i >= 0; i = layout.nextInner(i + 1)) {
                int outer = layout.overlay(i);
                if (((layer.getRGB(i % 64, i / 64) | layer.getRGB(outer % 64, outer / 64)) >>> 24) < 16) continue;
                if (i < 16 * 64) head = true;
                else if (layout.sameSurface(i, 20 * 64 + 20)) body = true;
                else if (layout.sameSurface(i, 20 * 64 + 44)) rightArm = true;
                else if (layout.sameSurface(i, 52 * 64 + 36)) leftArm = true;
                else legs = true;
            }
            if (!head && !body && !leftArm && !rightArm && !legs) head = body = leftArm = rightArm = legs = true;
        }
        boolean singleArm = leftArm != rightArm && !head && !body && !legs;
        boolean arms = leftArm || rightArm;
        root.getChild("head").visible = head;
        root.getChild("body").visible = body || (arms && !singleArm);
        root.getChild("left_arm").visible = leftArm;
        root.getChild("right_arm").visible = rightArm;
        root.getChild("left_leg").visible = root.getChild("right_leg").visible = legs;
        if (singleArm) {
            root.x += (leftArm ? -1 : 1) * (slim ? 5.5f : 6);
        } else if (arms) {
            root.getChild("left_arm").zRot = -.12f;
            root.getChild("right_arm").zRot = .12f;
        }

        // Model coordinates are in sixteenths of a block, with zero at the shoulders.
        float top = head ? -8 : body || arms ? 0 : legTop;
        float bottom = legs ? 24 : body || arms ? 12 : 0;
        float width = arms && !singleArm ? (slim ? 16.5f : 18.5f) : 8;
        span = Math.max(width + 1.5f, bottom - top + 1.8f);
        if (head) span = Math.max(span, 11.5f);
        yaw = (rearDetail(layer, head && !body) ? 180 : 0) + (category == Category.GLASSES ? 12 : 18);
        // GuiSkinRenderer anchors the player 1.601 blocks above the bottom edge.
        root.y += 1.601f * 16 - (span + top + bottom) / 2;
        model = new Model.Simple(root, RenderTypes::entityTranslucent);
    }

    void draw(GuiGraphicsExtractor g, int x, int y, int size) {
        g.skin(model, texture.id(), size * 16f / span, -6, yaw, -span / 32, x, y, x + size, y + size);
    }

    // Scan the sides of both legs on both layers so tall boots fit in the thumbnail.
    private static int shoeTop(BufferedImage layer) {
        for (int row = 0; row < 6; row++) {
            for (int x = 0; x < 16; x++) {
                if ((layer.getRGB(x, 20 + row) >>> 24) >= 16 || (layer.getRGB(x, 36 + row) >>> 24) >= 16
                        || (layer.getRGB(x, 52 + row) >>> 24) >= 16 || (layer.getRGB(x + 16, 52 + row) >>> 24) >= 16)
                    return 12 + row;
            }
        }
        return 18;
    }

    private static BufferedImage mannequin(BufferedImage layer, SkinLayout layout, int legTop) {
        // Light accessories (e.g. a silver chain) disappear against a light grey mannequin.
        long contrast = 0;
        for (int i = 0; i < 4096; i++) {
            if (!layout.contains(i)) continue;
            int c = layer.getRGB(i % 64, i / 64);
            int brightness = (3 * (c >> 16 & 255) + 6 * (c >> 8 & 255) + (c & 255)) / 10;
            contrast += (c >>> 24) * (brightness - 145);
        }
        int base = contrast > 0 ? 0xff505566 : 0xffacadb1;
        var skin = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        for (int i = layout.nextInner(0); i >= 0; i = layout.nextInner(i + 1)) {
            // Leave the upper leg clear for a close-up of the shoes.
            if (legTop > 12 && i / 64 % 16 < legTop - 8) continue;
            skin.setRGB(i % 64, i / 64, base);
        }
        var paint = skin.createGraphics();
        try { paint.drawImage(layer, 0, 0, null); }
        finally { paint.dispose(); }
        return skin;
    }

    private static boolean rearDetail(BufferedImage layer, boolean head) {
        int front = 0, back = 0;
        for (int y = 0; y < (head ? 8 : 12); y++) {
            for (int x = 0; x < 8; x++) {
                for (int surface = 0; surface < 2; surface++) {
                    int u = x + (head ? 8 + surface * 32 : 20);
                    int v = y + (head ? 8 : 20 + surface * 16);
                    front += layer.getRGB(u, v) >>> 24;
                    back += layer.getRGB(u + (head ? 16 : 12), v) >>> 24;
                }
            }
        }
        return back > 128 && back > 3 * front;
    }

    @Override public void close() { texture.close(); }
}
