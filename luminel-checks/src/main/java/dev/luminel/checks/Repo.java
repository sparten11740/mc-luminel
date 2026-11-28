package dev.luminel.checks;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The repository's files as the checks read them, by their paths from its root with forward slashes: those git tracks
 * or would add where the root is a clone, and every file under it where it is a copy, as the pre-commit hook makes of
 * what is staged.
 */
final class Repo {
    /** The planted mistakes the tests prove the rules on, which the repository's own run leaves to them. */
    static final String PLANTED = "luminel-checks/src/test/resources/planted/";
    /** Folders a copy is walked without: git's, Gradle's and the game's outputs. */
    private static final Set<String> UNWALKED = Set.of(".git", ".gradle", "build", "run", "node_modules", ".idea");

    private final Path root;
    private final List<String> files;
    private final Map<String, String> texts = new HashMap<>();

    private Repo(Path root, List<String> files) {
        this.root = root;
        this.files = files;
    }

    /** The repository at {@code root}. */
    static Repo at(Path root) {
        List<String> listed = Files.exists(root.resolve(".git")) ? gitFiles(root) : null;
        List<String> files = listed != null ? listed : walked(root);
        return new Repo(root, files.stream().filter(path -> !path.startsWith(PLANTED)).sorted().toList());
    }

    /** Every file checked, by its path. */
    List<String> files() {
        return files;
    }

    /** The files whose names end with one of these, as {@code ".java"}. */
    Stream<String> endingWith(String... endings) {
        return files.stream().filter(path -> Stream.of(endings).anyMatch(path::endsWith));
    }

    /** Whether the repository holds this file. */
    boolean has(String path) {
        return Files.isRegularFile(root.resolve(path));
    }

    /** A file's text, its line breaks as LF. */
    String text(String path) {
        return texts.computeIfAbsent(path, this::read);
    }

    /** A file's lines. */
    List<String> lines(String path) {
        return List.of(text(path).split("\n", -1));
    }

    private String read(String path) {
        try {
            return Files.readString(root.resolve(path), StandardCharsets.UTF_8).replace("\r\n", "\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** What git tracks and would add, or null where git cannot say. */
    private static List<String> gitFiles(Path root) {
        try {
            Process git = new ProcessBuilder("git", "-C", root.toString(), "ls-files", "-z", "--cached", "--others",
                "--exclude-standard").redirectError(ProcessBuilder.Redirect.DISCARD).start();
            String listed = new String(git.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (git.waitFor() != 0) {
                return null;
            }
            return Stream.of(listed.split("\0")).filter(path -> !path.isEmpty())
                .filter(path -> Files.isRegularFile(root.resolve(path))).distinct().toList();
        } catch (IOException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }

    private static List<String> walked(Path root) {
        List<String> found = new ArrayList<>();
        try (Stream<Path> paths = Files.walk(root)) {
            paths.filter(Files::isRegularFile).map(root::relativize).filter(Repo::walkable)
                .forEach(path -> found.add(path.toString().replace('\\', '/')));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return found;
    }

    private static boolean walkable(Path relative) {
        for (Path part : relative) {
            if (UNWALKED.contains(part.toString())) {
                return false;
            }
        }
        return true;
    }
}
