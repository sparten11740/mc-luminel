package dev.luminel.render;

import dev.luminel.lights.BlockCells;
import dev.luminel.lights.RecentCost;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Locale;
import java.util.function.IntConsumer;
import java.util.function.LongSupplier;

/**
 * The game's own light round the camera, a byte a block, in the window of sections round the camera
 * ({@link SectionWindow}), from which our renderer's shader finds the game's light on each lit surface, and so the
 * surface's own color. A block's byte is its block light times 16 plus its sky light, as the game packs them to read
 * its lightmap, and 0 for a block giving neither, which the shader leaves out as smooth lighting leaves out a dark
 * neighbor.
 *
 * <p>Each section's 4096 bytes, in the game's order ({@code (y * 16 + z) * 16 + x}), go to the GPU as a rectangle of 64
 * by 16 RGBA8 texels ({@link #textureX}, {@link #textureY}), a row a layer along y, as the trees' GPU APIs make no 3D
 * textures. The renderer blanks recycled slots before uploading sections, so a section coming into the window
 * gives zero light until its bytes reach the texture. A section whose light the game
 * changes is read again once the game's terrain shows the change ({@link #lightChanged}, {@link TerrainShown}).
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
    /**
     * How far from the camera, in blocks, the shader's surfaces start to take the light a light hangs in in place of
     * the grid's ({@code LUMINEL_GAME_LIGHT_FADE_FROM} in {@code game_light_grid.glsl}).
     */
    public static final float FADES_FROM = 40F;
    /** The game's light levels a block, 0 to 15, which the block light is multiplied by in a block's byte. */
    private static final int LEVELS = 16;
    /** The most sections uploaded a frame, 256 KB, so a new grid goes over eight frames rather than holding one up. */
    static final int UPLOADS_A_FRAME = 64;
    /** The bits of a byte's sky light in eight bytes at once, the low four of each. */
    private static final long SKY_NIBBLES = 0x0F0F0F0F0F0F0F0FL;
    /** The changes counted ({@link #changes}) when each slot was last uploaded, or -1 to upload it once read. */
    private final long[] sentAt = new long[SectionWindow.SLOTS];
    /**
     * Whether the texture holds sky light in each slot's section as last uploaded: so until a slot is uploaded, as a
     * texture made anew may hold anything; and how many slots it holds sky light in.
     */
    private final boolean[] skyShown = new boolean[SectionWindow.SLOTS];
    private int skySlots;
    /** What reading and uploading cost the last frames: each frame's read starts its entry, its upload adds to it. */
    private final RecentCost cost = new RecentCost();
    /** The window of sections round the camera the slots hold. */
    private final SectionWindow window;
    /** When the terrain shows each change, and the sections whose light changed waiting for it to. */
    private final TerrainShown terrain;
    private final TerrainShown.Changes lightChanges;
    private final int[] slotSection = new int[3];
    /** Slots whose old contents belong to another section, even if the new one has already been read. */
    private final BitSet recycled = new BitSet(SectionWindow.SLOTS);
    private static final ByteBuffer DARK = ByteBuffer.allocateDirect(TEXTURE_WIDTH * TEXTURE_HEIGHT * TEXEL_BYTES);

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

    /**
     * A grid following no camera yet, every slot waiting to be read once it does, taking a change of light a frame
     * after it, as no terrain it follows is seen built.
     */
    public GameLightGrid() {
        this(new TerrainShown());
    }

    /** A grid following no camera yet, taking a change of light as {@code terrain} shows it. */
    public GameLightGrid(TerrainShown terrain) {
        this(new SectionWindow(), terrain);
    }

    private GameLightGrid(SectionWindow window, TerrainShown terrain) {
        super(window, SectionWindow.SLOTS, SECTION_BYTES, true);
        this.window = window;
        this.terrain = terrain;
        lightChanges = terrain.changes();
        skyUnknown();
    }

    /** When the terrain shows each change, which the stand-ins following this grid take theirs by too. */
    TerrainShown terrain() {
        return terrain;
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

    /** Moves the window with the camera, at that place in world blocks, clearing each slot coming in until read. */
    public void follow(double x, double y, double z) {
        window.follow(x, y, z, this::entered);
    }

    private void entered(int slot) {
        clear(slot, false);
        recycled.set(slot);
    }

    /** Blanks a newly bound texture, or just the slots reused by a moving window, including any mirror. */
    void blankRecycled(Upload texture, Upload mirror) {
        if (recycled.isEmpty()) {
            return;
        }
        if (recycled.cardinality() == SectionWindow.SLOTS) {
            blank(texture);
            if (mirror != null) {
                blank(mirror);
            }
            Arrays.fill(skyShown, false);
            skySlots = 0;
        } else {
            for (int slot = recycled.nextSetBit(0); slot >= 0; slot = recycled.nextSetBit(slot + 1)) {
                blankSlot(slot, texture, mirror);
            }
        }
        recycled.clear();
    }

    static void blank(Upload texture) {
        texture.rectangle(0, 0, TEXTURE_WIDTH, TEXTURE_HEIGHT, DARK.duplicate());
    }

    private void blankSlot(int slot, Upload texture, Upload mirror) {
        window.sectionInSlot(slot, slotSection);
        int x = textureX(slotSection[0]);
        int y = textureY(slotSection[1], slotSection[2]);
        texture.rectangle(x, y, SECTION_TEXELS_WIDE, SECTION_TEXELS_HIGH, DARK.slice(0, SECTION_BYTES));
        if (mirror != null) {
            mirror.rectangle(x, y, SECTION_TEXELS_WIDE, SECTION_TEXELS_HIGH, DARK.slice(0, SECTION_BYTES));
        }
        noteSky(slot, false);
    }

    /** Whether the window holds that section, by its section coordinates. */
    public boolean holds(int sectionX, int sectionY, int sectionZ) {
        return window.holds(sectionX, sectionY, sectionZ);
    }

    /** The section the window holds in a slot, its section coordinates into {@code into}. */
    void sectionInSlot(int slot, int[] into) {
        window.sectionInSlot(slot, into);
    }

    /** Has a section read again, as the game's light in it has changed. */
    public void sectionChanged(int sectionX, int sectionY, int sectionZ) {
        int slot = slotOf(sectionX, sectionY, sectionZ);
        if (slot >= 0) {
            readAgain(slot);
        }
    }

    /**
     * Has a section read again once the terrain shows its change, as the game's light in it has changed: the game
     * builds that section again from that light and draws it from the frame its build is swapped in.
     */
    public void lightChanged(int sectionX, int sectionY, int sectionZ) {
        if (slotOf(sectionX, sectionY, sectionZ) >= 0) {
            lightChanges.note(sectionX, sectionY, sectionZ);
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
     * Reads sections from the level, nearest the camera first, within {@code budgetNanos} by {@code clock}, those whose
     * change of light the terrain now shows among them.
     */
    public void update(Sections sections, long budgetNanos, LongSupplier clock) {
        long started = System.nanoTime();
        lightChanges.takeShown(section -> sectionChanged(BlockCells.x(section), BlockCells.y(section),
            BlockCells.z(section)));
        readSections((sectionX, sectionY, sectionZ) -> readSection(sections, sectionX, sectionY, sectionZ),
            budgetNanos, clock);
        cost.add(System.nanoTime() - started);
    }

    /** How many sections have a change of light waiting for the terrain to show it, for the play tests' watch. */
    public int changesWaiting() {
        return lightChanges.sections();
    }

    @Override
    boolean readSoon(int slot) {
        if (!lightChanges.any()) {
            return false;
        }
        window.sectionInSlot(slot, slotSection);
        return lightChanges.waits(slotSection[0], slotSection[1], slotSection[2]);
    }

    /**
     * Hands over the sections read and changed since last uploaded as their rectangles of the texture, at most
     * {@link #UPLOADS_A_FRAME} a frame.
     */
    public void upload(Upload upload) {
        upload(upload, slot -> { });
    }

    /** {@link #upload}, telling {@code sent} each slot as it is handed over. */
    public void upload(Upload upload, IntConsumer sent) {
        long started = System.nanoTime();
        int count = 0;
        for (int slot = 0; slot < SectionWindow.SLOTS && count < UPLOADS_A_FRAME; slot++) {
            if (isRead(slot) && changedSince(slot, sentAt[slot])) {
                count++;
                sentAt[slot] = changes();
                send(upload, slot);
                sent.accept(slot);
            }
        }
        cost.addToLast(System.nanoTime() - started);
    }

    /** What reading the grid's sections cost the processor a frame of late, in milliseconds. */
    public double frameMillis() {
        return cost.averageMillis();
    }

    /** What reading and uploading cost the CPU a frame, and the sections read, for the renderer's report. */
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
        recycled.set(0, SectionWindow.SLOTS);
        skyUnknown();
    }

    /**
     * Whether the texture holds sky light anywhere in the window, as last uploaded, every section's as it stands: where
     * it holds none, no surface's light has a sky's part to yield to the lights.
     */
    public boolean showsSky() {
        return skySlots > 0;
    }

    /** How many of the window's sections the texture holds sky light in, as last uploaded ({@link #showsSky}). */
    public int sectionsShowingSky() {
        return skySlots;
    }

    /** Counts every slot's section as holding sky light until it is uploaded. */
    private void skyUnknown() {
        Arrays.fill(skyShown, true);
        skySlots = SectionWindow.SLOTS;
    }

    /** How many of the window's sections hold their light as read, of {@link SectionWindow#SLOTS}. */
    public int sectionsRead() {
        return SectionWindow.SLOTS - waiting();
    }

    /** How many of the window's sections the texture holds as read ({@link #shows}). */
    public int sectionsShown() {
        int shown = 0;
        for (int slot = 0; slot < SectionWindow.SLOTS; slot++) {
            shown += shows(slot) ? 1 : 0;
        }
        return shown;
    }

    /** Whether the texture holds a slot's section as read: read, and uploaded since its bytes last changed. */
    boolean shows(int slot) {
        return isRead(slot) && !changedSince(slot, sentAt[slot]);
    }

    /** A block's byte as the grid holds it now, by its block coordinates: 0 in sections not held or not read yet. */
    public int packedAt(int x, int y, int z) {
        int slot = slotOf(x >> SECTION_SHIFT, y >> SECTION_SHIFT, z >> SECTION_SHIFT);
        return slot < 0 ? 0 : bytes.get(slot * SECTION_BYTES + inSection(x, y, z)) & 0xFF;
    }

    /** Copies a slot's bytes as the grid holds them into {@code into}, for a texture laid out alike. */
    void copySlot(int slot, byte[] into) {
        bytes.get(slot * SECTION_BYTES, into, 0, SECTION_BYTES);
    }

    /** Reads a section from the level into its slot. */
    private void readSection(Sections sections, int sectionX, int sectionY, int sectionZ) {
        Arrays.fill(reading, (byte) 0);
        sections.read(sectionX, sectionY, sectionZ, reading);
        store(slotOf(sectionX, sectionY, sectionZ));
    }

    /** Hands over a slot's bytes as its section's rectangle of the texture, noting whether they hold sky light. */
    private void send(Upload upload, int slot) {
        int sectionX = slot % SectionWindow.SECTIONS;
        int sectionZ = slot / SectionWindow.SECTIONS % SectionWindow.SECTIONS;
        int sectionY = slot / (SectionWindow.SECTIONS * SectionWindow.SECTIONS);
        upload.rectangle(textureX(sectionX), textureY(sectionY, sectionZ), SECTION_TEXELS_WIDE, SECTION_TEXELS_HIGH,
            bytes.slice(slot * SECTION_BYTES, SECTION_BYTES));
        noteSky(slot, holdsSky(slot));
    }

    private void noteSky(int slot, boolean sky) {
        if (skyShown[slot] != sky) {
            skyShown[slot] = sky;
            skySlots += sky ? 1 : -1;
        }
    }

    /** Whether any block of a slot's section holds sky light. */
    private boolean holdsSky(int slot) {
        int base = slot * SECTION_BYTES;
        for (int at = 0; at < SECTION_BYTES; at += Long.BYTES) {
            if ((bytes.getLong(base + at) & SKY_NIBBLES) != 0) {
                return true;
            }
        }
        return false;
    }
}
