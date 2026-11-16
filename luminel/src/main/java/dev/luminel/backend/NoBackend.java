package dev.luminel.backend;

import dev.luminel.api.Light;
import dev.luminel.lights.DrawnLight;
import java.util.List;
import java.util.Set;

/** The backend of last resort, which draws nothing: {@link Backend#NONE}. */
final class NoBackend implements Backend {
    @Override
    public String id() {
        return "none";
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public int maxLights() {
        return 0;
    }

    @Override
    public Set<Class<? extends Light>> kinds() {
        return Set.of();
    }

    @Override
    public void draw(Frame frame, List<? extends DrawnLight> lights) {
    }
}
