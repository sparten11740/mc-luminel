package dev.luminel.render;

import java.nio.ByteBuffer;

/**
 * The bytes last written to one of the GPU's buffers or textures, so a frame writes it again only when they change: a
 * still camera over still lights writes nothing, and the pass draws from what was written last.
 */
final class WrittenBytes {
    /** A copy of the bytes last written, position to limit; null when nothing is. */
    private ByteBuffer last;

    /** Whether writing {@code bytes}, position to limit, would change what was last written; if so, they now are. */
    boolean changes(ByteBuffer bytes) {
        if (last != null && last.equals(bytes)) {
            return false;
        }
        if (last == null || last.capacity() < bytes.remaining()) {
            last = ByteBuffer.allocate(bytes.remaining());
        }
        last.clear().put(bytes.duplicate()).flip();
        return true;
    }

    /** Forgets what was written, as the buffer or texture written to is freed. */
    void forget() {
        last = null;
    }
}
