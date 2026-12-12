package dev.luminel.packs;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The copies a shaderpacks folder gets: one beside each zip that is exactly a patched release, the zip untouched, an
 * up-to-date copy kept and one from another patch or include rewritten; another release, a missing anchor, a folder
 * not ours or an unreadable copy each left alone with a line in the log and nothing half-written.
 */
class PackCopiesTest {
    /** Luminel's include, as far as these tests need it. */
    private static final byte[] INCLUDE = "// Luminel's include\n".getBytes(StandardCharsets.UTF_8);
    /** The pack's files, by their paths in its zip. */
    private static final Map<String, String> PACK = new LinkedHashMap<>();

    static {
        PACK.put("README.md", "A pack.\n");
        PACK.put("shaders/shaders.properties", "screen = A B\n");
        PACK.put("shaders/lib/light.glsl", "#include \"/lib/a.glsl\"\nvoid main() {\n    light *= albedo;\n}\n");
        PACK.put("shaders/textures/noise.bin", "\u0000\u0001ÿ");
    }

    @TempDir
    Path shaderpacks;
    private final List<String> log = new ArrayList<>();
    private Path zip;

    @BeforeEach
    void putThePackInTheFolder() throws IOException {
        zip = shaderpacks.resolve("TestPack-1.0.zip");
        writeZip(zip, PACK);
    }

