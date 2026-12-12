package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.BitSet;
import org.junit.jupiter.api.Test;

/** Section reads follow the same nearest-first order even when the frame budget cuts a tie short. */
class SectionWindowTest {
    @Test
    void everySectionIsVisitedInDistanceOrderThenOffsetOrder() {
        SectionWindow window = new SectionWindow();
        window.follow(0, 0, 0, slot -> { });
        BitSet visited = new BitSet();
        int lastDistance = -1;
        int lastOffset = -1;
        int[] section = new int[3];
        for (int at = 0; at < SectionWindow.SLOTS; at++) {
            window.sectionInOrder(at, section);
            int x = section[0];
            int y = section[1];
            int z = section[2];
            assertTrue(window.holds(x, y, z));
            int distance = x * x + y * y + z * z;
            int before = SectionWindow.SECTIONS_BEFORE;
            int offset = SectionWindow.slot(x + before, y + before, z + before);
            assertTrue(distance > lastDistance || distance == lastDistance && offset > lastOffset);
            visited.set(offset);
            lastDistance = distance;
            lastOffset = offset;
        }
        assertEquals(SectionWindow.SLOTS, visited.cardinality());
    }
}
