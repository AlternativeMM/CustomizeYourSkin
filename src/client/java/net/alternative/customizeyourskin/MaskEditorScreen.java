package net.alternative.customizeyourskin;

import com.mojang.blaze3d.platform.InputConstants;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.EnumMap;
import java.util.Locale;
import net.alternative.customizeyourskin.PixelMask.Layer;
import net.alternative.customizeyourskin.PixelMask.Tool;
import net.alternative.customizeyourskin.Wardrobe.Category;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlayerSkinWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;

final class MaskEditorScreen extends Screen {
    private static final int LEFT = 5, TOP = 21;
    private final Screen parent;
    private final boolean slim;
    private final Wardrobe wardrobe;
    private final SkinProfileManager profiles;
    private final boolean importing;
    private final PixelMask hair, eyes;
    private PixelMask draft;
    private Layer eyeLayer = Layer.INNER;
    private Button hairTab, eyeTab, frames;
    private final java.util.List<Wardrobe.Item> glasses;
    private int frameIndex;
    private BufferedImage trial;
    private boolean tryGlasses = true;
    private final SkinTexture canvas = new SkinTexture("hair_canvas");
    private final SkinTexture preview = new SkinTexture("hair_preview");
    private final EnumMap<Tool, Button> tools = new EnumMap<>(Tool.class);
    private Tool tool = Tool.BRUSH;
    private Layer layer = Layer.BOTH;
    private Button undo, redo, clear, layers, mode, plus, minus, done;
    private int side, scale, minScale, originX, originY, panel, modelX;
    private boolean painting, panning, dressed, failed;

    MaskEditorScreen(SkinEditorScreen parent, Wardrobe wardrobe, SkinProfileManager profiles, boolean importing) {
        super(label("title"));
        this.parent = parent;
        this.slim = wardrobe.slim();
        this.wardrobe = wardrobe;
        this.profiles = profiles;
        this.importing = importing;
        hair = draft = wardrobe.editHair();
        eyes = wardrobe.editEyes();
        glasses = wardrobe.items(Category.GLASSES).stream().filter(item -> item.supports(slim)).toList();
        for (int i = 0; i < glasses.size(); i++) if (wardrobe.equipped(glasses.get(i))) frameIndex = i;
    }

    MaskEditorScreen(CustomItemScreen parent, BufferedImage source, boolean slim, java.util.BitSet selected) {
        super(CustomItemScreen.text("select"));
        this.parent = parent;
        this.slim = slim;
        wardrobe = null;
        profiles = null;
        glasses = java.util.List.of();
        importing = false;
        hair = draft = new PixelMask(source, parent.sourceSlim(), selected);
        eyes = null;
    }

    private boolean extracting() { return parent instanceof CustomItemScreen; }

    private static Component label(String key) { return Component.translatable("cys.hair." + key); }

    private boolean editingEyes() { return draft == eyes; }
    private Layer activeLayer() { return editingEyes() ? eyeLayer : layer; }

    private void selectTab(PixelMask next) {
        draft.finish();
        painting = panning = false;
        draft = next;
        if (editingEyes() && trial == null) loadFrame(frameIndex);
        refresh();
    }

    private void loadFrame(int index) {
        if (glasses.isEmpty()) return;
        try {
            trial = wardrobe.fittedLayer(glasses.get(index % glasses.size()), slim);
            frameIndex = index % glasses.size();
            tryGlasses = true;
        } catch (IOException e) {
            CustomizeYourSkinClient.LOG.warn("Cannot preview glasses", e);
            failed = true;
        }
    }

    private Button button(int x, int y, int w, Component name, Runnable action) {
        return addRenderableWidget(Button.builder(name, b -> action.run()).bounds(x, y, w, 20).build());
    }

