package net.alternative.customizeyourskin;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

final class SkinProfileManager {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private final Path dir;
    record Profile(String modelType, Map<String,String> items) {
        Profile {
            modelType = "slim".equals(modelType) ? "slim" : "wide";
            items = items == null ? Map.of() : Map.copyOf(items);
        }
    }

    SkinProfileManager(Path dir) { this.dir = dir; }

    Path baseFile() { return dir.resolve("base_skin.png"); }
    CustomStore customStore() { return new CustomStore(dir.resolve("custom")); }

    // Only migrate the saved reference. Unsaved changes in the preview stay local.
    void updateReference(String id, CustomStore.Metadata next) throws IOException {
        var profile = load();
        var items = new LinkedHashMap<>(profile.items());
        if (!items.values().removeIf(id::equals)) return;
        if (next != null && next.model().supports("slim".equals(profile.modelType())))
            items.putIfAbsent(next.category().name(), id);
        save(new Profile(profile.modelType(), items), null);
    }

    // Key by decoded pixels so renaming or re-encoding the PNG preserves its mask.
    private Path maskFile(BufferedImage base) {
        var bytes = ByteBuffer.allocate(64 * 64 * 4);
        for (int pixel : base.getRGB(0, 0, 64, 64, null, 0, 64)) bytes.putInt(pixel);
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(bytes.array());
            return dir.resolve("hair").resolve(HexFormat.of().formatHex(hash) + ".bin");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    record Masks(BitSet hair, BitSet eyes) {}

    // Keep the original 512-byte format when only hair is marked. When both
    // are saved, write a single extended file so both tabs commit atomically.
    Masks loadMasks(BufferedImage base) throws IOException {
        Path file = maskFile(base);
        if (Files.notExists(file)) return new Masks(new BitSet(), new BitSet());
        try (var stream = Files.newInputStream(file)) {
            byte[] bytes = stream.readNBytes(512);
            if (bytes.length != 512) throw new IOException("Invalid hair mask");
            var hair = BitSet.valueOf(bytes);
            int version = stream.read();
            if (version == -1) return new Masks(hair, new BitSet());
            if (version != 1) throw new IOException("Unknown eye mask format");
            bytes = stream.readNBytes(513);
            if (bytes.length != 512) throw new IOException("Invalid eye mask");
            var eyes = PixelMask.eyes(base, BitSet.valueOf(bytes));
            return new Masks(hair, eyes.snapshot());
        }
    }

    void saveMasks(BufferedImage base, BitSet hair, BitSet eyes) throws IOException {
        Path file = maskFile(base);
        if (hair.isEmpty() && eyes.isEmpty()) {
            Files.deleteIfExists(file);
            return;
        }
        Files.createDirectories(file.getParent());
        var bytes = ByteBuffer.allocate(eyes.isEmpty() ? 512 : 1025);
        bytes.put(hair.toByteArray());
        if (!eyes.isEmpty()) {
            bytes.position(512);
            bytes.put((byte)1).put(eyes.toByteArray());
        }
        replace(file, bytes.array());
    }

    Set<String> loadFavorites() throws IOException {
        Path file = dir.resolve("favorites.json");
        if (Files.notExists(file)) return new LinkedHashSet<>();
        try (var reader = Files.newBufferedReader(file)) {
            var ids = JSON.fromJson(reader, String[].class);
            if (ids == null) throw new IOException("Invalid favorites.json");
            var result = new LinkedHashSet<String>();
            for (String id : ids) if (id != null && !id.isBlank()) result.add(Wardrobe.visibleId(id));
            return result;
        } catch (JsonParseException ex) {
            throw new IOException("Invalid favorites.json", ex);
        }
    }

    void saveFavorites(Set<String> ids) throws IOException {
        Files.createDirectories(dir);
        replace(dir.resolve("favorites.json"), JSON.toJson(ids).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    Profile load() throws IOException {
        Path file = dir.resolve("profile.json");
        if (Files.exists(file)) {
            try (var reader = Files.newBufferedReader(file)) {
                var data = JSON.fromJson(reader, Profile.class);
                if (data != null) return data;
            } catch (JsonParseException ex) {
                throw new IOException("Invalid profile.json", ex);
            }
        }
        return new Profile("wide", Map.of());
    }

    void save(Profile data, byte[] base) throws IOException {
        Files.createDirectories(dir);
        if (base != null) replace(baseFile(), base);
        replace(dir.resolve("profile.json"), JSON.toJson(data).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    static void replace(Path target, byte[] bytes) throws IOException {
        Path tmp = Files.createTempFile(target.getParent(), "wardrobe-", ".tmp");
        try {
            Files.write(tmp, bytes);
            try {
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
}
