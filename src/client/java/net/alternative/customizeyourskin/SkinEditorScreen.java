package net.alternative.customizeyourskin;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.alternative.customizeyourskin.Wardrobe.Category;
import net.alternative.customizeyourskin.Wardrobe.Item;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlayerSkinWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

final class SkinEditorScreen extends Screen {
    private static final String FAVORITES = "favorites";
    private static final Identifier STAR = Wardrobe.resource("textures/categories/favorites.png");
    private static final int STAR_SIZE = 12;
    private static final int TOP = 29;
    private final Screen parent;
    private final Wardrobe wardrobe;
    private final SkinProfileManager profiles;
    private final CustomStore store;
    private final Map<String, Optional<GarmentIcon>> thumbnails = new HashMap<>();
    private final SkinTexture preview = new SkinTexture("preview");
    private final Map<String, List<Item>> pages = new LinkedHashMap<>();
    private final List<CategoryButton> tabs = new ArrayList<>();
    private Set<String> favorites = Set.of();
    private String category = "glasses";
    private int left, right, bottom, columns, step, scroll, iconSize;
    private Button model, clear, publish, masks, open, folder, reload;
    private PlayerSkinWidget mannequin;
    private Component message;
    private boolean uploading;

    static void open(Screen parent) {
        var client = Minecraft.getInstance();
        try {
            var wardrobe = new Wardrobe(client.getResourceManager());
            var profiles = new SkinProfileManager(FabricLoader.getInstance().getConfigDir().resolve("customizeyourskin"));
            client.gui.setScreen(new SkinEditorScreen(parent, wardrobe, profiles));
        } catch (IOException | RuntimeException e) {
            CustomizeYourSkinClient.LOG.error("Cannot open wardrobe", e);
            if (client.player != null) client.player.sendSystemMessage(label("catalog_error"));
        }
    }

    SkinEditorScreen(Screen parent, Wardrobe wardrobe, SkinProfileManager profiles) {
        super(label("title"));
        this.parent = parent;
        this.wardrobe = wardrobe;
        this.profiles = profiles;
        this.store = profiles.customStore();
        try {
            favorites = profiles.loadFavorites();
        } catch (IOException e) {
            error("favorites_error", e);
        }
        try {
            readCustom();
        } catch (IOException e) { error("custom.read_error", e); }
        rebuildPages();
        try {
            wardrobe.restore(profiles.load());
            if (Files.exists(profiles.baseFile())) {
                wardrobe.importBase(profiles.baseFile());
                loadMasks();
            }
        } catch (IOException | RuntimeException e) {
            error("profile_error", e);
        }
    }

    private void rebuildPages() {
        pages.put(FAVORITES, wardrobe.resolve(favorites));
        pages.put("custom", wardrobe.customItems());
        for (var slot : List.of(Category.GLASSES, Category.ACCESSORIES, Category.HATS, Category.SUITS,
                Category.SHIRTS, Category.OUTERWEAR, Category.PANTS, Category.SHOES)) {
            pages.put(slot.name().toLowerCase(Locale.ROOT), wardrobe.items(slot));
        }
    }

    private void readCustom() throws IOException {
        var loaded = store.load();
        wardrobe.install(loaded.items());
        if (loaded.invalid() > 0) message = CustomItemScreen.text("invalid_items", loaded.invalid());
        releaseIcons();
    }

    private void reloadCustom() {
        message = null;
        try {
            readCustom();
            rebuildPages();
            refresh();
        } catch (IOException e) { error("custom.read_error", e); }
    }

