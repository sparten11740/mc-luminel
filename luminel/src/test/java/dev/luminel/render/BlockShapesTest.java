package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The names the grids give blocks' shapes, up to the most they can give. */
class BlockShapesTest {
    @Test
    void theLastNameTakenIsToldOnceAndShapesMetAfterItAreNone() {
        List<String> told = new ArrayList<>();
        BlockShapes shapes = new BlockShapes(told::add);
        List<byte[]> distinct = new ArrayList<>();
        for (int at = 0; distinct.size() < BlockShapes.MOST + 2; at++) {
            distinct.add(new byte[] {0, 0, 0, (byte) (1 + at % 15), (byte) (1 + at / 15 % 15), (byte) (1 + at / 225)});
        }
        for (int name = 1; name < BlockShapes.MOST; name++) {
            assertEquals(name, shapes.nameOf(distinct.get(name - 1)), "a shape named in turn");
        }
        assertEquals(List.of(), told, "nothing told while names are left");
        assertEquals(BlockShapes.MOST, shapes.nameOf(distinct.get(BlockShapes.MOST - 1)), "the last name taken");
        assertEquals(1, told.size(), "told once the last name is taken: " + told);
        assertEquals(BlockShapes.NONE, shapes.nameOf(distinct.get(BlockShapes.MOST)), "a shape met after it, none");
        assertEquals(BlockShapes.NONE, shapes.nameOf(distinct.get(BlockShapes.MOST + 1)), "and the next");
        assertEquals(7, shapes.nameOf(distinct.get(6)), "a shape named before keeps its name");
        assertEquals(1, told.size(), "told only the once");
    }
}
