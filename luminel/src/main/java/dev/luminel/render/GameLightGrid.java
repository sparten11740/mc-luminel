package dev.luminel.render;

import dev.luminel.lights.RecentCost;
import java.nio.ByteBuffer;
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
 * change is uploaded once read, at most 64 a frame, and a section coming in once read whatever it reads, so crossing
 * into another section uploads only what the frames after read.
 */
public final class GameLightGrid extends SectionSlots {
    /** A section's bytes, one a block. */
    public static final int SECTION_BYTES = SECTION_VOLUME;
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
    /** The changes counted ({@link #changes}) when each slot was last uploaded, or -1 to upload it once read. */
    private final long[] sentAt = new long[SectionWindow.SLOTS];
    /** What reading and uploading cost the last frames: each frame's read starts its entry, its upload adds to it. */
    private final RecentCost cost = new RecentCost();
    /** The window of sections round the camera the slots hold. */
    private final SectionWindow window;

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

    /** A grid following no camera yet, every slot waiting to be read once it does. */
    public GameLightGrid() {
        this(new SectionWindow());
    }

    private GameLightGrid(SectionWindow window) {
        super(window, SectionWindow.SLOTS, SECTION_BYTES, true);
        this.window = window;
    }

    /** A block's byte, packing its block light and sky light, each 0 to 15, as the game does to read its lightmap. */
    public static byte packed(int blockLight, int skyLight) {
        return (byte) (blockLight * LEVELS + skyLight);
    }

    /** A block's block light, 0 to 15, from its byte. */
    static int blockLight(byte packed) {
        return (packed & 0xFF) / LEVELS;
    }

    /** A block's sky light, 0 to 15, from its byte. */
    static int skyLight(byte packed) {
        return (packed & 0xFF) % LEVELS;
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
     * corner: the sections coming in take the slots of those going out, cleared until they are read and uploaded only
     * then.
     */
    public void follow(double x, double y, double z) {
        window.follow(x, y, z, slot -> clear(slot, false));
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
        int slot = slotOf(sectionX, sectionY, sectionZ);
        return slot < 0 || isRead(slot);
    }

    /** Has a section read again, as the game's light in it has changed. */
    public void sectionChanged(int sectionX, int sectionY, int sectionZ) {
        int slot = slotOf(sectionX, sectionY, sectionZ);
        if (slot >= 0) {
            readAgain(slot);
        }
    }

    /** Has a chunk's sections in the window read again, as the chunk arrives with light the grid has not read. */
    public void chunkArrived(int chunkX, int chunkZ) {
        window.forColumn(chunkX, chunkZ, this::readAgain);
    }

    /** Clears a chunk's sections in the window, as the chunk goes; they are read again if it comes back. */
    public void chunkLeft(int chunkX, int chunkZ) {
        window.forColumn(chunkX, chunkZ, slot -> clear(slot, true));
    }

    /**
     * Reads sections from the level, nearest the camera first, while {@code clock} (in nanoseconds) says the budget
     * is not spent, at least one when any waits; once none waits, reads one again, in turn, as a safety net.
     */
    public void update(Sections sections, long budgetNanos, LongSupplier clock) {
        long started = System.nanoTime();
        readSections((sectionX, sectionY, sectionZ) -> readSection(sections, sectionX, sectionY, sectionZ),
            budgetNanos, clock);
        cost.add(System.nanoTime() - started);
    }

    /**
     * Hands over the sections read and changed since they were last uploaded as their rectangles of the texture, at
     * most {@link #UPLOADS_A_FRAME} a frame, the rest waiting for the frames after, what it took added to what the
     * frame's read cost, for the report.
     */
    public void upload(Upload upload) {
        long started = System.nanoTime();
        int sent = 0;
        for (int slot = 0; slot < SectionWindow.SLOTS && sent < UPLOADS_A_FRAME; slot++) {
            if (isRead(slot) && changedSince(slot, sentAt[slot])) {
                sent++;
                sentAt[slot] = changes();
                send(upload, slot);
            }
        }
        cost.addToLast(System.nanoTime() - started);
    }

    /**
     * What the grid costs the CPU, for the renderer's report: the average and worst time a frame spent reading and
     * uploading over the last frames, and how many of the window's sections are read.
     */
    public String report() {
        return String.format(Locale.ROOT, "game light %.3f ms avg, %.3f ms worst a frame, %d of %d sections read",
            cost.averageMillis(), cost.mostMillis(), sectionsRead(), SectionWindow.SLOTS);
    }

    /**
     * Has every slot uploaded again, as into a texture made anew: those read at once, the rest as they are read,
     * nearest the camera first.
     */
    public void uploadAllAgain() {
        Arrays.fill(sentAt, -1L);
    }

    /** How many of the window's sections hold their light as read, of {@link SectionWindow#SLOTS}. */
    public int sectionsRead() {
        return SectionWindow.SLOTS - waiting();
    }

    /** A block's byte as the grid holds it now, by its block coordinates: 0 in sections not held or not read yet. */
    public int packedAt(int x, int y, int z) {
        int slot = slotOf(x >> SECTION_SHIFT, y >> SECTION_SHIFT, z >> SECTION_SHIFT);
        return slot < 0 ? 0 : bytes.get(slot * SECTION_BYTES + inSection(x, y, z)) & 0xFF;
    }

    /**
     * Copies a section's bytes into {@code into} where the grid holds the section as read, so a grid laid out alike
     * reads it from here rather than from the level; false, and nothing copied, where it does not.
     */
    public boolean copySection(int sectionX, int sectionY, int sectionZ, byte[] into) {
        int slot = slotOf(sectionX, sectionY, sectionZ);
        if (slot < 0 || !isRead(slot)) {
            return false;
        }
        bytes.get(slot * SECTION_BYTES, into, 0, SECTION_BYTES);
        return true;
    }

    /** Reads a section from the level into its slot. */
    private void readSection(Sections sections, int sectionX, int sectionY, int sectionZ) {
        Arrays.fill(reading, (byte) 0);
        sections.read(sectionX, sectionY, sectionZ, reading);
        store(slotOf(sectionX, sectionY, sectionZ));
    }

    /** Hands over a slot's bytes as its section's rectangle of the texture. */
    private void send(Upload upload, int slot) {
        int sectionX = slot % SectionWindow.SECTIONS;
        int sectionZ = slot / SectionWindow.SECTIONS % SectionWindow.SECTIONS;
        int sectionY = slot / (SectionWindow.SECTIONS * SectionWindow.SECTIONS);
        upload.rectangle(textureX(sectionX), textureY(sectionY, sectionZ), SECTION_TEXELS_WIDE, SECTION_TEXELS_HIGH,
            bytes.slice(slot * SECTION_BYTES, SECTION_BYTES));
    }
}
