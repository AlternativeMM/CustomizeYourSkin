package net.alternative.customizeyourskin;

import java.nio.ByteBuffer;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import org.lwjgl.sdl.SDLDialog;
import org.lwjgl.sdl.SDL_DialogFileCallback;
import org.lwjgl.sdl.SDL_DialogFileFilter;
import org.lwjgl.system.MemoryUtil;

final class SkinPicker {
    // SDL can call back on another thread. The filters and callback must outlive open().
    private static final ByteBuffer NAME = MemoryUtil.memUTF8("PNG (64 x 64)");
    private static final ByteBuffer PNG = MemoryUtil.memUTF8("png");
    private static final SDL_DialogFileFilter.Buffer FILTERS = SDL_DialogFileFilter.create(1);
    private static Consumer<String> pending;
    private static final SDL_DialogFileCallback CALLBACK = SDL_DialogFileCallback.create((user, files, filter) -> {
        long first = files == 0 ? 0 : MemoryUtil.memGetAddress(files);
        String path = first == 0 ? null : MemoryUtil.memUTF8(first);
        Minecraft.getInstance().execute(() -> {
            var accept = pending;
            pending = null;
            if (accept != null && path != null) accept.accept(path);
        });
    });

    static void open(Consumer<String> accept) {
        if (pending != null) return;
        pending = accept;
        FILTERS.get(0).name(NAME).pattern(PNG);
        long window = Minecraft.getInstance().getWindow().handle();
        SDLDialog.SDL_ShowOpenFileDialog(CALLBACK, 0, window, FILTERS, (String) null, false);
    }
}
