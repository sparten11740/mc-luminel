package dev.luminel.render;

import dev.luminel.lights.BlockCells;
import dev.luminel.lights.RecentCost;
import it.unimi.dsi.fastutil.longs.Long2ByteMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.LongSupplier;

/**
 * The game's light without the blocks lights stand in for ({@link dev.luminel.api.Light#standingIn}): a second
 * {@link GameLightGrid}, dimmer where those blocks' light is gone ({@link LightWithout}), from which the shader finds
 * their share of each pixel. The nearest {@link #MOST_BLOCKS} giving off light are gathered into clusters whose light
 * may meet, each worked out apart within {@link #WORK_NANOS} a frame, again only as its blocks or the game's light
 * round it change (the latter at most once every {@link #REST_NANOS}), the last finished light shown meanwhile.
 */
public final class StandIns {
    /** The most blocks stood in for at once, the nearest the camera first. */
    public static final int MOST_BLOCKS = 256;
    /** The time a frame may spend working out a cluster's light, in nanoseconds. */
    static final long WORK_NANOS = 1_000_000L;
    /** The least time between working a cluster out again as the game's light round it changes, in nanoseconds. */
    static final long REST_NANOS = 500_000_000L;
    /**
     * How long a light takes to take its blocks' game light over, in nanoseconds: the three ticks it fades in, counted
     * from the frame the grid shows the light without them, so a light whose blocks are worked out late is as smooth.
     */
    static final long TAKE_OVER_NANOS = 150_000_000L;
    /** How far apart two blocks may lie, counted along the axes, for their light to meet: twice a lamp's reach. */
    private static final int MEETING = 2 * LightWithout.REACH;
    private static final double NANOS_PER_MILLI = 1_000_000.0;

    /** The level as the stand-ins read it. */
    public interface Level extends LightWithout.Blocks, GameLightGrid.Sections {
        /** Whether the block's chunk is loaded. */
        boolean loaded(int x, int z);
    }

    /** Blocks stood in for whose light may meet, with the light without them once worked out. */
    private static final class Cluster {
        final long[] blocks;
        /** The least and the most section its blocks' light reaches, on each axis. */
        final int[] leastSection = new int[3];
        final int[] mostSection = new int[3];
        /** The blocks dimmer without the cluster, with their light then, and their sections; null until worked out. */
        Long2ByteMap lowered;
        LongOpenHashSet loweredSections;
        /** The clusters it took the place of, whose light is shown until its own is worked out. */
        List<Cluster> before = List.of();
        /** Whether the light is to be worked out again, and when it last was, by the frames' clock. */
        boolean stale = true;
        long finishedAt;

        Cluster(long[] blocks) {
            this.blocks = blocks;
            Arrays.fill(leastSection, Integer.MAX_VALUE);
            Arrays.fill(mostSection, Integer.MIN_VALUE);
            for (long block : blocks) {
                int[] at = {BlockCells.x(block), BlockCells.y(block), BlockCells.z(block)};
                for (int axis = 0; axis < 3; axis++) {
                    leastSection[axis] = Math.min(leastSection[axis],
                        at[axis] - LightWithout.REACH >> SectionSlots.SECTION_SHIFT);
                    mostSection[axis] = Math.max(mostSection[axis],
                        at[axis] + LightWithout.REACH >> SectionSlots.SECTION_SHIFT);
                }
            }
        }

        boolean reaches(int sectionX, int sectionY, int sectionZ) {
            return reachesColumn(sectionX, sectionZ) && sectionY >= leastSection[1] && sectionY <= mostSection[1];
        }

        boolean reachesColumn(int sectionX, int sectionZ) {
            return sectionX >= leastSection[0] && sectionX <= mostSection[0] && sectionZ >= leastSection[2]
                && sectionZ <= mostSection[2];
        }

        /**
         * Adds the blocks the light shown for it is without: all once its own is worked out, until then those the
         * clusters it replaced held.
         */
        void addCovered(LongOpenHashSet into) {
            if (lowered != null) {
                into.addAll(LongArrayList.wrap(blocks));
                return;
            }
            LongOpenHashSet own = new LongOpenHashSet(blocks);
            for (Cluster old : before) {
                Arrays.stream(old.blocks).filter(own::contains).forEach(into::add);
            }
        }

