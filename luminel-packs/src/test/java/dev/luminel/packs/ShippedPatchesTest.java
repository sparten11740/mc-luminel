package dev.luminel.packs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The patches this jar ships, and those it holds, which the tests carry as only the dev jar does and which apply only
 * where carried: each adds files only under shaders/luminel/, declares the contract, includes Luminel's include and
 * keeps the pack's text to short anchors, and writes its copy from the pinned release's zip where tools/renderers.mjs
 * cached it (build/renderers); once the releases were fetched ({@code luminel.packs.fetched}), each zip must be there.
 */
class ShippedPatchesTest {
    /** The most lines of the pack's own text an anchor may hold: enough to be found once, no more. */
    private static final int MOST_ANCHOR_LINES = 3;
    /** How a patch's own file includes Luminel's include, which the copy carries. */
    private static final String INCLUDED = "#include \"/luminel/luminel.glsl\"";
    /** The properties line by which a pack declares Luminel's contract. */
    private static final String CONTRACT_LINE = "customTexture.luminelLights = luminel:lights";

    @TempDir
    Path shaderpacks;

    /** Every patch the jar carries, shipped or held, each kept ready for its release. */
    private static List<PackPatch> everyPatch() {
        return Stream.concat(PackPatch.shipped().stream(), PackPatch.held().stream()).toList();
    }

    private static List<String> titles(List<PackPatch> patches) {
        return patches.stream().map(PackPatch::title).toList();
    }

    @Test
    void heldPatchesApplyOnlyWhereTheirFilesAreCarried() {
        List<String> held = titles(PackPatch.held());
        assumeTrue(!held.isEmpty(), "no patch is held");
        List<String> players = titles(PackPatch.applied(file -> false));
        assertEquals(titles(PackPatch.shipped()), players);
        assertTrue(held.stream().noneMatch(players::contains), players::toString);
        assertEquals(titles(everyPatch()), titles(PackPatch.applied()));
    }

    @Test
    void eachPatchAddsLuminelsLinesAndKeepsThePacksTextToAnchors() {
        for (PackPatch patch : everyPatch()) {
            assertTrue(patch.added().stream().allMatch(file -> file.path().startsWith("shaders/luminel/")),
                patch.title());
            assertTrue(patch.added().stream().anyMatch(file -> file.text().contains(INCLUDED)), patch.title());
            assertTrue(patch.edits().stream().anyMatch(edit -> edit.path().equals("shaders/shaders.properties")
                && edit.lines().contains(CONTRACT_LINE)), patch.title());
            assertTrue(patch.edits().stream().allMatch(edit -> edit.anchor().size() <= MOST_ANCHOR_LINES),
                patch.title());
        }
    }

    @Test
    void theJarCarriesLuminelsInclude() throws IOException {
        try (InputStream in = LuminelPacks.class.getResourceAsStream("luminel.glsl")) {
            assertTrue(in != null && new String(in.readAllBytes(), StandardCharsets.UTF_8)
                .contains("vec3 luminelLight(vec3 playerPos, vec3 worldNormal)"));
        }
    }

    @Test
    void eachPatchWritesItsCopyFromThePinnedRelease() throws IOException {
        List<String> missing = new ArrayList<>();
        for (PackPatch patch : everyPatch()) {
            Optional<Path> release = pinnedRelease(patch);
            if (release.isEmpty()) {
                missing.add(patch.title());
                continue;
            }
            writesItsCopy(patch, release.get());
        }
        if (Boolean.getBoolean("luminel.packs.fetched")) {
            assertTrue(missing.isEmpty(), "fetched, yet not in build/renderers: " + missing + " (a pin moved in"
                + " tools/renderers.mjs needs a patch for its release)");
        }
        assumeTrue(missing.isEmpty(), "not in build/renderers, so not tried: " + missing
            + " (node tools/renderers.mjs --fetch <pack> fetches them)");
    }

    private void writesItsCopy(PackPatch patch, Path release) throws IOException {
        Path zip = shaderpacks.resolve(release.getFileName());
        Files.copy(release, zip);
        List<String> log = new ArrayList<>();
        List<String> written = new PackCopies(List.of(patch), "// include\n".getBytes(StandardCharsets.UTF_8), log::add)
            .update(shaderpacks);
        assertEquals(List.of(PackCopies.copyName(zip.getFileName().toString())), written, log::toString);
        Path copy = shaderpacks.resolve(written.get(0));
        String properties = Files.readString(copy.resolve("shaders/shaders.properties"));
        assertTrue(properties.contains(CONTRACT_LINE));
        assertEquals(patch.zipSha256(), sha256(Files.readAllBytes(zip)));
        for (String edited : patch.editedPaths()) {
            assertFalse(Files.readString(copy.resolve(edited)).isEmpty(), edited);
        }
    }

    /** The pinned release's zip in tools/renderers.mjs's cache, found by its size and SHA-256, if it is there. */
    private static Optional<Path> pinnedRelease(PackPatch patch) throws IOException {
        Path cache = Path.of(System.getProperty("luminel.packs.renderers", "build/renderers"));
        if (!Files.isDirectory(cache)) {
            return Optional.empty();
        }
        try (Stream<Path> files = Files.walk(cache, 2)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                if (Files.size(file) == patch.zipSize() && sha256(Files.readAllBytes(file)).equals(patch.zipSha256())) {
                    return Optional.of(file);
                }
            }
        }
        return Optional.empty();
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
