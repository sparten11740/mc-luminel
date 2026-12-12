package dev.luminel.packs;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Comparator;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.Stream;

/** One private workspace per pack write. A locked note names the destination before any pack data is written. */
final class PackStaging {
    private static final String PREFIX = ".luminel-";
    private static final String NOTE = "luminel-stage-v1";
    private static final String PARTIAL = "partial";
    private static final String PREVIOUS = "previous";
    /** Closing even a second channel to a locked marker can release the process's lock on Unix. */
    private static final Set<Path> ACTIVE = ConcurrentHashMap.newKeySet();

    private PackStaging() {
    }

    /** Writes the new copy into the empty directory provided. */
    interface Writer {
        void write(Path partial) throws IOException, PackPatch.Mismatch;
    }

    static void install(Path copy, Writer writer, Consumer<String> log) throws IOException, PackPatch.Mismatch {
        Path folder = Files.createTempDirectory(copy.toAbsolutePath().getParent(), PREFIX).toRealPath();
        Path partial = folder.resolve(PARTIAL);
        Path backup = folder.resolve(PREVIOUS);
        ACTIVE.add(folder);
        try (FileChannel note = FileChannel.open(folder.resolve(NOTE), StandardOpenOption.CREATE_NEW,
            StandardOpenOption.WRITE); FileLock lock = note.lock()) {
            new DataOutputStream(Channels.newOutputStream(note)).writeUTF(copy.getFileName().toString());
            writer.write(Files.createDirectory(partial));
            if (Files.exists(copy, LinkOption.NOFOLLOW_LINKS)) {
                if (!owned(copy)) {
                    throw new IOException("Another folder appeared at " + copy);
                }
                Files.move(copy, backup);
            }
            try {
                Files.move(partial, copy);
            } catch (IOException failed) {
                if (Files.exists(backup)) {
                    try {
                        Files.move(backup, copy);
                    } catch (IOException restore) {
                        failed.addSuppressed(restore);
                        throw new IOException("Previous copy preserved at " + backup, failed);
                    }
                }
                throw failed;
            }
        } finally {
            ACTIVE.remove(folder);
            recover(folder, log);
        }
    }

    static void recoverAll(Path parent, Consumer<String> log) {
        if (!Files.isDirectory(parent)) {
            return;
        }
        try (Stream<Path> entries = Files.list(parent)) {
            entries.filter(file -> file.getFileName().toString().startsWith(PREFIX))
                .forEach(file -> recover(file, log));
        } catch (IOException | UncheckedIOException e) {
            log.accept("Could not check unfinished shader pack copies in " + parent + ": " + e.getMessage());
        }
    }

    private static void recover(Path folder, Consumer<String> log) {
        Path marker = folder.resolve(NOTE);
        if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)
            || !Files.isRegularFile(marker, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try {
            Path key = folder.toRealPath();
            if (!ACTIVE.add(key)) {
                return;
            }
            try {
                if (recoverLocked(folder, marker)) {
                    Files.deleteIfExists(marker);
                    Files.deleteIfExists(folder);
                }
            } finally {
                ACTIVE.remove(key);
            }
        } catch (OverlappingFileLockException active) {
            // Another writer in this VM still owns it.
        } catch (IOException | UncheckedIOException | InvalidPathException e) {
            log.accept("Could not recover " + folder + ": " + e.getMessage());
        }
    }

    /** Leave an active write and any backup whose destination is in doubt for a later run. */
    private static boolean recoverLocked(Path folder, Path marker) throws IOException {
        try (FileChannel note = FileChannel.open(marker, StandardOpenOption.READ, StandardOpenOption.WRITE,
            LinkOption.NOFOLLOW_LINKS); FileLock lock = note.tryLock()) {
            if (lock == null) {
                return false;
            }
            Path name = Path.of(new DataInputStream(Channels.newInputStream(note)).readUTF());
            if (!name.equals(name.getFileName()) || !name.toString().endsWith(PackCopies.SUFFIX)) {
                return false;
            }
            Path copy = folder.resolveSibling(name);
            Path backup = folder.resolve(PREVIOUS);
            Path partial = folder.resolve(PARTIAL);
            if (Files.exists(backup, LinkOption.NOFOLLOW_LINKS)) {
                if (!owned(backup)) {
                    return false;
                }
                if (Files.notExists(copy, LinkOption.NOFOLLOW_LINKS)) {
                    Files.move(backup, copy);
                } else if (Files.notExists(partial, LinkOption.NOFOLLOW_LINKS) && owned(copy)) {
                    // A second interruption during deletion must not require the old fingerprint again.
                    Files.move(backup, partial);
                } else {
                    throw new IOException("Previous copy preserved at " + backup);
                }
            }
            deleteTree(partial);
            return true;
        }
    }

    private static boolean owned(Path copy) {
        return PackCopies.fingerprintOf(copy).isPresent();
    }

    private static void deleteTree(Path folder) throws IOException {
        if (Files.notExists(folder, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(folder)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }
}
