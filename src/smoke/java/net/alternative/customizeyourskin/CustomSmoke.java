package net.alternative.customizeyourskin;

import com.mojang.blaze3d.platform.InputConstants;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import net.alternative.customizeyourskin.Wardrobe.Category;

final class CustomSmoke {
    private final MouseButtonInfo left = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
    private final MouseButtonInfo right = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_RIGHT, 0);
    private int tick;
    private Path temp, input, shots;
    private Wardrobe wardrobe;
    private SkinProfileManager store;
    private SkinEditorScreen editor;
    private Screen menu;
    private String id;
    private byte[] base;

    boolean finished() { return tick >= 80; }

    private Button button(Screen screen, String key) {
        var label = Component.translatable("cys." + key).getString();
        return Screens.getWidgets(screen).stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.visible && b.getMessage().getString().equals(label)).findFirst().orElseThrow(() -> new AssertionError(key));
    }

    private void press(Screen screen, String key) {
        var b = button(screen,key);
        if (!b.active) throw new AssertionError("Inactive " + key);
        b.onPress(left);
    }

    private void click(int index, boolean edit, MouseButtonInfo info) {
        var clear = button(editor,"clear");
        int width = clear.getWidth() + 2;
        int step = Math.min(68, width / Math.clamp(Math.round(width / 62f), 2, 4));
        int offset = edit ? step - 9 : step / 2;
        var event = new MouseButtonEvent(clear.getX() - 2 + index * step + offset, 29 + offset, info);
        if (!editor.mouseClicked(event, false)) throw new AssertionError("Missed card");
        editor.mouseReleased(event);
    }

    private void switchModel(String expected) {
        Screens.getWidgets(editor).stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.getMessage().getString().equals(expected)).findFirst().orElseThrow().onPress(left);
    }

    private void named(Screen screen, String name) {
        Screens.getWidgets(screen).stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
                .findFirst().orElseThrow().setValue(name);
    }

    private void shot(Minecraft client, String name) {
        Screenshot.grab(shots.toFile(), name + ".png", client.gameRenderer.mainRenderTarget(), 1, result -> {});
    }

    void run(Minecraft client) throws Exception {
        Screen current = client.gui.screen();
        switch (++tick) {
            case 1 -> {
                menu = current;
                shots = Files.createTempDirectory(client.gameDirectory.toPath(), "custom-preview-");
                System.out.println("CYS Custom screenshots " + shots);
                temp = Files.createTempDirectory("cys-custom-test");
                store = new SkinProfileManager(temp);
                wardrobe = new Wardrobe(client.getResourceManager());
                Path skin = Path.of("config", "customizeyourskin", "base_skin.png");
                if (Files.isRegularFile(skin)) wardrobe.importBase(skin);
                base = SkinImages.png(wardrobe.combined());
                store.save(new SkinProfileManager.Profile("slim",Map.of("SHIRTS","shirt1","PANTS","pants1")), base);
                input = temp.resolve("Test.png");
                var layer = wardrobe.readLayer(wardrobe.items(Category.OUTERWEAR).get(2));
                Files.write(input, SkinImages.png(layer));
                editor = new SkinEditorScreen(menu, wardrobe, store);
                client.gui.setScreen(editor);
                press(editor,"custom");
                click(0,false,left);
                if (!(client.gui.screen() instanceof CustomItemScreen form)) throw new AssertionError("Add card");
                form.onFilesDrop(List.of(temp.resolve("profile.json")));
                if (button(form,"custom.add").active) throw new AssertionError("Invalid file");
                form.onClose();
                editor.onFilesDrop(List.of(input));
                form = (CustomItemScreen)client.gui.screen();
                if (button(form,"custom.add").active) throw new AssertionError("Category required");
                named(form,"Мятная кофта");
                press(form,"outerwear");
            }
            case 16 -> shot(client, "import");
            case 17 -> {
                press(current,"custom.add");
                Files.delete(input);
                if (wardrobe.customItems().size() != 1 || !Arrays.equals(base, wardrobe.basePng()))
                    throw new AssertionError("Import touched base");
                var item = wardrobe.customItems().getFirst();
                id = item.id();
                click(1,false,left);
                click(1,false,right);
                if (!wardrobe.equipped(item) || !store.loadFavorites().contains(id)) throw new AssertionError("Custom card");
                store.save(wardrobe.profile(), base);
                editor.onClose();
                wardrobe = new Wardrobe(client.getResourceManager());
                editor = new SkinEditorScreen(menu, wardrobe, store);
                client.gui.setScreen(editor);
                if (!wardrobe.equipped(wardrobe.customItems().getFirst())) throw new AssertionError("Custom profile restore");
                press(editor,"favorites");
                click(0,false,left);
                if (wardrobe.profile().items().containsValue(id)) throw new AssertionError("Remove via favorites");
                click(0,false,left);
                press(editor,"custom");
                for (var cat : Category.values()) {
                    var layer = wardrobe.readLayer(wardrobe.items(cat).getFirst());
                    store.customStore().save(null,new CustomStore.Metadata("Тест " + cat,cat,CustomStore.Model.BOTH),layer);
                }
                press(editor,"custom.reload");
                if (wardrobe.customItems().size() != 9) throw new AssertionError("Reload");
            }
            case 20 -> {
                shot(client,"library");
                editor.mouseScrolled(button(editor,"clear").getX()+10,39,0,-100);
            }
            case 23 -> {
                shot(client,"library-bottom");
                editor.mouseScrolled(button(editor,"clear").getX()+10,39,0,100);
                switchModel("Alex (Slim)");
            }
            case 26 -> {
                shot(client,"library-wide");
                switchModel("Steve (Wide)");
            }
            case 27 -> {
                click(1,true,left);
                var form = (CustomItemScreen)client.gui.screen();
                named(form,"Аксессуар");
                press(form,"accessories");
                Files.write(input,SkinImages.png(wardrobe.combined()));
                form.onFilesDrop(List.of(input));
                press(form,"custom.extract");
                var mask = (MaskEditorScreen)client.gui.screen();
                int side = Math.min(Math.min(mask.height - 48, mask.width - 174), 448);
                int step = side / 64, offset = (side - 64 * step) / 2 + step / 2;
                for (int y = 20; y < 23; y++) {
                    int ty = 21 + offset + y * step;
                    var start = new MouseButtonEvent(5 + offset + 20 * step, ty, left);
                    var end = new MouseButtonEvent(5 + offset + 27 * step, ty, left);
                    mask.mouseClicked(start,false);
                    mask.mouseDragged(end, 7 * step, 0);
                    mask.mouseReleased(end);
                }
                press(mask, "hair.try_on");
            }
            case 35 -> shot(client,"extract");
            case 37 -> {
                press(current,"hair.done");
                press(client.gui.screen(),"custom.apply");
                var item = wardrobe.customItems().getFirst();
                if (!item.id().equals(id) || item.category() != Category.ACCESSORIES || !wardrobe.equipped(item)
                        || !store.loadFavorites().contains(id) || !id.equals(store.load().items().get("ACCESSORIES")))
                    throw new AssertionError("Edit or saved reference");
                var img = item.custom().texture();
                java.awt.image.BufferedImage selectedFrom;
                try (var in = Files.newInputStream(input)) { selectedFrom = SkinImages.read(in); }
                for (int y=0;y<64;y++) for(int x=0;x<64;x++) {
                    int expected = x>=20 && x<=27 && y>=20 && y<23 ? selectedFrom.getRGB(x,y) : 0;
                    if (img.getRGB(x,y) != expected) throw new AssertionError("Extraction " + x + "," + y);
                }
                click(1,true,left);
            }
            case 44 -> shot(client,"edit");
            case 45 -> press(current,"custom.delete");
            case 49 -> {
                press(current,"custom.delete");
                if (store.loadFavorites().contains(id) || store.load().items().containsValue(id) ||
                        wardrobe.profile().items().containsValue(id) || wardrobe.customItems().size()!=8)
                    throw new AssertionError("Delete");
                if (!Arrays.equals(base, Files.readAllBytes(store.baseFile()))) throw new AssertionError("Changed base");
                if (!Files.isRegularFile(input)) throw new AssertionError("Source removed");
                press(editor,"outerwear");
            }
            case 54 -> {
                var clear = button(editor,"clear");
                editor.mouseScrolled(clear.getX()+10,39,0,-100);
                wardrobe.toggle(wardrobe.items(Category.OUTERWEAR).get(18));
                switchModel("Alex (Slim)");
            }
            case 58 -> {
                shot(client,"sleeves-steve");
                switchModel("Steve (Wide)");
            }
            case 62 -> shot(client,"category");
            case 64 -> {
                var storeDir = store.customStore().folder();
                Files.createDirectory(storeDir.resolve("broken"));
                press(editor,"custom");
                press(editor,"custom.reload");
                if (wardrobe.customItems().size()!=8) throw new AssertionError("Invalid entry damaged library");
                var library = store.customStore();
                var sample = wardrobe.readLayer(wardrobe.items(Category.OUTERWEAR).get(18));
                var restricted = library.save(null, new CustomStore.Metadata("Wide test", Category.OUTERWEAR, CustomStore.Model.WIDE),
                        sample);
                editor.onClose();
                var isolated = new Wardrobe(client.getResourceManager());
                isolated.install(library.load().items());
                var wide = isolated.resolve(List.of(restricted.id())).getFirst();
                isolated.toggle(wide);
                var steve = SkinImages.png(isolated.combined());
                isolated.setSlim(true);
                if (!isolated.equipped(wide) || !wide.supports(true)) throw new AssertionError("Steve to Alex");
                if (ArmFit.wide(isolated.fittedLayer(wide,true)) || !Arrays.equals(SkinImages.png(sample),
                        SkinImages.png(isolated.readLayer(wide)))) throw new AssertionError("Custom original lost");
                isolated.setSlim(false);
                if (!Arrays.equals(steve, SkinImages.png(isolated.combined()))) throw new AssertionError("Custom round trip");
                isolated.setSlim(true);
                var slim = library.save(restricted, new CustomStore.Metadata("Slim test",Category.OUTERWEAR,CustomStore.Model.SLIM),
                        sample);
                isolated.install(library.load().items());
                var fitted = isolated.resolve(List.of(slim.id())).getFirst();
                if (fitted.supports(false) || !fitted.supports(true)) throw new AssertionError("Slim only");
                if (!isolated.equipped(fitted)) throw new AssertionError("Model filter");
                if (isolated.fittedLayer(fitted,true) != fitted.custom().texture()) throw new AssertionError("Forced Slim changed");
                isolated.setSlim(false);
                if (isolated.equipped(fitted)) throw new AssertionError("Slim item left on Steve");
                var blank = new java.awt.image.BufferedImage(64,64,java.awt.image.BufferedImage.TYPE_INT_ARGB);
                try {
                    library.save(null,slim.info(),blank);
                    throw new AssertionError("Blank texture");
                } catch (java.io.IOException expected) {}
                Files.delete(storeDir.resolve("broken"));
                System.out.println("CYS PASS Custom import + generated icons + favorites + restore + editing + extraction + deletion + reload");
            }
            case 65 -> {
                var ids = List.of("top21","top22","pants11","shoes13","hat15","g5","g6","suit28","suit29");
                var builtins = new Wardrobe(client.getResourceManager());
                if (builtins.resolve(ids).size() != ids.size()) throw new AssertionError("Missing built-in garment");
                var clean = new SkinProfileManager(temp.resolve("builtins"));
                clean.save(new SkinProfileManager.Profile("slim", Map.of("PANTS","pants11","SHOES","shoes13",
                        "OUTERWEAR","top21","HATS","hat15","GLASSES","g5")), base);
                clean.saveFavorites(new LinkedHashSet<>(ids));
                editor = new SkinEditorScreen(menu, builtins, clean);
                client.gui.setScreen(editor);
                press(editor,"favorites");
                wardrobe = builtins;
                if (!wardrobe.customItems().isEmpty() || wardrobe.profile().items().size()!=5)
                    throw new AssertionError("Built-in outfit requires Custom");
            }
            case 69 -> {
                shot(client,"builtins");
                wardrobe.toggle(wardrobe.resolve(List.of("g6")).getFirst());
                wardrobe.toggle(wardrobe.resolve(List.of("top22")).getFirst());
                switchModel("Alex (Slim)");
                editor.mouseScrolled(button(editor,"clear").getX()+10,39,0,-100);
            }
            case 73 -> {
                shot(client,"builtins-second");
                editor.onClose();
                System.out.println("CYS PASS 9 new built-in garments without Custom");
            }
            case 80 -> {
                try (var paths = Files.walk(temp)) {
                    for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
                }
            }
        }
    }
}
