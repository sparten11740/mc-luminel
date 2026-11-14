package dev.luminel;

import dev.luminel.backend.Backend;
import dev.luminel.backend.BackendSelector;
import dev.luminel.backend.DrawnLight;
import dev.luminel.backend.Frame;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.phys.Vec3;

/**
 * Every light placed through the spike's calls, by id, and the backend drawing them. Each frame it asks the selector
 * which backend draws, and hands it the lights nearest the camera, as many as it draws, so a consumer never notices a
 * backend coming or going except through {@link Lights#drawing()}.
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
        return new Handle(id, light);
    }

    public Backend activeBackend() {
        return active;
    }

    public int count() {
        return lights.size();
    }

    /** Picks the frame's backend; called before {@link #draw}. */
    public void beginFrame() {
        active = selector.pick();
    }

    /** Has the active backend draw the frame's lights: all of them, or as many as it draws, nearest first. */
    public void draw(Frame frame) {
        Vec3 camera = frame.cameraPos();
        List<Drawn> drawn = new ArrayList<>();
        lights.values().forEach(light -> drawn.add(new Drawn(light)));
        if (drawn.size() > active.maxLights()) {
            drawn.sort(Comparator.comparingDouble(light -> camera.distanceToSqr(light.x1(), light.y1(), light.z1())));
            drawn.subList(active.maxLights(), drawn.size()).clear();
        }
        active.draw(frame, drawn);
    }

    /** A spike light as a backend draws it: a point, fully faded in, facing every way. */
    private record Drawn(PointLight light) implements DrawnLight {
        @Override
        public double x1() {
            return light.x();
        }

        @Override
        public double y1() {
            return light.y();
        }

        @Override
        public double z1() {
            return light.z();
        }

        @Override
        public double x2() {
            return light.x();
        }

        @Override
        public double y2() {
            return light.y();
        }

        @Override
        public double z2() {
            return light.z();
        }

        @Override
        public int colour() {
            return light.rgb();
        }

        @Override
        public float intensity() {
            return light.brightness();
        }

        @Override
        public float reach() {
            return light.radius();
        }

        @Override
        public boolean hasFacing() {
            return false;
        }

        @Override
        public double facingX() {
            return 0;
        }

        @Override
        public double facingY() {
            return 0;
        }

        @Override
        public double facingZ() {
            return 0;
        }

        @Override
        public float fade() {
            return 1F;
        }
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
        }

        @Override
        public void remove() {
            if (removed) {
                return;
            }
            removed = true;
            lights.remove(id);
        }

        @Override
        public boolean removed() {
            return removed;
        }
    }
}
