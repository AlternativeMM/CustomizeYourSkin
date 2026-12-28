package net.alternative.customizeyourskin;

import com.mojang.blaze3d.platform.InputConstants;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlayerSkinWidget;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;

public final class WardrobeSmoke implements ClientModInitializer {
    private int tick;
    private int waiting;
    private int fittingIndex;
    private Path fittingDir;
    private final List<Fitting> fittings = new ArrayList<>();
    private record Fitting(Wardrobe.Category category, int index, int total, String id) {}

    @Override public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.gui.overlay() != null) return;
            if (tick == 0 && !(client.gui.screen() instanceof TitleScreen)) return;
            try {
                if (System.getenv("CYS_FITTING") != null) {
                    fit(client);
                    return;
                }
                run(client);
            } catch (Exception ex) {
                throw new AssertionError(ex);
            }
        });
    }

    // Optional local preview pass. No uploads, no writes to the profile or original skin.
    private void fit(Minecraft client) throws Exception {
        tick++;
        if (tick < 6) return;
        if (tick == 6) {
            fittingDir = Files.createTempDirectory(client.gameDirectory.toPath(), "fitting-");
            System.out.println("CYS fitting " + fittingDir);
            openFromMenu(client);
            var editor = (SkinEditorScreen) client.gui.screen();
            editor.onFilesDrop(List.of(Path.of(System.getenv("CYS_FITTING"))));
            ((MaskEditorScreen)client.gui.screen()).onClose();
            if (!findButton(editor, "publish").active) throw new AssertionError("Invalid base skin");
            var catalog = new Wardrobe(client.getResourceManager());
            for (var category : Wardrobe.Category.values()) {
                if (System.getenv("CYS_HATS_ONLY") != null && category != Wardrobe.Category.HATS) continue;
                var list = catalog.items(category);
                for (int i = 0; i < list.size(); i++) fittings.add(new Fitting(category, i, list.size(), list.get(i).id()));
            }
        }
        var editor = (SkinEditorScreen)client.gui.screen();
        int frame = (tick - 6) % 10;
        if (fittingIndex == fittings.size()) {
            if (frame == 7) {
                System.out.println("CYS PASS previewed " + fittingIndex + " items");
                editor.onClose();
                client.stop();
            }
            return;
        }
        var current = fittings.get(fittingIndex);
        if (frame == 0) {
            var mouse = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
            findButton(editor, "clear").onPress(mouse);
            if (current.category != Wardrobe.Category.PANTS)
                selectItem(editor, new Fitting(Wardrobe.Category.PANTS, 0, 11, "pants1"), mouse);
            if (current.category != Wardrobe.Category.SHIRTS)
                selectItem(editor, new Fitting(Wardrobe.Category.SHIRTS, 0, 4, "shirt1"), mouse);
            selectItem(editor, current, mouse);
        } else if (frame == 8) {
            Screenshot.grab(fittingDir.toFile(), current.id + ".png", client.gameRenderer.mainRenderTarget(),
                    1, result -> {});
            fittingIndex++;
        }
    }

    private void selectItem(SkinEditorScreen editor, Fitting current, MouseButtonInfo mouse) {
        var clear = findButton(editor, "clear");
        var tab = findButton(editor, current.category.name().toLowerCase(Locale.ROOT));
        if (tab.active) tab.onPress(mouse);
        int columns = Math.clamp(Math.round((clear.getWidth() + 2) / 62f), 2, 4);
        int step = Math.min(68, (clear.getWidth() + 2) / columns);
        int x = clear.getX() + 6 + current.index % columns * step;
        int row = current.index / columns;
        int y = 39 + row * step;
        editor.mouseScrolled(x, 39, 0, 100);
        if (y + step - 10 > editor.gridBottom()) {
            int rows = Math.ceilDiv(current.total, columns);
            // One scroll unit moves half a row. Stop at the selected row or the end.
            editor.mouseScrolled(x, 39, 0, -2.0 * row);
            y -= Math.min(row * step, rows * step - (editor.gridBottom() - 29));
        }
        if (!editor.mouseClicked(new MouseButtonEvent(x, y, mouse), false)) throw new AssertionError(current);
    }

    private void openFromMenu(Minecraft client) {
        var menu = client.gui.screen();
        var widgets = Screens.getWidgets(menu);
        String title = Component.translatable("cys.title").getString();
        var buttons = widgets.stream().filter(w -> w instanceof Button &&
                w.getMessage().getString().equals(title)).toList();
        var models = widgets.stream().filter(PlayerSkinWidget.class::isInstance).toList();
        if (buttons.size() != 1 || models.size() != 1) throw new AssertionError("Menu widgets");
        var model = models.getFirst();
        var mouse = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
        int x = model.getX() + model.getWidth() / 2, y = model.getY() + model.getHeight() / 2;
        menu.mouseClicked(new MouseButtonEvent(x, y, mouse), false);
        if (!menu.mouseDragged(new MouseButtonEvent(x + 5, y, mouse), 5, 0))
            throw new AssertionError("Menu skin rotation");
        menu.mouseReleased(new MouseButtonEvent(x + 5, y, mouse));
        var button = buttons.getFirst();
        menu.mouseClicked(new MouseButtonEvent(button.getX() + 5, button.getY() + 5, mouse), false);
        if (!(client.gui.screen() instanceof SkinEditorScreen)) throw new AssertionError("Open from menu");
    }

    private Button findButton(net.minecraft.client.gui.screens.Screen editor, String key) {
        String text = Component.translatable("cys." + key).getString();
        return Screens.getWidgets(editor).stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.getMessage().getString().equals(text)).findFirst().orElseThrow();
    }

    // Independent outer-to-inner coordinates, including unused UV padding.
    private static int innerPixel(int x, int y, boolean slim) {
        int i = y * 64 + x;
        if (y < 16) return (y < 8 ? x >= 40 && x < 56 : x >= 32) ? i - 32 : -1;
        if (y < 32) return -1;
        if (y < 48) {
            boolean surface = y < 36
                    ? x >= 4 && x < 12 || x >= 20 && x < 36 || x >= 44 && x < (slim ? 50 : 52)
                    : x < (slim ? 54 : 56);
            return surface ? i - 16 * 64 : -1;
        }
        if (y < 52 ? x >= 4 && x < 12 : x < 16) return i + 16;
        if (y < 52 ? x >= 52 && x < (slim ? 58 : 60) : x >= 48 && x < (slim ? 62 : 64)) return i - 16;
        return -1;
    }

    private static void verifyOverlay(BufferedImage base, BufferedImage layer, BufferedImage actual, String id, boolean slim) {
        var reference = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        var g = reference.createGraphics();
        try {
            g.setComposite(java.awt.AlphaComposite.Src);
            g.drawImage(base, 0, 0, null);
            g.setComposite(java.awt.AlphaComposite.SrcOver);
            g.drawImage(layer, 0, 0, null);
        } finally {
            g.dispose();
        }
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                int inner = innerPixel(x, y, slim);
                int pixel = actual.getRGB(x, y);
                if (inner >= 0 && (layer.getRGB(inner % 64, inner / 64) >>> 24) >= 254) {
                    int outer = layer.getRGB(x, y);
                    if ((pixel >>> 24) != (outer >>> 24) || ((outer >>> 24) == 255 && pixel != outer))
                        throw new AssertionError(id + " leaked overlay at " + x + "," + y);
                } else if (pixel != reference.getRGB(x, y)) {
                    throw new AssertionError(id + " changed an uncovered pixel at " + x + "," + y);
                }
            }
        }
    }

    private static void checkArmFit(Minecraft client, Wardrobe w) throws Exception {
        var src = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++)
            src.setRGB(x, y, 0xff000000 | y << 8 | x);
        byte[] original = SkinImages.png(src);
        var narrow = ArmFit.fit(src, CustomStore.Model.BOTH, true);
        if (ArmFit.wide(narrow) || ArmFit.fit(narrow, CustomStore.Model.BOTH, true) != narrow
                || ArmFit.fit(src, CustomStore.Model.SLIM, true) != src
                || ArmFit.fit(src, CustomStore.Model.WIDE, false) != src)
            throw new AssertionError("Arm detection or double conversion");
        int[] sides = {0,1,2,3,4,-1,7,8,9,10,11,12,-1,15,-2,-2};
        int[] ends = {0,1,2,3,4,-1,7,8,-1,11,-2,-2,12,13,14,15};
        var checked = new BitSet();
        for (int origin : new int[]{1064,2088,3104,3120}) {
            for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
                int u = origin % 64, v = origin / 64 + y;
                int[] map = y < 4 ? ends : sides;
                int actual = narrow.getRGB(u+x, v);
                int source = map[x];
                boolean ok = source == -2 ? actual == 0 : source == -1
                        ? actual == src.getRGB(u+map[x-1]+1, v) || actual == src.getRGB(u+map[x-1]+2, v)
                        : actual == src.getRGB(u+source, v);
                if (!ok) throw new AssertionError("Arm UV " + (u+x) + "," + v);
                checked.set(v * 64 + u + x);
            }
        }
        for (int i=0; i<4096; i++) if (!checked.get(i)
                && src.getRGB(i%64,i/64) != narrow.getRGB(i%64,i/64)) throw new AssertionError("Changed outside arms");
        if (!Arrays.equals(original, SkinImages.png(src))) throw new AssertionError("Input mutated");
        var detail = new BufferedImage(64,64,BufferedImage.TYPE_INT_ARGB);
        for (int x = 44; x <= 47; x++) detail.setRGB(x,20, x == 46 ? 0xff00ffaa : 0xff111111);
        detail.setRGB(45,36,0x80123456);
        var forced = ArmFit.fit(detail, CustomStore.Model.WIDE, true);
        if (forced.getRGB(45,20) != 0xff00ffaa || forced.getRGB(45,36) != 0x80123456)
            throw new AssertionError("Lost contrast or alpha");
        var strands = new BitSet();
        strands.set(20*64+45);
        strands.set(52*64+47);
        var mapped = ArmFit.narrow(detail, strands);
        if (mapped.image().getRGB(45,20) != 0xff111111 || !mapped.mask().get(52*64+45)
                || !mapped.mask().get(20*64+45) || mapped.mask().cardinality()!=2 || !strands.get(52*64+47))
            throw new AssertionError("Hair on narrow arms");

        byte[] base = w.basePng();
        int count = 0;
        for (var slot : Wardrobe.Category.values()) for (var item : w.items(slot)) {
            var raw = w.readLayer(item);
            var bytes = SkinImages.png(raw);
            if (ArmFit.wide(raw)) count++;
            w.toggle(item);
            byte[] steve = SkinImages.png(w.combined());
            w.setSlim(true);
            var alex = w.combined();
            if (ArmFit.wide(alex) || !w.equipped(item)) throw new AssertionError("Unfitted " + item.id());
            var check = new Wardrobe(client.getResourceManager());
            check.restore(w.profile());
            if (base != null) check.importBase(Path.of("config", "customizeyourskin", "base_skin.png"));
            if (!Arrays.equals(SkinImages.png(alex), SkinImages.png(check.combined())))
                throw new AssertionError("Reload on Alex " + item.id());
            w.setSlim(false);
            if (!Arrays.equals(steve, SkinImages.png(w.combined())) || !Arrays.equals(bytes, SkinImages.png(w.readLayer(item)))
                    || !Arrays.equals(base, w.basePng())) throw new AssertionError("Round trip " + item.id());
            w.toggle(item);
        }
        System.out.println("CYS PASS arm UVs + masks + both layers + 104 Steve/Alex/reload/Steve checks, wide layers " + count);
    }

    private static void checkOutfits(Wardrobe w, BufferedImage base) throws Exception {
        var textures = new LinkedHashMap<Wardrobe.Item, BufferedImage>();
        var layers = new EnumMap<Wardrobe.Category, BufferedImage>(Wardrobe.Category.class);
        var noHair = new BitSet();
        for (boolean slim : new boolean[]{false, true}) {
            for (var slot : Wardrobe.Category.values())
                for (var item : w.items(slot)) textures.put(item, w.fittedLayer(item, slim));
            var mannequin = ArmFit.fit(base, CustomStore.Model.BOTH, slim);
            int pairs = 0, jackets = 0;
            for (var lower : textures.keySet()) {
                layers.clear();
                layers.put(lower.category(), textures.get(lower));
                var under = SkinImages.compose(mannequin, layers, noHair, slim);
                for (var upper : textures.keySet()) {
                    if (upper.category().compareTo(lower.category()) <= 0) continue;
                    layers.put(upper.category(), textures.get(upper));
                    var actual = SkinImages.compose(mannequin, layers, noHair, slim);
                    verifyOverlay(under, textures.get(upper), actual, lower.id() + " + " + upper.id(), slim);
                    layers.remove(upper.category());
                    pairs++;
                    if (lower.category() == Wardrobe.Category.SHIRTS && upper.category() == Wardrobe.Category.OUTERWEAR)
                        jackets++;
                }
                if (!Arrays.equals(SkinImages.png(under), SkinImages.png(SkinImages.compose(mannequin, layers, noHair, slim))))
                    throw new AssertionError("Removing upper layer changed " + lower.id());
            }
            if (jackets != 88) throw new AssertionError(jackets);
            System.out.println("CYS PASS " + pairs + " item pairs including " + jackets + " shirts + jackets on "
                    + (slim ? "Alex" : "Steve"));
        }
    }

    private void checkFavorites(Minecraft client, SkinProfileManager store) throws Exception {
        var menu = client.gui.screen();
        var wardrobe = new Wardrobe(client.getResourceManager());
        wardrobe.restore(new SkinProfileManager.Profile("slim", Map.of("BANDANAS", "bandage1")));
        if (!wardrobe.profile().items().equals(Map.of("HATS", "bandage1"))) throw new AssertionError("Legacy headband");
        wardrobe.clear();
        wardrobe.restore(new SkinProfileManager.Profile("slim", Map.of("BANDANAS", "bandage1", "HATS", "hat1")));
        if (!wardrobe.profile().items().equals(Map.of("HATS", "hat1"))) throw new AssertionError("Legacy hat");
        wardrobe.clear();
        var editor = new SkinEditorScreen(menu, wardrobe, store);
        client.gui.setScreen(editor);
        var left = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
        var right = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_RIGHT, 0);
        var clear = findButton(editor, "clear");
        int x = clear.getX() + 6;
        findButton(editor, "favorites").onPress(left);
        if (editor.mouseClicked(new MouseButtonEvent(x, 39, left), false)) throw new AssertionError("Empty favorites");
        var profile = wardrobe.profile();
        var all = new ArrayList<String>();
        for (var category : Wardrobe.Category.values()) {
            var list = wardrobe.items(category);
            for (int i = 0; i < list.size(); i++) {
                String id = list.get(i).id();
                selectItem(editor, new Fitting(category, i, list.size(), id), right);
                all.add(id);
            }
        }
        if (!new ArrayList<>(store.loadFavorites()).equals(all) || !wardrobe.profile().equals(profile))
            throw new AssertionError("Favorite registration");
        findButton(editor, "favorites").onPress(left);
        editor.mouseScrolled(x, 39, 0, -200);
        for (int i = 0; i < all.size(); i++) {
            if (!editor.mouseClicked(new MouseButtonEvent(x, 39, right), false))
                throw new AssertionError("Scroll after deleting favorite " + i);
        }
        if (!store.loadFavorites().isEmpty()) throw new AssertionError("Favorite removal");
        selectItem(editor, new Fitting(Wardrobe.Category.HATS, 14, 16, "bandage1"), right);
        selectItem(editor, new Fitting(Wardrobe.Category.GLASSES, 0, 4, "g1"), right);
        selectItem(editor, new Fitting(Wardrobe.Category.SHIRTS, 0, 4, "shirt1"), right);
        selectItem(editor, new Fitting(Wardrobe.Category.PANTS, 0, 11, "pants1"), right);
        selectItem(editor, new Fitting(Wardrobe.Category.HATS, 0, 16, "hat1"), right);
        editor.onClose();
        if (!store.load().equals(profile)) throw new AssertionError("Favorites changed saved outfit");
        wardrobe = new Wardrobe(client.getResourceManager());
        editor = new SkinEditorScreen(menu, wardrobe, new SkinProfileManager(store.baseFile().getParent()));
        client.gui.setScreen(editor);
        clear = findButton(editor, "clear");
        clear.onPress(left);
        findButton(editor, "favorites").onPress(left);
        int step = Math.min(68, (clear.getWidth() + 2) / Math.clamp(Math.round((clear.getWidth() + 2) / 62f), 2, 4));
        for (int i = 0; i < 2; i++) editor.mouseClicked(new MouseButtonEvent(x + i * step, 39, left), false);
        if (!wardrobe.profile().items().equals(Map.of("HATS", "bandage1", "GLASSES", "g1")))
            throw new AssertionError("Mixed favorites");
        editor.mouseClicked(new MouseButtonEvent(clear.getX() + step - 11, 35, left), false);
        if (store.loadFavorites().contains("bandage1") || !"bandage1".equals(wardrobe.profile().items().get("HATS")))
            throw new AssertionError("Star click changed outfit");
        selectItem(editor, new Fitting(Wardrobe.Category.HATS, 14, 16, "bandage1"), right);
        selectItem(editor, new Fitting(Wardrobe.Category.HATS, 0, 16, "hat1"), left);
        if (!"hat1".equals(wardrobe.profile().items().get("HATS"))) throw new AssertionError("Same head slot");
        System.out.println("CYS PASS 104 favorites, persistence, star, scrolling, legacy headwear and mixed slots");
    }

    private void checkHairPixels(BufferedImage source) throws Exception {
        var base = SkinImages.read(new ByteArrayInputStream(SkinImages.png(source)));
        var copy = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        copy.setRGB(0, 0, 64, 64, base.getRGB(0, 0, 64, 64, null, 0, 64), 0, 64);
        int hair = 0xff853054, blue = 0xff2755cc;
        for (int x = 20; x < 28; x++) {
            copy.setRGB(x, 23, hair);
            copy.setRGB(x, 39, 0);
        }
        copy.setRGB(24, 23, 0xff86457b);
        copy.setRGB(26, 39, hair);
        var mask = new PixelMask(copy, true, new BitSet());
        var both = PixelMask.Layer.BOTH;
        mask.begin(23 * 64 + 20, PixelMask.Tool.FILL, both);
        for (int x = 20; x < 28; x++)
            if (mask.selected(23 * 64 + x) != (x < 24)) throw new AssertionError("Fill");
        mask.begin(23 * 64 + 20, PixelMask.Tool.PICK, both);
        if (!mask.selected(23 * 64 + 25) || mask.selected(39 * 64 + 26)) throw new AssertionError("Pick scope");
        mask.clear();
        mask.begin(23 * 64 + 20, PixelMask.Tool.BRUSH, PixelMask.Layer.OUTER);
        if (mask.count() != 0) throw new AssertionError("Inner layer locked");
        mask.begin(23 * 64 + 20, PixelMask.Tool.BRUSH, both);
        mask.drag(23 * 64 + 24, both);
        mask.finish();
        if (mask.count() != 5) throw new AssertionError("Stroke gap");
        mask.begin(23 * 64 + 21, PixelMask.Tool.ERASER, both);
        mask.finish();
        mask.history(false);
        if (mask.count() != 5) throw new AssertionError("Undo");
        mask.history(true);
        if (mask.count() != 4) throw new AssertionError("Redo");
        mask.begin(39 * 64 + 26, PixelMask.Tool.BRUSH, both);
        mask.finish();
        var layer = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        for (int x = 20; x < 28; x++) {
            layer.setRGB(x, 23, blue);
            layer.setRGB(x, 39, blue);
        }
        layer.setRGB(9, 9, blue);
        mask.begin(9 * 64 + 9, PixelMask.Tool.BRUSH, both);
        mask.finish();
        var layers = new EnumMap<Wardrobe.Category, BufferedImage>(Wardrobe.Category.class);
        for (var slot : List.of(Wardrobe.Category.SHIRTS, Wardrobe.Category.OUTERWEAR, Wardrobe.Category.SUITS)) {
            layers.put(slot, layer);
            var image = SkinImages.compose(copy, layers, mask.protectedPixels(), true);
            if (image.getRGB(20, 23) != hair || image.getRGB(20, 39) != 0 || image.getRGB(21, 39) != blue
                    || image.getRGB(24, 23) != copy.getRGB(24, 23) || image.getRGB(26, 39) != hair
                    || image.getRGB(26, 23) != blue || layer.getRGB(20, 23) != blue)
                throw new AssertionError("Hair under " + slot);
        }
        layers.clear();
        layers.put(Wardrobe.Category.HATS, layer);
        var hat = SkinImages.compose(copy, layers, mask.protectedPixels(), true);
        if (hat.getRGB(9, 9) != blue || hat.getRGB(41, 9) != 0) throw new AssertionError("Hat priority");
        System.out.println("CYS PASS hair tools, layers, clothing and hats");
    }

    private static BitSet markEyes(int top) {
        var eyes = new BitSet();
        for (int y = top; y < top + 2; y++) {
            eyes.set(y * 64 + 10);
            eyes.set(y * 64 + 13);
        }
        return eyes;
    }

    private void checkGlasses(Minecraft client, SkinProfileManager store) throws Exception {
        var w = new Wardrobe(client.getResourceManager());
        w.importBase(store.baseFile());
        var frames = w.items(Wardrobe.Category.GLASSES);
        if (!frames.stream().map(Wardrobe.Item::id).toList().equals(List.of("g1", "g4", "g5", "g6")))
            throw new AssertionError("Duplicate frames");
        store.saveFavorites(new LinkedHashSet<>(List.of("g3", "g1", "g2", "g4")));
        if (!new ArrayList<>(store.loadFavorites()).equals(List.of("g1", "g4"))) throw new AssertionError("Legacy favorites");
        store.saveFavorites(Set.of());
        var black = w.readLayer(frames.getFirst());
        for (int n = 1; n <= 3; n++) {
            var old = new SkinProfileManager.Profile("slim", Map.of("GLASSES", "g" + n));
            w.restore(old);
            if (!w.equipped(frames.getFirst()) || !w.profile().equals(old)) throw new AssertionError("Old frame");
            var mask = markEyes(14 - n);
            var aligned = GlassesFit.align(black, mask);
            BufferedImage legacy;
            try (var in = client.getResourceManager().open(Wardrobe.resource(
                    "textures/accessories/glasses_" + n + ".png"))) {
                legacy = SkinImages.read(in);
            }
            for (int y = 8; y < 16; y++) for (int x = 0; x < 64; x++) {
                int a = aligned.getRGB(x,y), b = legacy.getRGB(x,y);
                if (a != b && ((a >>> 24) >= 10 || (b >>> 24) >= 10)) throw new AssertionError("Legacy alignment " + n);
            }
            var original = SkinImages.png(w.combined());
            w.setMasks(new BitSet(), markEyes(12));
            if (!Arrays.equals(SkinImages.png(w.combined()), SkinImages.png(w.previewGlasses(
                    new BitSet(), markEyes(12), legacy)))) throw new AssertionError("PNG mismatches preview");
            w.setMasks(new BitSet(), new BitSet());
            if (!Arrays.equals(original, SkinImages.png(w.combined()))) throw new AssertionError("Old height lost");
            w.toggle(frames.getFirst());
            if (w.equipped(frames.getFirst())) throw new AssertionError("Remove old frame");
        }
        for (var item : frames) {
            var source = w.readLayer(item);
            byte[] before = SkinImages.png(source);
            for (int top = 8; top <= 14; top++) {
                var result = GlassesFit.align(source, markEyes(top));
                int shift = switch (item.id()) {
                    case "g4" -> Math.clamp(top, 9, 13) - 13;
                    case "g6" -> top - 14;
                    default -> top - 13;
                };
                for (int y = 8; y < 16; y++) for (int x = 0; x < 64; x++) {
                    int in = source.getRGB(x, y);
                    if ((in >>> 24) >= 10 && result.getRGB(x, y + shift) != in)
                        throw new AssertionError("Lost frame pixel " + item.id());
                }
            }
            if (!Arrays.equals(before, SkinImages.png(source))) throw new AssertionError("Modified frame");
        }
        System.out.println("CYS PASS auto-fit four frames at 7 heights, 3 legacy versions, favorites and PNG");
    }

    private void selectEyes(MaskEditorScreen screen) {
        var mouse = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
        findButton(screen, "hair.eyes_tab").onPress(mouse);
        int side = Math.min(Math.min(screen.height - 48, screen.width - 174), 448);
        for (int u : new int[] {2,5}) for (int v : new int[] {5,6}) {
            var event = new MouseButtonEvent(5 + (u + .5) * side / 8, 21 + (v + .5) * side / 8, mouse);
            if (!screen.mouseClicked(event, false)) throw new AssertionError("Eye click");
            screen.mouseReleased(event);
        }
    }

    private void checkHairScreen(Minecraft client, SkinEditorScreen editor, SkinProfileManager store) throws Exception {
        var mouse = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
        editor.onFilesDrop(List.of(store.baseFile()));
        var screen = (MaskEditorScreen)client.gui.screen();
        int side = Math.min(Math.min(screen.height - 48, screen.width - 174), 448);
        int scale = side / 64;
        int offset = (side - scale * 64) / 2 + scale / 2;
        int x = 5 + offset + 8 * scale, y = 21 + offset + 8 * scale;
        var start = new MouseButtonEvent(x, y, mouse);
        var end = new MouseButtonEvent(x + 7 * scale, y, mouse);
        screen.mouseClicked(start, false);
        screen.mouseDragged(end, 7 * scale, 0);
        screen.mouseReleased(end);
        findButton(screen, "hair.done").onPress(mouse);
        var skin = SkinImages.read(new ByteArrayInputStream(Files.readAllBytes(store.baseFile())));
        var loaded = store.loadMasks(skin).hair();
        if (loaded.cardinality() != 8 || !loaded.get(8 * 64 + 15)) throw new AssertionError("Save mask");
        var other = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        if (!store.loadMasks(other).hair().isEmpty()) throw new AssertionError("Mask leaked to another base");
        findButton(editor, "hair").onPress(mouse);
        screen = (MaskEditorScreen)client.gui.screen();
        findButton(screen, "hair.clear").onPress(mouse);
        screen.onClose();
        if (!store.loadMasks(skin).hair().equals(loaded)) throw new AssertionError("Cancel");
        findButton(editor, "hair").onPress(mouse);
        screen = (MaskEditorScreen)client.gui.screen();
        selectEyes(screen);
        findButton(screen, "hair.done").onPress(mouse);
        var saved = store.loadMasks(skin);
        if (!saved.hair().equals(loaded) || !saved.eyes().equals(markEyes(13))
                || !store.loadMasks(other).eyes().isEmpty()) throw new AssertionError("Eye mask persistence");
        findButton(editor, "hair").onPress(mouse);
        screen = (MaskEditorScreen)client.gui.screen();
        findButton(screen, "hair.eyes_tab").onPress(mouse);
        findButton(screen, "hair.clear").onPress(mouse);
        findButton(screen, "hair.done").onPress(mouse);
        if (!store.loadMasks(skin).hair().equals(loaded) || !store.loadMasks(skin).eyes().isEmpty())
            throw new AssertionError("Clearing eyes changed hair");
        store.saveMasks(skin, new BitSet(), new BitSet());
        Files.delete(store.baseFile().getParent().resolve("hair"));
        findButton(editor, "clear").onPress(mouse);
        selectItem(editor, new Fitting(Wardrobe.Category.PANTS, 0, 11, "pants1"), mouse);
        selectItem(editor, new Fitting(Wardrobe.Category.SHIRTS, 0, 4, "shirt1"), mouse);
        editor.onFilesDrop(List.of(store.baseFile()));
        screen = (MaskEditorScreen)client.gui.screen();
        for (int row = 0; row < 4; row++) {
            var a = new MouseButtonEvent(x - 8 * scale, y + row * scale, mouse);
            var b = new MouseButtonEvent(x + (row < 2 ? 23 : 0) * scale, y + row * scale, mouse);
            screen.mouseClicked(a, false);
            screen.mouseDragged(b, b.x() - a.x(), 0);
            screen.mouseReleased(b);
        }
        screen.mouseScrolled(x, y, 0, 1);
        screen.mouseScrolled(x, y, 0, 1);
        findButton(screen, "hair.try_on").onPress(mouse);
        System.out.println("CYS PASS mask save, reload, cancel and isolation by skin");
    }

    private int previewWait;
    private final CustomSmoke custom = new CustomSmoke();

    private void run(Minecraft client) throws Exception {
        if (tick == 2 && !custom.finished()) {
            custom.run(client);
            return;
        }
        // Let the renderer catch up after the synchronous catalog tests.
        if (tick == 6 && previewWait++ < 12) return;
        if (tick == 68 && (client.player == null || client.gui.screen() != null)) {
            if (++waiting > 1800) throw new AssertionError("Timed out waiting for world");
            return;
        }
        switch (++tick) {
            case 5 -> {
                var w = new Wardrobe(client.getResourceManager());
                Path skin = Path.of("config", "customizeyourskin", "base_skin.png");
                if (Files.isRegularFile(skin)) w.importBase(skin);
                var base = w.combined();
                checkArmFit(client, w);
                checkHairPixels(base);
                checkOutfits(w, base);
                byte[] original = SkinImages.png(base);
                var strand = new BitSet();
                for (int y = 20; y < 30; y++) {
                    strand.set(y * 64 + 21);
                    strand.set(y * 64 + 34);
                }
                var protectedPixels = new PixelMask(base, w.slim(), strand).protectedPixels();
                int count = 0;
                for (var tab : Wardrobe.Category.values()) {
                    for (var item : w.items(tab)) {
                        w.toggle(item);
                        if (!w.equipped(item)) throw new AssertionError(item);
                        var output = SkinImages.read(new ByteArrayInputStream(SkinImages.png(w.combined())));
                        try (var stream = client.getResourceManager().open(item.texture())) {
                            verifyOverlay(base, SkinImages.read(stream), output, item.id(), w.slim());
                        }
                        w.setHair(strand);
                        var marked = SkinImages.read(new ByteArrayInputStream(SkinImages.png(w.combined())));
                        boolean behindHair = switch (tab) {
                            case HATS, ACCESSORIES, GLASSES -> false;
                            default -> true;
                        };
                        for (int i = 0; i < 4096; i++) {
                            var expected = behindHair && protectedPixels.get(i) ? base : output;
                            if (marked.getRGB(i % 64, i / 64) != expected.getRGB(i % 64, i / 64))
                                throw new AssertionError("Hair mask " + item.id() + " at " + i);
                        }
                        w.setHair(new BitSet());
                        w.toggle(item);
                        if (w.equipped(item)) throw new AssertionError(item);
                        if (!Arrays.equals(original, SkinImages.png(w.combined())))
                            throw new AssertionError("Base changed after removing " + item.id());
                        count++;
                    }
                }
                if (count != 104) throw new AssertionError(count);
                System.out.println("CYS PASS hair masks, body overlays, PNG output and removal for " + count + " items");
                var tmp = Files.createTempDirectory("wardrobe-smoke");
                var store = new SkinProfileManager(tmp);
                var profile = new SkinProfileManager.Profile("slim", Map.of("PANTS","pants10",
                        "SHOES","shoes3","ACCESSORIES","accessories1","GLASSES","g1","OUTERWEAR","top11"));
                store.save(profile, SkinImages.png(w.combined()));
                w.restore(store.load());
                w.importBase(store.baseFile());
                if (!w.profile().equals(profile)) throw new AssertionError(w.profile());
                byte[] before = w.basePng();
                try {
                    w.importBase(tmp.resolve("profile.json"));
                    throw new AssertionError("Accepted a non-PNG file");
                } catch (java.io.IOException expected) {
                    if (!Arrays.equals(before, w.basePng())) throw new AssertionError("Lost base");
                }
                var bad = new java.awt.image.BufferedImage(64, 32, java.awt.image.BufferedImage.TYPE_INT_ARGB);
                try {
                    SkinImages.read(new ByteArrayInputStream(SkinImages.png(bad)));
                    throw new AssertionError("Accepted 64x32");
                } catch (java.io.IOException expected) { }
                var request = SkinUploader.request("dummy", before, true);
                if (!request.method().equals("POST") || request.bodyPublisher().orElseThrow()
                        .contentLength() <= before.length) throw new AssertionError("Multipart");
                if (SkinUploader.upload("", w.basePng(), true).join() != 401) throw new AssertionError();
                openFromMenu(client);
                ((SkinEditorScreen)client.gui.screen()).onClose();
                checkGlasses(client, store);
                checkFavorites(client, store);
                var editor = (SkinEditorScreen)client.gui.screen();
                checkHairScreen(client, editor, store);
                Files.delete(tmp.resolve("favorites.json"));
                Files.delete(store.baseFile());
                Files.delete(tmp.resolve("profile.json"));
                Files.delete(tmp);
                System.out.println("CYS PASS 104 items + profile + PNG + missing credentials");
            }
            case 8 -> Screenshot.grab(client, false);
            case 9 -> selectEyes((MaskEditorScreen)client.gui.screen());
            case 14 -> Screenshot.grab(client, false);
            case 15 -> {
                var screen = (MaskEditorScreen)client.gui.screen();
                var key = Component.translatable("cys.hair.frames", 1, 4).getString();
                Screens.getWidgets(screen).stream().filter(Button.class::isInstance).map(Button.class::cast)
                        .filter(b -> b.getMessage().getString().equals(key)).findFirst().orElseThrow()
                        .onPress(new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
            }
            case 19 -> Screenshot.grab(client, false);
            case 20 -> ((MaskEditorScreen)client.gui.screen()).onClose();
            case 21 -> {
                var editor = (SkinEditorScreen)client.gui.screen();
                var mouse = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
                for (var category : Wardrobe.Category.values()) {
                    var tab = findButton(editor, category.name().toLowerCase(Locale.ROOT));
                    if (tab.active) {
                        int tx = tab.getX() + tab.getWidth() / 2, ty = tab.getY() + tab.getHeight() / 2;
                        editor.mouseClicked(new MouseButtonEvent(tx, ty, mouse), false);
                        editor.mouseReleased(new MouseButtonEvent(tx, ty, mouse));
                    }
                    if (tab.active) throw new AssertionError("Category " + category);
                }
                var save = findButton(editor, "publish");
                var preview = Screens.getWidgets(editor).stream().filter(PlayerSkinWidget.class::isInstance)
                        .findFirst().orElseThrow();
                if (save.getWidth() > 96 || save.getWidth() >= preview.getWidth()
                        || Math.abs(save.getX() + save.getWidth()/2 - preview.getX() - preview.getWidth()/2) > 1)
                    throw new AssertionError("Save position");
                System.out.println("CYS PASS ten category buttons + compact controls");
                String suits = Component.translatable("cys.suits").getString();
                for (var widget : Screens.getWidgets(editor)) {
                    if (widget instanceof Button button && (button.getMessage().getString().equals(suits)
                            || button.getMessage().getString().startsWith("Steve"))) button.onPress(mouse);
                }
                int x = findButton(editor, "clear").getX() + 6;
                editor.mouseClicked(new MouseButtonEvent(x, 39, mouse), false);
                editor.mouseScrolled(x, 39, 0, -2);
                editor.mouseScrolled(x, 39, 0, 2);
            }
            case 27 -> Screenshot.grab(client, false);
            case 32 -> {
                var editor = (SkinEditorScreen)client.gui.screen();
                var mouse = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
                var clear = findButton(editor, "clear");
                clear.onPress(mouse);
                selectItem(editor, new Fitting(Wardrobe.Category.PANTS, 0, 11, "pants1"), mouse);
                selectItem(editor, new Fitting(Wardrobe.Category.SHIRTS, 0, 4, "shirt1"), mouse);
                selectItem(editor, new Fitting(Wardrobe.Category.HATS, 14, 16, "bandage1"), mouse);
            }
            case 39 -> Screenshot.grab(client, false);
            case 41 -> findButton((SkinEditorScreen)client.gui.screen(), "favorites")
                    .onPress(new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
            case 47 -> Screenshot.grab(client, false);
            case 48 -> findButton((SkinEditorScreen)client.gui.screen(), "custom")
                    .onPress(new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
            case 52 -> Screenshot.grab(client, false);
            case 53 -> {
                var editor = (SkinEditorScreen)client.gui.screen();
                var mouse = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
                findButton(editor, "clear").onPress(mouse);
                selectItem(editor, new Fitting(Wardrobe.Category.PANTS, 0, 11, "pants1"), mouse);
                selectItem(editor, new Fitting(Wardrobe.Category.SHIRTS, 2, 4, "shirt3"), mouse);
                selectItem(editor, new Fitting(Wardrobe.Category.OUTERWEAR, 10, 22, "top11"), mouse);
            }
            case 59 -> Screenshot.grab(client.gameDirectory, "shirt3-top11-fixed.png",
                    client.gameRenderer.mainRenderTarget(), 1, result -> {});
            case 60 -> ((SkinEditorScreen)client.gui.screen()).onClose();
            case 62 -> {
                if (!(client.gui.screen() instanceof TitleScreen)) throw new AssertionError("Back to title");
                Screenshot.grab(client, false);
            }
            case 64 -> openFromMenu(client);
            case 68 -> {
                ((SkinEditorScreen)client.gui.screen()).onClose();
                System.out.println("CYS PASS screen + reopen");
                String name = "CYS-smoke-" + UUID.randomUUID();
                var settings = new LevelSettings(name, GameType.CREATIVE,
                        LevelSettings.DifficultySettings.DEFAULT, false, WorldDataConfiguration.DEFAULT);
                client.createWorldOpenFlows().createFreshLevel(name, settings, WorldOptions.testWorldWithRandomSeed(),
                        WorldPresets::createTestWorldDimensions, client.gui.screen());
            }
            case 83 -> {
                var original = client.player.getSkin();
                var test = new Wardrobe(client.getResourceManager());
                CustomizeYourSkinClient.APPLIED.update(test.combined(), true);
                var changed = client.player.getSkin();
                if (changed.body().equals(original.body()) || !Objects.equals(changed.cape(), original.cape())
                        || !Objects.equals(changed.elytra(), original.elytra())) throw new AssertionError("Mixin");
                CustomizeYourSkinClient.APPLIED.close();
                client.gui.setScreen(new PauseScreen(true));
            }
            case 92 -> Screenshot.grab(client, false);
            case 104 -> {
                openFromMenu(client);
                var editor = (SkinEditorScreen)client.gui.screen();
                for (var widget : Screens.getWidgets(editor)) {
                    if (widget instanceof Button button && button.getMessage().getString()
                            .equals(Component.translatable("cys.shoes").getString())) {
                        button.onPress(new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
                    }
                }
                int x = findButton(editor, "clear").getX() + 6;
                editor.mouseScrolled(x, 39, 0, -30);
            }
            case 110 -> Screenshot.grab(client, false);
            case 114 -> {
                var editor = (SkinEditorScreen)client.gui.screen();
                int left = findButton(editor, "clear").getX() - 4;
                int right = findButton(editor, "clear").getRight() + 4;
                int columns = Math.clamp(Math.round((right - left - 6) / 62f), 2, 4);
                int step = Math.min(68, (right - left - 6) / columns);
                int x = left + 10 + 12 % columns * step;
                int y = Math.min(editor.gridBottom() - step + 10, 39 + 12 / columns * step);
                var mouse = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
                if (!editor.mouseClicked(new MouseButtonEvent(x, y, mouse), false))
                    throw new AssertionError("shoes13");
                editor.mouseClicked(new MouseButtonEvent(right + 40, 80, mouse), false);
                if (!editor.mouseDragged(new MouseButtonEvent(right + 60, 80, mouse), 20, 0))
                    throw new AssertionError("Skin rotation");
                editor.mouseReleased(new MouseButtonEvent(right + 60, 80, mouse));
            }
            case 151 -> Screenshot.grab(client, false);
            case 168 -> {
                ((SkinEditorScreen)client.gui.screen()).onClose();
                if (!(client.gui.screen() instanceof PauseScreen)) throw new AssertionError("Back");
                System.out.println("CYS PASS pause + mixin + back");
                client.disconnectWithSavingScreen();
            }
            case 188 -> {
                client.stop();
            }
        }
    }
}