        /** Adds the clusters whose light to show for it: itself once worked out, until then those it replaced. */
        void addShown(Set<Cluster> into) {
            if (lowered != null) {
                into.add(this);
            } else {
                into.addAll(before);
            }
        }
    }

    /** The second grid: the first's light, less that of the blocks stood in for. */
    private final GameLightGrid grid = new GameLightGrid();
    /** Whether the grid has been read whole once, before which it is not handed to a frame. */
    private boolean read;
    /** The registry's count of changes its blocks were last taken at, and the camera's section then. */
    private int version = -1;
    private final int[] cameraSection = new int[3];
    /**
     * The sections holding a block a light lies in: a change of light in one has the blocks looked at again once the
     * last look has rested, and its chunk arriving has them looked at in the next frame.
     */
    private final LongOpenHashSet candidateSections = new LongOpenHashSet();
    private boolean lookAgain;
    private boolean lookNow;
    private long lookedAt;
    /** The blocks stood in for, in ascending order, and as a set. */
    private long[] blocks = BlockCells.NONE;
    private final LongOpenHashSet blockSet = new LongOpenHashSet();
    /** The blocks the lights lie in that could be stood in for from where the camera is, as last looked at. */
    private final LongOpenHashSet inRange = new LongOpenHashSet();
    private List<Cluster> clusters = List.of();
    /** The clusters whose light is shown now, and the sections holding any block they dim. */
    private List<Cluster> shown = List.of();
    private LongOpenHashSet loweredSections = new LongOpenHashSet();
    /** The cluster being worked out, or null, with the light worked out for it so far. */
    private Cluster working;
    private final LightWithout light = new LightWithout();
    private long workedNanos;
    private int workedFrames;
    /** What the last cluster worked out cost, for the report, and how many have been. */
    private long lastNanos;
    private int lastFrames;
    private int lastReached;
    private int workedOut;
    private final RecentCost cost = new RecentCost();
    /**
     * The frame the grid first showed each block's light without it, by the frames' clock; the blocks waiting for the
     * sections their light changed to be read again, and those sections; and the frame last drawn.
     */
    private final Long2LongOpenHashMap shownSince = new Long2LongOpenHashMap();
    private final LongOpenHashSet awaiting = new LongOpenHashSet();
    private final LongOpenHashSet unread = new LongOpenHashSet();
    private long lastFrame;

    /**
     * A frame: looks again at the blocks the placed lights lie in ({@code candidates}, as {@link BlockCells} packs
     * them) if they, the camera's section, the game's light where one lies or its chunk changed, works on the light
     * without them, then moves and reads the second grid. {@code now} and {@code clock} are in nanoseconds.
     */
    public void frame(Collection<Long> candidates, int candidatesVersion, Level level, double cameraX, double cameraY,
        double cameraZ, long now, LongSupplier clock) {
        long started = clock.getAsLong();
        grid.follow(cameraX, cameraY, cameraZ);
        int[] section = {SectionWindow.sectionOf(cameraX), SectionWindow.sectionOf(cameraY),
            SectionWindow.sectionOf(cameraZ)};
        boolean due = lookAgain && now - lookedAt >= REST_NANOS;
        if (candidatesVersion != version || due || lookNow || !Arrays.equals(section, cameraSection)) {
            version = candidatesVersion;
            System.arraycopy(section, 0, cameraSection, 0, section.length);
            lookAgain = false;
            lookNow = false;
            lookedAt = now;
            look(candidates, level, cameraX, cameraY, cameraZ);
        }
        work(level, now, clock);
        grid.update((sectionX, sectionY, sectionZ, into) -> readWithout(level, sectionX, sectionY, sectionZ, into),
            LevelGameLight.READ_BUDGET_NANOS, clock);
        read |= grid.sectionsRead() == SectionWindow.SLOTS;
        noteShown(now);
        lastFrame = now;
        cost.add(clock.getAsLong() - started);
    }

    /** The second grid for a frame to draw with, or null while no block is stood in for or it is not yet read. */
    public GameLightGrid grid() {
        return read && blocks.length > 0 ? grid : null;
    }