    @Override protected void init() {
        draft.finish();
        painting = panning = false;
        side = Math.min(Math.min(height - 48, width - 174), 448);
        minScale = scale = Math.max(1, side / 64);
        center();
        if (!extracting()) {
            hairTab = button(LEFT, 1, side / 2 - 1, label("hair_tab"), () -> selectTab(hair));
            eyeTab = button(LEFT + side / 2 + 1, 1, side / 2 - 1, label("eyes_tab"), () -> selectTab(eyes));
            hairTab.setHeight(18);
            eyeTab.setHeight(18);
        }
        panel = side + 11;
        int w = Math.clamp((width - panel) / 3, 76, 104);
        modelX = panel + w + 6;
        int gap = Math.clamp((height - 52) / 8, 22, 30);
        for (var t : Tool.values()) {
            String key = t.name().toLowerCase(Locale.ROOT);
            var b = button(panel, TOP + t.ordinal() * gap, w, label(key), () -> {
                tool = t;
                controls();
            });
            b.setTooltip(Tooltip.create(label(key + "_tip")));
            b.setTooltipDelay(java.time.Duration.ofMillis(800));
            tools.put(t, b);
        }
        layers = button(panel, TOP + gap * 4 + 3, w, Component.empty(), () -> {
            if (editingEyes()) eyeLayer = eyeLayer == Layer.INNER ? Layer.OUTER : Layer.INNER;
            else layer = Layer.values()[(layer.ordinal() + 1) % Layer.values().length];
            refresh();
        });
        layers.setTooltip(Tooltip.create(label("layers_tip")));
        int half = (w - 2) / 2;
        int y = TOP + gap * 5 + 3;
        undo = button(panel, y, half, Component.literal("←"), () -> history(false));
        undo.setTooltip(Tooltip.create(label("undo")));
        redo = button(panel + half + 2, y, half, Component.literal("→"), () -> history(true));
        redo.setTooltip(Tooltip.create(label("redo")));
        clear = button(panel, y + gap, w, label("clear"), () -> {
            draft.clear();
            refresh();
        });
        minus = button(panel, y + gap * 2, half, Component.literal("−"), () -> zoomCenter(-1));
        plus = button(panel + half + 2, y + gap * 2, half, Component.literal("+"), () -> zoomCenter(1));
        frames = button(panel, y + gap * 2, w, Component.empty(), () -> {
            loadFrame(frameIndex + 1);
            refresh();
        });
        frames.setTooltip(Tooltip.create(label("frames_tip")));
        var model = addRenderableWidget(new PlayerSkinWidget(width - modelX - 5, height - TOP - 54,
                minecraft.getEntityModels(), preview::preview));
        model.setPosition(modelX, TOP);
        int mw = Math.min(110, width - modelX - 8);
        int mx = (modelX + width - mw) / 2;
        mode = button(mx, height - 49, mw, Component.empty(), () -> {
            if (editingEyes()) tryGlasses = !tryGlasses;
            else dressed = !dressed;
            refresh();
        });
        button(panel, height - 24, w, label(importing ? "skip" : "cancel"), this::onClose);
        done = button(mx, height - 24, mw, label("done"), this::save);
        done.setTooltip(Tooltip.create(extracting() ? CustomItemScreen.text("only_selection") : label("done_tip")));
        refresh();
    }

    private void controls() {
        boolean eyeMode = editingEyes();
        if (!extracting()) {
            hairTab.active = eyeMode;
            eyeTab.active = !eyeMode;
            hairTab.setMessage(label("hair_tab").copy().withColor(eyeMode ? 0xffffff : 0x63fbe6));
            eyeTab.setMessage(label("eyes_tab").copy().withColor(eyeMode ? 0xffd76b : 0xffffff));
            frames.setMessage(Component.translatable("cys.hair.frames", frameIndex + 1, glasses.size()));
        }
        done.active = !extracting() || draft.count() > 0;
        minus.visible = plus.visible = !eyeMode;
        frames.visible = eyeMode;
        tools.get(Tool.BRUSH).setTooltip(Tooltip.create(extracting() ? CustomItemScreen.text("only_selection")
                : label(eyeMode ? "eyes_tip" : "brush_tip")));
        tools.forEach((t, b) -> {
            b.active = tool != t;
            var name = label(t.name().toLowerCase(Locale.ROOT));
            b.setMessage(t == tool ? name.copy().withColor(0x63fbe6) : name);
        });
        undo.active = draft.canUndo();
        redo.active = draft.canRedo();
        clear.active = draft.count() != 0;
        layers.setMessage(label(activeLayer().name().toLowerCase(Locale.ROOT)));
        mode.setMessage(label(eyeMode ? (tryGlasses ? "show_eyes" : "show_glasses") : (dressed ? "show_mask" : "try_on")));
        minus.active = scale > minScale;
        plus.active = scale < minScale * 8;
    }

