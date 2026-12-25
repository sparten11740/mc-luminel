package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.abort;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Shader stages put together as the game does and compiled by glslang, stricter than macOS's driver. Skipped where
 * glslang is missing, but not in CI.
 */
final class GlslCheck {
    /** The compiler, by its name on the PATH, or by the path {@code GLSLANG_VALIDATOR} gives. */
    private static final String COMPILER = "glslangValidator";
    private static final Pattern VERSION = Pattern.compile("^\\s*#version\\b");
    /** An import as this version's preprocessor reads it, which leaves the other's to the compiler to refuse. */
    //? if >=26.3 {
    /*private static final String IMPORTS = "include";
    *///?} else
    private static final String IMPORTS = "moj_import";
    private static final Pattern IMPORT = Pattern.compile("^\\s*#" + IMPORTS + "\\s+<(?:(\\w+):)?([\\w./]+)>");
    /** An error the compiler gives, with its line in the file it was handed, named by number or, with -V, path. */
    private static final Pattern ERROR = Pattern.compile("^ERROR: (?:\\d+|\\S+\\.(?:vert|frag)):(\\d+):");
    private static final String TERMINATED = "compilation terminated";

    private GlslCheck() {
    }

    /**
     * A stage to compile: its shader by id ({@code luminel:core/depth_lights}), whether it is the vertex stage, and
     * the defines it is given, each a value or empty for a flag.
     */
    record Stage(String shader, boolean vertex, Map<String, String> defines) {
        private String path() {
            int colon = shader.indexOf(':');
            return "/assets/" + shader.substring(0, colon) + "/shaders/" + shader.substring(colon + 1) + extension();
        }

        private String extension() {
            return vertex ? ".vsh" : ".fsh";
        }

        private String named() {
            return shader + extension() + (defines.isEmpty() ? "" : " " + new TreeSet<>(defines.keySet()));
        }
    }

    /** A stage's text as it is put together, line by line, with where each line came from. */
    private static final class Assembly {
        private final Stage stage;
        private final Set<String> imported = new HashSet<>();
        private final List<String> lines = new ArrayList<>();
        private final List<String> origins = new ArrayList<>();

        private Assembly(Stage stage) {
            this.stage = stage;
        }

        private void add(String line, String origin) {
            lines.add(line);
            origins.add(origin);
        }

        private void addDefines() {
            for (Map.Entry<String, String> define : stage.defines().entrySet()) {
                String value = define.getValue().isEmpty() ? "" : " " + define.getValue();
                add("#define " + define.getKey() + value, "the defines of " + stage.named());
            }
        }

        private String text() {
            return String.join("\n", lines) + "\n";
        }

        private String originOf(int line) {
            return line >= 1 && line <= origins.size() ? origins.get(line - 1) : "line " + line;
        }
    }

    /** Fails with each error at its line of a shader; vulkan compiles with -V, as 26.3's shaders are written for it. */
    static void assertCompile(List<Stage> stages, boolean vulkan) throws IOException {
        String compiler = compiler();
        Path folder = Files.createTempDirectory("luminel-glsl");
        try {
            Map<Path, Assembly> files = write(stages, folder);
            // Each stage on its own: with -V the compiler links every file it is handed into one program.
            List<String> errors = files.entrySet().parallelStream()
                .flatMap(file -> compile(compiler, vulkan, file.getKey(), file.getValue()).stream()).toList();
            Map<String, String> once = new TreeMap<>();
            errors.forEach(error -> once.putIfAbsent(error.substring(0, error.lastIndexOf(" (")), error));
            if (!once.isEmpty()) {
                fail(String.join("\n", once.values()));
            }
        } finally {
            try (Stream<Path> written = Files.list(folder)) {
                written.forEach(file -> file.toFile().delete());
            }
            Files.delete(folder);
        }
    }

    /** Each stage's text written to the folder, once for stages alike. */
    private static Map<Path, Assembly> write(List<Stage> stages, Path folder) throws IOException {
        Set<String> texts = new HashSet<>();
        Map<Path, Assembly> files = new LinkedHashMap<>();
        for (Stage stage : stages) {
            Assembly assembly = assemble(stage);
            String text = assembly.text();
            if (texts.add(text)) {
                Path file = folder.resolve(files.size() + (stage.vertex() ? ".vert" : ".frag"));
                Files.writeString(file, text);
                files.put(file, assembly);
            }
        }
        return files;
    }

    /** A stage's errors, each with the line of the shader it lies on and the stage. */
    private static List<String> compile(String compiler, boolean vulkan, Path file, Assembly assembly) {
        List<String> command = new ArrayList<>(List.of(compiler));
        if (vulkan) {
            command.addAll(List.of("-V", "--auto-map-bindings", "--auto-map-locations", "-o", file + ".spv"));
        }
        command.add(file.toString());
        try {
            Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            int exit = process.waitFor();
            List<String> errors = output.lines().map(line -> errorOf(line, assembly)).filter(Objects::nonNull).toList();
            return exit == 0 || !errors.isEmpty() ? errors
                : List.of(COMPILER + " exited " + exit + ": " + output.trim() + " (" + assembly.stage.named() + ")");
        } catch (IOException fault) {
            throw new UncheckedIOException(fault);
        } catch (InterruptedException fault) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(fault);
        }
    }

    /** A line of the compiler's as an error at its line of the shader, or null for any other line. */
    private static String errorOf(String line, Assembly assembly) {
        Matcher error = ERROR.matcher(line);
        if (!error.find() || line.contains(TERMINATED)) {
            return null;
        }
        String origin = assembly.originOf(Integer.parseInt(error.group(1)));
        return origin + ": " + line.substring(error.end()).trim() + " (" + assembly.stage.named() + ")";
    }

    /** The compiler's path; skips the test where it is missing, but fails in CI, which installs it. */
    private static String compiler() {
        String given = System.getenv("GLSLANG_VALIDATOR");
        if (given != null && !given.isBlank()) {
            return given;
        }
        for (String folder : System.getenv().getOrDefault("PATH", "").split(File.pathSeparator)) {
            if (!folder.isEmpty() && new File(folder, COMPILER).canExecute()) {
                return new File(folder, COMPILER).getPath();
            }
        }
        if (System.getenv("CI") != null) {
            fail(COMPILER + " is missing: CI installs glslang-tools before the build");
        }
        return abort(COMPILER + " is not installed (brew install glslang), so no shader is compiled");
    }

    private static Assembly assemble(Stage stage) throws IOException {
        Assembly assembly = new Assembly(stage);
        read(stage.path(), stage.shader() + stage.extension(), true, assembly);
        return assembly;
    }

    private static void read(String path, String origin, boolean first, Assembly into) throws IOException {
        String[] source = ShaderDeclarations.resource(path).split("\n", -1);
        for (int at = 0; at < source.length; at++) {
            readLine(source[at], origin + ":" + (at + 1), first, into);
        }
    }

    /** A line read in: an import's file in its place, once, and the first file's version followed by the defines. */
    private static void readLine(String line, String origin, boolean first, Assembly into) throws IOException {
        Matcher imports = IMPORT.matcher(line);
        if (imports.find()) {
            String namespace = imports.group(1) == null ? "minecraft" : imports.group(1);
            String include = namespace + ":" + imports.group(2);
            if (into.imported.add(include)) {
                read("/assets/" + namespace + "/shaders/include/" + imports.group(2), include, false, into);
            }
        } else if (VERSION.matcher(line).find()) {
            into.add(first ? line : "// " + line, origin);
            if (first) {
                into.addDefines();
            }
        } else {
            into.add(line, origin);
        }
    }
}
