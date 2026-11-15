package dev.luminel.packs;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A patch for one release of one shader pack: what to change in which of its files so that the pack lights its world
 * with Luminel's lights itself, as Luminel's shader-pack contract asks (docs/shader-packs.md in Luminel's repository),
 * and the release's zip by its size and SHA-256, so that it is only ever made on that exact release. It carries only
 * what is put in and where, the pack's own text only as far as an anchor needs it (whole lines, found exactly once in
 * their file), never the pack's code. Each is read from a small text file of its own, in {@code patches/} beside this
 * class:
 *
 * <pre>
 * pack Photon                        the pack's name, as its zips are named
 * release v1.4                       the release
 * zip 3857333 da0929b3...            the release's zip: its size in bytes and its SHA-256
 * add shaders/luminel/photon.glsl    a file the patch adds, its lines following
 * in shaders/shaders.properties      the file the edits after it change
 * append                             lines added at the end of that file
 * before, after or replace           an anchor's lines, then insert (with, for replace) and the lines put there
 * </pre>
 *
 * Every line of text, an anchor's or one put in, starts with "| " (or is "|" alone, a blank line), so that indentation
 * and blank lines are kept exactly; other lines starting with # are comments, and blank lines between are skipped.
 */
public final class PackPatch {
    /** The patches this jar ships, each one release of a pack, by their files in patches/ beside this class. */
    private static final List<String> SHIPPED = List.of("photon-v1.4.patch", "makeup-ultra-fast-9.6.patch");
    /** What starts a line of text in a patch, and the same line blank. */
    private static final String TEXT = "| ";
    private static final String BLANK_TEXT = "|";

    private final String name;
    private final String release;
    private final long zipSize;
    private final String zipSha256;
    private final List<NewFile> added;
    private final List<Edit> edits;
    private final byte[] source;

    private PackPatch(String name, String release, long zipSize, String zipSha256, List<NewFile> added,
        List<Edit> edits, byte[] source) {
        this.name = name;
        this.release = release;
        this.zipSize = zipSize;
        this.zipSha256 = zipSha256;
        this.added = List.copyOf(added);
        this.edits = List.copyOf(edits);
        this.source = source.clone();
    }

    /** The patches this jar ships, read from its own files; a file missing or malformed is a fault of the jar's. */
    public static List<PackPatch> shipped() {
        return SHIPPED.stream().map(PackPatch::shippedPatch).toList();
    }