    /** How many of the window's sections the second grid's texture holds as read, as the first's are counted. */
    public int sectionsShown() {
        return grid.sectionsShown();
    }

    /** How many of those blocks, each as {@link BlockCells} packs it, are stood in for now. */
    public int standsInFor(long[] among) {
        int count = 0;
        for (long block : among) {
            count += blockSet.contains(block) ? 1 : 0;
        }
        return count;
    }

    /**
     * How far a light standing in for those blocks has taken their game light over, from 0 to 1: the share of
     * {@link #TAKE_OVER_NANOS} since the grid first showed the light without any of them; 0 while it shows none.
     */
    public float takenOver(long[] among) {
        long since = Long.MAX_VALUE;
        for (long block : among) {
            since = Math.min(since, shownSince.getOrDefault(block, Long.MAX_VALUE));
        }
        return since == Long.MAX_VALUE ? 0F : (float) Math.min(1.0, (lastFrame - since) / (double) TAKE_OVER_NANOS);
    }

    /**
     * Whether any of those blocks could be stood in for from where the camera is: in the grid, in a loaded chunk, and
     * among the nearest {@link #MOST_BLOCKS} if it gives off light; whether it does matters only for that cap.
     */
    public boolean inRange(long[] among) {
        for (long block : among) {
            if (inRange.contains(block)) {
                return true;
            }
        }
        return false;
    }

    /** Notes the game's light changing in a section: the clusters whose light reaches it are worked out again. */
    public void lightChanged(int sectionX, int sectionY, int sectionZ) {
        grid.sectionChanged(sectionX, sectionY, sectionZ);
        lookAgain |= candidateSections.contains(sectionKey(sectionX, sectionY, sectionZ));
        for (Cluster cluster : clusters) {
            cluster.stale |= cluster.reaches(sectionX, sectionY, sectionZ);
        }
    }

    /**
     * Notes a chunk arriving: the blocks are looked at again in the next frame if a light lies in it, and the clusters
     * whose light reaches its column are worked out again.
     */
    public void chunkArrived(int chunkX, int chunkZ) {
        grid.chunkArrived(chunkX, chunkZ);
        for (long section : candidateSections) {
            lookNow |= BlockCells.x(section) == chunkX && BlockCells.z(section) == chunkZ;
        }
        for (Cluster cluster : clusters) {
            cluster.stale |= cluster.reachesColumn(chunkX, chunkZ);
        }
    }

    /** Notes a chunk leaving. */
    public void chunkLeft(int chunkX, int chunkZ) {
        grid.chunkLeft(chunkX, chunkZ);
    }

    /** What the stand-ins' looking, working out and reading cost the processor a frame of late, in milliseconds. */
    public double frameMillis() {
        return cost.averageMillis();
    }

    /** What standing in holds and costs, for the renderer's report. */
    public String report() {
        return String.format(Locale.ROOT, "stand-ins for %d blocks in %d clusters, %d blocks dimmer, worked out %d"
            + " times, last %.3f ms over %d frames for %d blocks reached; %.3f ms avg, %.3f ms worst a frame",
            blocks.length, clusters.size(), loweredCount(), workedOut, lastNanos / NANOS_PER_MILLI, lastFrames,
            lastReached, cost.averageMillis(), cost.mostMillis());
    }

    /** How many blocks the light shown is dimmer at, for the report. */
    private int loweredCount() {
        int count = 0;
        for (Cluster cluster : shown) {
            count += cluster.lowered.size();
        }
        return count;
    }

    /**
     * What the lights told to stand in ({@code lights}, each by the blocks it lies in) do now, for the status: the
     * blocks they stand in for by {@code drawn} (null for none), how many are out of range and how many stand in for
     * none, so a mod's mistake shows.
     */
    public static String summary(StandIns drawn, List<long[]> lights) {
        Set<Long> stoodInFor = new HashSet<>();
        int outOfRange = 0;
        int forNone = 0;
        for (long[] lain : lights) {
            if (drawn != null && drawn.standsInFor(lain) > 0) {
                Arrays.stream(lain).filter(drawn.blockSet::contains).forEach(stoodInFor::add);
            } else if (lain.length > 0 && (drawn == null || !drawn.inRange(lain))) {
                outOfRange++;
            } else {
                forNone++;
            }
        }
        return lights.size() + " lights for " + stoodInFor.size() + " blocks"
            + (outOfRange == 0 ? "" : ", " + outOfRange + " out of range")
            + (forNone == 0 ? "" : ", " + forNone + " of them for none");
    }

