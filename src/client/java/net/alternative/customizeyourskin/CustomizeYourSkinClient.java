package net.alternative.customizeyourskin;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlayerSkinWidget;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.PlayerSkin;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class CustomizeYourSkinClient implements ClientModInitializer {
    static final Logger LOG = LoggerFactory.getLogger("customizeyourskin");
    static final SkinTexture APPLIED = new SkinTexture("applied");

    public static PlayerSkin applySkin(PlayerSkin skin) { return APPLIED.apply(skin); }

    @Override public void onInitializeClient() {
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> APPLIED.close());
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            boolean title = screen instanceof TitleScreen;
            if (!title && !(screen instanceof PauseScreen pause && pause.showsPauseMenu())) return;
            var widgets = Screens.getWidgets(screen);
            var label = Component.translatable("cys.title");
            // The vanilla menu occupies the central 200 GUI pixels.
            int side = width - (width / 2 + 100);
            int panelWidth = Math.clamp(side - 8, 48, 96);
            int x = width - (side + panelWidth) / 2;
            // Align with the last row of menu buttons, excluding the copyright link.
            int buttonY = widgets.stream()
                    .filter(w -> w instanceof Button && w.getHeight() == 20 && w.getBottom() <= height - 12)
                    .mapToInt(w -> w.getY()).max().orElse(height / 2 + 44);
            int modelHeight = Math.min(Math.min(150, panelWidth * 3 / 2),
                    buttonY - (title ? 92 : 28));

            var accountSkin = client.getSkinManager().createLookup(client.getGameProfile(), false);
            var model = new PlayerSkinWidget(panelWidth, modelHeight, client.getEntityModels(),
                    () -> client.player != null ? client.player.getSkin() : applySkin(accountSkin.get()));
            model.setPosition(x, buttonY - modelHeight - 4);
            widgets.add(model);
            widgets.add(Button.builder(label, b -> SkinEditorScreen.open(screen))
                    .bounds(x, buttonY, panelWidth, 20).build());
        });
    }
}
