package dev.luminel.packs;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The patched copies of the player's shader packs: for each zip in the shaderpacks folder that is exactly a release a
 * patch is for, a folder beside it ({@link #SUFFIX} added) holding the pack with the patch's edits, the patch's own
 * files and Luminel's include. The zip is only read. A copy's note holds the fingerprint of the patch and include it
 * was made with, and only a changed fingerprint rewrites it.
 */
public final class PackCopies {
    /** What a copy's name adds to its zip's name without ".zip". */
    public static final String SUFFIX = " + Luminel";
    /** The include's path in a copy, from which the patches' own files include it. */
    public static final String INCLUDE_PATH = "shaders/luminel/luminel.glsl";
    /** The note at the root of each copy, saying what it is and holding its fingerprint. */
    public static final String NOTE = "luminel-patch.txt";
    /** How copies are written, part of every fingerprint: one more whenever this class writes them differently. */
    private static final int COPY_FORMAT = 1;
    /** How the note names the fingerprint. */
    private static final String FINGERPRINT = "fingerprint=";
    private static final String ZIP = ".zip";

    private final List<PackPatch> patches;
    private final byte[] include;
    private final Consumer<String> log;

    /** Copies made with these patches and this text of Luminel's include, saying what they do to the log given. */
    public PackCopies(List<PackPatch> patches, byte[] include, Consumer<String> log) {
        this.patches = List.copyOf(patches);
        this.include = include.clone();
        this.log = log;
    }

    /** Brings every pack's copy in a folder up to date, each apart; the names of the copies written now. */
    public List<String> update(Path shaderpacks) {
        List<String> written = new ArrayList<>();
        for (Path zip : zipsIn(shaderpacks)) {
            try {
                updateFrom(zip).ifPresent(written::add);
            } catch (UncheckedIOException e) {
                log.accept("Could not bring " + zip.getFileName() + "'s copy up to date: " + e.getMessage());
            }
        }
        return written;
    }

    /** The zips in a folder, by name; none when there is no such folder or it cannot be read. */
    private List<Path> zipsIn(Path folder) {
        if (!Files.isDirectory(folder)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(Files::isRegularFile)
                .filter(file -> file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(ZIP)).sorted().toList();
        } catch (IOException | UncheckedIOException e) {
            log.accept("Could not read " + folder + ": " + e.getMessage());
            return List.of();
        }
    }

    /** Brings one zip's copy up to date when the zip is a release a patch is for; the copy's name when written now. */
    private Optional<String> updateFrom(Path zip) {
        Optional<PackPatch> patch = patchFor(zip);
        if (patch.isEmpty()) {
            return Optional.empty();
        }
        Path copy = zip.resolveSibling(copyName(zip.getFileName().toString()));
        String fingerprint = fingerprint(patch.get());
        Optional<String> made = fingerprintOf(copy);
        if (made.isPresent() && made.get().equals(fingerprint)) {
            return Optional.empty();
        }
        if (made.isEmpty() && Files.exists(copy)) {
            log.accept(copy.getFileName() + " is not a copy Luminel for Shader Packs wrote, so " + zip.getFileName()
                + " gets none: move it away to have one");
            return Optional.empty();
        }
        try {
            write(zip, patch.get(), copy, fingerprint);
        } catch (IOException | PackPatch.Mismatch e) {
            log.accept("Could not write " + copy.getFileName() + " from " + zip.getFileName() + ": " + e.getMessage());
            return Optional.empty();
        }
        log.accept("Wrote " + copy.getFileName() + ", " + patch.get().title() + " with Luminel's lights, from "
            + zip.getFileName() + ": pick it in Iris's list of shader packs");
        return Optional.of(copy.getFileName().toString());
    }

    /** The name of the copy of a zip by that name. */
    public static String copyName(String zipName) {
        return zipName.substring(0, zipName.length() - ZIP.length()) + SUFFIX;
    }

    /** The patch for a zip that is exactly its release, by size then SHA-256; another release is logged. */
    private Optional<PackPatch> patchFor(Path zip) {
        String name = zip.getFileName().toString();
        try {
            long size = Files.size(zip);
            List<PackPatch> sized = patches.stream().filter(patch -> patch.zipSize() == size).toList();
            String sha256 = sized.isEmpty() ? "" : sha256(zip);
            Optional<PackPatch> exact = sized.stream().filter(patch -> patch.zipSha256().equals(sha256)).findFirst();
            if (exact.isPresent()) {
                return exact;
            }
        } catch (IOException e) {
            log.accept("Could not read " + name + ": " + e.getMessage());
            return Optional.empty();
        }
        patches.stream().filter(patch -> patch.namedBy(name)).findFirst().ifPresent(patch -> log.accept(name
            + " is not " + patch.title() + ", the release Luminel for Shader Packs patches, so it gets no copy"));
        return Optional.empty();
    }

    /** A copy's fingerprint: the SHA-256 of the copy format, the patch's file and the include, in hexadecimal. */
    private String fingerprint(PackPatch patch) {
        MessageDigest digest = sha256Digest();
        digest.update(Integer.toString(COPY_FORMAT).getBytes(StandardCharsets.UTF_8));
        digest.update(patch.source());
        digest.update(include);
        return HexFormat.of().formatHex(digest.digest());
    }

    /** The fingerprint a copy's note holds, or none when there is no copy, no note or no fingerprint in it. */
    private static Optional<String> fingerprintOf(Path copy) {
        Path note = copy.resolve(NOTE);
        if (!Files.isRegularFile(note)) {
            return Optional.empty();
        }
        try (Stream<String> lines = Files.lines(note, StandardCharsets.UTF_8)) {
            return lines.filter(line -> line.startsWith(FINGERPRINT)).map(line -> line.substring(FINGERPRINT.length()))
                .findFirst();
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    /** Writes a copy whole beside its place, then moves it in, so a half-written copy never stands in Iris's list. */
    private void write(Path zip, PackPatch patch, Path copy, String fingerprint) throws IOException,
        PackPatch.Mismatch {
        Path partial = Files.createTempDirectory(copy.toAbsolutePath().getParent(), ".luminel-");
        try {
            unpack(zip, patch, partial);
            for (PackPatch.NewFile file : patch.added()) {
                writeFile(inside(partial, file.path()), file.text().getBytes(StandardCharsets.UTF_8));
            }
            writeFile(inside(partial, INCLUDE_PATH), include);
            writeFile(partial.resolve(NOTE), note(zip, patch, fingerprint).getBytes(StandardCharsets.UTF_8));
            install(partial, copy);
        } finally {
            deleteTree(partial);
        }
    }

    /** Keeps the previous copy recoverable until the replacement is in place. */
    private void install(Path partial, Path copy) throws IOException {
        if (!Files.exists(copy)) {
            Files.move(partial, copy);
            return;
        }
        if (fingerprintOf(copy).isEmpty()) {
            throw new IOException("Another folder appeared at " + copy);
        }
        Path backup = partial.resolveSibling(partial.getFileName() + ".previous");
        Files.move(copy, backup);
        try {
            Files.move(partial, copy);
        } catch (IOException failed) {
            try {
                Files.move(backup, copy);
            } catch (IOException restore) {
                failed.addSuppressed(restore);
                throw new IOException("Previous copy preserved at " + backup, failed);
            }
            throw failed;
        }
        try {
            deleteTree(backup);
        } catch (IOException | UncheckedIOException cleanup) {
            log.accept("Installed " + copy + " but could not clean up " + backup + ": " + cleanup.getMessage());
        }
    }

    /** Unpacks a zip into a folder, making the patch's edits in the files it changes, each of which it must hold. */
    private static void unpack(Path zip, PackPatch patch, Path into) throws IOException, PackPatch.Mismatch {
        Set<String> unedited = new LinkedHashSet<>(patch.editedPaths());
        try (ZipFile pack = new ZipFile(zip.toFile())) {
            for (ZipEntry entry : pack.stream().filter(entry -> !entry.isDirectory()).toList()) {
                byte[] bytes = readEntry(pack, entry);
                String path = entry.getName();
                boolean edited = unedited.remove(path);
                writeFile(inside(into, path), edited ? editedText(patch, path, bytes) : bytes);
            }
        }
        if (!unedited.isEmpty()) {
            throw new PackPatch.Mismatch("the pack has no " + String.join(", ", unedited));
        }
    }

    private static byte[] readEntry(ZipFile pack, ZipEntry entry) throws IOException {
        try (InputStream in = pack.getInputStream(entry)) {
            return in.readAllBytes();
        }
    }

    private static byte[] editedText(PackPatch patch, String path, byte[] bytes) throws PackPatch.Mismatch {
        return patch.edit(path, new String(bytes, StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8);
    }

    /** A path within a folder; one that would lead out of it, as a crafted zip's entry could, is refused. */
    private static Path inside(Path folder, String path) throws IOException {
        Path resolved = folder.resolve(path).normalize();
        if (!resolved.startsWith(folder.normalize())) {
            throw new IOException("the entry " + path + " leads out of the pack");
        }
        return resolved;
    }

    private static void writeFile(Path file, byte[] bytes) throws IOException {
        Files.createDirectories(file.getParent());
        try (OutputStream out = Files.newOutputStream(file)) {
            out.write(bytes);
        }
    }

    /** The note a copy carries: what it is, where it came from, and its fingerprint. */
    private static String note(Path zip, PackPatch patch, String fingerprint) {
        return "# " + patch.title() + " with Luminel's lights, written by Luminel for Shader Packs from "
            + zip.getFileName() + "\n# beside it, which it never changes. It is written again whenever its patch or "
            + "Luminel's shader-pack\n# contract changes, so changes made here are lost; tell Luminel, not the pack's "
            + "authors, of any fault in it.\n" + FINGERPRINT + fingerprint + "\n";
    }

    /** Deletes a folder and all it holds, if it is there. */
    private static void deleteTree(Path folder) throws IOException {
        if (!Files.exists(folder)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(folder)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }

    private static String sha256(Path file) throws IOException {
        MessageDigest digest = sha256Digest();
        try (InputStream in = new DigestInputStream(Files.newInputStream(file), digest)) {
            in.transferTo(OutputStream.nullOutputStream());
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static MessageDigest sha256Digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("every Java has SHA-256", e);
        }
    }
}
