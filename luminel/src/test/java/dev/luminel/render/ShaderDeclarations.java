package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import dev.luminel.render.ShaderContract.Block;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The samplers and uniform blocks one of Luminel's shaders declares as a pipeline compiles it, and the samplers it
 * reads: Luminel's includes read in place, comments left out, and only the lines {@code #ifdef}, {@code #ifndef} and
 * {@code #else} keep under the pipeline's defines and those the shader makes itself.
 */
final class ShaderDeclarations {
    private static final String SHADERS = "/assets/luminel/shaders/";
    /** A line or block comment, whichever starts first. */
    private static final Pattern COMMENT = Pattern.compile("//[^\\n]*|/\\*.*?\\*/", Pattern.DOTALL);
    /** A preprocessor line: its directive and its first word. */
    private static final Pattern DIRECTIVE = Pattern.compile("^\\s*#\\s*(\\w+)\\s*(\\S*)");
    /** An import's target, as 1.21.11's preprocessor or 26.3's names it: Luminel's includes have its namespace. */
    private static final Pattern IMPORTED = Pattern.compile("<(?:(\\w+):)?([\\w./]+)>");
    private static final Pattern SAMPLER = Pattern.compile("^\\s*uniform sampler2D (\\w+);", Pattern.MULTILINE);
    private static final Pattern BLOCK = Pattern.compile("^\\s*layout\\(std140\\) uniform (\\w+)", Pattern.MULTILINE);
    /** A function's definition up to the brace opening its body: its name. */
    private static final Pattern FUNCTION =
        Pattern.compile("^\\s*\\w+\\s+(\\w+)\\s*\\([^)]*\\)\\s*\\{", Pattern.MULTILINE);
    private static final Pattern WORD = Pattern.compile("\\w+");
    /** The function a stage starts from. */
    private static final String MAIN = "main";
    /** Whether a pipeline names every sampler its shaders declare, read or not, as Vulkan asks from 26.2. */
    //? if >=26.2 {
    /*private static final boolean EVERY_SAMPLER_NAMED = true;
    *///?} else
    private static final boolean EVERY_SAMPLER_NAMED = false;

    private final Set<String> defined;
    /** Whether each open {@code #ifdef} or {@code #ifndef} keeps its lines, innermost first. */
    private final Deque<Boolean> kept = new ArrayDeque<>();
    private final StringBuilder compiled = new StringBuilder();
    private final Set<String> gameImports = new HashSet<>();

    private ShaderDeclarations(Set<String> defines) {
        defined = new HashSet<>(defines);
    }

    /** What a shader under {@code core/} declares, by its file name, given the pipeline's defines. */
    static ShaderDeclarations of(String shader, Set<String> defines) throws IOException {
        ShaderDeclarations declarations = new ShaderDeclarations(defines);
        declarations.read(SHADERS + "core/" + shader);
        assertTrue(declarations.kept.isEmpty(), shader + " leaves an #ifdef open");
        return declarations;
    }

    /** Whether this version defines its core shaders' programs by JSON files, as 1.21.1 does, not by pipelines. */
    static boolean programsInJson() {
        return ShaderDeclarations.class.getResource(SHADERS + "core/particle.json") != null;
    }

    /** The defines every pipeline of a shader lighting points gives it; none on 1.21.1, whose shaders make theirs. */
    static Set<String> litPointDefines() {
        return programsInJson() ? Set.of() : Set.of(ShaderContract.MAX_LIGHTS_DEFINE);
    }

    /** The blocks a shader lighting points is bound: {@link Block#LIT_POINTS}, and on 1.21.1 ships' shadows' too. */
    static Set<String> litPointBlocks() {
        Set<String> blocks = new HashSet<>();
        Block.LIT_POINTS.forEach(block -> blocks.add(block.shaderName()));
        if (programsInJson()) {
            blocks.add(Block.SHIP_SHADOWS.shaderName());
        }
        return blocks;
    }

    /** A file under {@code core/}, as the jar holds it. */
    static String coreFile(String name) throws IOException {
        return resource(SHADERS + "core/" + name);
    }

    /** The samplers declared. */
    Set<String> samplers() {
        return found(SAMPLER);
    }

    /** The uniform blocks declared. */
    Set<String> blocks() {
        return found(BLOCK);
    }

    /** The game's includes imported, by file name, whose declarations the test does not read. */
    Set<String> gameImports() {
        return gameImports;
    }

    /**
     * The samplers a pipeline compiling the shader must name on this version: from 26.2, whose Vulkan refuses one
     * without a sampler declared, read or not, every one; before, those read, the only ones an OpenGL program keeps.
     */
    Set<String> samplersNamed() {
        return EVERY_SAMPLER_NAMED ? samplers() : samplersRead();
    }

    /** The samplers declared that the code {@code main} reaches reads. */
    Set<String> samplersRead() {
        Set<String> read = samplers();
        read.retainAll(wordsReached());
        return read;
    }

    /** Every word in the bodies of {@code main} and the functions it calls, and they call, on. */
    private Set<String> wordsReached() {
        Map<String, String> bodies = functions();
        Set<String> words = new HashSet<>(Set.of(MAIN));
        Deque<String> next = new ArrayDeque<>(words);
        while (!next.isEmpty()) {
            Matcher word = WORD.matcher(bodies.getOrDefault(next.pop(), ""));
            while (word.find()) {
                if (words.add(word.group()) && bodies.containsKey(word.group())) {
                    next.push(word.group());
                }
            }
        }
        return words;
    }

    /** The functions defined, by name, the bodies of a name's overloads together. */
    private Map<String, String> functions() {
        Map<String, String> bodies = new HashMap<>();
        Matcher header = FUNCTION.matcher(compiled);
        int from = 0;
        while (header.find(from)) {
            from = bodyEnd(header.end());
            bodies.merge(header.group(1), compiled.substring(header.end(), from), String::concat);
        }
        return bodies;
    }

    /** Just past the brace closing the body that opens before {@code start}. */
    private int bodyEnd(int start) {
        int depth = 1;
        int at = start;
        while (depth > 0) {
            char next = compiled.charAt(at++);
            depth += next == '{' ? 1 : next == '}' ? -1 : 0;
        }
        return at;
    }

    private Set<String> found(Pattern declaration) {
        Set<String> names = new HashSet<>();
        Matcher found = declaration.matcher(compiled);
        while (found.find()) {
            names.add(found.group(1));
        }
        return names;
    }

    private void read(String path) throws IOException {
        for (String line : COMMENT.matcher(resource(path)).replaceAll(" ").split("\n")) {
            Matcher directive = DIRECTIVE.matcher(line);
            if (directive.find()) {
                follow(directive.group(1), directive.group(2), line);
            } else if (taking()) {
                compiled.append(line).append('\n');
            }
        }
    }

    /** Follows a preprocessor line; one the shaders do not use fails, as it would be read wrongly here. */
    private void follow(String directive, String word, String line) throws IOException {
        switch (directive) {
            case "ifdef" -> kept.push(defined.contains(word));
            case "ifndef" -> kept.push(!defined.contains(word));
            case "else" -> kept.push(!kept.pop());
            case "endif" -> kept.pop();
            case "define" -> define(word);
            case "moj_import", "include" -> include(line);
            case "version", "extension" -> { }
            default -> fail("A directive the test does not read: " + line);
        }
    }

    private void define(String name) {
        if (taking()) {
            defined.add(name);
        }
    }

    /** Reads one of Luminel's includes in place; the game's are noted and passed over. */
    private void include(String line) throws IOException {
        Matcher imported = IMPORTED.matcher(line);
        if (!taking() || !imported.find()) {
            return;
        }
        if ("luminel".equals(imported.group(1))) {
            read(SHADERS + "include/" + imported.group(2));
        } else {
            gameImports.add(imported.group(2));
        }
    }

    /** Whether the line being read is compiled: every open condition keeps it. */
    private boolean taking() {
        return !kept.contains(false);
    }

    private static String resource(String path) throws IOException {
        try (InputStream in = ShaderDeclarations.class.getResourceAsStream(path)) {
            assertNotNull(in, path);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
