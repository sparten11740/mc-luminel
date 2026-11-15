package dev.luminel.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

/**
 * The README's Java examples, which mods copy: each is held verbatim in this package, outside the API's own, so it
 * compiles against the API's public types alone, and runs here: the lamp sets and clears its light before Luminel has
 * started, and the glow's pose puts the light where the entity is drawn between its ticks, hiding it once removed.
 */
class ReadmeExamplesTest {
    /** A Java example in the README: what lies between its opening fence and its closing one. */
    private static final Pattern JAVA_EXAMPLE = Pattern.compile("```java\n(.*?)```", Pattern.DOTALL);
    /** How close two coordinates must be to count as the same, in blocks. */
    private static final double CLOSE = 1e-9;

    @Test
    void everyJavaExampleInTheReadmeIsHeldHereVerbatim() throws IOException {
        String readme = Files.readString(Path.of(System.getProperty("luminel.readme")));
        List<String> sources = sources(Path.of(System.getProperty("luminel.examples")));
        Matcher examples = JAVA_EXAMPLE.matcher(readme);
        List<String> found = new ArrayList<>();
        while (examples.find()) {
            found.add(examples.group(1));
        }
        assertFalse(found.isEmpty(), "the README has Java examples");
        for (String example : found) {
            assertTrue(sources.stream().anyMatch(source -> source.contains(example)),
                "the README's example is not held verbatim in dev.luminel.examples:\n" + example);
        }
    }

    @Test
    void theLampSetsAndClearsItsLightBeforeLuminelStarts() {
        LampLight lamp = new LampLight();
        lamp.tick(1.5, 64.5, -3.5);
        lamp.removed();
        assertFalse(LampLight.drawing());
    }

    @Test
    void theGlowIsWhereTheEntityIsDrawnBetweenItsTicksAndHiddenOnceRemoved() {
        Entity entity = new Entity();
        entity.moveTo(10, 64, -20);
        entity.moveTo(12, 64, -16);
        EntityGlow glow = new EntityGlow(entity);
        glow.tick();
        Matrix4d localToWorld = new Matrix4d();
        assertTrue(glow.pose(0.25F, localToWorld));
        Vector3d light = localToWorld.transformPosition(new Vector3d(0, 1, 0));
        assertEquals(10.5, light.x, CLOSE);
        assertEquals(65, light.y, CLOSE);
        assertEquals(-19, light.z, CLOSE);
        entity.remove();
        assertFalse(glow.pose(0.5F, localToWorld.identity()));
        glow.removed();
    }

    /** The Java sources in a folder. */
    private static List<String> sources(Path folder) throws IOException {
        List<String> sources = new ArrayList<>();
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                sources.add(Files.readString(file));
            }
        }
        return sources;
    }
}