    private void refresh() {
        var tinted = draft.highlighted();
        if (extracting() && dressed) {
            preview.update(((CustomItemScreen)parent).previewSelection(draft.extract()), slim);
        } else if (editingEyes()) {
            preview.update(wardrobe.previewGlasses(hair.protectedPixels(), eyes.snapshot(), tryGlasses ? trial : null),
                    wardrobe.slim());
        } else if (dressed) {
            preview.update(wardrobe.combined(hair.protectedPixels(), eyes.snapshot()), wardrobe.slim());
        } else {
            if (activeLayer() == Layer.INNER) {
                for (int i = 0; i < 4096; i++) {
                    if (hair.visible(i, Layer.OUTER)) tinted.setRGB(i % 64, i / 64, 0);
                }
            }
            boolean sourceSlim = parent instanceof CustomItemScreen item ? item.sourceSlim() : wardrobe.baseSlim();
            preview.update(slim && !sourceSlim ? ArmFit.narrow(tinted, hair.protectedPixels()).image() : tinted, slim);
        }
        if (editingEyes()) {
            // Keep original eye colors visible under the selection outlines.
            var base = wardrobe.base();
            for (int y = 8; y < 16; y++) {
                for (int x = 8; x < 16; x++) {
                    int rgb = base.getRGB(x, y);
                    if (eyeLayer == Layer.OUTER) {
                        int outer = base.getRGB(x + 32, y);
                        rgb = outer >>> 24 != 0 ? outer : 0xff000000 | (rgb & 0xfcfcfc) >>> 2;
                    }
                    tinted.setRGB(x, y, rgb);
                }
            }
        } else {
            for (int i = 0; i < 4096; i++) {
                if (!hair.visible(i, layer)) tinted.setRGB(i % 64, i / 64, 0xff171821);
            }
        }
        canvas.update(tinted, false);
        controls();
    }

    private void save() {
        draft.finish();
        if (parent instanceof CustomItemScreen item) {
            if (draft.count() == 0) return;
            item.extracted(draft);
            onClose();
            return;
        }
        var mask = hair.snapshot();
        var settings = eyes.snapshot();
        try {
            profiles.saveMasks(wardrobe.base(), mask, settings);
            wardrobe.setMasks(mask, settings);
            onClose();
        } catch (IOException e) {
            CustomizeYourSkinClient.LOG.warn("Cannot save skin masks", e);
            failed = true;
        }
    }

    private void history(boolean forward) {
        draft.history(forward);
        refresh();
    }

    private void center() {
        originX = LEFT + (side - scale * 64) / 2;
        originY = TOP + (side - scale * 64) / 2;
    }

    private void clampOrigin() {
        if (scale * 64 <= side) { center(); return; }
        originX = Math.clamp(originX, LEFT + side - scale * 64, LEFT);
        originY = Math.clamp(originY, TOP + side - scale * 64, TOP);
    }

    private void zoomCenter(int direction) {
        zoom(LEFT + side / 2, TOP + side / 2, direction);
    }

    private void zoom(double x, double y, int direction) {
        int next = Math.clamp(scale + direction * Math.max(1, minScale / 2), minScale, minScale * 8);
        originX = (int)Math.round(x - (x - originX) * next / scale);
        originY = (int)Math.round(y - (y - originY) * next / scale);
        scale = next;
        clampOrigin();
        controls();
    }

    private boolean inside(double x, double y) {
        return x >= LEFT && x < LEFT + side && y >= TOP && y < TOP + side;
    }

    private int pixel(double x, double y) {
        if (!inside(x, y)) return -1;
        if (editingEyes()) {
            int u = (int)((x - LEFT) * 8 / side), v = (int)((y - TOP) * 8 / side);
            return (8 + v) * 64 + faceX() + u;
        }
        if (x < originX || y < originY) return -1;
        int u = (int)(x - originX) / scale, v = (int)(y - originY) / scale;
        return u < 64 && v < 64 ? v * 64 + u : -1;
    }

