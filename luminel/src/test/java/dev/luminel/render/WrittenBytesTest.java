package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import org.junit.jupiter.api.Test;

/** A buffer or texture is written again only where its bytes changed since they were last written. */
class WrittenBytesTest {
    private static ByteBuffer bytes(int... values) {
        ByteBuffer buffer = ByteBuffer.allocateDirect(64);
        for (int value : values) {
            buffer.putInt(value);
        }
        return buffer.flip();
    }

    @Test
    void theSameBytesChangeNothing() {
        WrittenBytes written = new WrittenBytes();
        assertTrue(written.changes(bytes(1, 2)), "the first");
        assertFalse(written.changes(bytes(1, 2)));
        assertTrue(written.changes(bytes(1, 3)));
        assertFalse(written.changes(bytes(1, 3)));
    }

    @Test
    void moreOrFewerBytesChangeWhatWasWritten() {
        WrittenBytes written = new WrittenBytes();
        written.changes(bytes(1, 2));
        assertTrue(written.changes(bytes(1)), "fewer");
        assertTrue(written.changes(bytes(1, 2, 3)), "more than it held");
        assertFalse(written.changes(bytes(1, 2, 3)));
    }

    @Test
    void theBytesAreLeftAsGiven() {
        ByteBuffer given = bytes(5, 6);
        new WrittenBytes().changes(given);
        assertEquals(0, given.position(), "for the write to take them");
        assertEquals(8, given.remaining());
    }

    @Test
    void forgottenBytesAreWrittenAgain() {
        WrittenBytes written = new WrittenBytes();
        written.changes(bytes(7));
        written.forget();
        assertTrue(written.changes(bytes(7)), "as after the buffer was freed");
    }
}
