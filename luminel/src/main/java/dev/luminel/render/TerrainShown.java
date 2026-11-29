package dev.luminel.render;

import dev.luminel.lights.BlockCells;
import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongConsumer;

/**
 * When the game's terrain shows a change of light or of a block, so that the game light textures and the blocks stood
 * in for take it in the frame the picture does. The game builds a changed section again, on its workers or at once,
 * and draws the new mesh from the frame it swaps it in; a change shows on the faces of its own section and of those
 * round it, so it is shown once every section within one of it whose build began after the change has swapped its mesh
 * in ({@link #building}, {@link #shown}). Where the game began none, as for sections out of sight, it is shown a frame
 * after it was noted, as is every change while no swap has been seen, as under a renderer replacing the game's.
 */
public final class TerrainShown {
    /**
     * The frames a change waits for while no build of its sections is in hand, counting the frame it is noted in: that
     * frame and the next, as the game builds a section on its workers and shows it from the next frame.
     */
    static final int LAG_FRAMES = 2;
    /** The longest a change waits for a build in hand, in nanoseconds: one cancelled with none after never shows. */
    static final long LONGEST_WAIT_NANOS = 1_000_000_000L;
    /** The most builds begun and shown waiting to be taken, past which they are dropped and those in hand forgotten. */
    static final int MOST_WAITING = 1 << 16;

    /**
     * A build begun, with the count of changes noted before it, or shown, of a section by {@link BlockCells}, from
     * whichever thread the game ran it on.
     */
    private record Built(long section, long stamp, boolean shown) {
    }

    /** The count of changes noted, which stamps each change and each build begun with how many came before it. */
    private final AtomicLong stamps = new AtomicLong();
    private final ConcurrentLinkedQueue<Built> built = new ConcurrentLinkedQueue<>();
    private final AtomicInteger waiting = new AtomicInteger();
    /** Whether builds are taken, while a grid follows the terrain; whether some were dropped, the queue full. */
    private volatile boolean listening;
    private volatile boolean dropped;
    /** Whether the game has shown a section it built, so that its builds are seen. */
    private volatile boolean swapSeen;
    /**
     * The build in hand of each section, by the stamp it began at, and when it was taken by the frames' clock; the
     * stamp the last build began at, and the frames' clock at the last frame.
     */
    private final Long2LongOpenHashMap inHand = new Long2LongOpenHashMap();
    private final Long2LongOpenHashMap inHandSince = new Long2LongOpenHashMap();
    private long lastBegun = -1;
    private long lastFrame;

    /** Has builds taken from the game while a grid follows the terrain, or dropped while none does. */
    public void listen(boolean listen) {
        if (listening != listen) {
            listening = listen;
            if (!listen) {
                built.clear();
                waiting.set(0);
            }
        }
    }

    /** Notes the game beginning to build a section again, by its section coordinates, on any thread. */
    public void building(int sectionX, int sectionY, int sectionZ) {
        take(new Built(BlockCells.of(sectionX, sectionY, sectionZ), stamps.get(), false));
    }

    /** Notes the game swapping a section's built mesh in, drawn from then on, by section coordinates, on any thread. */
    public void shown(int sectionX, int sectionY, int sectionZ) {
        if (!swapSeen) {
            swapSeen = true;
        }
        take(new Built(BlockCells.of(sectionX, sectionY, sectionZ), 0, true));
    }

    private void take(Built build) {
        if (!listening) {
            return;
        }
        if (waiting.incrementAndGet() > MOST_WAITING) {
            waiting.decrementAndGet();
            dropped = true;
            return;
        }
        built.add(build);
    }

    /**
     * A frame, before the grids take their changes: takes the builds begun and shown since the last, at {@code now} by
     * the frames' clock in nanoseconds, and forgets builds in hand too old to hold any change back.
     */
    public void frame(long now) {
        lastFrame = now;
        for (Built build = built.poll(); build != null; build = built.poll()) {
            waiting.decrementAndGet();
            if (build.shown()) {
                inHand.remove(build.section());
                inHandSince.remove(build.section());
            } else {
                lastBegun = Math.max(lastBegun, build.stamp());
                inHand.put(build.section(), build.stamp());
                inHandSince.put(build.section(), now);
            }
        }
        if (dropped) {
            dropped = false;
            inHand.clear();
            inHandSince.clear();
        }
        inHandSince.long2LongEntrySet().removeIf(this::tooOld);
    }

