package dev.luminel.lightfiles;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.tags.TagKey;

/**
 * Lights as files list them, by the id or tag ("#" before it) they are for, the entry of the first file that has one
 * kept: an id takes its own entry, else that of the first tag written that holds it.
 *
 * @param <R> a light as written
 */
final class ListedLights<R> {
    private final Map<String, List<R>> byKey = new LinkedHashMap<>();
    /** The tags listed, in the order they are asked. */
    private final List<String> tags;

    /** The entries of those files' lists, the first asked first. */
    ListedLights(List<Map<String, List<R>>> lists) {
        lists.forEach(list -> list.forEach(byKey::putIfAbsent));
        tags = byKey.keySet().stream().filter(key -> key.startsWith(LightFile.TAG)).toList();
    }

    boolean none() {
        return byKey.isEmpty();
    }

    /** The ids and tags listed. */
    Set<String> keys() {
        return byKey.keySet();
    }

    /**
     * The entry of an id, else of the first tag written among those it is {@code held} in ("#" before each), else of
     * {@code otherwise} if not null; null for none.
     */
    List<R> of(String id, Supplier<Set<String>> held, String otherwise) {
        List<R> rules = byKey.get(id);
        if (rules == null && !tags.isEmpty()) {
            Set<String> names = held.get();
            rules = tags.stream().filter(names::contains).findFirst().map(byKey::get).orElse(null);
        }
        return rules == null && otherwise != null ? byKey.get(otherwise) : rules;
    }

    /** The tags a thing is in, as files name them: "#" and the tag's id. */
    static <T> Set<String> names(Stream<TagKey<T>> tags) {
        return tags.map(tag -> LightFile.TAG + tag.location()).collect(Collectors.toSet());
    }
}
