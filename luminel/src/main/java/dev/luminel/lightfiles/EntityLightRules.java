package dev.luminel.lightfiles;

import dev.luminel.api.Light;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/**
 * The lights the resource packs in use give items and entities (docs/light-files.md): an item or an entity type takes
 * the entry of its id, else that of the first tag written that holds it, else for an entity the entry for every
 * entity, from the first file that has that entry, LambDynamicLights' files asked last. Each item and type is worked
 * out once and kept, until the level changes, as tags come with the level.
 */
public final class EntityLightRules {
    /** The lights of no pack. */
    public static final EntityLightRules NONE = new EntityLightRules(List.of(), Map.of(), Map.of());
    /** The conditions a light may ask of an entity, as bits of what {@link Given#holds} is asked with. */
    public static final int ON_FIRE = EntityLightRule.bit("on_fire");
    public static final int IN_WATER = EntityLightRule.bit("in_water");
    public static final int GLOWING = EntityLightRule.bit("glowing");
    private static final Given[] NOTHING = {};

    /** One light an item or an entity type may give: the light at its group's origin, and when it holds. */
    public static final class Given {
        private final EntityLightRule rule;
        private final Light light;

        private Given(EntityLightRule rule, Light light) {
            this.rule = rule;
            this.light = light;
        }

        /** Whether the light holds for an entity of which those conditions are so. */
        public boolean holds(int conditions) {
            return rule.holds(conditions);
        }

        public Light light() {
            return light;
        }

        /** Where the light lies from the middle of the entity's feet, or null for where Luminel puts it. */
        public double[] at() {
            return rule.at();
        }
    }

    private final Map<String, List<EntityLightRule>> itemsByKey = new LinkedHashMap<>();
    private final Map<String, List<EntityLightRule>> entitiesByKey = new LinkedHashMap<>();
    private final List<String> itemTags;
    private final List<String> entityTags;
    /** Each item and entity type asked about, with the lights it may give, the first that holds being its light. */
    private final Map<Item, Given[]> items = new IdentityHashMap<>();
    private final Map<EntityType<?>, Given[]> types = new IdentityHashMap<>();

    /** The lights of those files, the first asked first, then those LambDynamicLights' files list. */
    EntityLightRules(List<LightFile> files, Map<String, List<EntityLightRule>> dynamicItems,
        Map<String, List<EntityLightRule>> dynamicEntities) {
        files.forEach(file -> file.items.forEach(itemsByKey::putIfAbsent));
        files.forEach(file -> file.entities.forEach(entitiesByKey::putIfAbsent));
        dynamicItems.forEach(itemsByKey::putIfAbsent);
        dynamicEntities.forEach(entitiesByKey::putIfAbsent);
        itemTags = tags(itemsByKey);
        entityTags = tags(entitiesByKey);
    }

    private static List<String> tags(Map<String, ?> byKey) {
        return byKey.keySet().stream().filter(key -> key.startsWith(LightFile.TAG)).toList();
    }

    /** Whether no pack lists an item or an entity. */
    public boolean none() {
        return itemsByKey.isEmpty() && entitiesByKey.isEmpty();
    }

    /** How many items and tags, and how many entities and tags, the packs list. */
    public int itemsListed() {
        return itemsByKey.size();
    }

    public int entitiesListed() {
        return entitiesByKey.size();
    }

    /** The lights an item may give while held or dropped; none for most. */
    public Given[] of(Item item) {
        Given[] known = items.get(item);
        if (known == null) {
            int level = Block.byItem(item).defaultBlockState().getLightEmission();
            known = given(rules(itemsByKey, itemTags, BuiltInRegistries.ITEM.getKey(item).toString(),
                BuiltInRegistries.ITEM.wrapAsHolder(item).tags(), null), level);
            items.put(item, known);
        }
        return known;
    }

    /** The lights entities of a type may give; none for most. */
    public Given[] of(EntityType<?> type) {
        Given[] known = types.get(type);
        if (known == null) {
            known = given(rules(entitiesByKey, entityTags, BuiltInRegistries.ENTITY_TYPE.getKey(type).toString(),
                BuiltInRegistries.ENTITY_TYPE.wrapAsHolder(type).tags(), LightFile.EVERY), 0);
            types.put(type, known);
        }
        return known;
    }

    /** Forgets the items and types worked out, as the level and its tags change. */
    public void forgetResolved() {
        items.clear();
        types.clear();
    }

    /** The entry of an id, else of the first tag written among those held, else of {@code otherwise} if not null. */
    private static <T> List<EntityLightRule> rules(Map<String, List<EntityLightRule>> byKey, List<String> tags,
        String id, Stream<TagKey<T>> held, String otherwise) {
        List<EntityLightRule> rules = byKey.get(id);
        if (rules == null && !tags.isEmpty()) {
            Set<String> names = held.map(tag -> LightFile.TAG + tag.location()).collect(Collectors.toSet());
            rules = tags.stream().filter(names::contains).findFirst().map(byKey::get).orElse(null);
        }
        return rules == null && otherwise != null ? byKey.get(otherwise) : rules;
    }

    private static Given[] given(List<EntityLightRule> rules, int level) {
        if (rules == null) {
            return NOTHING;
        }
        List<Given> given = new ArrayList<>();
        for (EntityLightRule rule : rules) {
            Light light = rule.light(level);
            if (light != null) {
                given.add(new Given(rule, light));
            }
        }
        return given.isEmpty() ? NOTHING : given.toArray(Given[]::new);
    }
}
