package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The API's classes as compiled, which are what the luminel-api jar holds: every class they name is Java's, JOML's or
 * the API's own, and no text in them names Minecraft or a loader, so one jar serves every version and loader and a
 * mod compiling against it pulls in nothing of the game's. The source check refuses such names in the sources; this
 * reads what the compiler made of them.
 */
class ApiPurityTest {
    /** The packages, as class files spell them, that the API's classes may name. */
    private static final List<String> ALLOWED = List.of("java/", "org/joml/", "dev/luminel/api/");
    /** Names of Minecraft's and the loaders' packages, as class files spell them, which no text may hold. */
    private static final List<String> FORBIDDEN = List.of("net/minecraft", "com/mojang", "net/neoforged",
        "net/minecraftforge", "net/fabricmc", "org/quiltmc");
    /** The fewest classes the API has, so that a scan of nothing does not pass. */
    private static final int FEWEST_CLASSES = 10;
    /** The constant pool's tags this reads: text and class entries. */
    private static final int UTF8 = 1;
    private static final int CLASS = 7;

    @Test
    void theApiNamesNothingButJavaJomlAndItself() throws IOException, URISyntaxException {
        List<Path> classes = apiClasses();
        assertTrue(classes.size() >= FEWEST_CLASSES, "found " + classes.size() + " classes");
        List<String> strays = new ArrayList<>();
        for (Path file : classes) {
            Pool pool = read(file);
            pool.classes.stream().filter(ApiPurityTest::outsideTheAllowed)
                .forEach(name -> strays.add(file.getFileName() + ": " + name));
            pool.texts.stream().filter(ApiPurityTest::namesTheGame)
                .forEach(text -> strays.add(file.getFileName() + ": " + text));
        }
        assertEquals(List.of(), strays);
    }

    /** The API's class files, from where its classes were compiled. */
    private static List<Path> apiClasses() throws IOException, URISyntaxException {
        Path root = Path.of(LuminelApi.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        try (Stream<Path> files = Files.walk(root.resolve("dev/luminel/api"))) {
            return files.filter(file -> file.toString().endsWith(".class")).sorted().toList();
        }
    }

    private static boolean outsideTheAllowed(String name) {
        String element = name.replaceFirst("^\\[+L?", "");
        return element.contains("/") && ALLOWED.stream().noneMatch(element::startsWith);
    }

    private static boolean namesTheGame(String text) {
        return FORBIDDEN.stream().anyMatch(text::contains);
    }

    /** A class file's constant pool: the classes it names and every text in it. */
    private record Pool(List<String> classes, List<String> texts) {
    }

    private static Pool read(Path file) throws IOException {
        try (InputStream stream = Files.newInputStream(file); DataInputStream in = new DataInputStream(stream)) {
            in.skipBytes(8);
            int count = in.readUnsignedShort();
            String[] texts = new String[count];
            List<Integer> classIndices = new ArrayList<>();
            for (int index = 1; index < count; index++) {
                int tag = in.readUnsignedByte();
                index += readConstant(in, tag, index, texts, classIndices);
            }
            List<String> classes = classIndices.stream().map(at -> texts[at]).toList();
            return new Pool(classes, Stream.of(texts).filter(text -> text != null).toList());
        }
    }

    /**
     * Reads one constant after its tag, as the JVM specification lays them out (section 4.4), keeping a text or a
     * class's name's index and skipping the rest by their sizes; how many more slots it takes, as long and double
     * constants (tags 5 and 6) take two.
     */
    private static int readConstant(DataInputStream in, int tag, int index, String[] texts, List<Integer> classes)
        throws IOException {
        switch (tag) {
            case UTF8 -> texts[index] = in.readUTF();
            case CLASS -> classes.add(in.readUnsignedShort());
            case 5, 6 -> {
                in.skipBytes(8);
                return 1;
            }
            case 3, 4, 9, 10, 11, 12, 17, 18 -> in.skipBytes(4);
            case 15 -> in.skipBytes(3);
            case 8, 16, 19, 20 -> in.skipBytes(2);
            default -> throw new IOException("Unknown constant tag " + tag);
        }
        return 0;
    }
}
