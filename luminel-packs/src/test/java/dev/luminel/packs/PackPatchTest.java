package dev.luminel.packs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A patch as its file says it, its edits keeping indentation and blank lines; a malformed file is refused with its
 * line, and an anchor missing or doubled is a mismatch, never a guess.
 */
class PackPatchTest {
    /** A small patch of every kind of directive. */
    private static final String PATCH = """
        # a comment
        pack Test Pack
        release 1.0
        zip 1234 %s

        add shaders/luminel/test.glsl
        | // added
        |     indented

        in shaders/lib/light.glsl
        before
        |     light *= albedo;
        insert
        |     light += extra;
        after
        | #include "/lib/a.glsl"
        insert
        | #include "/luminel/test.glsl"
        replace
        | old line
        with
        | new line
        |
        in shaders/shaders.properties
        append
        | customTexture.luminelLights = luminel:lights
        """.formatted("0".repeat(64));

    private static PackPatch patch(String text) {
        return PackPatch.read("test.patch", text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void readsWhatEachDirectiveSays() {
        PackPatch patch = patch(PATCH);
        assertEquals("Test Pack 1.0", patch.title());
        assertEquals(1234, patch.zipSize());
        assertEquals("0".repeat(64), patch.zipSha256());
        assertEquals(List.of(new PackPatch.NewFile("shaders/luminel/test.glsl", "// added\n    indented\n")),
            patch.added());
        assertEquals(4, patch.edits().size());
        assertEquals(new PackPatch.Edit("shaders/lib/light.glsl", PackPatch.Place.REPLACE, List.of("old line"),
            List.of("new line", "")), patch.edits().get(2));
        assertEquals(List.of("shaders/lib/light.glsl", "shaders/shaders.properties"),
            List.copyOf(patch.editedPaths()));
    }

    @Test
    void putsLinesBeforeAfterAndInPlaceOfTheirAnchors() throws PackPatch.Mismatch {
        String file = "#include \"/lib/a.glsl\"\nold line\nvoid main() {\n    light *= albedo;\n}\n";
        assertEquals("#include \"/lib/a.glsl\"\n#include \"/luminel/test.glsl\"\nnew line\n\nvoid main() {\n"
            + "    light += extra;\n    light *= albedo;\n}\n", patch(PATCH).edit("shaders/lib/light.glsl", file));
    }

    @Test
    void appendsOnALineOfItsOwnWhetherOrNotTheFileEndsWithABreak() throws PackPatch.Mismatch {
        PackPatch patch = patch(PATCH);
        String line = "customTexture.luminelLights = luminel:lights\n";
        assertEquals("a = 1\n" + line, patch.edit("shaders/shaders.properties", "a = 1\n"));
        assertEquals("a = 1\n" + line, patch.edit("shaders/shaders.properties", "a = 1"));
    }

    @Test
    void findsAnchorsInAFileOfCrlfBreaksAndKeepsThem() throws PackPatch.Mismatch {
        PackPatch patch = patch(PATCH);
        String file = "#include \"/lib/a.glsl\"\r\nold line\r\nvoid main() {\r\n    light *= albedo;\r\n}";
        assertEquals("#include \"/lib/a.glsl\"\r\n#include \"/luminel/test.glsl\"\r\nnew line\r\n\r\nvoid main() {\r\n"
            + "    light += extra;\r\n    light *= albedo;\r\n}", patch.edit("shaders/lib/light.glsl", file));
        assertEquals("a = 1\r\ncustomTexture.luminelLights = luminel:lights\r\n",
            patch.edit("shaders/shaders.properties", "a = 1\r\n"));
    }

    @Test
    void refusesAnAnchorMissingOrFoundTwice() {
        PackPatch patch = patch(PATCH);
        String missing = "#include \"/lib/a.glsl\"\nold line\n";
        String twice = "#include \"/lib/a.glsl\"\n#include \"/lib/a.glsl\"\nold line\n    light *= albedo;\n";
        assertTrue(assertThrows(PackPatch.Mismatch.class, () -> patch.edit("shaders/lib/light.glsl", missing))
            .getMessage().contains("nowhere"));
        assertTrue(assertThrows(PackPatch.Mismatch.class, () -> patch.edit("shaders/lib/light.glsl", twice))
            .getMessage().contains("2 times"));
    }

    @Test
    void matchesAnchorsByWholeLinesIndentationAndAll() {
        String unindented = "#include \"/lib/a.glsl\"\nold line\nlight *= albedo;\n";
        assertThrows(PackPatch.Mismatch.class, () -> patch(PATCH).edit("shaders/lib/light.glsl", unindented));
    }

    @Test
    void knowsTheZipsThatNameItsPack() {
        PackPatch patch = patch(PATCH);
        assertTrue(patch.namedBy("TestPack-v2.zip"));
        assertTrue(patch.namedBy("test_pack_1.0.zip"));
        assertFalse(patch.namedBy("Other.zip"));
    }

    @Test
    void refusesAMalformedFileNamingItsLine() {
        String sha = "0".repeat(64);
        String unknown = "pack P\nrelease 1\nzip 1 " + sha + "\nsplice\n";
        String bareText = "pack P\nrelease 1\nzip 1 " + sha + "\nin a\nbefore\n|x\ninsert\n| y\n";
        String noFile = "pack P\nrelease 1\nzip 1 " + sha + "\nappend\n| x\n";
        String noInsert = "pack P\nrelease 1\nzip 1 " + sha + "\nin a\nafter\n| x\nwith\n| y\n";
        String noZip = "pack P\nrelease 1\n";
        String badHash = "pack P\nrelease 1\nzip 1 abc\n";
        assertTrue(assertThrows(IllegalArgumentException.class, () -> patch(unknown)).getMessage()
            .startsWith("test.patch:4: "));
        for (String malformed : List.of(bareText, noFile, noInsert, noZip, badHash)) {
            assertThrows(IllegalArgumentException.class, () -> patch(malformed), malformed);
        }
    }
}
