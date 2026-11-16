package dev.luminel.render;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Locale;
import java.util.function.LongSupplier;

/**
 * The game's own light round the camera, a byte a block, from which our renderer's shader finds the colour of the
 * game's light on each lit pixel's surface, and so the surface's own colour under it: the window of 8 by 8 by 8
 * sections round the camera ({@link SectionWindow}), 128 blocks a side, as the occlusion grid's. A block's byte is its
 * block light times 16 plus its sky light, as the game packs the two to read its lightmap, and 0 for a block giving
 * neither, which the shader leaves out as the game's smooth lighting leaves out a dark neighbour, so a solid block
 * beside a lit floor does not darken it. Each section's 4096 bytes, in the order the game numbers a section's blocks
 * ({@code (y * 16 + z) * 16 + x}), fill a slot of one buffer of 2 MB and go to the GPU as a rectangle of 64 by 16
 * texels of four bytes each ({@link #textureX}, {@link #textureY}): a row a layer along y, each row its 16 rows along
 * z of 16 blocks along x. So the texture holds the window as the buffer does, without the 3D textures the trees' GPU
 * APIs do not make.
 *
 * <p>The slots are reused round the window like a torus, the sections coming in as the camera moves cleared until they
 * are read, nearest the camera first within a time budget each frame; a section not read yet holds no light, which the
 * shader takes as dark. A section whose light the game changes, or whose chunk arrives, is read again, one whose chunk
 * goes is cleared, and the window reads one section again each frame, in turn, as a safety net. Each slot whose bytes
 * change waits to be uploaded, at most 64 a frame, and a section coming in is uploaded once read, whatever it reads,
 * so crossing into another section uploads only what the frames after read.
 */
public final class GameLightGrid {
    /** A section's edge, in blocks. */
    public static final int SECTION_BLOCKS = 16;
    /** A section's bytes, one a block. */
    public static final int SECTION_BYTES = SECTION_BLOCKS * SECTION_BLOCKS * SECTION_BLOCKS;
    /** A texel of the texture, in bytes: four blocks along x. */
    public static final int TEXEL_BYTES = 4;
    /** A section's rectangle in the texture, in texels: a row of its 16 rows along z for each of its 16 layers. */
    public static final int SECTION_TEXELS_WIDE = SECTION_BLOCKS * SECTION_BLOCKS / TEXEL_BYTES;
    public static final int SECTION_TEXELS_HIGH = SECTION_BLOCKS;
    /** The texture's size in texels: the window's sections side by side along x, and by z, then y, down. */
    public static final int TEXTURE_WIDTH = SectionWindow.SECTIONS * SECTION_TEXELS_WIDE;
    public static final int TEXTURE_HEIGHT = SectionWindow.SECTIONS * SectionWindow.SECTIONS * SECTION_TEXELS_HIGH;
    /** The window's edge in blocks, which the shader finds a block's place in the texture by. */
    public static final int WINDOW_BLOCKS = SectionWindow.SECTIONS * SECTION_BLOCKS;
    /** The game's light levels a block, 0 to 15, which the block light is multiplied by in a block's byte. */
    private static final int LEVELS = 16;
    /**
     * The most sections uploaded in one frame: 64, 256 KB, so a grid made anew, all of whose slots wait to be uploaded
     * cleared, is sent over eight frames rather than holding one frame up by milliseconds.
     */
    private static final int UPLOADS_A_FRAME = 64;
    /** How many frames the report averages what reading and uploading cost over. */
    private static final int TIMED_FRAMES = 240;
    private static final double NANOS_PER_MILLI = 1_000_000.0;

    /** The slots' bytes, a section to a slot, direct so that an upload reads them where they lie. */
    private final ByteBuffer bytes = ByteBuffer.allocateDirect(SectionWindow.SLOTS * SECTION_BYTES)
        .order(ByteOrder.LITTLE_ENDIAN);
    /** Whether each slot holds its section as read, or waits to be read. */
    private final boolean[] read = new boolean[SectionWindow.SLOTS];
    /** Whether each slot has changed since it was last uploaded. */
    private final boolean[] unsent = new boolean[SectionWindow.SLOTS];
    /**
     * Whether each slot holds on the GPU what another section left there, since its own came into the window: it is
     * uploaded once read, whatever it reads, but not cleared there meanwhile, as a section coming in lies at least 48
     * blocks from the camera, beyond where the shader reads the grid.
     */
    private final boolean[] stale = new boolean[SectionWindow.SLOTS];
    /** A section's bytes as the level's reader gives them, before they go into its slot. */
    private final byte[] reading = new byte[SECTION_BYTES];
    /** How many slots wait to be read. */
    private int waiting = SectionWindow.SLOTS;
    /**
     * What reading and uploading cost each of the last frames, in nanoseconds, round a ring, for the report: each
     * frame's read starts its entry, and its upload, if it draws, adds to it.
     */
    private final long[] frameNanos = new long[TIMED_FRAMES];
    private long frames;
    /** The window of sections round the camera the slots hold. */
    private final SectionWindow window = new SectionWindow(new SectionWindow.Slots() {
        @Override
        public boolean isRead(int slot) {
            return read[slot];
        }

        @Override
        public int waiting() {
            return waiting;
        }

        @Override
        public void entered(int slot) {
            clear(slot);
            stale[slot] = true;
            markRead(slot, false);
        }
    });

