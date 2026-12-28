package net.alternative.customizeyourskin;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.alternative.customizeyourskin.Wardrobe.Category;
import net.alternative.customizeyourskin.Wardrobe.Item;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerSkinWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;

final class CustomItemScreen extends Screen {
    private final SkinEditorScreen parent;
    private final Wardrobe wardrobe;
    private final Item original;
    private final SkinTexture preview = new SkinTexture("custom_preview");
    private final GarmentIcon icon = new GarmentIcon("custom_thumbnail");
    private String name = "";
    private Category category;
    private CustomStore.Model model = CustomStore.Model.BOTH;
    private BufferedImage source, texture;
    private BitSet selection = new BitSet();
    private Component error;
    private int left, split, top, fieldWidth;
    private Button modelButton, choose, extract, save;

    static Component text(String key, Object... args) { return Component.translatable("cys.custom." + key, args); }

    CustomItemScreen(SkinEditorScreen parent, Wardrobe wardrobe, Item original) {
        super(text(original == null ? "new" : "edit"));
        this.parent = parent;
        this.wardrobe = wardrobe;
        this.original = original;
        if (original != null) {
            var garment = original.custom();
            name = garment.info().name();
            category = garment.info().category();
            model = garment.info().model();
            texture = source = garment.texture();
        }
    }

    private Button button(int x, int y, int width, Component label, Runnable action) {
        return addRenderableWidget(Button.builder(label, b -> action.run()).bounds(x, y, width, 20).build());
    }

    private static Component slotName(Category slot) {
        return Component.translatable("cys." + slot.name().toLowerCase(Locale.ROOT));
    }

    private final class SlotButton extends Button {
        private final Category slot;
        SlotButton(Category slot, int x, int y, int w) {
            super(x, y, w, 21, slotName(slot), b -> selectSlot(slot), DEFAULT_NARRATION);
            this.slot = slot;
            setTooltip(Tooltip.create(getMessage()));
        }

        @Override protected void extractContents(GuiGraphicsExtractor g, int mx, int my, float delta) {
            boolean active = slot == category;
            g.fill(getX(), getY(), getRight(), getBottom(), active ? 0xff63fbe6 : isHoveredOrFocused() ? 0xff414152 : 0xff272737);
            var sprite = Wardrobe.resource("textures/categories/" + slot.name().toLowerCase(Locale.ROOT) + ".png");
            g.blit(RenderPipelines.GUI_TEXTURED, sprite, getX() + (getWidth() - 16) / 2, getY() + 2,
                    0, 0, 16, 16, 16, 16, 16, 16, active ? 0xff15151e : 0xffeeeeef);
        }
    }

    private void selectSlot(Category next) {
        category = next;
        error = null;
        refresh();
    }

    @Override protected void init() {
        int content = Math.min(410, width - 16);
        left = (width - content) / 2;
        fieldWidth = content * 3 / 5;
        split = left + fieldWidth + 8;
        top = (height - 224) / 2;
        var input = addRenderableWidget(new EditBox(font, left, top + 36, fieldWidth, 20, text("name")));
        input.setMaxLength(48);
        input.setHint(text("name"));
        input.setValue(name);
        input.setResponder(value -> { name = value; controls(); });
        int count = Category.values().length;
        for (var slot : Category.values()) {
            int x = slot.ordinal() * (fieldWidth + 2) / count;
            int end = (slot.ordinal() + 1) * (fieldWidth + 2) / count;
            addRenderableWidget(new SlotButton(slot, left + x, top + 72, end - x - 2));
        }
        modelButton = button(left, top + 97, fieldWidth, Component.empty(), () -> {
            var types = CustomStore.Model.values();
            model = types[(model.ordinal() + 1) % types.length];
            error = null;
            refresh();
        });
        modelButton.setTooltip(Tooltip.create(text("arm_fit")));
        choose = button(left, top + 122, fieldWidth - 58, Component.empty(), () ->
            SkinPicker.open(path -> {
                if (minecraft.gui.screen() == this) importFile(Path.of(path));
            }));
        extract = button(left, top + 146, fieldWidth - 58, text("extract"), () ->
            minecraft.gui.setScreen(new MaskEditorScreen(this, source, slim(), selection)));
        int rightWidth = width - left - split;
        var widget = addRenderableWidget(new PlayerSkinWidget(rightWidth, 168, minecraft.getEntityModels(), preview::preview));
        widget.setPosition(split, top + 24);
        int cancelWidth = original == null ? fieldWidth : (fieldWidth - 4) / 2;
        button(left, top + 200, cancelWidth, Component.translatable("gui.cancel"), this::onClose);
        if (original != null) button(left + cancelWidth + 4, top + 200, cancelWidth,
                text("delete").copy().withColor(0xff9999), this::confirmDelete);
        save = button(split, top + 200, rightWidth, text(original == null ? "add" : "apply"), this::save);
        refresh();
    }

