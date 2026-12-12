package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The grid of the game's light round the camera: a block's byte, each section's place and byte order in the texture,
 * sections read nearest first within the budget and uploaded only as their bytes change (all again for a new texture),
 * read again as their light changes (as the terrain shows it, a frame later while no swap is seen) or chunk arrives,
 * cleared as they leave, and each told as it is sent, for a texture laid out alike; and whether the texture holds sky
 * light anywhere, as uploaded.
 */
class GameLightGridTest {
    /** A budget no frame spends, for reading the whole window at once. */
    private static final long UNSPENT = Long.MAX_VALUE / 2;
    /** How long the tests' level takes to read a section, in nanoseconds. */
    private static final long READ_NANOS = 10_000;
    /** The block light and sky light the tests' level gives every block. */
    private static final int BLOCK_LIGHT = 3;
    private static final int SKY_LIGHT = 12;

    /** The tests' clock, in nanoseconds, which only reading a section moves. */
    private long now;
    /** The sky light the tests' level gives, which a test may change. */
    private int skyLight = SKY_LIGHT;
    /** The rectangles uploaded, each as {x, y, width, height}, with their texels, and the texels of the last. */
    private final List<List<Integer>> uploaded = new ArrayList<>();
    private final Map<List<Integer>, ByteBuffer> texels = new HashMap<>();
    private ByteBuffer lastTexels;

    @Test
    void freshAndRecycledSlotsStartDarkAndStillCountAsChanged() {
        GameLightGrid grid = new GameLightGrid();
        grid.follow(0, 0, 0);
        assertEquals(SectionWindow.SLOTS, grid.changes());
        assertEquals(0, grid.packedAt(0, 0, 0));
        grid.update(this::readLevel, UNSPENT, () -> now);
        assertTrue(grid.packedAt(0, 0, 0) > 0);
        long mark = grid.changes();
        int width = GameLightGrid.WINDOW_BLOCKS;
        grid.follow(width, 0, 0);
        assertEquals(mark + SectionWindow.SLOTS, grid.changes());
        assertEquals(0, grid.packedAt(width, 0, 0));
        assertEquals(0, grid.packedAt(width + 15, 15, 15));
        assertEquals(0, grid.sectionsRead());
    }

    @Test
    void clearingAFullRowConsumesEvenTheSignBit() {
        assertEquals(0, GridBlanks.withoutFirstRun(-1));
        assertEquals(0, GridBlanks.withoutFirstRun(Integer.MIN_VALUE));
        assertEquals(0b11000000, GridBlanks.withoutFirstRun(0b11011100));
        assertTrue(SectionWindow.SECTIONS <= Integer.SIZE);
    }

    @Test
    void clearingADiagonalMoveKeepsEveryOverlappingSection() {
        GameLightGrid grid = new GameLightGrid();
        grid.follow(0, 0, 0);
        grid.blankRecycled(this::keep, null);
        uploaded.clear();
        grid.follow(48, -32, 80);
        grid.blankRecycled(this::keep, null);
        int[] section = new int[3];
        SectionWindow window = new SectionWindow();
        window.follow(0, 0, 0, slot -> { });
        for (int slot = 0; slot < SectionWindow.SLOTS; slot++) {
            window.sectionInSlot(slot, section);
            int x = GameLightGrid.textureX(section[0]);
            int y = GameLightGrid.textureY(section[1], section[2]);
            boolean blank = uploaded.stream().anyMatch(rect -> x >= rect.get(0) && x < rect.get(0) + rect.get(2)
                && y >= rect.get(1) && y < rect.get(1) + rect.get(3));
            assertEquals(!grid.holds(section[0], section[1], section[2]), blank);
        }
    }

    @Test
    void recycledTextureSlotsAreDarkInBothTexturesEvenBeforeTheNextRead() {
        GameLightGrid grid = new GameLightGrid();
        grid.follow(0, 0, 0);
        grid.uploadAllAgain();
        grid.blankRecycled(this::keep, null);
        assertEquals(List.of(List.of(0, 0, GameLightGrid.TEXTURE_WIDTH, GameLightGrid.TEXTURE_HEIGHT)), uploaded);
        grid.update(this::readLevel, UNSPENT, () -> now);
        uploadAll(grid);
        uploaded.clear();
        grid.follow(16, 0, 0);
        grid.blankRecycled(this::keep, this::keep);
        List<Integer> strip = List.of(GameLightGrid.textureX(4), 0, GameLightGrid.SECTION_TEXELS_WIDE,
            GameLightGrid.TEXTURE_HEIGHT);
        assertEquals(List.of(strip, strip), uploaded);
        assertEquals(ByteBuffer.allocate(64 * GameLightGrid.SECTION_BYTES), lastTexels);
        uploaded.clear();
        grid.follow(16 + GameLightGrid.WINDOW_BLOCKS, 0, 0);
        grid.blankRecycled(this::keep, this::keep);
        assertEquals(2, uploaded.size());
        assertFalse(grid.showsSky());
        assertEquals(0, grid.sectionsShown());
    }