    /**
     * Reads a section's light for the grid, each block's byte ({@link #packed}) in the game's order of a section's
     * blocks. {@code into} comes cleared, and a section whose chunk is not loaded leaves it so.
     */
    public interface Sections {
        void read(int sectionX, int sectionY, int sectionZ, byte[] into);
    }

    /** Takes a section's rectangle of the texture to upload: its place, size and texels, its rows one after another. */
    public interface Upload {
        void rectangle(int x, int y, int width, int height, ByteBuffer texels);
    }

    /** A block's byte, packing its block light and sky light, each 0 to 15, as the game does to read its lightmap. */
    public static byte packed(int blockLight, int skyLight) {
        return (byte) (blockLight * LEVELS + skyLight);
    }

    /** Where a section's rectangle lies in the texture, across, by its section coordinates. */
    public static int textureX(int sectionX) {
        return (sectionX & (SectionWindow.SECTIONS - 1)) * SECTION_TEXELS_WIDE;
    }

    /** Where a section's rectangle lies in the texture, down, by its section coordinates. */
    public static int textureY(int sectionY, int sectionZ) {
        return ((sectionZ & (SectionWindow.SECTIONS - 1)) * SectionWindow.SECTIONS
            + (sectionY & (SectionWindow.SECTIONS - 1))) * SECTION_TEXELS_HIGH;
    }

    /**
     * Moves the window to keep the camera at that place, in world blocks, in its section four from the window's least
     * corner: the sections coming in take the slots of those going out, cleared until they are read.
     */
    public void follow(double x, double y, double z) {
        window.follow(x, y, z);
    }

    /** Whether the window holds that section, by its section coordinates. */
    public boolean holds(int sectionX, int sectionY, int sectionZ) {
        return window.holds(sectionX, sectionY, sectionZ);
    }

    /**
     * Whether a section holds its light as last read, or lies outside the window, where there is nothing to read; not
     * while it waits to be read again.
     */
    public boolean upToDate(int sectionX, int sectionY, int sectionZ) {
        return !holds(sectionX, sectionY, sectionZ) || read[SectionWindow.slot(sectionX, sectionY, sectionZ)];
    }

    /** Has a section read again, as the game's light in it has changed. */
    public void sectionChanged(int sectionX, int sectionY, int sectionZ) {
        if (holds(sectionX, sectionY, sectionZ)) {
            markRead(SectionWindow.slot(sectionX, sectionY, sectionZ), false);
        }
    }

    /** Has a chunk's sections in the window read again, as the chunk arrives with light the grid has not read. */
    public void chunkArrived(int chunkX, int chunkZ) {
        window.forColumn(chunkX, chunkZ, slot -> markRead(slot, false));
    }

    /** Clears a chunk's sections in the window, as the chunk goes; they are read again if it comes back. */
    public void chunkLeft(int chunkX, int chunkZ) {
        window.forColumn(chunkX, chunkZ, this::clearRead);
    }

    /**
     * Reads sections from the level, nearest the camera first, while {@code clock} (in nanoseconds) says the budget
     * is not spent, at least one when any waits; once none waits, reads one again, in turn, as a safety net.
     */
    public void update(Sections sections, long budgetNanos, LongSupplier clock) {
        long started = System.nanoTime();
        window.update((sectionX, sectionY, sectionZ) -> readSection(sections, sectionX, sectionY, sectionZ),
            budgetNanos, clock);
        frameNanos[(int) (frames++ % TIMED_FRAMES)] = System.nanoTime() - started;
    }

    /**
     * Hands over the sections changed since the last upload as their rectangles of the texture, at most
     * {@link #UPLOADS_A_FRAME} a frame, each then counted sent, what it took added to what the frame's read cost, for
     * the report.
     */
    public void upload(Upload upload) {
        long started = System.nanoTime();
        sendChanged(upload);
        frameNanos[(int) ((frames + TIMED_FRAMES - 1) % TIMED_FRAMES)] += System.nanoTime() - started;
    }

