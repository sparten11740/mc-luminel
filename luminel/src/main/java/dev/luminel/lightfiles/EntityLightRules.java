package dev.luminel.lightfiles;

import dev.luminel.api.Light;
import dev.luminel.lightfiles.EntityLightRule.Kind;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/**
 * The lights the resource packs in use give items and entities (docs/light-files.md): an item or an entity type takes
 * the entry of its id, else that of the first tag written that holds it, else for an entity the entry for every
 * entity, from the first file that has that entry; only where no light file has one are LambDynamicLights' files
 * asked, likewise. Each item and type is worked out once and kept, until the level changes, as tags come with the
 * level.
 */
public final class EntityLightRules {
    /** The lights of no pack. */
    public static final EntityLightRules NONE = new EntityLightRules(List.of(), Map.of());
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

    /** Each kind's lights as the light files list them, and as LambDynamicLights' files do. */
    private final Map<Kind, ListedLights<EntityLightRule>> files = new EnumMap<>(Kind.class);
    private final Map<Kind, ListedLights<EntityLightRule>> dynamicLights = new EnumMap<>(Kind.class);
    /** Each item and entity type asked about, with the lights it may give, the first that holds being its light. */
    private final Map<Item, Given[]> items = new IdentityHashMap<>();
    private final Map<EntityType<?>, Given[]> types = new IdentityHashMap<>();

    /** The lights of those files, the first asked first, and those LambDynamicLights' files list of each kind. */
    EntityLightRules(List<LightFile> lightFiles, Map<Kind, Map<String, List<EntityLightRule>>> dynamicLightsFiles) {
        for (Kind kind : Kind.values()) {
            files.put(kind, new ListedLights<>(lightFiles.stream().map(file -> file.moving.get(kind)).toList()));
            dynamicLights.put(kind, new ListedLights<>(List.of(dynamicLightsFiles.getOrDefault(kind, Map.of()))));
        }
    }

    /** Whether no pack lists an item or an entity. */
    public boolean none() {
        return Stream.concat(files.values().stream(), dynamicLights.values().stream()).allMatch(ListedLights::none);
    }

    /** How many items and tags, and how many entities and tags, the packs list. */
    public int itemsListed() {
        return listed(Kind.ITEM);
    }

    public int entitiesListed() {
        return listed(Kind.ENTITY);
    }

    private int listed(Kind kind) {
        return (int) Stream.concat(files.get(kind).keys().stream(), dynamicLights.get(kind).keys().stream())
            .distinct().count();
    }

    /** The lights an item may give while held or dropped; none for most. */
    public Given[] of(Item item) {
        Given[] known = items.get(item);
        if (known == null) {
            int level = Block.byItem(item).defaultBlockState().getLightEmission();
            known = given(rules(Kind.ITEM, BuiltInRegistries.ITEM.getKey(item).toString(),
                () -> ListedLights.names(BuiltInRegistries.ITEM.wrapAsHolder(item).tags())), level);
            items.put(item, known);
        }
        return known;
    }

    /** The lights entities of a type may give; none for most. */
    public Given[] of(EntityType<?> type) {
        Given[] known = types.get(type);
        if (known == null) {
            known = given(rules(Kind.ENTITY, BuiltInRegistries.ENTITY_TYPE.getKey(type).toString(),
                () -> ListedLights.names(BuiltInRegistries.ENTITY_TYPE.wrapAsHolder(type).tags())), 0);
            types.put(type, known);
        }
        return known;
    }

    /** Forgets the items and types worked out, as the level and its tags change. */
    public void forgetResolved() {
        items.clear();
        types.clear();
    }

    /**
     * The light files' entry for a thing of that kind by its id and the tags it is {@code held} in, else
     * LambDynamicLights' files'; null for none.
     */
    List<EntityLightRule> rules(Kind kind, String id, Supplier<Set<String>> held) {
        List<EntityLightRule> rules = files.get(kind).of(id, held, kind.every ? LightFile.EVERY : null);
        return rules != null ? rules : dynamicLights.get(kind).of(id, held, null);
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
