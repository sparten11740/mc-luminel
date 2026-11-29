package dev.luminel.render;

import dev.luminel.lights.BlockCells;
import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongConsumer;

/**
 * When the game's terrain shows a change of light or of a block, so that the game light textures and the blocks stood
 * in for take it in the frame the picture does. The game builds a changed section again, on its workers or at once,
 * and draws the new mesh from the frame it swaps it in. A change of light shows on its own section's faces once that
 * section's build begun after it has swapped its mesh in ({@link #shows}), as the game builds only that section for it,
 * whatever builds begun since are in hand; a change of a block a light stands in for shows wherever that block's light
 * reaches, its own section and those round it, so once each of them has swapped in a build begun after it or has none
 * in hand ({@link #showsAround}). Where the game began none, as for sections out of sight, a change shows once the game
 * has begun its builds after it, or two frames on; and while no swap has been seen, as under a renderer replacing the
 * game's, every change shows a frame after the frame it is noted in.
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
    /** No build in hand. */
    private static final long NONE = -1;

    /**
     * A build begun, with the count of changes noted before it, or shown, of a section by {@link BlockCells}, from
     * whichever thread the game ran it on.
     */
    private record Built(long section, long stamp, boolean shown) {
    }

    /** A change noted: the count of changes up to it, and the frame and the frames' clock it was noted at. */
    public record Change(long stamp, long frame, long at) {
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
     * stamp the last build began at; and the latest stamp a build in hand within one of each section asked of this
     * frame began at, or {@link #NONE}.
     */
    private final Long2LongOpenHashMap inHand = new Long2LongOpenHashMap();
    private final Long2LongOpenHashMap inHandSince = new Long2LongOpenHashMap();
    /**
     * The stamp the build last swapped in of each section began at, and when it was, by the frames' clock, kept as long
     * as a change may wait: a change noted before it shows there, whatever builds begun since are in hand.
     */
    private final Long2LongOpenHashMap lastShown = new Long2LongOpenHashMap();
    private final Long2LongOpenHashMap lastShownSince = new Long2LongOpenHashMap();
    private long lastBegun = NONE;
    private final Long2LongOpenHashMap aroundThisFrame = new Long2LongOpenHashMap();
    /** The frames counted, and the frames' clock at the last, in nanoseconds. */
    private long frames;
    private long lastFrame;

    /** Has builds taken from the game while a grid follows the terrain, or dropped while none does. */
    public void listen(boolean listen) {
        if (listening != listen) {
            listening = listen;
            if (!listen) {
                drop();
            }
        }
    }

    /** Notes the game beginning to build a section again, by its section coordinates, on any thread. */
    public void building(int sectionX, int sectionY, int sectionZ) {
        if (listening) {
            take(new Built(BlockCells.of(sectionX, sectionY, sectionZ), stamps.get(), false));
        }
    }

    /** Notes the game swapping a section's built mesh in, drawn from then on, by section coordinates, on any thread. */
    public void shown(int sectionX, int sectionY, int sectionZ) {
        if (!swapSeen) {
            swapSeen = true;
        }
        if (listening) {
            take(new Built(BlockCells.of(sectionX, sectionY, sectionZ), 0, true));
        }
    }

    private void take(Built build) {
        if (waiting.incrementAndGet() > MOST_WAITING) {
            waiting.decrementAndGet();
            dropped = true;
            return;
        }
        built.add(build);
    }

    /** Takes and forgets the builds waiting. */
    private void drop() {
        while (built.poll() != null) {
            waiting.decrementAndGet();
        }
    }

    /**
     * A frame, before the grids take their changes: takes the builds begun and shown since the last, at {@code now} by
     * the frames' clock in nanoseconds, and forgets builds in hand too old to hold any change back.
     */
    public void frame(long now) {
        frames++;
        lastFrame = now;
        aroundThisFrame.clear();
        for (Built build = built.poll(); build != null; build = built.poll()) {
            waiting.decrementAndGet();
            if (build.shown()) {
                swappedIn(build.section(), now);
            } else {
                lastBegun = Math.max(lastBegun, build.stamp());
                inHand.put(build.section(), build.stamp());
                inHandSince.put(build.section(), now);
            }
        }
        if (dropped) {
            dropped = false;
            forgetBuilds();
        }
        inHandSince.long2LongEntrySet().removeIf(since -> forgotten(since, inHand));
        lastShownSince.long2LongEntrySet().removeIf(since -> forgotten(since, lastShown));
    }

    /** A section's mesh swapped in: its build in hand counts as shown from this frame, at {@code now}. */
    private void swappedIn(long section, long now) {
        long begun = inHand.getOrDefault(section, NONE);
        inHand.remove(section);
        inHandSince.remove(section);
        if (begun != NONE) {
            lastShown.put(section, Math.max(begun, lastShown.getOrDefault(section, NONE)));
            lastShownSince.put(section, now);
        }
    }

    /** Whether a build was taken longer ago than a change waits, forgetting it from {@code builds} if so. */
    private boolean forgotten(Long2LongMap.Entry since, Long2LongOpenHashMap builds) {
        if (lastFrame - since.getLongValue() < LONGEST_WAIT_NANOS) {
            return false;
        }
        builds.remove(since.getLongKey());
        return true;
    }

    /** Forgets the builds in hand and those shown. */
    private void forgetBuilds() {
        inHand.clear();
        inHandSince.clear();
        lastShown.clear();
        lastShownSince.clear();
    }

    /** Forgets the builds in hand, as the player leaves the level. */
    public void leaveLevel() {
        drop();
        forgetBuilds();
        aroundThisFrame.clear();
        lastBegun = NONE;
    }

    /** A change noted now, to ask {@link #shows} of. */
    public Change change() {
        return new Change(stamps.incrementAndGet(), frames, lastFrame);
    }

    /** Whether the terrain shows a change in that section, by {@link BlockCells}, on that section's own faces now. */
    public boolean shows(long section, Change change) {
        return shown(change, holds(section, change));
    }

    /**
     * Whether the terrain shows a change in that section, by {@link BlockCells}, on the faces of that section and the
     * sections round it now, as far as a block's light reaches.
     */
    public boolean showsAround(long section, Change change) {
        return shown(change, begunAround(section) >= change.stamp() && holdsAround(section, change));
    }

    /** Whether the terrain shows a change, {@code held} whether a build in hand where it shows holds it back. */
    private boolean shown(Change change, boolean held) {
        long age = frames - change.frame();
        if (!swapSeen) {
            return age >= LAG_FRAMES;
        }
        if (lastFrame - change.at() >= LONGEST_WAIT_NANOS) {
            return true;
        }
        if (held) {
            return false;
        }
        return lastBegun >= change.stamp() || age >= LAG_FRAMES;
    }

    /** Whether a build of that section begun after a change is in hand and none begun after it has swapped in yet. */
    private boolean holds(long section, Change change) {
        return inHand.getOrDefault(section, NONE) >= change.stamp()
            && lastShown.getOrDefault(section, NONE) < change.stamp();
    }

    /** Whether a section within one of that one holds a change back ({@link #holds}). */
    private boolean holdsAround(long section, Change change) {
        int x = BlockCells.x(section);
        int y = BlockCells.y(section);
        int z = BlockCells.z(section);
        for (int around = 0; around < 27; around++) {
            if (holds(BlockCells.of(x + around % 3 - 1, y + around / 3 % 3 - 1, z + around / 9 - 1), change)) {
                return true;
            }
        }
        return false;
    }

    /** The latest stamp a build in hand within one of that section began at, or {@link #NONE}. */
    private long begunAround(long section) {
        if (inHand.isEmpty()) {
            return NONE;
        }
        long known = aroundThisFrame.getOrDefault(section, Long.MIN_VALUE);
        if (known != Long.MIN_VALUE) {
            return known;
        }
        int x = BlockCells.x(section);
        int y = BlockCells.y(section);
        int z = BlockCells.z(section);
        long latest = NONE;
        for (int around = 0; around < 27; around++) {
            latest = Math.max(latest, inHand.getOrDefault(BlockCells.of(x + around % 3 - 1, y + around / 3 % 3 - 1,
                z + around / 9 - 1), NONE));
        }
        aroundThisFrame.put(section, latest);
        return latest;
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

    /** How many sections have a build in hand, for the play tests' watch. */
    public int buildsInHand() {
        return inHand.size();
    }

    /**
     * Changes of light a grid takes as the terrain shows them on their own sections ({@link #shows}), sharing this
     * terrain's builds.
     */
    public Changes changes() {
        return new Changes(false);
    }

    /**
     * Changes a grid takes as the terrain shows them on their sections and those round them ({@link #showsAround}),
     * sharing this terrain's builds.
     */
    public Changes changesAround() {
        return new Changes(true);
    }

    /**
     * The sections changed in one way whose changes wait for the terrain to show them; a section is handed on each
     * frame one of its changes shows, so its latest change is taken no later than the terrain shows it.
     */
    public final class Changes {
        private final Long2ObjectOpenHashMap<List<Change>> waiting = new Long2ObjectOpenHashMap<>();
        /** Whether a change shows once the sections round its own show it too. */
        private final boolean around;

        private Changes(boolean around) {
            this.around = around;
        }

        /** Notes a change in that section, by its section coordinates. */
        public void note(int sectionX, int sectionY, int sectionZ) {
            waiting.computeIfAbsent(BlockCells.of(sectionX, sectionY, sectionZ), section -> new ArrayList<>())
                .add(change());
        }

        /** Whether a change in that section waits, by its section coordinates. */
        public boolean waits(int sectionX, int sectionY, int sectionZ) {
            return waiting.containsKey(BlockCells.of(sectionX, sectionY, sectionZ));
        }

        /** Whether any change waits. */
        public boolean any() {
            return !waiting.isEmpty();
        }

        /** How many sections have a change waiting. */
        public int sections() {
            return waiting.size();
        }

        /** Hands {@code shown} each section, by {@link BlockCells}, one of whose changes the terrain now shows. */
        public void takeShown(LongConsumer shown) {
            if (waiting.isEmpty()) {
                return;
            }
            LongArrayList showing = new LongArrayList();
            for (Long2ObjectMap.Entry<List<Change>> section : waiting.long2ObjectEntrySet()) {
                long key = section.getLongKey();
                if (section.getValue().removeIf(change -> around ? showsAround(key, change) : shows(key, change))) {
                    showing.add(key);
                }
            }
            for (long section : showing) {
                if (waiting.get(section).isEmpty()) {
                    waiting.remove(section);
                }
                shown.accept(section);
            }
        }
    }
}
