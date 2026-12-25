package dev.luminel.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Every hook into the game finds its place in this node's Minecraft. None is required, so that a player's game starts
 * where another mod has moved one; but a version that moves one would have it do nothing, without a word in the log.
 * Not held: which of several such calls a hook means, the fields a mixin shadows, and the names of the built jar.
 */
class HooksTest {
    /** A method as a hook names it: its owner and what it takes may be left out. */
    private static final Pattern NAMED = Pattern.compile("(?:L([^;]+);)?([^(:]+)(\\(.+)?");
    private static final ClassLoader LOADER = HooksTest.class.getClassLoader();

    @Test
    void everyHookFindsItsPlace() throws IOException {
        List<String> lost = new ArrayList<>();
        List<ClassNode> mixins = mixins();
        for (ClassNode mixin : mixins) {
            for (ClassNode game : targets(mixin)) {
                hooks(mixin).filter(hook -> !injectors(hook).allMatch(injector -> finds(injector, game)))
                    .forEach(hook -> lost.add(mixin.name + "." + hook.name + " in " + game.name));
            }
        }
        assertTrue(mixins.stream().flatMap(HooksTest::hooks).count() > 0, "no hook was read");
        assertEquals(List.of(), lost);
    }

    private static Stream<MethodNode> hooks(ClassNode mixin) {
        return mixin.methods.stream().filter(method -> injectors(method).findAny().isPresent());
    }

    /** The mixins in the config of this node's loader. */
    private static List<ClassNode> mixins() throws IOException {
        URL config = Stream.of("fabric", "neoforge", "forge")
            .map(loader -> LOADER.getResource("luminel." + loader + ".mixins.json"))
            .filter(Objects::nonNull).findFirst().orElseThrow();
        JsonObject read;
        try (Reader text = new InputStreamReader(config.openStream(), StandardCharsets.UTF_8)) {
            read = JsonParser.parseReader(text).getAsJsonObject();
        }
        List<ClassNode> mixins = new ArrayList<>();
        for (JsonElement name : read.getAsJsonArray("client")) {
            mixins.add(read(read.get("package").getAsString().replace('.', '/') + "/" + name.getAsString()));
        }
        return mixins;
    }

    /** The game's classes a mixin goes into, those hidden from it given by name. */
    private static List<ClassNode> targets(ClassNode mixin) throws IOException {
        Map<String, Object> said = values(mixin.invisibleAnnotations.stream()
            .filter(annotation -> annotation.desc.endsWith("/Mixin;")).findFirst().orElseThrow());
        List<ClassNode> targets = new ArrayList<>();
        for (Object target : list(said.get("value"))) {
            targets.add(read(((Type) target).getInternalName()));
        }
        for (Object target : list(said.get("targets"))) {
            targets.add(read(((String) target).replace('.', '/')));
        }
        return targets;
    }

    private static Stream<Map<String, Object>> injectors(MethodNode hook) {
        return Stream.ofNullable(hook.visibleAnnotations).flatMap(List::stream).map(HooksTest::values)
            .filter(said -> said.containsKey("method") && said.containsKey("at"));
    }

    /** Whether a method the injector names is there, and in it each call it is to go beside. */
    private static boolean finds(Map<String, Object> injector, ClassNode game) {
        List<MethodNode> into = game.methods.stream().filter(method -> list(injector.get("method")).stream()
            .anyMatch(named -> names((String) named, game.name, method.name, method.desc))).toList();
        return !into.isEmpty() && list(injector.get("at")).stream()
            .map(at -> (String) values((AnnotationNode) at).get("target"))
            .allMatch(target -> target == null || into.stream().anyMatch(method -> holds(method, target)));
    }

    /** Whether a method makes a call, and only once where the call is named alone, as the hook goes beside each. */
    private static boolean holds(MethodNode method, String target) {
        long calls = StreamSupport.stream(method.instructions.spliterator(), false).filter(step ->
            step instanceof MethodInsnNode call && names(target, call.owner, call.name, call.desc)).count();
        return target.contains("(") ? calls > 0 : calls == 1;
    }

    private static boolean names(String named, String owner, String name, String takes) {
        Matcher parts = NAMED.matcher(named);
        return parts.matches() && (parts.group(1) == null || parts.group(1).equals(owner))
            && parts.group(2).equals(name) && (parts.group(3) == null || parts.group(3).equals(takes));
    }

    private static Map<String, Object> values(AnnotationNode annotation) {
        Map<String, Object> values = new HashMap<>();
        for (int at = 0; annotation.values != null && at < annotation.values.size(); at += 2) {
            values.put((String) annotation.values.get(at), annotation.values.get(at + 1));
        }
        return values;
    }

    private static List<?> list(Object value) {
        return value instanceof List<?> many ? many : value == null ? List.of() : List.of(value);
    }

    private static ClassNode read(String name) throws IOException {
        try (InputStream bytes = LOADER.getResourceAsStream(name + ".class")) {
            ClassNode read = new ClassNode();
            new ClassReader(bytes).accept(read, 0);
            return read;
        }
    }
}
