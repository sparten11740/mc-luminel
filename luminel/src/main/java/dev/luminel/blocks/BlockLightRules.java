package dev.luminel.blocks;

import dev.luminel.render.LightRules;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * The block lights of the resource packs in use, by block state: a block takes the entry of its id, else that of the
 * first tag written that holds it, from the first file that has that entry, and a state the first light of the entry
 * that holds for it. Each state is worked out once and kept, until the level changes, as tags come with the level.
 */
public final class BlockLightRules {
    /** The lights of no pack. */
    public static final BlockLightRules NONE = new BlockLightRules(List.of());

    /** The lights by block id or tag ("#" before it), tags in the order they are asked. */
    private final Map<String, List<BlockLightRule>> byKey = new LinkedHashMap<>();
    private final List<String> tags;
    /** Each state asked about, with its light if it has one. */
    private final Map<BlockState, Optional<StateLight>> states = new IdentityHashMap<>();

    /** The lights of those files, the first asked first. */
    BlockLightRules(List<BlockLightFile> files) {
        files.forEach(file -> file.lights.forEach(byKey::putIfAbsent));
        tags = byKey.keySet().stream().filter(key -> key.startsWith(BlockLightFile.TAG)).toList();
    }

    /** Whether no pack lists a block. */
    public boolean none() {
        return byKey.isEmpty();
    }

    /** How many blocks and tags the packs list. */
    public int listed() {
        return byKey.size();
    }

    /** The block ids listed that name no block of this game, as a pack for other versions or absent mods lists. */
    Set<String> unknown() {
        Set<String> known = new HashSet<>();
        for (Block block : BuiltInRegistries.BLOCK) {
            known.add(id(block));
        }
        return byKey.keySet().stream().filter(key -> !key.startsWith(BlockLightFile.TAG) && !known.contains(key))
            .collect(Collectors.toSet());
    }

    /** The light of a state, or null where it has none. */
    public StateLight of(BlockState state) {
        Optional<StateLight> known = states.get(state);
        if (known == null) {
            known = Optional.ofNullable(lightOf(state));
            states.put(state, known);
        }
        return known.orElse(null);
    }

    /** Forgets the states worked out, as the level and its tags change. */
    public void forgetStates() {
        states.clear();
    }

    private StateLight lightOf(BlockState state) {
        List<BlockLightRule> rules = byKey.get(id(state.getBlock()));
        if (rules == null && !tags.isEmpty()) {
            Set<String> held = BuiltInRegistries.BLOCK.wrapAsHolder(state.getBlock()).tags()
                .map(tag -> BlockLightFile.TAG + tag.location()).collect(Collectors.toSet());
            rules = tags.stream().filter(held::contains).findFirst().map(byKey::get).orElse(null);
        }
        if (rules == null) {
            return null;
        }
        int emission = LightRules.emission(state);
        return rules.stream().map(rule -> rule.forState(name -> property(state, name), emission))
            .filter(light -> light != null).findFirst().orElse(null);
    }

    private static String id(Block block) {
        return BuiltInRegistries.BLOCK.getKey(block).toString();
    }

    /** The value of a state's property by its name, as the game names it, or null where the state has none such. */
    private static String property(BlockState state, String name) {
        for (Property<?> property : state.getProperties()) {
            if (property.getName().equals(name)) {
                return valueName(state, property);
            }
        }
        return null;
    }

    private static <T extends Comparable<T>> String valueName(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }
}
