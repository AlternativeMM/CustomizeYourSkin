package net.alternative.customizeyourskin;

import com.mojang.blaze3d.platform.NativeImage;
import java.awt.image.BufferedImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

final class SkinTexture implements AutoCloseable {
    private final Identifier id;
    private final ClientAsset.Texture body;
    private DynamicTexture texture;
    private PlayerModelType model;

    SkinTexture(String name) {
        id = Wardrobe.resource(name);
        body = new ClientAsset.ResourceTexture(id, id);
    }

    void update(BufferedImage image, boolean slim) {
        model = slim ? PlayerModelType.SLIM : PlayerModelType.WIDE;
        if (texture == null) {
            texture = new DynamicTexture(id::toString, 64, 64, true);
            Minecraft.getInstance().getTextureManager().register(id, texture);
        }
        NativeImage pixels = texture.getPixels();
        for (int y = 0; y < 64; y++)
            for (int x = 0; x < 64; x++) pixels.setPixel(x, y, image.getRGB(x, y));
        texture.upload();
    }

    Identifier id() { return id; }
    PlayerSkin preview() { return PlayerSkin.insecure(body, null, null, model); }

    PlayerSkin apply(PlayerSkin original) {
        if (texture == null) return original;
        return PlayerSkin.insecure(body, original.cape(), original.elytra(), model);
    }

    @Override public void close() {
        if (texture != null) {
            Minecraft.getInstance().getTextureManager().release(id);
            texture = null;
        }
    }
}
