package dev.luminel.api;

import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

/**
 * The groups an owner keeps for keys ({@link LightOwner#groupFor}, {@link LightOwner#keyedGroupFor}): one of each kind
 * a key, told apart by identity and held weakly, so a block entity the game lets go takes its groups with it. A group
 * whose lease ran out or whose level was left is let go at once, so nothing it holds keeps its key alive.
 */
final class KeptGroups {
    /** The most let-go keys one call clears the groups of, so no call pays for many. */
    private static final int MOST_SWEPT = 16;

    /** The keys the garbage collector has let go, whose groups are still kept. */
    private final ReferenceQueue<Object> letGo = new ReferenceQueue<>();
    /** Each key's group of each kind, and the key each group is kept for; guarded by this object. */
    private final Map<Key, AbstractLightGroup> listed = new HashMap<>();
    private final Map<Key, AbstractLightGroup> keyed = new HashMap<>();
    private final Map<AbstractLightGroup, Held> keys = new IdentityHashMap<>();

    /**
     * The key itself, refused where it is null or a value, which compares by equals and may be let go at once or
     * never, so no group could be kept for it by identity.
     */
    static Object check(Object key) {
        Objects.requireNonNull(key, "key");
        if (key instanceof Number || key instanceof CharSequence || key instanceof Boolean || key instanceof Character
            || key instanceof Enum || key instanceof Record || key instanceof UUID || key instanceof LightKey) {
            throw new IllegalArgumentException("A kept group goes by the object its light belongs to, told apart by"
                + " identity, so pass the block entity or entity itself, not a value such as " + key + " ("
                + key.getClass().getName() + ")");
        }
        return key;
    }

    /**
     * The key's group of that kind, made for the level by {@code make} if it has none, or one made for another level,
     * which is cleared.
     */
    synchronized <G extends AbstractLightGroup> G groupFor(Object key, Object level, Class<G> kind,
        Function<Object, G> make) {
        sweep();
        Map<Key, AbstractLightGroup> groups = of(kind);
        Lookup lookup = new Lookup(key);
        AbstractLightGroup kept = groups.get(lookup);
        if (kept != null && kept.madeFor(level)) {
            return kind.cast(kept);
        }
        if (kept != null) {
            kept.clear();
            keys.remove(kept);
            groups.remove(lookup);
        }
        G made = make.apply(level);
        Held held = new Held(key, letGo);
        groups.put(held, made);
        keys.put(made, held);
        return made;
    }

    /** The key's group of that kind, never making one; null where none is kept. */
    synchronized <G extends AbstractLightGroup> G kept(Object key, Class<G> kind) {
        sweep();
        return kind.cast(of(kind).get(new Lookup(key)));
    }

    /** Clears the key's groups and forgets them; nothing for a key without one. */
    synchronized void forget(Object key) {
        sweep();
        Lookup lookup = new Lookup(key);
        for (Map<Key, AbstractLightGroup> groups : List.of(listed, keyed)) {
            AbstractLightGroup kept = groups.get(lookup);
            if (kept != null) {
                kept.clear();
                keys.remove(kept);
                groups.remove(lookup);
            }
        }
    }

    /** Lets go of the group, gone dark as its lease ran out, if it is kept; it has no lights to clear. */
    synchronized void letGo(AbstractLightGroup group) {
        Held held = keys.remove(group);
        if (held != null) {
            of(group.getClass()).remove(held);
        }
    }

    /** Lets go of every group made for another level than {@code now}, as the client left theirs. */
    synchronized void letGoOutside(Object now) {
        Iterator<Map.Entry<AbstractLightGroup, Held>> kept = keys.entrySet().iterator();
        while (kept.hasNext()) {
            Map.Entry<AbstractLightGroup, Held> group = kept.next();
            if (!group.getKey().madeFor(now)) {
                of(group.getKey().getClass()).remove(group.getValue());
                kept.remove();
            }
        }
    }

    /** The groups kept of that kind. */
    private Map<Key, AbstractLightGroup> of(Class<?> kind) {
        return kind == LightGroup.class ? listed : keyed;
    }

    /** Clears the groups of up to {@link #MOST_SWEPT} keys let go, where this thread may clear them. */
    private void sweep() {
        if (!LuminelApi.mayPlace()) {
            return;
        }
        for (int swept = 0; swept < MOST_SWEPT; swept++) {
            Reference<?> gone = letGo.poll();
            if (gone == null) {
                return;
            }
            AbstractLightGroup group = listed.remove(gone);
            group = group != null ? group : keyed.remove(gone);
            if (group != null) {
                keys.remove(group);
                group.clear();
            }
        }
    }

    /** A key by its object's identity and the hash it had when given, whatever its own equals and hash say. */
    private interface Key {
        /** The key's object, or null once a weakly held one is let go. */
        Object object();

        /** Whether the other is a key of the same object, a let-go key being the same only as itself. */
        default boolean sameAs(Object other) {
            Object object = object();
            return this == other || object != null && other instanceof Key key && key.object() == object;
        }
    }

    /** A key as kept, weakly, noted in the queue once let go. */
    private static final class Held extends WeakReference<Object> implements Key {
        private final int hash;

        Held(Object key, ReferenceQueue<Object> queue) {
            super(key, queue);
            hash = System.identityHashCode(key);
        }

        @Override
        public Object object() {
            return get();
        }

        @Override
        public boolean equals(Object other) {
            return sameAs(other);
        }

        @Override
        public int hashCode() {
            return hash;
        }
    }

    /** A key as asked after, held only for the call. */
    private record Lookup(Object object) implements Key {
        @Override
        public boolean equals(Object other) {
            return sameAs(other);
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(object);
        }
    }
}
