package net.alternative.customizeyourskin;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

final class Wardrobe {
    // Compositing order is independent of the order of tabs.
    enum Category { PANTS, SHOES, SHIRTS, OUTERWEAR, ACCESSORIES, GLASSES, HATS, SUITS }
    private record Entry(String id, String layer) {}
    record Item(Category category, String id, String layer, CustomStore.Garment custom) {
        CustomStore.Model model() { return custom == null ? CustomStore.Model.BOTH : custom.info().model(); }
        boolean supports(boolean slim) { return model().supports(slim); }
        Identifier texture() { return resource("textures/accessories/" + layer); }
    }

    static Identifier resource(String path) {
        return Identifier.fromNamespaceAndPath("customizeyourskin", path);
    }

    private final ResourceManager resources;
    private final Map<Category, List<Item>> catalog = new EnumMap<>(Category.class);
    private final Map<String, Item> byId = new HashMap<>();
    private final List<Item> custom = new ArrayList<>();
    private final EnumMap<Category, BufferedImage> layers = new EnumMap<>(Category.class);
    private final Map<String, String> selected = new LinkedHashMap<>();
    private BufferedImage base;
    private BitSet hair = new BitSet();
    private BitSet eyes = new BitSet();
    private boolean imported;
    private boolean wideBase;
    private boolean slim;

    Wardrobe(ResourceManager resources) throws IOException {
        this.resources = resources;
        Map<Category, List<Entry>> entries;
        try (Reader reader = resources.openAsReader(resource("wardrobe.json"))) {
            entries = new Gson().fromJson(reader, new TypeToken<Map<Category,List<Entry>>>() {});
        }
        if (entries == null) throw new IOException("Missing catalog");
        for (Category category : Category.values()) {
            var items = new ArrayList<Item>();
            for (var entry : entries.getOrDefault(category, List.of())) {
                var item = new Item(category, entry.id(), entry.layer(), null);
                if (item.id() == null || byId.putIfAbsent(item.id(), item) != null ||
                        resources.getResource(item.texture()).isEmpty())
                    throw new IOException("Invalid wardrobe item: " + item);
                if (item.id().equals(visibleId(item.id()))) items.add(item);
            }
            catalog.put(category, List.copyOf(items));
        }
        base = fallback(false);
    }

    void restore(SkinProfileManager.Profile profile) throws IOException {
        setSlim("slim".equals(profile.modelType()));
        for (Category category : Category.values()) {
            var item = byId.get(profile.items().get(category.name()));
            // Older profiles could wear both. Keep the topmost hat in that case.
            if (category == Category.HATS && item == null)
                item = byId.get(profile.items().get("BANDANAS"));
            if (item != null && item.category() == category && item.supports(slim)) toggle(item);
        }
    }

    // The two high versions remain loadable by old profiles, but share one card.
    static String visibleId(String id) {
        return "g2".equals(id) || "g3".equals(id) ? "g1" : id;
    }

    void install(List<CustomStore.Garment> garments) {
        var worn = new ArrayList<String>();
        for (Item old : custom) {
            byId.remove(old.id());
            if (equipped(old)) {
                worn.add(old.id());
                selected.remove(old.category().name());
                layers.remove(old.category());
            }
        }
        custom.clear();
        for (var garment : garments) {
            var slot = garment.info().category();
            var item = new Item(slot, garment.id(), null, garment);
            byId.put(item.id(), item);
            custom.add(item);
            if (worn.contains(item.id()) && item.supports(slim) && !layers.containsKey(slot)) {
                layers.put(slot, garment.texture());
                selected.put(slot.name(), item.id());
            }
        }
    }

    List<Item> customItems() { return List.copyOf(custom); }
    List<Item> items(Category category) {
        var list = new ArrayList<>(catalog.get(category));
        for (var item : custom) if (item.category() == category) list.add(item);
        return list;
    }
    List<Item> resolve(Collection<String> ids) {
        return ids.stream().map(Wardrobe::visibleId).distinct().map(byId::get).filter(Objects::nonNull).toList();
    }
    boolean equipped(Item item) {
        return visibleId(item.id()).equals(visibleId(selected.get(item.category().name())));
    }
    boolean slim() { return slim; }
    boolean hasBase() { return imported; }
    SkinProfileManager.Profile profile() {
        return new SkinProfileManager.Profile(slim ? "slim" : "wide", selected);
    }