    @Test
    void aBlocksBytePacksItsBlockLightAboveItsSkyLight() {
        assertEquals(0, GameLightGrid.packed(0, 0), "a block giving no light, which the shader leaves out");
        assertEquals(15, GameLightGrid.packed(0, 15));
        assertEquals(3 * 16 + 12, GameLightGrid.packed(3, 12));
        assertEquals(255, GameLightGrid.packed(15, 15) & 0xFF);
    }

    @Test
    void eachSectionIsARectangleOfTheTextureByItsPlaceInTheWindow() {
        assertEquals(512, GameLightGrid.TEXTURE_WIDTH);
        assertEquals(1024, GameLightGrid.TEXTURE_HEIGHT);
        assertEquals(64 * 16 * GameLightGrid.TEXEL_BYTES, GameLightGrid.SECTION_BYTES, "a section's bytes fill it");
        assertEquals(0, GameLightGrid.textureX(0));
        assertEquals(64 * 7, GameLightGrid.textureX(-1));
        assertEquals(16, GameLightGrid.textureY(1, 0), "y steps down a section at a time");
        assertEquals(16 * 8, GameLightGrid.textureY(0, 1), "z steps down eight sections");
        assertEquals(1024 - 16, GameLightGrid.textureY(-1, -1));
    }

    @Test
    void sectionsAreReadNearestFirstAndUploadedOnceWithTheirBytesInTheGamesOrder() {
        GameLightGrid grid = new GameLightGrid();
        grid.follow(40.5, -20.5, 70.5);
        grid.update(this::readLevel, READ_NANOS * 5 / 2, () -> now);
        assertEquals(3, grid.sectionsRead(), "reads go on until the budget is spent");
        grid.update(this::readLevel, UNSPENT, () -> now);
        assertEquals(SectionWindow.SLOTS, grid.sectionsRead());
        assertEquals(GameLightGrid.packed(BLOCK_LIGHT, SKY_LIGHT) & 0xFF, grid.packedAt(40, -21, 70));
        grid.upload(this::keep);
        assertEquals(64, uploaded.size(), "at most 64 sections a frame");
        uploadAll(grid);
        assertEquals(SectionWindow.SLOTS, uploaded.size(), "every section, cleared as the window came and then read");
        assertEquals(GameLightGrid.SECTION_BYTES, lastTexels.remaining());
        uploaded.clear();
        grid.update(this::readLevel, UNSPENT, () -> now);
        uploadAll(grid);
        assertTrue(uploaded.isEmpty(), "a section read again as it was is not uploaded again");
    }

    @Test
    void aBlocksByteLiesWhereTheShaderLooksForIt() {
        GameLightGrid grid = new GameLightGrid();
        grid.follow(0.5, 0.5, 0.5);
        grid.update(this::readOneBlockLit, UNSPENT, () -> now);
        uploadAll(grid);
        ByteBuffer section = texels.get(List.of(GameLightGrid.textureX(1), GameLightGrid.textureY(0, 2), 64, 16));
        int byteInRow = 5 * 16 + 9;
        assertEquals(15, section.get(3 * 64 * GameLightGrid.TEXEL_BYTES + byteInRow),
            "block x 9, y 3, z 5 of its section: row 3, texel 5 * 4 + 2, its second byte");
        assertEquals(0, section.get(3 * 64 * GameLightGrid.TEXEL_BYTES + byteInRow - 1));
    }

