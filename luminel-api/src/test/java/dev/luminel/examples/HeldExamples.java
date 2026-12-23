package dev.luminel.examples;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The Java examples of the README and the guide, and whether each is held verbatim in this package; the build names
 * the documents and this folder in system properties.
 */
final class HeldExamples {
    /** A Java example in a document: what lies between its opening fence and its closing one. */
    private static final Pattern JAVA_EXAMPLE = Pattern.compile("```java\n(.*?)```", Pattern.DOTALL);

    private HeldExamples() {
    }

    /** The Java examples in the document whose path the system property of that name gives. */
    static List<String> in(String documentProperty) throws IOException {
        Matcher examples = JAVA_EXAMPLE.matcher(read(Path.of(System.getProperty(documentProperty))));
        List<String> found = new ArrayList<>();
        while (examples.find()) {
            found.add(examples.group(1));
        }
        return found;
    }

    /** Those of the examples that no Java source in this package holds verbatim. */
    static List<String> notHeld(List<String> examples) throws IOException {
        List<String> sources = sources(Path.of(System.getProperty("luminel.examples")));
        return examples.stream().filter(example -> sources.stream().noneMatch(source -> source.contains(example)))
            .toList();
    }

    /** The Java sources in a folder. */
    private static List<String> sources(Path folder) throws IOException {
        List<String> sources = new ArrayList<>();
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                sources.add(read(file));
            }
        }
        return sources;
    }

    /** A file's text, its lines ending alike however git checked it out. */
    private static String read(Path file) throws IOException {
        return Files.readString(file).replace("\r\n", "\n");
    }
}