    void toggle(Item item) throws IOException {
        if (!item.supports(slim)) throw new IOException("Incompatible arm width");
        var category = item.category();
        if (equipped(item)) {
            layers.remove(category);
            selected.remove(category.name());
        } else {
            layers.put(category, readLayer(item));
            selected.put(category.name(), item.id());
        }
    }

    BufferedImage readLayer(Item item) throws IOException {
        if (item.id().equals(selected.get(item.category().name()))) return layers.get(item.category());
        if (item.custom() != null) return item.custom().texture();
        try (var in = resources.open(item.texture())) {
            return SkinImages.read(in);
        }
    }

    BufferedImage fittedLayer(Item item, boolean targetSlim) throws IOException {
        return ArmFit.fit(readLayer(item), item.model(), targetSlim);
    }

    private EnumMap<Category, BufferedImage> outfitFor(boolean targetSlim) {
        var outfit = new EnumMap<Category, BufferedImage>(Category.class);
        layers.forEach((slot, raw) -> {
            var item = byId.get(selected.get(slot.name()));
            if (item.supports(targetSlim)) outfit.put(slot, ArmFit.fit(raw, item.model(), targetSlim));
        });
        return outfit;
    }

    void clear() {
        layers.clear();
        selected.clear();
    }

    void setSlim(boolean next) throws IOException {
        if (!imported && next != slim) base = fallback(next);
        for (var item : custom)
            if (!item.supports(next) && equipped(item)) toggle(item);
        slim = next;
    }

    private BufferedImage fallback(boolean slim) throws IOException {
        String path = slim ? "slim/alex.png" : "wide/steve.png";
        try (var in = resources.open(Identifier.withDefaultNamespace("textures/entity/player/" + path))) {
            return SkinImages.read(in);
        }
    }

    void importBase(Path path) throws IOException {
        try (var in = Files.newInputStream(path)) {
            base = SkinImages.read(in);
            wideBase = ArmFit.wide(base);
            hair.clear();
            eyes.clear();
            imported = true;
        }
    }

    byte[] basePng() throws IOException { return imported ? SkinImages.png(base) : null; }
    BufferedImage base() { return base; }
    void setHair(BitSet mask) { hair = (BitSet)mask.clone(); }
    // Editing and persistence always use the source PNG and its original UV layout.
    boolean baseSlim() { return imported ? !wideBase : slim; }
    PixelMask editHair() { return new PixelMask(base, baseSlim(), hair); }
    PixelMask editEyes() { return PixelMask.eyes(base, eyes); }
    void setMasks(BitSet hair, BitSet eyes) {
        setHair(hair);
        this.eyes = (BitSet)eyes.clone();
    }
    BufferedImage previewGlasses(BitSet protectedHair, BitSet eyeMask, BufferedImage glasses) {
        var outfit = outfitFor(slim);
        if (glasses == null) outfit.remove(Category.GLASSES);
        else outfit.put(Category.GLASSES, glasses);
        return render(outfit, protectedHair, eyeMask, slim);
    }
    BufferedImage combined(BitSet protectedHair, BitSet eyeMask) {
        return render(outfitFor(slim), protectedHair, eyeMask, slim);
    }
    private BufferedImage render(EnumMap<Category, BufferedImage> outfit, BitSet protectedHair,
                                 BitSet eyeMask, boolean targetSlim) {
        if (!eyeMask.isEmpty()) outfit.computeIfPresent(Category.GLASSES, (slot, glasses) -> GlassesFit.align(glasses, eyeMask));
        if (targetSlim && !baseSlim()) {
            var fitted = ArmFit.narrow(base, protectedHair);
            return SkinImages.compose(fitted.image(), outfit, fitted.mask(), true);
        }
        return SkinImages.compose(base, outfit, protectedHair, targetSlim);
    }
    BufferedImage combined() {
        return combined(hair.isEmpty() ? hair : editHair().protectedPixels(), eyes);
    }

    BufferedImage previewItem(Item previous, Category category, BufferedImage texture, boolean previewSlim) {
        var outfit = outfitFor(previewSlim);
        if (previous != null && equipped(previous)) outfit.remove(previous.category());
        outfit.put(category, texture);
        return render(outfit, editHair().protectedPixels(), eyes, previewSlim);
    }
}