    @Test
    void lightChangingAndChunksArrivingAreReadAgainAndChunksLeavingCleared() {
        GameLightGrid grid = new GameLightGrid();
        grid.follow(0.5, 0.5, 0.5);
        grid.update(this::readLevel, UNSPENT, () -> now);
        skyLight = 7;
        grid.sectionChanged(0, 0, 0);
        grid.sectionChanged(9, 0, 0);
        assertEquals(SectionWindow.SLOTS - 1, grid.sectionsRead(), "a section outside the window is no concern");
        grid.update(this::readLevel, UNSPENT, () -> now);
        assertEquals(GameLightGrid.packed(BLOCK_LIGHT, 7) & 0xFF, grid.packedAt(0, 0, 0));
        assertEquals(GameLightGrid.packed(BLOCK_LIGHT, SKY_LIGHT) & 0xFF, grid.packedAt(16, 0, 0), "not read again");
        grid.chunkLeft(-1, 2);
        assertEquals(0, grid.packedAt(-16, 0, 32), "a chunk gone gives no light");
        assertEquals(SectionWindow.SLOTS, grid.sectionsRead(), "and leaves nothing to read");
        grid.chunkArrived(-1, 2);
        assertEquals(SectionWindow.SLOTS - 8, grid.sectionsRead(), "each of its eight sections in the window");
    }

    @Test
    void aSectionWhoseLightChangesIsReadAgainAFrameLaterWhileNoSwapIsSeen() {
        GameLightGrid grid = new GameLightGrid();
        grid.follow(0.5, 0.5, 0.5);
        for (int frame = 0; frame < SectionWindow.SLOTS; frame++) {
            grid.terrain().frame(now);
            grid.update(this::readLevel, UNSPENT, () -> now);
        }
        skyLight = 7;
        grid.lightChanged(0, 0, 0);
        grid.lightChanged(9, 0, 0);
        grid.terrain().frame(now);
        grid.update(this::readLevel, UNSPENT, () -> now);
        assertEquals(GameLightGrid.packed(BLOCK_LIGHT, SKY_LIGHT) & 0xFF, grid.packedAt(0, 0, 0), "the frame the game"
            + " builds its picture again, its old light held, the safety net's turn at it passed by");
        assertEquals(SectionWindow.SLOTS, grid.sectionsRead());
        grid.terrain().frame(now);
        grid.update(this::readLevel, UNSPENT, () -> now);
        assertEquals(GameLightGrid.packed(BLOCK_LIGHT, 7) & 0xFF, grid.packedAt(0, 0, 0), "read again in the next");
        assertEquals(GameLightGrid.packed(BLOCK_LIGHT, SKY_LIGHT) & 0xFF, grid.packedAt(16, 0, 0), "not read again");
    }

    @Test
    void aSectionWhoseLightChangesIsReadAgainAsTheTerrainShowsIt() {
        TerrainShown terrain = new TerrainShown();
        GameLightGrid grid = new GameLightGrid(terrain);
        terrain.listen(true);
        terrain.shown(20, 0, 20);
        grid.follow(0.5, 0.5, 0.5);
        for (int frame = 0; frame < SectionWindow.SLOTS; frame++) {
            terrain.frame(now);
            grid.update(this::readLevel, UNSPENT, () -> now);
        }
        skyLight = 7;
        grid.lightChanged(0, 0, 0);
        terrain.building(0, 0, 0);
        terrain.building(1, 0, 0);
        for (int frame = 0; frame < 3; frame++) {
            terrain.frame(now);
            grid.update(this::readLevel, UNSPENT, () -> now);
        }
        assertEquals(GameLightGrid.packed(BLOCK_LIGHT, SKY_LIGHT) & 0xFF, grid.packedAt(0, 0, 0), "its build in hand,"
            + " the safety net passing it by");
        terrain.shown(0, 0, 0);
        terrain.frame(now);
        grid.update(this::readLevel, UNSPENT, () -> now);
        assertEquals(GameLightGrid.packed(BLOCK_LIGHT, 7) & 0xFF, grid.packedAt(0, 0, 0), "its own build shown, the"
            + " section beside it still building");
    }

    @Test
    void theSectionsComingInAreUploadedOnceReadWhateverTheyRead() {
        GameLightGrid grid = new GameLightGrid();
        grid.follow(0.5, 0.5, 0.5);
        grid.update(this::readLevel, UNSPENT, () -> now);
        uploadAll(grid);
        uploaded.clear();
        grid.follow(16.5, 0.5, 0.5);
        assertEquals(SectionWindow.SLOTS - 64, grid.sectionsRead(), "the 64 sections coming in wait to be read");
        assertEquals(0, grid.packedAt(64, 0, 0), "and give no light until they are");
        assertEquals(0, grid.packedAt(-64, 0, 0), "a section gone out is no longer held");
        uploadAll(grid);
        assertTrue(uploaded.isEmpty(), "nothing goes to the GPU before they are read");
        grid.update(this::readOneBlockLit, UNSPENT, () -> now);
        uploadAll(grid);
        assertEquals(64, uploaded.size(), "then each goes as it is read");
        uploaded.clear();
        grid.follow(32.5, 0.5, 0.5);
        grid.update((x, y, z, into) -> { }, UNSPENT, () -> now);
        uploadAll(grid);
        assertEquals(64, uploaded.size(), "even when it reads as dark as its slot was cleared");
    }

