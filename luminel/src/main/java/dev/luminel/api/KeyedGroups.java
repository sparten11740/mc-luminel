package dev.luminel.api;

import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;

/**
 * The groups an owner keeps for keys ({@link LightOwner#groupFor}): one a key, told apart by identity and held weakly,
 * so a block entity the game lets go takes its group with it.
 */
final class KeyedGroups {
    /** The most let-go keys one call clears the groups of, so no call pays for many. */
    private static final int MOST_SWEPT = 16;

    private final LightOwner owner;
    /** The keys the garbage collector has let go, whose groups are still kept. */
    private final ReferenceQueue<Object> letGo = new ReferenceQueue<>();
    /** Each key's group; guards itself. */
    private final Map<Key, LightGroup> groups = new HashMap<>();

    KeyedGroups(LightOwner owner) {
        this.owner = owner;
    }

    /** The key's group, made for the level if it has none or one made for another, which is cleared. */
    LightGroup groupFor(Object key, Object level) {
        Lookup lookup = new Lookup(key);
        synchronized (groups) {
            sweep();
            LightGroup kept = groups.get(lookup);
            if (kept != null && kept.madeFor(level)) {
                return kept;
            }
            if (kept != null) {
                kept.clear();
            }
            LightGroup made = owner.group(level);
            if (kept == null) {
                groups.put(new Held(key, letGo), made);
            } else {
                groups.replace(lookup, made);
            }
            return made;
        }
    }

    /** The key's group if one is kept, never making one; null otherwise. */
    LightGroup kept(Object key) {
        Lookup lookup = new Lookup(key);
        synchronized (groups) {
            sweep();
            return groups.get(lookup);
        }
    }

    /** Clears the key's group and forgets it; nothing for a key without one. */
    void forget(Object key) {
        Lookup lookup = new Lookup(key);
        synchronized (groups) {
            sweep();
            LightGroup kept = groups.get(lookup);
            if (kept != null) {
                kept.clear();
                groups.remove(lookup);
            }
        }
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
            LightGroup group = groups.remove(gone);
            if (group != null) {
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
