package dev.luminel.render;

import dev.luminel.api.BlockBox;
import dev.luminel.lights.BlockCells;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Predicate;

/**
 * The stand-in boxes of the lights standing in ({@link dev.luminel.api.Light#standInBox}), joined where they meet, so
 * that {@link StandIns} takes each joined box whole or none of it: within range only once every block of it is, and
 * under {@link StandIns#MOST_BLOCKS} only with every block of it, so a sign is never stood in for in part.
 */
final class StandInBoxes {
    /** No boxes. */
    static final StandInBoxes NONE = new StandInBoxes(List.of(), box -> true);

    /** The joined boxes, each a list of the boxes meeting it, and whether each lies wholly in range. */
    private final List<List<BlockBox>> joined = new ArrayList<>();
    private final List<Boolean> inRange = new ArrayList<>();
    /** The joined box holding each block of them, by its place in {@link #joined}; -1 for a block in none. */
    private final Long2IntOpenHashMap joinedOf = new Long2IntOpenHashMap();

    /** Those boxes, each in range as {@code wholeInRange} says. */
    StandInBoxes(Collection<BlockBox> boxes, Predicate<BlockBox> wholeInRange) {
        for (BlockBox box : boxes) {
            List<BlockBox> joining = new ArrayList<>(List.of(box));
            joining.addAll(takeMeeting(box));
            joined.add(joining);
        }
        joinedOf.defaultReturnValue(-1);
        for (int at = 0; at < joined.size(); at++) {
            inRange.add(joined.get(at).stream().allMatch(wholeInRange));
            for (BlockBox box : joined.get(at)) {
                note(box, at);
            }
        }
    }

    /** Notes each block of a box as held by the joined box at that place. */
    private void note(BlockBox box, int at) {
        for (int x = box.minX(); x <= box.maxX(); x++) {
            noteColumn(box, x, at);
        }
    }

    /** Notes a box's blocks at that x. */
    private void noteColumn(BlockBox box, int x, int at) {
        for (int y = box.minY(); y <= box.maxY(); y++) {
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                joinedOf.put(BlockCells.of(x, y, z), at);
            }
        }
    }

    /** Whether a block lies in a joined box not wholly in range, so it is not stood in for yet. */
    boolean outOfRange(long block) {
        int at = joinedOf.get(block);
        return at >= 0 && !inRange.get(at);
    }

    /**
     * The nearest of {@code giving}, ordered nearest first, up to {@code most}: a joined box's blocks among them all
     * at once, at the place of its nearest, or none of them where they would pass {@code most}.
     */
    long[] nearest(LongList giving, int most) {
        if (joined.isEmpty()) {
            return giving.subList(0, Math.min(giving.size(), most)).toLongArray();
        }
        List<LongArrayList> blocksOf = new ArrayList<>();
        for (int at = 0; at < joined.size(); at++) {
            blocksOf.add(new LongArrayList());
        }
        int[] holding = new int[giving.size()];
        for (int at = 0; at < giving.size(); at++) {
            holding[at] = joinedOf.get(giving.getLong(at));
            if (holding[at] >= 0) {
                blocksOf.get(holding[at]).add(giving.getLong(at));
            }
        }
        LongArrayList kept = new LongArrayList();
        LongOpenHashSet looked = new LongOpenHashSet();
        for (int at = 0; at < giving.size() && kept.size() < most; at++) {
            LongList unit = holding[at] < 0 ? LongList.of(giving.getLong(at)) : blocksOf.get(holding[at]);
            if (looked.add(unit.getLong(0)) && kept.size() + unit.size() <= most) {
                kept.addAll(unit);
            }
        }
        return kept.toLongArray();
    }

    /** Takes the joined boxes a box meets out of those joined so far, and gives their boxes. */
    private List<BlockBox> takeMeeting(BlockBox box) {
        List<BlockBox> meeting = new ArrayList<>();
        for (int at = joined.size() - 1; at >= 0; at--) {
            if (joined.get(at).stream().anyMatch(other -> meet(box, other))) {
                meeting.addAll(joined.remove(at));
            }
        }
        return meeting;
    }

    /** Whether a box holds a block, as {@link BlockCells} packs it. */
    static boolean holds(BlockBox box, long block) {
        int x = BlockCells.x(block);
        int y = BlockCells.y(block);
        int z = BlockCells.z(block);
        return x >= box.minX() && x <= box.maxX() && y >= box.minY() && y <= box.maxY() && z >= box.minZ()
            && z <= box.maxZ();
    }

    /** Whether two boxes share a block. */
    private static boolean meet(BlockBox one, BlockBox other) {
        return one.minX() <= other.maxX() && other.minX() <= one.maxX() && one.minY() <= other.maxY()
            && other.minY() <= one.maxY() && one.minZ() <= other.maxZ() && other.minZ() <= one.maxZ();
    }
}
