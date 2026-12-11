package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.BlockBox;
import dev.luminel.lights.BlockCells;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The stand-in boxes taken whole or not at all: a block in a box partly out of range not stood in for, boxes that meet
 * judged as one, and the nearest blocks under the cap taking a box's all at once or none of them.
 */
class StandInBoxesTest {
    private static final BlockBox WEST = BlockBox.of(0, 0, 0, 3, 0, 0);
    private static final BlockBox EAST = BlockBox.of(3, 0, 0, 6, 0, 0);
    private static final BlockBox APART = BlockBox.of(20, 0, 0, 21, 0, 0);

    @Test
    void aBlockInABoxPartlyOutOfRangeIsOutOfRangeAndOneInNoBoxIsNot() {
        StandInBoxes boxes = new StandInBoxes(List.of(WEST, APART), box -> box != WEST);
        assertTrue(boxes.outOfRange(BlockCells.of(1, 0, 0)));
        assertFalse(boxes.outOfRange(BlockCells.of(20, 0, 0)));
        assertFalse(boxes.outOfRange(BlockCells.of(10, 0, 0)), "in no box");
    }

    @Test
    void boxesThatMeetAreJudgedAsOne() {
        StandInBoxes boxes = new StandInBoxes(List.of(WEST, APART, EAST), box -> box != EAST);
        assertTrue(boxes.outOfRange(BlockCells.of(0, 0, 0)), "in the west box, which meets the east one");
        assertFalse(boxes.outOfRange(BlockCells.of(21, 0, 0)));
    }

    @Test
    void theNearestTakeABoxsBlocksAllAtOnceOrNone() {
        StandInBoxes boxes = new StandInBoxes(List.of(WEST), box -> true);
        LongArrayList giving = LongArrayList.of(BlockCells.of(9, 0, 0), BlockCells.of(0, 0, 0),
            BlockCells.of(10, 0, 0), BlockCells.of(2, 0, 0), BlockCells.of(11, 0, 0));
        assertArrayEquals(new long[] {BlockCells.of(9, 0, 0), BlockCells.of(0, 0, 0), BlockCells.of(2, 0, 0),
            BlockCells.of(10, 0, 0)}, boxes.nearest(giving, 4), "the box's two at the place of its nearest");
        assertArrayEquals(new long[] {BlockCells.of(9, 0, 0), BlockCells.of(10, 0, 0)}, boxes.nearest(giving, 2),
            "no room for both, so neither, and the next nearest after");
        assertArrayEquals(new long[] {BlockCells.of(9, 0, 0), BlockCells.of(0, 0, 0)},
            StandInBoxes.NONE.nearest(giving, 2), "no box, the nearest alone");
    }
}
