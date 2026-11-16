package dev.luminel.blocks;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Block lights as the tests write them: a file read with its mistakes noted, and one state's light. */
public final class TestBlockLights {
    /** The mistakes the last file read was told of, each as "line: problem". */
    public static final List<String> PROBLEMS = new ArrayList<>();

    private TestBlockLights() {
    }

    /** Reads a file, noting its mistakes in {@link #PROBLEMS}; null where it is passed over whole. */
    static BlockLightFile read(String json) {
        PROBLEMS.clear();
        return BlockLightFile.read(new StringReader(json), (line, problem) -> PROBLEMS.add(line + ": " + problem));
    }

    /** A file listing only that block, with its lights as written. */
    static BlockLightFile block(String id, String lights) {
        return read("{\"format_version\": 1, \"luminel:block_lights\": {\"" + id + "\": " + lights + "}}");
    }

    /** The light a block written so gives a state of those properties giving off that light level, or null. */
    public static StateLight light(String written, Map<String, String> properties, int emission) {
        return block("minecraft:lamp", written).lights.get("minecraft:lamp").stream()
            .map(rule -> rule.forState(properties::get, emission)).filter(light -> light != null).findFirst()
            .orElse(null);
    }
}
