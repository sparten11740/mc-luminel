package dev.lightspike;

import dev.lightspike.api.LightHandle;
import dev.lightspike.api.PointLight;
import dev.lightspike.backend.Backend;
import dev.lightspike.backend.BackendSelector;
import dev.lightspike.backend.Frame;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Every light placed through the API, by id, and the backend drawing them. Each frame it asks the selector which
 * backend draws, and when the answer changes it moves every light over, so a consumer never notices a backend coming
 * or going except through {@link dev.lightspike.api.Lights#drawing()}.
 */
public final class LightRegistry {
    private final BackendSelector selector;
    /** The lights placed, in the order they were added. */
    private final Map<Integer, PointLight> lights = new LinkedHashMap<>();
    private Backend active = Backend.NONE;
    private int nextId;

    public LightRegistry(BackendSelector selector) {
        this.selector = selector;
    }

    /** Adds a light and returns its handle. */
    public LightHandle add(PointLight light) {
        int id = nextId++;
        lights.put(id, light);
        active.add(id, light);
        return new Handle(id, light);
    }

    public Backend activeBackend() {
        return active;
    }

    public int count() {
        return lights.size();
    }

    /** Picks the frame's backend, moving the lights when it changes; called before {@link #draw}. */
    public void beginFrame() {
        Backend picked = selector.pick();
        if (picked == active) {
            return;
        }
        active.clear();
        lights.forEach(picked::add);
        active = picked;
    }

    /** Has the active backend draw the frame. */
    public void draw(Frame frame) {
        active.draw(frame);
    }

    /** A placed light's handle: it forwards changes to the registry until removed. */
    private final class Handle implements LightHandle {
        private final int id;
        private PointLight light;
        private boolean removed;

        Handle(int id, PointLight light) {
            this.id = id;
            this.light = light;
        }

        @Override
        public PointLight light() {
            return light;
        }

        @Override
        public void set(PointLight light) {
            if (removed) {
                return;
            }
            this.light = light;
            lights.put(id, light);
            active.update(id, light);
        }

        @Override
        public void remove() {
            if (removed) {
                return;
            }
            removed = true;
            lights.remove(id);
            active.remove(id);
        }

        @Override
        public boolean removed() {
            return removed;
        }
    }
}