    private boolean tooOld(Long2LongMap.Entry since) {
        if (lastFrame - since.getLongValue() < LONGEST_WAIT_NANOS) {
            return false;
        }
        inHand.remove(since.getLongKey());
        return true;
    }

    /** Forgets the builds in hand, as the player leaves the level. */
    public void leaveLevel() {
        built.clear();
        waiting.set(0);
        inHand.clear();
        inHandSince.clear();
        lastBegun = -1;
    }

    /**
     * How changes are taken, for the status: as the terrain shows them, with the builds in hand, while a grid follows
     * it, or a frame later while no swap is seen.
     */
    public String summary() {
        if (!swapSeen) {
            return "a frame later, no swap seen";
        }
        return listening ? "as shown, " + inHand.size() + " builds in hand" : "as shown, none followed";
    }

    /** Changes of one kind a grid takes as the terrain shows them, by section, sharing this terrain's builds. */
    public Changes changes() {
        return new Changes();
    }

    /** Whether a change in that section, stamped so, noted so many frames ago and then, shows in the terrain now. */
    private boolean showing(long section, long stamp, long frames, long notedAt) {
        if (!swapSeen) {
            return frames >= LAG_FRAMES;
        }
        if (lastFrame - notedAt >= LONGEST_WAIT_NANOS) {
            return true;
        }
        if (buildingAround(section, stamp)) {
            return false;
        }
        return lastBegun >= stamp || frames >= LAG_FRAMES;
    }

    /** Whether a section within one of that one has a build in hand begun no earlier than the stamp. */
    private boolean buildingAround(long section, long stamp) {
        if (inHand.isEmpty()) {
            return false;
        }
        int x = BlockCells.x(section);
        int y = BlockCells.y(section);
        int z = BlockCells.z(section);
        for (int around = 0; around < 27; around++) {
            long begun = inHand.getOrDefault(BlockCells.of(x + around % 3 - 1, y + around / 3 % 3 - 1,
                z + around / 9 - 1), -1L);
            if (begun >= stamp) {
                return true;
            }
        }
        return false;
    }

    /**
     * The sections changed in one way that wait for the terrain to show them, each by its latest change's stamp and its
     * first change's frame and time; the frames counted by {@link #takeShown}, which a grid calls once a frame.
     */
    public final class Changes {
        private final Long2LongOpenHashMap stamped = new Long2LongOpenHashMap();
        private final Long2LongOpenHashMap notedFrame = new Long2LongOpenHashMap();
        private final Long2LongOpenHashMap notedAt = new Long2LongOpenHashMap();
        private long frames;

        private Changes() {
        }

        /** Notes a change in that section, by its section coordinates. */
        public void note(int sectionX, int sectionY, int sectionZ) {
            long section = BlockCells.of(sectionX, sectionY, sectionZ);
            stamped.put(section, stamps.incrementAndGet());
            if (!notedFrame.containsKey(section)) {
                notedFrame.put(section, frames);
                notedAt.put(section, lastFrame);
            }
        }

        /** Whether a change in that section waits, by its section coordinates. */
        public boolean waits(int sectionX, int sectionY, int sectionZ) {
            return stamped.containsKey(BlockCells.of(sectionX, sectionY, sectionZ));
        }

        /** Whether any change waits. */
        public boolean any() {
            return !stamped.isEmpty();
        }

        /** A frame: hands {@code shown} each section, by {@link BlockCells}, whose changes the terrain now shows. */
        public void takeShown(LongConsumer shown) {
            frames++;
            if (stamped.isEmpty()) {
                return;
            }
            LongArrayList showingNow = new LongArrayList();
            for (Long2LongMap.Entry change : stamped.long2LongEntrySet()) {
                long section = change.getLongKey();
                if (showing(section, change.getLongValue(), frames - notedFrame.get(section), notedAt.get(section))) {
                    showingNow.add(section);
                }
            }
            for (long section : showingNow) {
                stamped.remove(section);
                notedFrame.remove(section);
                notedAt.remove(section);
                shown.accept(section);
            }
        }
    }
}