    private boolean slim() {
        return wardrobe.slim() || model == CustomStore.Model.SLIM;
    }

    boolean sourceSlim() {
        return model == CustomStore.Model.SLIM || model == CustomStore.Model.BOTH && !ArmFit.wide(source);
    }

    private CustomStore.Model selectionModel() {
        // A cropped patch can lose the only texels identifying the original layout.
        return model == CustomStore.Model.BOTH && ArmFit.wide(source) ? CustomStore.Model.WIDE : model;
    }

    private void controls() {
        modelButton.setMessage(text("model", text(model.name().toLowerCase(Locale.ROOT))));
        choose.setMessage(text(source == null ? "choose" : "replace"));
        extract.active = source != null;
        save.active = texture != null && category != null && !name.isBlank() && CustomStore.visible(texture, sourceSlim());
    }

    private void refresh() {
        controls();
        var fitted = texture == null ? null : ArmFit.fit(texture, model, slim());
        if (fitted != null) icon.update(fitted, category == null ? Category.SUITS : category, slim());
        if (fitted == null || category == null) preview.update(wardrobe.combined(), wardrobe.slim());
        else preview.update(wardrobe.previewItem(original, category, fitted, slim()), slim());
    }

    void importFile(Path file) {
        try (var in = Files.newInputStream(file)) {
            var next = SkinImages.read(in);
            if (!CustomStore.visible(next, false)) {
                error = text("empty");
                return;
            }
            source = texture = next;
            selection.clear();
            error = null;
            if (name.isBlank()) {
                var stem = file.getFileName().toString().replaceFirst("(?i)\\.png$", "");
                name = stem.substring(0, Math.min(48, stem.length()));
                rebuildWidgets();
            } else refresh();
        } catch (IOException | RuntimeException e) {
            error = Component.translatable("cys.invalid_png");
        }
    }

    @Override public void onFilesDrop(List<Path> files) {
        if (files.size() == 1) importFile(files.getFirst());
    }

    void extracted(PixelMask mask) {
        selection = mask.snapshot();
        texture = mask.extract();
        if (!ArmFit.wide(texture)) model = selectionModel();
        error = null;
    }

    BufferedImage previewSelection(BufferedImage selected) {
        return wardrobe.previewItem(original, category == null ? Category.SUITS : category,
                ArmFit.fit(selected, selectionModel(), slim()), slim());
    }

    private void save() {
        if (!save.active) return;
        try {
            parent.saveCustom(original, new CustomStore.Metadata(name.strip(), category, model), texture);
            onClose();
        } catch (IOException e) {
            CustomizeYourSkinClient.LOG.warn("Cannot store garment", e);
            error = text("write_error");
        }
    }

    private void confirmDelete() {
        minecraft.gui.setScreen(new ConfirmScreen(confirmed -> {
            if (confirmed) {
                try {
                    parent.removeCustom(original);
                    onClose();
                    return;
                } catch (IOException e) {
                    CustomizeYourSkinClient.LOG.warn("Cannot remove garment", e);
                    error = text("write_error");
                }
            }
            minecraft.gui.setScreen(this);
        }, text("confirm", original.custom().info().name()), text("trash"), text("delete"),
                Component.translatable("gui.cancel")));
    }

    @Override public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
        g.fill(0, 0, width, height, 0xff101018);
        g.fill(split, top + 19, width - left, top + 194, 0xff1b1b29);
        g.centeredText(font, title, left + fieldWidth / 2, top + 6, 0xffffd76b);
        g.centeredText(font, Component.translatable("cys.preview"), (split + width - left) / 2, top + 6, -1);
        g.text(font, text("name"), left + 2, top + 23, 0xffc4c6cf);
        g.text(font, category == null ? text("choose_category") : text("category", slotName(category)),
                left + 2, top + 61, 0xffc4c6cf);
        int x = left + fieldWidth - 49, y = top + 122;
        g.fill(x, y, x + 48, y + 44, 0xff191927);
        g.outline(x, y, 48, 44, 0xff45455e);
        if (texture != null) icon.draw(g, x + 3, y + 1, 42);
        else g.centeredText(font, "+", x + 24, y + 18, 0xff63fbe6);
        Component status = error != null ? error : source == null ? text("drop")
                : selection.isEmpty() ? text("extract_hint") : text("selected", selection.cardinality());
        int ty = top + 170;
        for (var line : font.split(status, fieldWidth - 2)) {
            g.centeredText(font, line, left + fieldWidth / 2, ty, error == null ? 0xffb9bbce : 0xffff8888);
            ty += font.lineHeight + 1;
        }
    }

    @Override public void removed() { preview.close(); icon.close(); }
    @Override public void onClose() { minecraft.gui.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
