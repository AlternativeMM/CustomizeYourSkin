package net.alternative.customizeyourskin;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.alternative.customizeyourskin.Wardrobe.Category;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

final class CustomStore {
    enum Model {
        BOTH, WIDE, SLIM;
        boolean supports(boolean slim) { return slim || this != SLIM; }
    }
    record Metadata(String name, Category category, Model model) {}
    record Garment(String key, Metadata info, BufferedImage texture) {
        String id() { return "custom/" + key; }
    }
    record Library(List<Garment> items, int invalid) {}
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private final Path root;

    CustomStore(Path root) { this.root = root; }

    Path folder() throws IOException {
        Files.createDirectories(root);
        if (!Files.isDirectory(root, NOFOLLOW_LINKS)) throw new IOException("Invalid Custom folder");
        return root;
    }

    private Path directory(String key) throws IOException {
        if (!key.matches("[a-z0-9_-]{1,80}")) throw new IOException("Invalid item ID");
        var folder = root.resolve(key);
        if (!Files.isDirectory(folder, NOFOLLOW_LINKS)) throw new IOException("Invalid item folder");
        return folder;
    }

    static boolean visible(BufferedImage texture, boolean slim) {
        var layout = SkinLayout.body(slim);
        for (int i = 0; i < 4096; i++)
            if (layout.contains(i) && (texture.getRGB(i % 64, i / 64) >>> 24) > 0) return true;
        return false;
    }

    private static void validate(Metadata info, BufferedImage texture) throws IOException {
        if (info == null || info.name == null || info.name.isBlank() || info.name.length() > 48
                || info.name.chars().anyMatch(Character::isISOControl)
                || info.model == null || info.category == null || !visible(texture, info.model == Model.SLIM))
            throw new IOException("Invalid clothing data");
    }

    Library load() throws IOException {
        if (Files.notExists(root, NOFOLLOW_LINKS)) return new Library(List.of(), 0);
        var items = new ArrayList<Garment>();
        int invalid = 0;
        try (var entries = Files.newDirectoryStream(folder())) {
            for (Path path : entries) {
                String key = path.getFileName().toString();
                if (key.startsWith(".") || !Files.isDirectory(path, NOFOLLOW_LINKS)) continue;
                try {
                    Path item = directory(key);
                    Path data = item.resolve("item.json"), png = item.resolve("texture.png");
                    if (!Files.isRegularFile(data, NOFOLLOW_LINKS) || !Files.isRegularFile(png, NOFOLLOW_LINKS)
                            || Files.size(data) > 16384) throw new IOException("Missing or invalid Custom files");
                    var info = JSON.fromJson(Files.readString(data), Metadata.class);
                    try (var stream = Files.newInputStream(png, NOFOLLOW_LINKS)) {
                        var texture = SkinImages.read(stream);
                        validate(info, texture);
                        items.add(new Garment(key, info, texture));
                    }
                } catch (IOException | RuntimeException e) {
                    invalid++;
                    CustomizeYourSkinClient.LOG.warn("Ignoring custom clothing {}", key, e);
                }
            }
        }
        items.sort(Comparator.comparing((Garment item) -> item.info.name, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Garment::key));
        return new Library(List.copyOf(items), invalid);
    }

    Garment save(Garment previous, Metadata info, BufferedImage texture) throws IOException {
        validate(info, texture);
        byte[] png = SkinImages.png(texture);
        byte[] data = JSON.toJson(info).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        folder();
        String key = previous == null ? UUID.randomUUID().toString() : previous.key;
        if (previous == null) {
            Path stage = Files.createTempDirectory(root, ".adding-");
            try {
                Files.write(stage.resolve("item.json"), data);
                Files.write(stage.resolve("texture.png"), png);
                Files.move(stage, root.resolve(key));
            } finally {
                Files.deleteIfExists(stage.resolve("texture.png"));
                Files.deleteIfExists(stage.resolve("item.json"));
                Files.deleteIfExists(stage);
            }
        } else {
            Path dir = directory(key);
            Path image = dir.resolve("texture.png"), json = dir.resolve("item.json");
            if (!Files.isRegularFile(image, NOFOLLOW_LINKS) || !Files.isRegularFile(json, NOFOLLOW_LINKS))
                throw new IOException("Item changed on disk");
            SkinProfileManager.replace(image, png);
            try {
                SkinProfileManager.replace(json, data);
            } catch (IOException e) {
                SkinProfileManager.replace(image, SkinImages.png(previous.texture));
                throw e;
            }
        }
        return new Garment(key, info, texture);
    }

    void remove(Garment garment) throws IOException {
        Path trash = folder().resolve(".trash");
        Files.createDirectories(trash);
        if (!Files.isDirectory(trash, NOFOLLOW_LINKS)) throw new IOException("Invalid archive");
        Files.move(directory(garment.key), trash.resolve(garment.key + "-" + UUID.randomUUID()));
    }
}