    private static void writeZip(Path file, Map<String, String> files) throws IOException {
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(file))) {
            for (Map.Entry<String, String> entry : files.entrySet()) {
                out.putNextEntry(new ZipEntry(entry.getKey()));
                out.write(entry.getValue().getBytes(StandardCharsets.ISO_8859_1));
                out.closeEntry();
            }
        }
    }

    /** A patch for the zip given, by its size and SHA-256, putting a line before the anchor given. */
    private static PackPatch patchFor(Path zip, String anchor, String line) throws IOException {
        String text = "pack Test Pack\nrelease 1.0\nzip " + Files.size(zip) + " " + sha256(Files.readAllBytes(zip))
            + "\nadd shaders/luminel/test.glsl\n| #include \"/luminel/luminel.glsl\"\n"
            + "in shaders/shaders.properties\nappend\n| customTexture.luminelLights = luminel:lights\n"
            + "in shaders/lib/light.glsl\nbefore\n| " + anchor + "\ninsert\n| " + line + "\n";
        return PackPatch.read("test.patch", text.getBytes(StandardCharsets.UTF_8));
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private PackCopies copies(PackPatch patch, byte[] include) {
        return new PackCopies(List.of(patch), include, log::add);
    }

    private PackPatch thePatch() throws IOException {
        return patchFor(zip, "    light *= albedo;", "    light += luminelLight();");
    }

    private Path theCopy() {
        return shaderpacks.resolve("TestPack-1.0 + Luminel");
    }

    private String read(String path) throws IOException {
        return Files.readString(theCopy().resolve(path), StandardCharsets.ISO_8859_1);
    }

    /** What the folder holds, by name, so a test can see nothing else was left there. */
    private List<String> folder() throws IOException {
        try (Stream<Path> files = Files.list(shaderpacks)) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void recoversAnInterruptedSwapEvenWithoutTheOriginalZip() throws IOException {
        PackCopies copies = copies(thePatch(), INCLUDE);
        copies.update(shaderpacks);
        Files.delete(zip);
        Path stage = interrupted();
        Files.move(theCopy(), stage.resolve("previous"));
        Files.createDirectory(stage.resolve("partial"));
        copies.update(shaderpacks);
        assertArrayEquals(INCLUDE, Files.readAllBytes(theCopy().resolve(PackCopies.INCLUDE_PATH)));
        assertFalse(Files.exists(stage));
    }

    @Test
    void removesAbandonedWritesAndObsoleteBackupsButLeavesUnmarkedFolders() throws IOException {
        PackCopies copies = copies(thePatch(), INCLUDE);
        copies.update(shaderpacks);
        Path stage = interrupted();
        Path previous = Files.createDirectory(stage.resolve("previous"));
        Files.copy(theCopy().resolve(PackCopies.NOTE), previous.resolve(PackCopies.NOTE));
        Path abandoned = interrupted();
        Files.createDirectories(abandoned.resolve("partial/shaders"));
        Path mine = Files.createDirectories(shaderpacks.resolve(".luminel-123/partial/shaders"));
        copies.update(shaderpacks);
        assertFalse(Files.exists(stage));
        assertFalse(Files.exists(abandoned));
        assertTrue(Files.exists(mine));
    }

    @Test
    void aSweepLeavesALiveWriterAlone() throws IOException, PackPatch.Mismatch {
        PackStaging.Writer writer = partial -> {
            Files.writeString(partial.resolve("file"), "active");
            PackStaging.recoverAll(shaderpacks, log::add);
            assertEquals("active", Files.readString(partial.resolve("file")));
        };
        PackStaging.install(theCopy(), writer, log::add);
        assertEquals("active", read("file"));
    }

    @Test
    void aNewFolderInTheWayPreservesTheBackupAndTheFolder() throws IOException {
        PackCopies copies = copies(thePatch(), INCLUDE);
        copies.update(shaderpacks);
        Path stage = interrupted();
        Path backup = Files.move(theCopy(), stage.resolve("previous"));
        Files.createDirectory(theCopy());
        Files.writeString(theCopy().resolve("mine"), "keep");
        copies.update(shaderpacks);
        assertEquals("keep", read("mine"));
        assertTrue(Files.exists(backup.resolve(PackCopies.NOTE)));
    }

    private Path interrupted() throws IOException {
        Path stage = Files.createTempDirectory(shaderpacks, ".luminel-");
        try (DataOutputStream marker = new DataOutputStream(Files.newOutputStream(stage.resolve("luminel-stage-v1")))) {
            marker.writeUTF(theCopy().getFileName().toString());
        }
        return stage;
    }

    @Test
    void aMalformedFingerprintDoesNotMakeAPlayersFolderReplaceable() throws IOException {
        Files.createDirectory(theCopy());
        Path note = Files.writeString(theCopy().resolve(PackCopies.NOTE), "fingerprint=\n");
        assertTrue(copies(thePatch(), INCLUDE).update(shaderpacks).isEmpty());
        assertEquals("fingerprint=\n", Files.readString(note));
    }

    @Test
    void leavesAnUnrelatedStagingFolderAlone() throws IOException {
        Path folder = Files.createDirectory(shaderpacks.resolve(".TestPack-1.0 + Luminel.partial"));
        Path file = Files.writeString(folder.resolve("notes"), "keep");
        copies(thePatch(), INCLUDE).update(shaderpacks);
        assertEquals("keep", Files.readString(file));
        assertTrue(Files.exists(theCopy()));
    }

    @Test
    void writesAPatchedCopyBesideTheZipAndNeverTouchesTheZip() throws IOException {
        byte[] before = Files.readAllBytes(zip);
        FileTime modified = Files.getLastModifiedTime(zip);
        assertEquals(List.of("TestPack-1.0 + Luminel"), copies(thePatch(), INCLUDE).update(shaderpacks));
        assertEquals("#include \"/lib/a.glsl\"\nvoid main() {\n    light += luminelLight();\n    light *= albedo;\n}\n",
            read("shaders/lib/light.glsl"));
        assertEquals("screen = A B\ncustomTexture.luminelLights = luminel:lights\n",
            read("shaders/shaders.properties"));
        assertEquals("#include \"/luminel/luminel.glsl\"\n", read("shaders/luminel/test.glsl"));
        assertArrayEquals(INCLUDE, Files.readAllBytes(theCopy().resolve(PackCopies.INCLUDE_PATH)));
        assertEquals(PACK.get("README.md"), read("README.md"));
        assertEquals(PACK.get("shaders/textures/noise.bin"), read("shaders/textures/noise.bin"));
        assertTrue(read(PackCopies.NOTE).contains("Test Pack 1.0 with Luminel's lights"));
        assertArrayEquals(before, Files.readAllBytes(zip));
        assertEquals(modified, Files.getLastModifiedTime(zip));
        assertEquals(List.of("TestPack-1.0 + Luminel", "TestPack-1.0.zip"), folder());
    }

    @Test
    void leavesACopyThatIsUpToDateAsItIs() throws IOException {
        copies(thePatch(), INCLUDE).update(shaderpacks);
        Path mark = theCopy().resolve("mark");
        Files.writeString(mark, "left");
        assertEquals(List.of(), copies(thePatch(), INCLUDE).update(shaderpacks));
        assertTrue(Files.exists(mark));
    }

    @Test
    void writesTheCopyAgainWhenLuminelsIncludeChanges() throws IOException {
        copies(thePatch(), INCLUDE).update(shaderpacks);
        Files.writeString(theCopy().resolve("mark"), "gone");
        byte[] newer = "// Luminel's include, a later version of the contract\n".getBytes(StandardCharsets.UTF_8);
        assertEquals(List.of("TestPack-1.0 + Luminel"), copies(thePatch(), newer).update(shaderpacks));
        assertArrayEquals(newer, Files.readAllBytes(theCopy().resolve(PackCopies.INCLUDE_PATH)));
        assertFalse(Files.exists(theCopy().resolve("mark")));
    }

    @Test
    void writesTheCopyAgainWhenThePatchChanges() throws IOException {
        copies(thePatch(), INCLUDE).update(shaderpacks);
        PackPatch newer = patchFor(zip, "    light *= albedo;", "    light += luminelLight() * 2.0;");
        assertEquals(List.of("TestPack-1.0 + Luminel"), copies(newer, INCLUDE).update(shaderpacks));
        assertTrue(read("shaders/lib/light.glsl").contains("luminelLight() * 2.0"));
    }

    @Test
    void leavesAnotherReleaseOfThePackAloneSayingSo() throws IOException {
        PackPatch patch = thePatch();
        Map<String, String> changed = new LinkedHashMap<>(PACK);
        changed.put("shaders/lib/light.glsl", PACK.get("shaders/lib/light.glsl") + "// 1.1\n");
        Path other = shaderpacks.resolve("TestPack-1.1.zip");
        writeZip(other, changed);
        Files.delete(zip);
        assertEquals(List.of(), copies(patch, INCLUDE).update(shaderpacks));
        assertEquals(List.of("TestPack-1.1.zip"), folder());
        assertTrue(log.stream().anyMatch(line -> line.startsWith("TestPack-1.1.zip is not Test Pack 1.0")),
            log::toString);
    }

    @Test
    void writesNothingWhenAnAnchorIsMissing() throws IOException {
        PackPatch patch = patchFor(zip, "    light *= color;", "    light += luminelLight();");
        assertEquals(List.of(), copies(patch, INCLUDE).update(shaderpacks));
        assertEquals(List.of("TestPack-1.0.zip"), folder());
        assertTrue(log.stream().anyMatch(line -> line.contains("anchor \"light *= color;\" nowhere")), log::toString);
    }

    @Test
    void leavesAFolderOfTheCopysNameThatIsNotACopyAlone() throws IOException {
        Path mine = theCopy().resolve("shaders/mine.glsl");
        Files.createDirectories(mine.getParent());
        Files.writeString(mine, "the player's own");
        assertEquals(List.of(), copies(thePatch(), INCLUDE).update(shaderpacks));
        assertEquals("the player's own", Files.readString(mine));
        assertTrue(log.stream().anyMatch(line -> line.contains("is not a copy")), log::toString);
    }

    @Test
    void refusesAZipWhoseEntryLeadsOutOfThePack() throws IOException {
        Map<String, String> crafted = new LinkedHashMap<>(PACK);
        crafted.put("../escaped.txt", "out");
        writeZip(zip, crafted);
        assertEquals(List.of(), copies(thePatch(), INCLUDE).update(shaderpacks));
        assertFalse(Files.exists(shaderpacks.resolveSibling("escaped.txt")));
        assertEquals(List.of("TestPack-1.0.zip"), folder());
    }

    @Test
    void leavesAZipWhoseCopyCannotBeReadSayingSoAndWritesTheOthers() throws IOException {
        Path other = shaderpacks.resolve("Other-1.0.zip");
        writeZip(other, PACK);
        Files.writeString(other, "another release", StandardOpenOption.APPEND);
        PackPatch otherPatch = patchFor(other, "    light *= albedo;", "    light += luminelLight();");
        Files.createDirectories(theCopy());
        Files.write(theCopy().resolve(PackCopies.NOTE), new byte[] {(byte) 0xFF, (byte) 0xFE, '\n'});
        assertEquals(List.of("Other-1.0 + Luminel"),
            new PackCopies(List.of(thePatch(), otherPatch), INCLUDE, log::add).update(shaderpacks));
        assertTrue(log.stream().anyMatch(line -> line.startsWith("Could not bring TestPack-1.0.zip's copy up to date")),
            log::toString);
    }

    @Test
    void namesACopyForItsZip() {
        assertEquals("photon_v1.4 + Luminel", PackCopies.copyName("photon_v1.4.zip"));
        assertEquals("Pack + Luminel", PackCopies.copyName("Pack.ZIP"));
    }
}
