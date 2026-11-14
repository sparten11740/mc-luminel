package dev.lightspike.backend;

import dev.lightspike.api.PointLight;

/** The backend of last resort, which draws nothing: {@link Backend#NONE}. */
final class NoBackend implements Backend {
    @Override
    public String name() {
        return "none";
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public void add(int id, PointLight light) {
    }

    @Override
    public void update(int id, PointLight light) {
    }

    @Override
    public void remove(int id) {
    }

    @Override
    public void clear() {
    }

    @Override
    public void draw(Frame frame) {
    }
}