    private static PackPatch shippedPatch(String file) {
        try (InputStream in = PackPatch.class.getResourceAsStream("patches/" + file)) {
            if (in == null) {
                throw new IllegalStateException("the jar lacks its patch " + file);
            }
            return read(file, in.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException("could not read the patch " + file, e);
        }
    }

    /** A patch from its file's bytes, UTF-8 text; a malformed one throws, naming the file and line. */
    public static PackPatch read(String file, byte[] bytes) {
        Lines lines = new Lines(file, new String(bytes, StandardCharsets.UTF_8).split("\n", -1));
        Parts parts = new Parts();
        for (String directive = lines.nextDirective(); directive != null; directive = lines.nextDirective()) {
            parts.take(directive, lines);
        }
        if (parts.name == null || parts.release == null || parts.zipSha256 == null) {
            throw lines.fault("a patch names its pack, release and zip");
        }
        return new PackPatch(parts.name, parts.release, parts.zipSize, parts.zipSha256, parts.added, parts.edits,
            bytes);
    }

    /** The pack and release, as the log names them. */
    public String title() {
        return name + " " + release;
    }

    /** The size in bytes of the release's zip, as its makers published it. */
    public long zipSize() {
        return zipSize;
    }

    /** The SHA-256 of the release's zip, in lower-case hexadecimal. */
    public String zipSha256() {
        return zipSha256;
    }

    /** The files the patch adds to a copy. */
    public List<NewFile> added() {
        return added;
    }

    /** The patch's edits, in the order they are made. */
    public List<Edit> edits() {
        return edits;
    }

    /** The paths of the pack's files the patch edits, each once, in the order first edited. */
    public Set<String> editedPaths() {
        Set<String> paths = new LinkedHashSet<>();
        edits.forEach(edit -> paths.add(edit.path()));
        return paths;
    }

    /** The patch file's own bytes, by which a copy knows whether it was made with this patch. */
    public byte[] source() {
        return source.clone();
    }

    /**
     * Whether a file's name names this pack, its letters and digits holding the pack's in order, whatever the case and
     * punctuation: "MakeUp-UltraFast-9.6.zip" names MakeUp Ultra Fast.
     */
    public boolean namedBy(String fileName) {
        return lettersAndDigits(fileName).contains(lettersAndDigits(name));
    }

    private static String lettersAndDigits(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    /** A file's text with every edit of this patch to it made, in order; a missing or doubled anchor throws. */
    public String edit(String path, String text) throws Mismatch {
        List<String> lines = new ArrayList<>(Arrays.asList(text.split("\n", -1)));
        for (Edit edit : edits) {
            if (edit.path().equals(path)) {
                edit.makeIn(lines);
            }
        }
        return String.join("\n", lines);
    }

    /** A file a patch adds to a copy, by its path in the pack, and its text. */
    public record NewFile(String path, String text) {
    }

    /** Where an edit puts its lines: before its anchor, after it, in its place, or at the end of the file. */
    public enum Place {
        BEFORE, AFTER, REPLACE, END
    }

    /**
     * One change to one of a pack's files: the lines put in, and where, by the lines of the anchor they go by (none at
     * the end of the file), each line whole.
     */
    public record Edit(String path, Place place, List<String> anchor, List<String> lines) {
        public Edit {
            anchor = List.copyOf(anchor);
            lines = List.copyOf(lines);
        }

        /** Makes this edit in a file's lines, the last empty when the file ends with a line break. */
        void makeIn(List<String> fileLines) throws Mismatch {
            if (place == Place.END) {
                boolean endsWithBreak = fileLines.get(fileLines.size() - 1).isEmpty();
                fileLines.addAll(endsWithBreak ? fileLines.size() - 1 : fileLines.size(), lines);
                if (!endsWithBreak) {
                    fileLines.add("");
                }
                return;
            }
            int at = anchorIn(fileLines);
            switch (place) {
                case BEFORE -> fileLines.addAll(at, lines);
                case AFTER -> fileLines.addAll(at + anchor.size(), lines);
                default -> {
                    fileLines.subList(at, at + anchor.size()).clear();
                    fileLines.addAll(at, lines);
                }
            }
        }

        /** Where the anchor's lines start in a file's lines: they must be there, and only once. */
        private int anchorIn(List<String> fileLines) throws Mismatch {
            int found = -1;
            int count = 0;
            for (int at = 0; at + anchor.size() <= fileLines.size(); at++) {
                if (fileLines.subList(at, at + anchor.size()).equals(anchor)) {
                    found = at;
                    count++;
                }
            }
            if (count != 1) {
                throw new Mismatch(path + " holds the anchor \"" + anchor.get(0).strip() + "\" "
                    + (count == 0 ? "nowhere" : count + " times"));
            }
            return found;
        }
    }

    /** A pack's file is not as a patch expects: an anchor is missing or found more than once, or the file is. */
    public static final class Mismatch extends Exception {
        public Mismatch(String message) {
            super(message);
        }
    }

    /** A patch file's lines, read in turn, with what to say of a line that is not as it should be. */
    private static final class Lines {
        private final String file;
        private final String[] lines;
        private int at;

        Lines(String file, String[] lines) {
            this.file = file;
            this.lines = lines;
        }

        /** The next directive, past comments and blank lines; null at the end. A line of text here is a fault. */
        String nextDirective() {
            while (at < lines.length && (lines[at].isBlank() || lines[at].startsWith("#"))) {
                at++;
            }
            if (at == lines.length) {
                return null;
            }
            if (lines[at].startsWith(BLANK_TEXT)) {
                throw fault("text where a directive belongs");
            }
            return lines[at++];
        }

        /** The lines of text next, at least one, each without its "| ". */
        List<String> text() {
            List<String> text = new ArrayList<>();
            while (at < lines.length && lines[at].startsWith(BLANK_TEXT)) {
                text.add(textOf(lines[at++]));
            }
            if (text.isEmpty()) {
                throw fault("lines of text, each starting with \"| \", belong here");
            }
            return text;
        }

        private String textOf(String line) {
            if (line.equals(BLANK_TEXT)) {
                return "";
            }
            if (!line.startsWith(TEXT)) {
                throw fault("a line of text starts with \"| \"");
            }
            return line.substring(TEXT.length());
        }

        /** Reads the next directive, which must be the word given. */
        void expect(String word) {
            String directive = nextDirective();
            if (!word.equals(directive)) {
                throw fault("\"" + word + "\" belongs here");
            }
        }

        IllegalArgumentException fault(String what) {
            return new IllegalArgumentException(file + ":" + at + ": " + what);
        }
    }

    /** What a patch file has said so far, directive by directive. */
    private static final class Parts {
        private String name;
        private String release;
        private long zipSize;
        private String zipSha256;
        private String file;
        private final List<NewFile> added = new ArrayList<>();
        private final List<Edit> edits = new ArrayList<>();

        /** Takes one directive, with the lines that follow it. */
        void take(String directive, Lines lines) {
            int space = directive.indexOf(' ');
            String word = space < 0 ? directive : directive.substring(0, space);
            String rest = space < 0 ? "" : directive.substring(space + 1).strip();
            switch (word) {
                case "pack" -> name = rest;
                case "release" -> release = rest;
                case "zip" -> zip(rest, lines);
                case "add" -> added.add(new NewFile(rest, String.join("\n", lines.text()) + "\n"));
                case "in" -> file = rest;
                case "append" -> edits.add(new Edit(file(lines), Place.END, List.of(), lines.text()));
                case "before", "after", "replace" -> edits.add(anchored(Place.valueOf(word.toUpperCase(Locale.ROOT)),
                    lines));
                default -> throw lines.fault("no such directive: " + word);
            }
        }

        private void zip(String rest, Lines lines) {
            String[] sizeAndHash = rest.split(" +");
            if (sizeAndHash.length != 2 || !sizeAndHash[1].matches("[0-9a-f]{64}")) {
                throw lines.fault("zip takes the zip's size in bytes and its SHA-256");
            }
            zipSize = Long.parseLong(sizeAndHash[0]);
            zipSha256 = sizeAndHash[1];
        }

        private Edit anchored(Place place, Lines lines) {
            String path = file(lines);
            List<String> anchor = lines.text();
            lines.expect(place == Place.REPLACE ? "with" : "insert");
            return new Edit(path, place, anchor, lines.text());
        }

        /** The file the edits change now, which an earlier "in" must have named. */
        private String file(Lines lines) {
            if (file == null) {
                throw lines.fault("an edit comes after \"in\" names its file");
            }
            return file;
        }
    }
}