    /**
     * What the grid costs the CPU, for the renderer's report: the average and worst time a frame spent reading and
     * uploading over the last {@link #TIMED_FRAMES} frames, and how many of the window's sections are read.
     */
    public String report() {
        long sum = 0;
        long worst = 0;
        int timed = (int) Math.min(frames, TIMED_FRAMES);
        for (int at = 0; at < timed; at++) {
            sum += frameNanos[at];
            worst = Math.max(worst, frameNanos[at]);
        }
        double average = timed == 0 ? 0 : sum / (double) timed / NANOS_PER_MILLI;
        return String.format(Locale.ROOT, "game light %.3f ms avg, %.3f ms worst a frame, %d of %d sections read",
            average, worst / NANOS_PER_MILLI, sectionsRead(), SectionWindow.SLOTS);
    }

    /**
     * Hands over the sections changed since the last upload as their rectangles of the texture, at most
     * {@link #UPLOADS_A_FRAME}, the rest waiting for the frames after.
     */
    private void sendChanged(Upload upload) {
        int sent = 0;
        for (int slot = 0; slot < SectionWindow.SLOTS && sent < UPLOADS_A_FRAME; slot++) {
            if (unsent[slot]) {
                sent++;
                unsent[slot] = false;
                int sectionX = slot % SectionWindow.SECTIONS;
                int sectionZ = slot / SectionWindow.SECTIONS % SectionWindow.SECTIONS;
                int sectionY = slot / (SectionWindow.SECTIONS * SectionWindow.SECTIONS);
                upload.rectangle(textureX(sectionX), textureY(sectionY, sectionZ), SECTION_TEXELS_WIDE,
                    SECTION_TEXELS_HIGH, bytes.duplicate().position(slot * SECTION_BYTES)
                        .limit((slot + 1) * SECTION_BYTES).slice());
            }
        }
    }

    /**
     * Has every slot uploaded again, as into a texture made anew: those read at once, the rest as they are read,
     * nearest the camera first.
     */
    public void uploadAllAgain() {
        for (int slot = 0; slot < SectionWindow.SLOTS; slot++) {
            unsent[slot] |= read[slot];
            stale[slot] |= !read[slot];
        }
    }

    /** How many of the window's sections hold their light as read, of {@link SectionWindow#SLOTS}. */
    public int sectionsRead() {
        return SectionWindow.SLOTS - waiting;
    }

    /** A block's byte as the grid holds it now, by its block coordinates: 0 in sections not held or not read yet. */
    public int packedAt(int x, int y, int z) {
        int sectionX = x >> SectionSlots.SECTION_SHIFT;
        int sectionY = y >> SectionSlots.SECTION_SHIFT;
        int sectionZ = z >> SectionSlots.SECTION_SHIFT;
        if (!holds(sectionX, sectionY, sectionZ)) {
            return 0;
        }
        int block = ((y & (SECTION_BLOCKS - 1)) * SECTION_BLOCKS + (z & (SECTION_BLOCKS - 1))) * SECTION_BLOCKS
            + (x & (SECTION_BLOCKS - 1));
        return bytes.get(SectionWindow.slot(sectionX, sectionY, sectionZ) * SECTION_BYTES + block) & 0xFF;
    }

    /** Reads a section from the level into its slot, to be uploaded if its bytes changed or it is stale. */
    private void readSection(Sections sections, int sectionX, int sectionY, int sectionZ) {
        int slot = SectionWindow.slot(sectionX, sectionY, sectionZ);
        Arrays.fill(reading, (byte) 0);
        sections.read(sectionX, sectionY, sectionZ, reading);
        if (stale[slot] || !bytes.slice(slot * SECTION_BYTES, SECTION_BYTES).equals(ByteBuffer.wrap(reading))) {
            bytes.put(slot * SECTION_BYTES, reading, 0, SECTION_BYTES);
            unsent[slot] = true;
            stale[slot] = false;
        }
        markRead(slot, true);
    }

    /**
     * Clears a slot, counted read, its chunk gone, so there is nothing to read until it comes back; it waits to be
     * uploaded cleared.
     */
    private void clearRead(int slot) {
        clear(slot);
        unsent[slot] = true;
        stale[slot] = false;
        markRead(slot, true);
    }

    /** Clears a slot's bytes. */
    private void clear(int slot) {
        int base = slot * SECTION_BYTES;
        for (int at = 0; at < SECTION_BYTES; at += Long.BYTES) {
            bytes.putLong(base + at, 0L);
        }
    }

    private void markRead(int slot, boolean isRead) {
        if (read[slot] != isRead) {
            read[slot] = isRead;
            waiting += isRead ? -1 : 1;
        }
    }
}