    @Override public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        if (!inside(e.x(), e.y())) return super.mouseClicked(e, doubleClick);
        if (!editingEyes() && e.button() == InputConstants.MOUSE_BUTTON_MIDDLE) {
            panning = true;
        } else if (e.button() == InputConstants.MOUSE_BUTTON_LEFT || e.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            painting = true;
            draft.begin(pixel(e.x(), e.y()), e.button() == InputConstants.MOUSE_BUTTON_RIGHT ? Tool.ERASER : tool, activeLayer());
            refresh();
        }
        return true;
    }

    @Override public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        if (panning) {
            originX += (int)Math.round(dx);
            originY += (int)Math.round(dy);
            clampOrigin();
        } else if (painting) {
            draft.drag(pixel(e.x(), e.y()), activeLayer());
            refresh();
        } else return super.mouseDragged(e, dx, dy);
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent e) {
        if (!painting && !panning) return super.mouseReleased(e);
        painting = panning = false;
        draft.finish();
        controls();
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (!inside(x, y)) return super.mouseScrolled(x, y, horizontal, vertical);
        if (!editingEyes() && vertical != 0 && !painting) zoom(x, y, vertical > 0 ? 1 : -1);
        return true;
    }

    @Override public boolean keyPressed(KeyEvent e) {
        if (e.hasControlDownWithQuirk() && (e.key() == InputConstants.KEY_Z || e.key() == InputConstants.KEY_Y)) {
            history(e.key() == InputConstants.KEY_Y || e.hasShiftDown());
            return true;
        }
        return super.keyPressed(e);
    }

    @Override public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
        g.fill(0, 0, width, height, 0xff101018);
        g.fill(modelX, 0, width, height, 0xff181825);
        if (extracting()) g.centeredText(font, title, LEFT + side / 2, 7, 0xffffd76b);
        g.centeredText(font, label("tools"), (panel + modelX - 6) / 2, 7, -1);
        g.centeredText(font, label((editingEyes() ? tryGlasses : dressed) ? "outfit" : "mask"), (width + modelX) / 2, 7, -1);
        g.enableScissor(LEFT, TOP, LEFT + side, TOP + side);
        g.fill(LEFT, TOP, LEFT + side, TOP + side, 0xff242531);
        int unit = Math.max(2 * scale, 6);
        for (int y = 0; y < side; y += unit) {
            for (int x = y / unit % 2 * unit; x < side; x += unit * 2)
                g.fill(LEFT + x, TOP + y, LEFT + x + unit, TOP + y + unit, 0xff323441);
        }
        if (editingEyes()) drawEyes(g, pixel(mx, my));
        else drawHair(g, pixel(mx, my));
        g.disableScissor();
        g.outline(LEFT - 1, TOP - 1, side + 2, side + 2, 0xff515366);
        Component count = Component.translatable("cys.hair.count", draft.count());
        if (editingEyes()) {
            int row = GlassesFit.eyeRow(eyes.snapshot());
            count = row < 0 ? label("auto_off") : Component.translatable("cys.hair.fit", row - 7);
        }
        g.centeredText(font, failed ? label("error") : count, LEFT + side / 2, height - 24,
                failed ? 0xffff8888 : editingEyes() ? 0xffffd76b : 0xff63fbe6);
        var hint = label(scale == minScale && draft.count() == 0 ? "hint" : "nav");
        if (extracting() && draft.count() == 0) hint = CustomItemScreen.text("select");
        if (editingEyes()) hint = label(eyes.count() == 0 ? "eyes_hint" : "aligned");
        g.centeredText(font, font.width(hint) <= side ? hint : label(editingEyes() ?
                        (eyes.count() == 0 ? "eyes_short" : "aligned_short") : "nav_short"),
                LEFT + side / 2, height - 12, 0xffc4c6cf);
    }

    private int faceX() { return eyeLayer == Layer.INNER ? 8 : 40; }

    private void drawEyes(GuiGraphicsExtractor g, int over) {
        g.blit(RenderPipelines.GUI_TEXTURED, canvas.id(), LEFT, TOP, 8, 8, side, side, 8, 8, 64, 64);
        for (int v = 0; v < 8; v++) {
            for (int u = 0; u < 8; u++) {
                int x = LEFT + u * side / 8, y = TOP + v * side / 8;
                int w = LEFT + (u + 1) * side / 8 - x, h = TOP + (v + 1) * side / 8 - y;
                int i = (v + 8) * 64 + faceX() + u;
                g.fill(x, y, x + w, y + 1, 0x44000000);
                g.fill(x, y, x + 1, y + h, 0x44000000);
                if (eyes.selected(i)) {
                    g.outline(x, y, w, h, 0xffffd76b);
                    g.outline(x + 1, y + 1, w - 2, h - 2, 0xffffd76b);
                }
                if (i == over) g.outline(x, y, w, h, -1);
            }
        }
    }

    private void drawHair(GuiGraphicsExtractor g, int over) {
        int size = scale * 64;
        g.blit(RenderPipelines.GUI_TEXTURED, canvas.id(), originX, originY, 0, 0, size, size, 64, 64, 64, 64);
        if (scale >= 5) {
            for (int i = 0; i <= size; i += scale) {
                g.fill(originX + i, originY, originX + i + 1, originY + size, 0x45000000);
                g.fill(originX, originY + i, originX + size, originY + i + 1, 0x45000000);
            }
        }
        if (over >= 0)
            g.outline(originX + over % 64 * scale, originY + over / 64 * scale, scale, scale, -1);
    }

    @Override public void removed() {
        canvas.close();
        preview.close();
    }

    @Override public void onClose() { minecraft.gui.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