    /** How often the light without a cluster has been worked out, for the checks that it is not without cause. */
    public int workedOut() {
        return workedOut;
    }

    /** Looks at the blocks the lights lie in again, noting those in range, and gathers clusters anew if they change. */
    private void look(Collection<Long> candidates, Level level, double cameraX, double cameraY, double cameraZ) {
        candidateSections.clear();
        inRange.clear();
        LongArrayList giving = new LongArrayList();
        for (long block : candidates) {
            int x = BlockCells.x(block);
            int y = BlockCells.y(block);
            int z = BlockCells.z(block);
            int sectionX = x >> SectionSlots.SECTION_SHIFT;
            int sectionY = y >> SectionSlots.SECTION_SHIFT;
            int sectionZ = z >> SectionSlots.SECTION_SHIFT;
            candidateSections.add(sectionKey(sectionX, sectionY, sectionZ));
            if (!grid.holds(sectionX, sectionY, sectionZ) || !level.loaded(x, z)) {
                continue;
            }
            if (LightWithout.gives(level.traits(x, y, z))) {
                giving.add(block);
            } else {
                inRange.add(block);
            }
        }
        giving.sort((one, other) -> Double.compare(distanceSquared(one, cameraX, cameraY, cameraZ),
            distanceSquared(other, cameraX, cameraY, cameraZ)));
        long[] nearest = giving.subList(0, Math.min(giving.size(), MOST_BLOCKS)).toLongArray();
        inRange.addAll(LongArrayList.wrap(nearest));
        Arrays.sort(nearest);
        if (!Arrays.equals(nearest, blocks)) {
            blocks = nearest;
            blockSet.clear();
            blockSet.addAll(LongArrayList.wrap(nearest));
            gather();
        }
    }

    /** Gathers the blocks stood in for into clusters, keeping a cluster of the same blocks as before with its light. */
    private void gather() {
        List<Cluster> before = clusters;
        List<Cluster> gathered = new ArrayList<>();
        for (long[] together : Clusters.of(blocks, MEETING)) {
            Cluster kept = null;
            for (Cluster cluster : before) {
                kept = Arrays.equals(cluster.blocks, together) ? cluster : kept;
            }
            gathered.add(kept != null ? kept : replacing(new Cluster(together), before));
        }
        clusters = gathered;
        if (working != null && !gathered.contains(working)) {
            working = null;
        }
        show();
    }

    /** A new cluster showing, until worked out, the light shown for the clusters before that held any of its blocks. */
    private static Cluster replacing(Cluster cluster, List<Cluster> before) {
        LongOpenHashSet held = new LongOpenHashSet(cluster.blocks);
        List<Cluster> replaced = new ArrayList<>();
        for (Cluster old : before) {
            if (Arrays.stream(old.blocks).anyMatch(held::contains)) {
                replaced.addAll(old.lowered != null ? List.of(old) : old.before);
            }
        }
        cluster.before = replaced;
        return cluster;
    }

    /** Works on the light without a cluster for at most {@link #WORK_NANOS}, showing it once done. */
    private void work(Level level, long now, LongSupplier clock) {
        long started = clock.getAsLong();
        if (working == null) {
            working = next(now);
            if (working == null) {
                return;
            }
            working.stale = false;
            light.start(level, working.blocks);
            workedNanos = 0;
            workedFrames = 0;
        }
        if (!light.work(clock, started + WORK_NANOS)) {
            workedNanos += clock.getAsLong() - started;
            workedFrames++;
            return;
        }
        working.lowered = light.lowered();
        working.loweredSections = light.loweredSections();
        working.before = List.of();
        working.finishedAt = now;
        working = null;
        workedOut++;
        lastReached = light.reached();
        show();
        lastNanos = workedNanos + clock.getAsLong() - started;
        lastFrames = workedFrames + 1;
    }