    void saveCustom(Item previous, CustomStore.Metadata info, java.awt.image.BufferedImage texture) throws IOException {
        var saved = store.save(previous == null ? null : previous.custom(), info, texture);
        category = "custom";
        reloadCustom();
        try {
            if (previous != null && (previous.category() != info.category() || previous.custom().info().model() != info.model()))
                profiles.updateReference(previous.id(), info);
        } catch (IOException e) { error("profile_error", e); }
        var items = pages.get(category);
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).id().equals(saved.id())) {
                scroll = Math.min((i + 1) / columns * step, maxScroll());
                break;
            }
        }
    }

    void removeCustom(Item item) throws IOException {
        store.remove(item.custom());
        var next = new LinkedHashSet<>(favorites);
        boolean changed = next.remove(item.id());
        favorites = next;
        reloadCustom();
        try {
            if (changed) profiles.saveFavorites(next);
            profiles.updateReference(item.id(), null);
        } catch (IOException e) { error("profile_error", e); }
    }

    private Optional<GarmentIcon> thumbnail(Item item) {
        boolean slim = wardrobe.slim() || item.model() == CustomStore.Model.SLIM;
        return thumbnails.computeIfAbsent(item.id() + (slim ? "/slim" : "/wide"), id -> {
            try {
                var layer = wardrobe.fittedLayer(item, slim);
                var icon = new GarmentIcon("thumbnails/" + id);
                icon.update(layer, item.category(), slim);
                return Optional.of(icon);
            } catch (IOException ex) {
                // A broken resource pack should not cause another decode attempt every frame.
                CustomizeYourSkinClient.LOG.warn("Cannot load wardrobe thumbnail {}", item.id(), ex);
                return Optional.empty();
            }
        });
    }

    private void releaseIcons() {
        thumbnails.values().forEach(icon -> icon.ifPresent(GarmentIcon::close));
        thumbnails.clear();
    }

    private boolean customTab() { return category.equals("custom"); }
    private int extraSlots() { return customTab() ? 1 : 0; }

    private void editItem(Item item, Path file) {
        var editor = new CustomItemScreen(this, wardrobe, item);
        minecraft.gui.setScreen(editor);
        if (file != null) editor.importFile(file);
    }

    private static Component label(String name) { return Component.translatable("cys." + name); }

    private void error(String key, Exception ex) {
        CustomizeYourSkinClient.LOG.warn("Wardrobe: " + key, ex);
        message = label(key).copy().withColor(0xff8888);
        if (mannequin != null) layoutRows();
    }

    private Button button(Component text, int x, int y, int w, int h, Runnable action) {
        return addRenderableWidget(Button.builder(text, b -> {
            if (!uploading) action.run();
        }).bounds(x, y, w, h).build());
    }

    private final class CategoryButton extends Button {
        private final String tab;
        private final Identifier sprite;

        CategoryButton(String tab) {
            super(5, TOP, left - 10, 20, label(tab), b -> select(tab), DEFAULT_NARRATION);
            this.tab = tab;
            sprite = Wardrobe.resource("textures/categories/" + tab + ".png");
            setTooltip(Tooltip.create(getMessage()));
        }

        @Override protected void extractContents(GuiGraphicsExtractor g, int mx, int my, float delta) {
            int x = getX(), y = getY();
            boolean selected = category.equals(tab);
            boolean hover = isHoveredOrFocused();
            int ink = selected ? 0xff222328 : hover ? 0xffffffff : 0xffc4c6ca;
            if (selected || hover) {
                g.fill(x, y, getRight(), getBottom(), selected ? 0xffe0e1e3 : 0xff35363e);
            }
            g.blit(RenderPipelines.GUI_TEXTURED, sprite, x + (getWidth() - iconSize) / 2,
                    y + (getHeight() - iconSize) / 2, 0, 0, iconSize, iconSize, 16, 16, 16, 16, ink);
        }
    }

    private void select(String tab) {
        if (uploading || tab.equals(category)) return;
        category = tab;
        scroll = 0;
        updateControls();
    }

    @Override protected void init() {
        left = Math.clamp(font.width(title) + 10, 60, 76);
        right = Math.min(width - 112, Math.clamp(width * 3 / 5, left + 116, left + 242));
        bottom = gridBottom();
        tabs.clear();
        for (var key : pages.keySet()) tabs.add(addRenderableWidget(new CategoryButton(key)));

        mannequin = addRenderableWidget(new PlayerSkinWidget(width - right - 8, bottom - TOP,
                minecraft.getEntityModels(), preview::preview));
        mannequin.setPosition(right + 4, TOP);
        int controlWidth = Math.min(96, width - right - 20);
        int controlX = right + (width - right - controlWidth) / 2;
        model = button(Component.empty(), controlX, bottom + 2, controlWidth, 20, () -> {
            try {
                wardrobe.setSlim(!wardrobe.slim());
                message = null;
                refresh();
            } catch (IOException e) { error("profile_error", e); }
        });
        clear = button(label("clear"), left + 4, bottom + 2, right - left - 8, 20, () -> {
            wardrobe.clear();
            refresh();
        });
        button(Component.translatable("gui.back"), 4, height - 25, left - 8, 20, this::onClose);
        int masksWidth = Math.clamp(font.width(label("hair")) + 12, 64, 80);
        int importWidth = right - left - masksWidth - 12;
        var importLabel = label("import");
        open = button(font.width(importLabel) + 6 <= importWidth ? importLabel : Component.literal("PNG"),
                left + 4, height - 25, importWidth, 20, () ->
                SkinPicker.open(path -> {
                    if (minecraft.gui.screen() == this) importSkin(Path.of(path));
                }));
        open.setTooltip(Tooltip.create(importLabel));
        int half = (right - left - 12) / 2;
        folder = button(label("custom.folder"), left + 4, height - 25, half, 20, () -> {
            try { com.mojang.blaze3d.Blaze3D.openPath(store.folder()); }
            catch (IOException | RuntimeException e) { error("custom.read_error", e); }
        });
        reload = button(label("custom.reload"), left + 8 + half, height - 25, half, 20, this::reloadCustom);
        masks = button(label("hair"), right - masksWidth - 4, height - 25, masksWidth, 20, () -> editMasks(false));
        publish = button(label("publish"), controlX, height - 25, controlWidth, 20, this::publish);
        refresh();
    }

    private void refresh() {
        preview.update(wardrobe.combined(), wardrobe.slim());
        updateControls();
    }

    int gridBottom() {
        return height - (message == null && wardrobe.hasBase() ? 51 : 72);
    }

    private void layoutRows() {
        bottom = gridBottom();
        int available = right - left - 6;
        columns = Math.clamp(Math.round(available / 62f), 2, 4);
        step = Math.min(68, available / columns);
        scroll = Math.clamp(scroll, 0, maxScroll());
        int tabHeight = Math.min(38, (bottom + 23 - TOP) / tabs.size());
        // Only use 1.5x when every texel still covers a whole number of screen pixels.
        boolean evenScale = minecraft.getWindow().getGuiScale() % 2 == 0;
        iconSize = tabHeight >= 36 ? 32 : tabHeight >= 28 && evenScale ? 24 : 16;
        for (int i = 0; i < tabs.size(); i++) {
            var tab = tabs.get(i);
            tab.setY(TOP + i * tabHeight);
            tab.setHeight(tabHeight - 2);
        }
        mannequin.setHeight(bottom - TOP);
        model.setY(bottom + 2);
        clear.setY(bottom + 2);
    }

    private void updateControls() {
        layoutRows();
        tabs.forEach(button -> button.active = !button.tab.equals(category));
        model.setMessage(Component.literal(wardrobe.slim() ? "Alex (Slim)" : "Steve (Wide)"));
        publish.active = wardrobe.hasBase() && !uploading;
        masks.active = publish.active;
        open.visible = masks.visible = !customTab();
        folder.visible = reload.visible = customTab();
        publish.setMessage(label(uploading ? "uploading" : "publish"));
    }

    private void loadMasks() {
        try {
            var masks = profiles.loadMasks(wardrobe.base());
            wardrobe.setMasks(masks.hair(), masks.eyes());
        } catch (IOException e) { error("hair.error", e); }
    }

    private void editMasks(boolean importing) {
        minecraft.gui.setScreen(new MaskEditorScreen(this, wardrobe, profiles, importing));
    }

    private void importSkin(Path path) {
        if (uploading) return;
        try {
            wardrobe.importBase(path);
            message = null;
        } catch (IOException | RuntimeException e) {
            error("invalid_png", e);
            return;
        }
        loadMasks();
        editMasks(true);
    }

    @Override public void onFilesDrop(List<Path> files) {
        if (uploading || files.size() != 1) return;
        if (customTab()) editItem(null, files.getFirst());
        else importSkin(files.getFirst());
    }

    private void publish() {
        if (uploading || !wardrobe.hasBase()) return;
        var user = minecraft.getUser();
        var image = wardrobe.combined();
        boolean slim = wardrobe.slim();
        try {
            byte[] png = SkinImages.png(image);
            profiles.save(wardrobe.profile(), wardrobe.basePng());
            uploading = true;
            message = label("uploading");
            updateControls();
            SkinUploader.upload(user.getAccessToken(), png, slim)
                    .whenCompleteAsync((code, failure) -> {
                        uploading = false;
                        var player = minecraft.player;
                        if (minecraft.getUser() != user) return;
                        if (failure == null && code >= 200 && code < 300) {
                            CustomizeYourSkinClient.APPLIED.update(image, slim);
                            if (player != null) player.sendSystemMessage(label("success"));
                            if (minecraft.gui.screen() == this) minecraft.gui.setScreen(player == null ? parent : null);
                        } else {
                            message = label(failure != null ? "offline" : switch (code) {
                                case 401, 403 -> "auth";
                                case 429 -> "rate";
                                case 400 -> "invalid_png";
                                default -> "failed";
                            }).copy().withColor(0xff8888);
                            if (minecraft.gui.screen() == this) updateControls();
                            else if (player != null) player.sendSystemMessage(message);
                        }
                    }, minecraft);
        } catch (IOException | RuntimeException e) {
            uploading = false;
            updateControls();
            error("save_error", e);
        }
    }

    private int maxScroll() {
        int rows = Math.ceilDiv(pages.get(category).size() + extraSlots(), columns);
        return Math.max(0, rows * step - (bottom - TOP));
    }

    private boolean inside(double x, double y) {
        return x >= left && x < right && y >= TOP && y < bottom;
    }

    private int slot(double x, double y) {
        if (!inside(x, y)) return -1;
        int dx = (int)x - left - 2;
        int dy = (int)y - TOP + scroll;
        if (dx < 0 || dx >= columns * step || dx % step >= step - 3 || dy % step >= step - 3) return -1;
        int i = dy / step * columns + dx / step;
        return i < pages.get(category).size() + extraSlots() ? i : -1;
    }

    private int starX(int i) { return left + 2 + i % columns * step + step - 4 - STAR_SIZE; }
    private int starY(int i) { return TOP + i / columns * step - scroll + 1; }
    private boolean overStar(int i, double x, double y) {
        return x >= starX(i) && y < starY(i) + STAR_SIZE;
    }
    private boolean overPencil(int i, double x, double y) {
        return x >= starX(i) && y >= starY(i) + step - 5 - STAR_SIZE;
    }

    private void toggleFavorite(Item item) {
        var next = new LinkedHashSet<>(favorites);
        if (!next.remove(item.id())) next.add(item.id());
        try {
            profiles.saveFavorites(next);
            favorites = next;
            pages.put(FAVORITES, wardrobe.resolve(favorites));
            layoutRows();
        } catch (IOException e) {
            error("favorites_error", e);
        }
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (uploading) return true;
        int i = slot(event.x(), event.y());
        if (i < 0) return super.mouseClicked(event, doubleClick);
        boolean leftClick = event.button() == InputConstants.MOUSE_BUTTON_LEFT;
        if (i < extraSlots()) {
            if (leftClick) editItem(null, null);
            return true;
        }
        var item = pages.get(category).get(i - extraSlots());
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT || leftClick && overStar(i, event.x(), event.y())) {
            toggleFavorite(item);
            return true;
        }
        if (leftClick) {
            if (item.custom() != null && overPencil(i, event.x(), event.y())) {
                editItem(item, null);
                return true;
            }
            if (!item.supports(wardrobe.slim())) {
                message = CustomItemScreen.text("incompatible", modelName(item));
                layoutRows();
                return true;
            }
            try {
                wardrobe.toggle(item);
                message = null;
                refresh();
            } catch (IOException e) { error("catalog_error", e); }
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    private Component modelName(Item item) {
        return CustomItemScreen.text(item.custom().info().model().name().toLowerCase(Locale.ROOT));
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (!inside(x, y)) return super.mouseScrolled(x, y, horizontal, vertical);
        scroll = Math.clamp(scroll - (int)Math.round(vertical * step / 2), 0, maxScroll());
        return true;
    }

    @Override public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
        g.fill(0, 0, width, height, 0xf011111a);
        g.fill(left, 0, right, height, 0xff181825);
        g.fill(0, 0, width, TOP - 4, 0xff101018);
        g.centeredText(font, title, left / 2, 9, 0xffffd76b);
        var items = pages.get(category);
        g.centeredText(font, label(category).getString() + " (" + items.size() + ")", (left + right) / 2, 9, -1);
        g.centeredText(font, label("preview"), (right + width) / 2, 9, -1);
        g.enableScissor(left, TOP, right, bottom);
        if (category.equals(FAVORITES) && items.isEmpty()) {
            var lines = font.split(label("favorites_empty"), right - left - 8);
            int y = (TOP + bottom - lines.size() * font.lineHeight) / 2;
            for (var line : lines) {
                g.centeredText(font, line, (left + right) / 2, y, 0xffb5b5c5);
                y += font.lineHeight;
            }
        }
        int hover = slot(mx, my);
        int size = step - 3;
        if (customTab() && items.isEmpty()) {
            int ty = TOP + step + 9;
            for (var line : font.split(CustomItemScreen.text("intro"), right - left - 16)) {
                g.centeredText(font, line, (left + right) / 2, ty, 0xffb9bbce);
                ty += font.lineHeight + 2;
            }
        }
        for (int i = 0; i < items.size() + extraSlots(); i++) {
            int x = left + 2 + i % columns * step;
            int y = TOP + i / columns * step - scroll;
            if (y + size <= TOP || y >= bottom) continue;
            g.fill(x, y, x + size, y + size, 0xff131320);
            if (i < extraSlots()) {
                int cx = x + size / 2, cy = y + size / 2, ink = hover == i ? -1 : 0xff63fbe6;
                g.outline(x, y, size, size, ink);
                g.fill(cx - 7, cy - 1, cx + 7, cy + 1, ink);
                g.fill(cx - 1, cy - 7, cx + 1, cy + 7, ink);
                if (hover == i) g.setTooltipForNextFrame(CustomItemScreen.text("new"), mx, my);
                continue;
            }
            var item = items.get(i - extraSlots());
            var icon = thumbnail(item);
            if (icon.isPresent()) icon.get().draw(g, x + 2, y + 2, size - 4);
            else g.centeredText(font, "?", x + size / 2, y + (size - font.lineHeight) / 2, 0xffff8888);
            if (item.custom() != null) {
                int px = starX(i), py = y + size - 1 - STAR_SIZE;
                boolean edit = hover == i && overPencil(i, mx, my);
                g.fill(px, py, px + STAR_SIZE, py + STAR_SIZE, edit ? 0xff414152 : 0xdd131320);
                int ink = edit ? -1 : 0xff63fbe6;
                for (int k = 0; k < 5; k++)
                    g.fill(px + 2 + k, py + 7 - k, px + 5 + k, py + 9 - k, ink);
                g.fill(px + 2, py + 9, px + 4, py + 10, ink);
                g.fill(px + 8, py + 1, px + 10, py + 3, ink);
                g.fill(px + 9, py + 2, px + 11, py + 4, ink);
                g.fill(px + 6, py + 9, px + 11, py + 10, ink);
                if (hover == i && !overStar(i, mx, my))
                    g.setTooltipForNextFrame(edit ? CustomItemScreen.text("edit") :
                            CustomItemScreen.text("tooltip", item.custom().info().name(),
                                    label(item.category().name().toLowerCase(Locale.ROOT)), modelName(item)), mx, my);
            }
            boolean favorite = favorites.contains(item.id());
            if (favorite || hover == i) {
                boolean hot = hover == i && overStar(i, mx, my);
                int sx = starX(i), sy = starY(i);
                g.fill(sx, sy, sx + STAR_SIZE, sy + STAR_SIZE, hot ? 0xff414152 : 0xd0131320);
                g.blit(RenderPipelines.GUI_TEXTURED, STAR, sx, sy, 0, 0, STAR_SIZE, STAR_SIZE,
                        16, 16, 16, 16, favorite ? 0xffffd76b : 0xffeeeeef);
                if (hot) g.setTooltipForNextFrame(label(favorite ? "favorite_remove" : "favorite_add"), mx, my);
            }
            int color = wardrobe.equipped(item) ? 0xff63ed98 : hover == i ? -1 : 0xff434355;
            g.outline(x, y, size, size, color);
        }
        int max = maxScroll();
        if (max > 0) {
            int h = bottom - TOP;
            int bar = Math.max(12, h * h / (h + max));
            int y = TOP + scroll * (h - bar) / max;
            g.fill(right - 4, y, right - 1, y + bar, 0xff9595ac);
        }
        g.disableScissor();
        if (message != null || !wardrobe.hasBase()) {
            g.centeredText(font, message != null ? message : label("need_base"),
                    width / 2, height - 40, 0xffd0d0df);
        }
    }

    @Override public void removed() {
        releaseIcons();
        preview.close();
    }
    @Override public void onClose() { minecraft.gui.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
