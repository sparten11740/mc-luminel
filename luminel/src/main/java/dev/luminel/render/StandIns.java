package dev.luminel.render;

import dev.luminel.api.BlockBox;
import dev.luminel.lights.BlockCells;
import dev.luminel.lights.RecentCost;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ByteMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

/**
 * The game's light without the blocks lights stand in for ({@link dev.luminel.api.Light#standsIn()}): a second texture
 * laid out as the {@link GameLightGrid}'s, dimmer where those blocks' light is gone ({@link LightWithout}), from which
 * the shader finds their share of each pixel. The nearest {@link #MOST_BLOCKS} giving off light are gathered into
 * clusters whose light may meet, each worked out apart within {@link #WORK_NANOS} a frame, again only as its blocks or
 * the game's light round it change (the latter at most once every {@link #REST_NANOS}), the last finished light shown
 * meanwhile; a cluster whose blocks go out of range is kept with its light and its blocks' take-over for when they
 * come back. Each section the first grid uploads goes into the second texture in the same frame, lowered where a
 * cluster shown dims it, so the two textures never hold different sections; and a change of light or of a block is
 * taken, section by section, once the terrain shows it as far as a block's light reaches
 * ({@link TerrainShown#showsAround}), so no block is let go while the picture still shows its light, but a block lit
 * is stood in for from the frame it is lit, as the first grid takes its light from the first section built with it
 * and the second texture is never brighter than the first.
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
     * from the frame the second texture holds the light without them, so a light whose blocks are worked out late is
     * as smooth.
     */
    static final long TAKE_OVER_NANOS = 150_000_000L;
    /** How far apart two blocks may lie, counted along the axes, for their light to meet: twice a lamp's reach. */
    private static final int MEETING = 2 * LightWithout.REACH;
    /** How far a lowered block's number within its section is shifted above its light, 0 to 15, in four bits. */
    private static final int LEVEL_BITS = 4;
    private static final int LEVEL_MASK = (1 << LEVEL_BITS) - 1;
    private static final double NANOS_PER_MILLI = 1_000_000.0;

    /** The level as the stand-ins read it. */
    public interface Level extends LightWithout.Blocks {
        /** Whether the block's chunk is loaded, with its light, which the client takes after the chunk itself. */
        boolean loaded(int x, int z);
    }

    /** Blocks stood in for whose light may meet, with the light without them once worked out. */
    private static final class Cluster {
        final long[] blocks;
        /** The least and the most section its blocks' light reaches, on each axis. */
        final int[] leastSection = new int[3];
        final int[] mostSection = new int[3];
        /**
         * The blocks dimmer without the cluster, by section: each one's number within it above its light then
         * ({@link #LEVEL_BITS}); how many they are, and their sections; null until worked out.
         */
        Long2ObjectOpenHashMap<int[]> lowered;
        int loweredBlocks;
        LongOpenHashSet loweredSections;
        /** The clusters it took the place of, whose light is shown until its own is worked out. */
        List<Cluster> before = List.of();
        /** Whether the light is to be worked out again, and when it last was, by the frames' clock. */
        boolean stale = true;
        long finishedAt;
        /**
         * Once out of range, when its blocks went, by the frames' clock, and how long they had been taken over then (-1
         * for not).
         */
        long leftAt;
        long takenFor = -1;
        /**
         * The chunk columns its light reaches whose chunk or light the client lacked as it was last worked out, and
         * whether one has come since, to be worked out again without resting.
         */
        final LongOpenHashSet unlit = new LongOpenHashSet();
        boolean lit;
        /** The chunk columns its light reaches whose light no working out of it has had yet, which the light lacks. */
        LongOpenHashSet unknown = new LongOpenHashSet();
        /**
         * Whether the light it shows was worked out while the engine held less light at its own blocks than they are
         * stood in for giving off, as a lamp lit again is a block before its light spreads: worked out again without
         * resting as the light round it changes.
         */
        boolean ownLightAwaited;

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

        /** Notes the chunk columns its light reaches that the client lacks, chunk or light, as it is worked out. */
        void noteUnlit(Level level) {
            unlit.clear();
            int wide = mostSection[0] - leastSection[0] + 1;
            int columns = wide * (mostSection[2] - leastSection[2] + 1);
            for (int column = 0; column < columns; column++) {
                int x = leastSection[0] + column % wide;
                int z = leastSection[2] + column / wide;
                if (!level.loaded(x << SectionSlots.SECTION_SHIFT, z << SectionSlots.SECTION_SHIFT)) {
                    unlit.add(BlockCells.of(x, 0, z));
                }
            }
        }

        /** Whether a chunk column it lacked has come with its light, which has it worked out again at once. */
        void lookForLight(Level level) {
            for (long column : unlit) {
                lit |= level.loaded(BlockCells.x(column) << SectionSlots.SECTION_SHIFT,
                    BlockCells.z(column) << SectionSlots.SECTION_SHIFT);
            }
            stale |= lit;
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

        /**
         * Takes its light as worked out anew ({@code lowered}, by section, in {@code sections}, of {@code count}
         * blocks), keeping the light shown in each chunk column that work lacked but the light shown knew, so that a
         * column whose light comes after is lowered from the frame the first grid holds that light.
         */
        void take(Long2ObjectOpenHashMap<int[]> lowered, LongOpenHashSet sections, int count) {
            LongOpenHashSet stillUnknown = new LongOpenHashSet(unlit);
            int kept = 0;
            if (this.lowered != null) {
                kept = keepKnown(lowered, sections);
                stillUnknown.retainAll(unknown);
            }
            unknown = stillUnknown;
            this.lowered = lowered;
            loweredSections = sections;
            loweredBlocks = count + kept;
        }

        /** Puts the light shown in each column the work lacked but that light knew into the work's; how many blocks. */
        private int keepKnown(Long2ObjectOpenHashMap<int[]> lowered, LongOpenHashSet sections) {
            int kept = 0;
            for (Long2ObjectOpenHashMap.Entry<int[]> section : this.lowered.long2ObjectEntrySet()) {
                long key = section.getLongKey();
                long column = BlockCells.of(BlockCells.x(key), 0, BlockCells.z(key));
                if (unlit.contains(column) && !unknown.contains(column) && !lowered.containsKey(key)) {
                    lowered.put(key, section.getValue());
                    sections.add(key);
                    kept += section.getValue().length;
                }
            }
            return kept;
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

    /** A change of a block waiting for the terrain to show it, with the block's traits before and after it. */
    private record KeptChange(TerrainShown.Change change, int traitsBefore, int traitsAfter) {
    }

    /** A section no level holds, its x past the world's border: a slot of the second texture holding none yet. */
    private static final long NO_SECTION = Long.MIN_VALUE;
    /** The first grid, whose window and uploads the second texture follows. */
    private final GameLightGrid first;
    /**
     * The section each slot of the second texture holds, as the first texture held it when it went there, lowered as
     * the clusters shown then dimmed it, or {@link #NO_SECTION} once that lowering has changed; whether each slot has
     * been written since the texture was made, and how many have not.
     */
    private final long[] mirroredSection = new long[SectionWindow.SLOTS];
    private final boolean[] written = new boolean[SectionWindow.SLOTS];
    private int unwritten = SectionWindow.SLOTS;
    /** A section's bytes as they go to the second texture, the same for the upload, and the section of a slot. */
    private final byte[] mirrored = new byte[GameLightGrid.SECTION_BYTES];
    private final ByteBuffer mirroredBytes = ByteBuffer.allocateDirect(GameLightGrid.SECTION_BYTES);
    private final int[] slotSection = new int[3];
    /** The registry's count of changes its blocks were last taken at, and the camera's section then. */
    private int version = -1;
    private final int[] cameraSection = new int[3];
    /**
     * The sections holding a block a light lies in, a change of light in which has the blocks looked at again once the
     * last look has rested; and the chunk columns of those in the window whose chunk or its light the client lacks,
     * watched each frame, the blocks looked at again in the next once one has both.
     */
    private final LongOpenHashSet candidateSections = new LongOpenHashSet();
    private final LongOpenHashSet awaitedColumns = new LongOpenHashSet();
    /** The blocks the lights lie in, as last looked at, a change to one of which has them looked at again. */
    private final LongOpenHashSet candidateBlocks = new LongOpenHashSet();
    private boolean lookAgain;
    /** Whether one of the blocks the lights lie in changed as the terrain shows it, so they are looked at again now. */
    private boolean lookNow;
    /**
     * When the terrain shows each change; the sections the blocks' or the clusters' light changed in, waiting for it
     * to; and each block changed in the window whose change waits, by {@link BlockCells}, with its changes oldest
     * first, the blocks looked at meanwhile as the level has them or, where it gave off more light, by a state before a
     * change waiting ({@link #traitsShown}).
     */
    private final TerrainShown terrain;
    private final TerrainShown.Changes lightChanges;
    private final Long2ObjectOpenHashMap<List<KeptChange>> changedBlocks = new Long2ObjectOpenHashMap<>();
    private long lookedAt;
    /** The blocks stood in for, in ascending order, and as a set. */
    private long[] blocks = BlockCells.NONE;
    private final LongOpenHashSet blockSet = new LongOpenHashSet();
    /** The blocks the lights lie in that could be stood in for from where the camera is, as last looked at. */
    private final LongOpenHashSet inRange = new LongOpenHashSet();
    private List<Cluster> clusters = List.of();
    /**
     * The clusters worked out whose blocks went out of range, with their light, kept for {@link KeptWhileNeeded#NANOS}
     * and, the nearest the camera first, up to {@link #MOST_BLOCKS} blocks in all.
     */
    private final List<Cluster> away = new ArrayList<>();
    /** The clusters whose light is shown now, and the sections holding any block they dim. */
    private List<Cluster> shown = List.of();
    private LongOpenHashSet loweredSections = new LongOpenHashSet();
    /**
     * The cluster being worked out, or null, with the light worked out for it so far, and whether it awaited its own
     * blocks' light as it began ({@link #ownLightAwaited}).
     */
    private Cluster working;
    private final LightWithout light = new LightWithout();
    private boolean workingAwaited;
    private long workedNanos;
    private int workedFrames;
    /** What the last cluster worked out cost, for the report, and how many have been. */
    private long lastNanos;
    private int lastFrames;
    private int lastReached;
    private int workedOut;
    private final RecentCost cost = new RecentCost();
    /**
     * The frame the second texture first held each block's light without it, by the frames' clock, set back by as long
     * as it had been taken over for a block back in range; the blocks waiting for it to hold the sections their light
     * changed; and the frame last drawn.
     */
    private final Long2LongOpenHashMap shownSince = new Long2LongOpenHashMap();
    private final LongOpenHashSet awaiting = new LongOpenHashSet();
    private long lastFrame;

    /** Stand-ins following that grid of the game's light round the camera, holding no section yet. */
    public StandIns(GameLightGrid first) {
        this.first = first;
        terrain = first.terrain();
        lightChanges = terrain.changesAround();
        Arrays.fill(mirroredSection, NO_SECTION);
    }

    /**
     * A frame: looks again at the blocks the placed lights lie in ({@code candidates}, as {@link BlockCells} packs
     * them, among them {@code boxes}', each taken whole or not at all: {@link StandInBoxes}) if they, one of those
     * blocks, the camera's section or the game's light where one lies changed, or the chunk of one awaited has arrived
     * with its light, and works on the light without them. {@code now} and {@code clock} are in nanoseconds.
     */
    public void frame(Collection<Long> candidates, Collection<BlockBox> boxes, int candidatesVersion, Level level,
        double cameraX, double cameraY, double cameraZ, long now, LongSupplier clock) {
        long started = clock.getAsLong();
        takeChanges();
        int[] section = {SectionWindow.sectionOf(cameraX), SectionWindow.sectionOf(cameraY),
            SectionWindow.sectionOf(cameraZ)};
        boolean due = lookAgain && now - lookedAt >= REST_NANOS;
        if (candidatesVersion != version || due || lookNow || arrived(level)
            || !Arrays.equals(section, cameraSection)) {
            version = candidatesVersion;
            System.arraycopy(section, 0, cameraSection, 0, section.length);
            lookAgain = false;
            lookNow = false;
            lookedAt = now;
            look(candidates, boxes, level, cameraX, cameraY, cameraZ, now);
        }
        away.removeIf(cluster -> now - cluster.leftAt > KeptWhileNeeded.NANOS);
        clusters.forEach(cluster -> cluster.lookForLight(level));
        work(level, now, clock);
        lastFrame = now;
        cost.add(clock.getAsLong() - started);
    }

    /** Whether these stand-ins follow that grid. */
    public boolean follows(GameLightGrid grid) {
        return grid == first;
    }

    /**
     * Uploads the first grid's sections changed since last uploaded ({@link GameLightGrid#upload}) into its texture by
     * {@code whole} and each at once into the second texture by {@code without}, lowered where a cluster shown dims it;
     * then up to {@link GameLightGrid#UPLOADS_A_FRAME} sections the first texture holds that the second holds
     * otherwise, as after their lowering changed or in a texture made anew; and counts from this frame the blocks
     * whose sections the second now holds.
     */
    public void upload(GameLightGrid.Upload whole, GameLightGrid.Upload without) {
        long started = System.nanoTime();
        first.upload(whole, slot -> mirror(slot, without));
        int caught = 0;
        for (int slot = 0; slot < SectionWindow.SLOTS && caught < GameLightGrid.UPLOADS_A_FRAME; slot++) {
            if (first.shows(slot) && !holdsAsFirst(slot)) {
                mirror(slot, without);
                caught++;
            }
        }
        noteShown();
        cost.addToLast(System.nanoTime() - started);
    }

    /** Has every slot of the second texture written again, as into a texture made anew, before it is handed over. */
    public void texturedAnew() {
        Arrays.fill(mirroredSection, NO_SECTION);
        Arrays.fill(written, false);
        unwritten = SectionWindow.SLOTS;
    }

    /**
     * Whether a frame whose first texture holds that grid may draw with the second: they follow that grid, a block is
     * stood in for, and every slot has been written since the texture was made, so each holds the section the first
     * texture holds there.
     */
    public boolean handed(GameLightGrid grid) {
        return grid == first && unwritten == 0 && blocks.length > 0;
    }

    /** How many of the window's sections the second texture holds as the first does, lowered as now. */
    public int sectionsShown() {
        int shown = 0;
        for (int slot = 0; slot < SectionWindow.SLOTS; slot++) {
            shown += holdsAsFirst(slot) ? 1 : 0;
        }
        return shown;
    }

    /** Whether the second texture's slot holds the section the first grid's window has there, lowered as now. */
    private boolean holdsAsFirst(int slot) {
        first.sectionInSlot(slot, slotSection);
        return mirroredSection[slot] == sectionKey(slotSection[0], slotSection[1], slotSection[2]);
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
     * {@link #TAKE_OVER_NANOS} since the second texture first held the light without any of them, or as far as they
     * had been as they went out of range from the frame they are back; 0 while none is.
     */
    public float takenOver(long[] among) {
        long since = Long.MAX_VALUE;
        for (long block : among) {
            since = Math.min(since, shownSince.getOrDefault(block, Long.MAX_VALUE));
        }
        return since == Long.MAX_VALUE ? 0F : (float) Math.min(1.0, (lastFrame - since) / (double) TAKE_OVER_NANOS);
    }

    /**
     * Whether those blocks stood in for, any at all, are each going out: the terrain still shows its light, which its
     * latest change, waiting to be shown, puts out.
     */
    public boolean goingOut(long[] among) {
        boolean any = false;
        for (long block : among) {
            if (!blockSet.contains(block)) {
                continue;
            }
            List<KeptChange> changes = changedBlocks.get(block);
            if (changes == null || LightWithout.gives(changes.get(changes.size() - 1).traitsAfter())) {
                return false;
            }
            any = true;
        }
        return any;
    }

    /**
     * Whether the terrain shows that block, by {@link BlockCells}, giving off the light the level has it give off: each
     * change of its light noted in the window shows on its own section ({@link TerrainShown#shows}).
     */
    public boolean showsLightOf(long block) {
        List<KeptChange> changes = changedBlocks.get(block);
        if (changes == null) {
            return true;
        }
        long section = sectionKey(BlockCells.x(block) >> SectionSlots.SECTION_SHIFT,
            BlockCells.y(block) >> SectionSlots.SECTION_SHIFT, BlockCells.z(block) >> SectionSlots.SECTION_SHIFT);
        for (KeptChange kept : changes) {
            boolean relit = LightWithout.emission(kept.traitsBefore()) != LightWithout.emission(kept.traitsAfter());
            if (relit && !terrain.shows(section, kept.change())) {
                return false;
            }
        }
        return true;
    }

    /**
     * Whether any of those blocks could be stood in for from where the camera is: in the window, in a chunk loaded with
     * its light, and among the nearest {@link #MOST_BLOCKS} if it gives off light; whether it does matters only for
     * that cap.
     */
    public boolean inRange(long[] among) {
        for (long block : among) {
            if (inRange.contains(block)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Notes the game's light changing in a section: once the terrain shows it, the clusters whose light reaches it are
     * worked out again, as the first grid reads it again then.
     */
    public void lightChanged(int sectionX, int sectionY, int sectionZ) {
        long key = sectionKey(sectionX, sectionY, sectionZ);
        if (candidateSections.contains(key) || reached(clusters, sectionX, sectionY, sectionZ)
            || reached(away, sectionX, sectionY, sectionZ)) {
            lightChanges.note(sectionX, sectionY, sectionZ);
        }
    }

    /**
     * Notes a block in the window changing in the level, its traits before and after ({@link LightWithout#traits}):
     * until the terrain shows the change round it the blocks are looked at by the one giving off more light
     * ({@link #traitsShown}), and one a light lies in has them looked at again at once if it gives off more light, else
     * as the terrain shows it.
     */
    public void blockChanged(int x, int y, int z, int traitsBefore, int traitsAfter) {
        int sectionX = x >> SectionSlots.SECTION_SHIFT;
        int sectionY = y >> SectionSlots.SECTION_SHIFT;
        int sectionZ = z >> SectionSlots.SECTION_SHIFT;
        if (!first.holds(sectionX, sectionY, sectionZ)) {
            return;
        }
        long block = BlockCells.of(x, y, z);
        changedBlocks.computeIfAbsent(block, changed -> new ArrayList<>())
            .add(new KeptChange(terrain.change(), traitsBefore, traitsAfter));
        lookNow |= candidateBlocks.contains(block)
            && LightWithout.emission(traitsAfter) > LightWithout.emission(traitsBefore);
    }

    /** Whether one of the clusters' light reaches that section. */
    private static boolean reached(List<Cluster> clusters, int sectionX, int sectionY, int sectionZ) {
        return clusters.stream().anyMatch(cluster -> cluster.reaches(sectionX, sectionY, sectionZ));
    }

    /** Takes the changes of light, section by section, and of blocks the terrain now shows. */
    private void takeChanges() {
        lightChanges.takeShown(this::lightShown);
        changedBlocks.long2ObjectEntrySet().removeIf(this::blockShown);
    }

    /** A section whose change of light the terrain shows: the clusters whose light reaches it are worked out again. */
    private void lightShown(long section) {
        lookAgain |= candidateSections.contains(section);
        markStale(cluster -> cluster.reaches(BlockCells.x(section), BlockCells.y(section), BlockCells.z(section)));
    }

    /**
     * Drops a changed block's changes the terrain now shows, one a light lies in having the blocks looked at again
     * now; whether none waits.
     */
    private boolean blockShown(Long2ObjectMap.Entry<List<KeptChange>> changed) {
        long block = changed.getLongKey();
        long section = sectionKey(BlockCells.x(block) >> SectionSlots.SECTION_SHIFT,
            BlockCells.y(block) >> SectionSlots.SECTION_SHIFT, BlockCells.z(block) >> SectionSlots.SECTION_SHIFT);
        if (changed.getValue().removeIf(kept -> terrain.showsAround(section, kept.change()))) {
            lookNow |= candidateBlocks.contains(block);
        }
        return changed.getValue().isEmpty();
    }

    /**
     * A block's traits as the terrain may still show it: as the level has it, unless a state before a change waiting
     * gave off more light, so a lamp lit is stood in for at once and one put out until no section round it shows it.
     */
    private int traitsShown(Level level, int x, int y, int z) {
        int shown = level.traits(x, y, z);
        List<KeptChange> changes = changedBlocks.get(BlockCells.of(x, y, z));
        if (changes == null) {
            return shown;
        }
        for (KeptChange kept : changes) {
            if (LightWithout.emission(kept.traitsBefore()) > LightWithout.emission(shown)) {
                shown = kept.traitsBefore();
            }
        }
        return shown;
    }

    /** Notes a chunk arriving: the clusters whose light reaches its column are worked out again. */
    public void chunkArrived(int chunkX, int chunkZ) {
        markStale(cluster -> cluster.reachesColumn(chunkX, chunkZ));
    }

    /** Has the clusters, in range or kept out of it, whose light reaches where something changed worked out again. */
    private void markStale(Predicate<Cluster> reaches) {
        clusters.forEach(cluster -> cluster.stale |= reaches.test(cluster));
        away.forEach(cluster -> cluster.stale |= reaches.test(cluster));
    }

    /** What the stand-ins' looking, working out and uploading cost the processor a frame of late, in milliseconds. */
    public double frameMillis() {
        return cost.averageMillis();
    }

    /** What standing in holds and costs, for the renderer's report. */
    public String report() {
        return String.format(Locale.ROOT, "stand-ins for %d blocks in %d clusters (%d kept out of range), %d blocks"
            + " dimmer, worked out %d times, last %.3f ms over %d frames for %d blocks reached; %.3f ms avg, %.3f ms"
            + " worst a frame", blocks.length, clusters.size(), away.size(), loweredCount(), workedOut,
            lastNanos / NANOS_PER_MILLI, lastFrames, lastReached, cost.averageMillis(), cost.mostMillis());
    }

    /** How many blocks the light shown is dimmer at, for the report. */
    private int loweredCount() {
        int count = 0;
        for (Cluster cluster : shown) {
            count += cluster.loweredBlocks;
        }
        return count;
    }

    /**
     * What the lights told to stand in ({@code lights}, each by the blocks it lies in, and {@code aboard} more standing
     * in aboard a ship) do now, for the status: the blocks they stand in for by {@code drawn} (null for none), how many
     * of those lie in their stand-in boxes, how many lights are out of range, how many stand in for none, so a mod's
     * mistake shows, and how many aboard.
     */
    public static String summary(StandIns drawn, List<long[]> lights, Collection<BlockBox> boxes, int aboard) {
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
        long inBoxes = stoodInFor.stream()
            .filter(block -> boxes.stream().anyMatch(box -> StandInBoxes.holds(box, block))).count();
        return lights.size() + aboard + " lights for " + stoodInFor.size() + " blocks"
            + (boxes.isEmpty() ? "" : ", " + inBoxes + " in boxes")
            + (outOfRange == 0 ? "" : ", " + outOfRange + " out of range")
            + (forNone == 0 ? "" : ", " + forNone + " of them for none")
            + (aboard == 0 ? "" : ", " + aboard + " aboard");
    }

    /** What the last frame's looking, working out and uploading cost the processor, in nanoseconds. */
    public long lastFrameNanos() {
        return cost.lastNanos();
    }

    /**
     * Whether nothing is left to work out or show: no cluster at work or to be worked out again, and every block's
     * light without it held by the second texture.
     */
    public boolean settled() {
        return working == null && clusters.stream().noneMatch(cluster -> cluster.stale) && awaiting.isEmpty();
    }

    /**
     * The sections whose change of light and the blocks whose change wait for the terrain to show them, the blocks
     * stood in for and whether all is settled, for the play tests' watch.
     */
    public String changesWaiting() {
        return lightChanges.sections() + "/" + changedBlocks.size() + " " + blocks.length + (settled() ? "" : "*");
    }

    /** How often the light without a cluster has been worked out, for the checks that it is not without cause. */
    public int workedOut() {
        return workedOut;
    }

    /** Looks at the blocks the lights lie in again, noting those in range, and gathers clusters anew if they change. */
    private void look(Collection<Long> candidates, Collection<BlockBox> boxes, Level level, double cameraX,
        double cameraY, double cameraZ, long now) {
        candidateSections.clear();
        candidateBlocks.clear();
        awaitedColumns.clear();
        inRange.clear();
        StandInBoxes whole = boxes.isEmpty() ? StandInBoxes.NONE
            : new StandInBoxes(boxes, box -> wholeInRange(box, level));
        LongArrayList giving = new LongArrayList();
        for (long block : candidates) {
            int x = BlockCells.x(block);
            int y = BlockCells.y(block);
            int z = BlockCells.z(block);
            int sectionX = x >> SectionSlots.SECTION_SHIFT;
            int sectionY = y >> SectionSlots.SECTION_SHIFT;
            int sectionZ = z >> SectionSlots.SECTION_SHIFT;
            candidateSections.add(sectionKey(sectionX, sectionY, sectionZ));
            candidateBlocks.add(block);
            if (!first.holds(sectionX, sectionY, sectionZ)) {
                continue;
            }
            if (!level.loaded(x, z)) {
                awaitedColumns.add(BlockCells.of(sectionX, 0, sectionZ));
                continue;
            }
            if (whole.outOfRange(block)) {
                continue;
            }
            if (LightWithout.gives(traitsShown(level, x, y, z))) {
                giving.add(block);
            } else {
                inRange.add(block);
            }
        }
        giving.sort((one, other) -> Double.compare(distanceSquared(one, cameraX, cameraY, cameraZ),
            distanceSquared(other, cameraX, cameraY, cameraZ)));
        long[] nearest = whole.nearest(giving, MOST_BLOCKS);
        inRange.addAll(LongArrayList.wrap(nearest));
        Arrays.sort(nearest);
        if (!Arrays.equals(nearest, blocks)) {
            blocks = nearest;
            blockSet.clear();
            blockSet.addAll(LongArrayList.wrap(nearest));
            gather(now);
            keepNearest(cameraX, cameraY, cameraZ);
        }
    }

    /** Whether every block of a box lies in a section the grid holds and a chunk column loaded. */
    private boolean wholeInRange(BlockBox box, Level level) {
        int shift = SectionSlots.SECTION_SHIFT;
        return first.holds(box.minX() >> shift, box.minY() >> shift, box.minZ() >> shift)
            && first.holds(box.maxX() >> shift, box.maxY() >> shift, box.maxZ() >> shift)
            && level.loaded(box.minX(), box.minZ()) && level.loaded(box.minX(), box.maxZ())
            && level.loaded(box.maxX(), box.minZ()) && level.loaded(box.maxX(), box.maxZ());
    }

    /** Whether a chunk column awaited has arrived with its light since the blocks were last looked at. */
    private boolean arrived(Level level) {
        for (long column : awaitedColumns) {
            if (level.loaded(BlockCells.x(column) << SectionSlots.SECTION_SHIFT,
                BlockCells.z(column) << SectionSlots.SECTION_SHIFT)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Gathers the blocks stood in for into clusters, keeping a cluster of the same blocks as before, or kept out of
     * range, with its light; a cluster worked out whose blocks went is kept out of range.
     */
    private void gather(long now) {
        List<Cluster> before = clusters;
        List<Cluster> gathered = new ArrayList<>();
        for (long[] together : Clusters.of(blocks, MEETING)) {
            Cluster kept = same(before, together);
            if (kept == null) {
                kept = back(together, now);
            }
            gathered.add(kept != null ? kept : replacing(new Cluster(together), before));
        }
        for (Cluster left : before) {
            if (left.lowered != null && !gathered.contains(left)) {
                leave(left, now);
            }
        }
        clusters = gathered;
        if (working != null && !gathered.contains(working)) {
            working = null;
        }
        show();
    }

    /** The cluster of exactly those blocks among some, or null. */
    private static Cluster same(List<Cluster> among, long[] blocks) {
        for (Cluster cluster : among) {
            if (Arrays.equals(cluster.blocks, blocks)) {
                return cluster;
            }
        }
        return null;
    }

    /**
     * The cluster of exactly those blocks kept out of range, taken back with its light, or null; its blocks count from
     * this frame as taken over as far as they were when they went, wherever the second texture holds its sections yet.
     */
    private Cluster back(long[] blocks, long now) {
        Cluster kept = same(away, blocks);
        if (kept != null) {
            away.remove(kept);
            resume(kept, now);
        }
        return kept;
    }

    /** Counts a cluster's blocks taken over from this frame as far as they were when they went, if at all. */
    private void resume(Cluster cluster, long now) {
        if (cluster.takenFor < 0) {
            return;
        }
        for (long block : cluster.blocks) {
            shownSince.put(block, now - cluster.takenFor);
        }
    }

    /** Keeps a cluster whose blocks went out of range, noting how long they had been taken over. */
    private void leave(Cluster cluster, long now) {
        long since = Long.MAX_VALUE;
        for (long block : cluster.blocks) {
            since = Math.min(since, shownSince.getOrDefault(block, Long.MAX_VALUE));
        }
        cluster.takenFor = since == Long.MAX_VALUE ? -1 : now - since;
        cluster.leftAt = now;
        away.add(cluster);
    }

    /** Keeps of the clusters out of range the nearest the camera, up to {@link #MOST_BLOCKS} blocks in all. */
    private void keepNearest(double x, double y, double z) {
        away.sort(Comparator.comparingDouble(cluster -> nearest(cluster.blocks, x, y, z)));
        int kept = 0;
        for (int at = 0; at < away.size(); at++) {
            kept += away.get(at).blocks.length;
            if (kept > MOST_BLOCKS) {
                away.subList(at, away.size()).clear();
            }
        }
    }

    /** The square distance from a place to the nearest of some blocks' middles. */
    private static double nearest(long[] blocks, double x, double y, double z) {
        double nearest = Double.MAX_VALUE;
        for (long block : blocks) {
            nearest = Math.min(nearest, distanceSquared(block, x, y, z));
        }
        return nearest;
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
            working = next(now, level);
            if (working == null) {
                return;
            }
            working.stale = false;
            working.lit = false;
            working.noteUnlit(level);
            workingAwaited = ownLightAwaited(working, level);
            light.start(level, working.blocks);
            workedNanos = 0;
            workedFrames = 0;
        }
        if (!light.work(clock, started + WORK_NANOS)) {
            workedNanos += clock.getAsLong() - started;
            workedFrames++;
            return;
        }
        Long2ByteMap without = light.lowered();
        working.take(bySection(without), light.loweredSections(), without.size());
        working.ownLightAwaited = workingAwaited;
        working.before = List.of();
        working.finishedAt = now;
        working = null;
        workedOut++;
        lastReached = light.reached();
        show();
        lastNanos = workedNanos + clock.getAsLong() - started;
        lastFrames = workedFrames + 1;
    }

    /**
     * The next cluster due: a new one, or one whose light lacked a chunk come since, or its own blocks' light, at once;
     * one changed otherwise once it has rested {@link #REST_NANOS}; or null. One due that awaits its own blocks' light
     * and shows a light already keeps that light and is looked at again once rested, still to be worked out, as working
     * it out without that light would lower nothing for those blocks.
     */
    private Cluster next(long now, Level level) {
        for (Cluster cluster : clusters) {
            boolean unrested = cluster.lowered == null || cluster.lit || cluster.ownLightAwaited;
            if (!cluster.stale || !unrested && now - cluster.finishedAt < REST_NANOS) {
                continue;
            }
            if (cluster.lowered == null || !ownLightAwaited(cluster, level)) {
                return cluster;
            }
            cluster.finishedAt = now;
        }
        return null;
    }

    /**
     * Whether the engine holds less light at any of a cluster's blocks than it is stood in for giving off
     * ({@link #traitsShown}): its light yet to spread, or put out in a change the terrain does not show yet.
     */
    private boolean ownLightAwaited(Cluster cluster, Level level) {
        for (long block : cluster.blocks) {
            int x = BlockCells.x(block);
            int y = BlockCells.y(block);
            int z = BlockCells.z(block);
            if (level.stored(x, y, z) < LightWithout.emission(traitsShown(level, x, y, z))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Shows the clusters' light as it stands, and has the sections it differs in, or did, uploaded to the second
     * texture again.
     */
    private void show() {
        Set<Cluster> showing = new LinkedHashSet<>();
        clusters.forEach(cluster -> cluster.addShown(showing));
        LongOpenHashSet sections = new LongOpenHashSet();
        showing.forEach(cluster -> sections.addAll(cluster.loweredSections));
        LongOpenHashSet changed = new LongOpenHashSet(loweredSections);
        changed.addAll(sections);
        for (long section : changed) {
            int slot = first.slotOf(BlockCells.x(section), BlockCells.y(section), BlockCells.z(section));
            if (slot >= 0) {
                mirroredSection[slot] = NO_SECTION;
            }
        }
        shown = List.copyOf(showing);
        loweredSections = sections;
        cover();
    }

    /**
     * Notes which blocks the light shown is without: those newly so wait for the second texture to hold their
     * sections, and those no longer so are taken over no more.
     */
    private void cover() {
        LongOpenHashSet covered = new LongOpenHashSet();
        clusters.forEach(cluster -> cluster.addCovered(covered));
        shownSince.keySet().retainAll(covered);
        awaiting.clear();
        awaiting.addAll(covered);
        awaiting.removeAll(shownSince.keySet());
    }

    /**
     * Counts from this frame the waiting blocks of each cluster shown whose sections the second texture now holds as
     * the first does, lowered as shown; none before every slot has been written.
     */
    private void noteShown() {
        if (unwritten > 0 || awaiting.isEmpty()) {
            return;
        }
        for (Cluster cluster : shown) {
            if (holdsAll(cluster.loweredSections)) {
                showBlocks(cluster);
            }
        }
    }

    /** Counts a cluster's blocks still waiting shown from this frame. */
    private void showBlocks(Cluster cluster) {
        for (long block : cluster.blocks) {
            if (awaiting.remove(block)) {
                shownSince.put(block, lastFrame);
            }
        }
    }

    /** Whether the second texture holds each of those sections the window holds, lowered as shown now. */
    private boolean holdsAll(LongOpenHashSet sections) {
        for (long key : sections) {
            int slot = first.slotOf(BlockCells.x(key), BlockCells.y(key), BlockCells.z(key));
            if (slot >= 0 && mirroredSection[slot] != key) {
                return false;
            }
        }
        return true;
    }

    /**
     * Puts a slot of the first grid into the second texture, the section the first grid's window has there, lowered
     * where a cluster shown dims it.
     */
    private void mirror(int slot, GameLightGrid.Upload without) {
        first.copySlot(slot, mirrored);
        first.sectionInSlot(slot, slotSection);
        long key = sectionKey(slotSection[0], slotSection[1], slotSection[2]);
        if (loweredSections.contains(key)) {
            shown.forEach(cluster -> lower(cluster.lowered.get(key), mirrored));
        }
        mirroredBytes.clear().put(mirrored).flip();
        without.rectangle(GameLightGrid.textureX(slotSection[0]),
            GameLightGrid.textureY(slotSection[1], slotSection[2]), GameLightGrid.SECTION_TEXELS_WIDE,
            GameLightGrid.SECTION_TEXELS_HIGH, mirroredBytes);
        mirroredSection[slot] = key;
        if (!written[slot]) {
            written[slot] = true;
            unwritten--;
        }
    }

    /** Lowers a section's block light to that of the blocks a cluster's light dims there, if any (dimmed or null). */
    private static void lower(int[] dimmed, byte[] into) {
        if (dimmed == null) {
            return;
        }
        for (int packed : dimmed) {
            int block = packed >>> LEVEL_BITS;
            int dimmer = packed & LEVEL_MASK;
            if (dimmer < GameLightGrid.blockLight(into[block])) {
                into[block] = GameLightGrid.packed(dimmer, GameLightGrid.skyLight(into[block]));
            }
        }
    }

    /** The blocks dimmer without a cluster by section: each one's number within it above its light then. */
    private static Long2ObjectOpenHashMap<int[]> bySection(Long2ByteMap without) {
        Long2ObjectOpenHashMap<IntArrayList> lists = new Long2ObjectOpenHashMap<>();
        for (Long2ByteMap.Entry entry : without.long2ByteEntrySet()) {
            long block = entry.getLongKey();
            int x = BlockCells.x(block);
            int y = BlockCells.y(block);
            int z = BlockCells.z(block);
            long key = sectionKey(x >> SectionSlots.SECTION_SHIFT, y >> SectionSlots.SECTION_SHIFT,
                z >> SectionSlots.SECTION_SHIFT);
            IntArrayList list = lists.get(key);
            if (list == null) {
                list = new IntArrayList();
                lists.put(key, list);
            }
            list.add(SectionSlots.inSection(x, y, z) << LEVEL_BITS | entry.getByteValue());
        }
        Long2ObjectOpenHashMap<int[]> index = new Long2ObjectOpenHashMap<>(lists.size());
        for (Long2ObjectOpenHashMap.Entry<IntArrayList> entry : lists.long2ObjectEntrySet()) {
            index.put(entry.getLongKey(), entry.getValue().toIntArray());
        }
        return index;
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