    /** The next cluster due: a new one at once, a changed one once it has rested {@link #REST_NANOS}; or null. */
    private Cluster next(long now) {
        for (Cluster cluster : clusters) {
            if (cluster.stale && (cluster.lowered == null || now - cluster.finishedAt >= REST_NANOS)) {
                return cluster;
            }
        }
        return null;
    }

    /** Shows the clusters' light as it stands, and has the sections it differs in, or did, read again. */
    private void show() {
        Set<Cluster> showing = new LinkedHashSet<>();
        clusters.forEach(cluster -> cluster.addShown(showing));
        LongOpenHashSet sections = new LongOpenHashSet();
        showing.forEach(cluster -> sections.addAll(cluster.loweredSections));
        LongOpenHashSet changed = new LongOpenHashSet(loweredSections);
        changed.addAll(sections);
        for (long section : changed) {
            grid.sectionChanged(BlockCells.x(section), BlockCells.y(section), BlockCells.z(section));
        }
        shown = List.copyOf(showing);
        loweredSections = sections;
        unread.addAll(changed);
        cover();
    }

    /**
     * Notes which blocks the light shown is without: those newly so wait for their sections to be read again, and
     * those no longer so are taken over no more.
     */
    private void cover() {
        LongOpenHashSet covered = new LongOpenHashSet();
        clusters.forEach(cluster -> cluster.addCovered(covered));
        shownSince.keySet().retainAll(covered);
        awaiting.clear();
        awaiting.addAll(covered);
        awaiting.removeAll(shownSince.keySet());
    }

    /** Counts the waiting blocks shown from this frame once their sections are read again and the grid read whole. */
    private void noteShown(long now) {
        unread.removeIf(section -> grid.upToDate(BlockCells.x(section), BlockCells.y(section), BlockCells.z(section)));
        if (read && unread.isEmpty() && !awaiting.isEmpty()) {
            awaiting.forEach(block -> shownSince.put(block, now));
            awaiting.clear();
        }
    }

    /** Reads a section as the first grid's, lowered where a cluster shown dims it (the dimmest, should two). */
    private void readWithout(Level level, int sectionX, int sectionY, int sectionZ, byte[] into) {
        level.read(sectionX, sectionY, sectionZ, into);
        long key = sectionKey(sectionX, sectionY, sectionZ);
        if (!loweredSections.contains(key)) {
            return;
        }
        for (Cluster cluster : shown) {
            if (cluster.loweredSections.contains(key)) {
                lower(cluster.lowered, sectionX, sectionY, sectionZ, into);
            }
        }
    }

    /** Lowers a section's block light, read as the first grid's, to that of the blocks a cluster's light dims. */
    private static void lower(Long2ByteMap lowered, int sectionX, int sectionY, int sectionZ, byte[] into) {
        for (int block = 0; block < SectionSlots.SECTION_VOLUME; block++) {
            long at = BlockCells.of((sectionX << SectionSlots.SECTION_SHIFT) + (block & SectionSlots.IN_SECTION),
                (sectionY << SectionSlots.SECTION_SHIFT) + (block >> SectionSlots.Y_SHIFT),
                (sectionZ << SectionSlots.SECTION_SHIFT) + (block >> SectionSlots.Z_SHIFT & SectionSlots.IN_SECTION));
            int dimmer = lowered.getOrDefault(at, (byte) LightWithout.BRIGHTEST);
            if (dimmer < GameLightGrid.blockLight(into[block])) {
                into[block] = GameLightGrid.packed(dimmer, GameLightGrid.skyLight(into[block]));
            }
        }
    }

    private static long sectionKey(int sectionX, int sectionY, int sectionZ) {
        return BlockCells.of(sectionX, sectionY, sectionZ);
    }

    private static double distanceSquared(long block, double x, double y, double z) {
        double dx = BlockCells.x(block) + 0.5 - x;
        double dy = BlockCells.y(block) + 0.5 - y;
        double dz = BlockCells.z(block) + 0.5 - z;
        return dx * dx + dy * dy + dz * dz;
    }
}