    @Test
    void aTextureMadeAnewTakesTheSectionsReadAtOnceAndTheRestAsTheyAreRead() {
        GameLightGrid grid = new GameLightGrid();
        grid.follow(0.5, 0.5, 0.5);
        grid.update(this::readLevel, READ_NANOS / 2, () -> now);
        grid.uploadAllAgain();
        uploadAll(grid);
        assertEquals(1, uploaded.size(), "the one section read");
        grid.update(this::readLevel, UNSPENT, () -> now);
        uploadAll(grid);
        assertEquals(SectionWindow.SLOTS, uploaded.size(), "then every other as it is read");
    }

    @Test
    void aSectionIsShownOnceUploadedAsReadAndEachSentIsTold() {
        GameLightGrid grid = new GameLightGrid();
        grid.follow(0.5, 0.5, 0.5);
        grid.update(this::readLevel, READ_NANOS / 2, () -> now);
        int own = SectionWindow.slot(0, 0, 0);
        assertFalse(grid.shows(own), "read, not uploaded yet");
        List<Integer> told = new ArrayList<>();
        grid.upload(this::keep, told::add);
        assertEquals(List.of(own), told, "the one section read, told as it is sent");
        assertTrue(grid.shows(own));
        byte[] into = new byte[GameLightGrid.SECTION_BYTES];
        grid.copySlot(own, into);
        assertEquals(GameLightGrid.packed(BLOCK_LIGHT, SKY_LIGHT), into[GameLightGrid.SECTION_BYTES - 1]);
        assertFalse(grid.shows(SectionWindow.slot(1, 0, 0)), "a section not read yet");
        grid.sectionChanged(0, 0, 0);
        assertFalse(grid.shows(own), "one waiting to be read again");
    }

    @Test
    void theTextureShowsSkyLightUntilEverySectionUploadedHoldsNone() {
        GameLightGrid grid = new GameLightGrid();
        assertTrue(grid.showsSky(), "a texture nothing is uploaded to yet may hold anything");
        grid.follow(0.5, 0.5, 0.5);
        grid.update(this::readLevel, UNSPENT, () -> now);
        uploadAll(grid);
        assertTrue(grid.showsSky());
        skyLight = 0;
        grid.readAllAgain();
        grid.update(this::readLevel, UNSPENT, () -> now);
        assertTrue(grid.showsSky(), "read without sky light, but the texture still holds it");
        grid.upload(this::keep);
        assertTrue(grid.showsSky(), "64 sections uploaded without it, the others still with it");
        uploadAll(grid);
        assertFalse(grid.showsSky(), "every section as it stands in the texture holds none");
        grid.follow(16.5, 0.5, 0.5);
        assertFalse(grid.showsSky(), "sections coming in keep what the texture held until they are uploaded");
        grid.update(this::readOneBlockLit, UNSPENT, () -> now);
        grid.upload(this::keep);
        assertTrue(grid.showsSky(), "one block of sky light uploaded");
        grid.uploadAllAgain();
        assertTrue(grid.showsSky(), "a texture made anew may hold anything until uploaded");
    }

    /** Uploads as many frames as the grid takes to send every section waiting. */
    private void uploadAll(GameLightGrid grid) {
        for (int frame = 0; frame < SectionWindow.SLOTS / 64; frame++) {
            grid.upload(this::keep);
        }
    }

    /** The tests' level: every block gives the same light; reading a section takes a while. */
    private void readLevel(int sectionX, int sectionY, int sectionZ, byte[] into) {
        for (int block = 0; block < into.length; block++) {
            into[block] = GameLightGrid.packed(BLOCK_LIGHT, skyLight);
        }
        now += READ_NANOS;
    }

    /** A level of no light but one block of full sky light in each section, at x 9, y 3, z 5 within it. */
    private void readOneBlockLit(int sectionX, int sectionY, int sectionZ, byte[] into) {
        into[(3 * 16 + 5) * 16 + 9] = GameLightGrid.packed(0, 15);
    }

    private void keep(int x, int y, int width, int height, ByteBuffer rectangle) {
        uploaded.add(List.of(x, y, width, height));
        texels.put(List.of(x, y, width, height), rectangle);
        lastTexels = rectangle;
    }
}
