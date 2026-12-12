package dev.luminel.render;

/** Where to resume the last surface section cut short by the deadline. The grid holds its completed layers. */
final class SurfaceLayers {
    private int x;
    private int y;
    private int z;
    private int next;

    /** A slot loses its prefix as soon as the window moves past it, even if no other section is read. */
    void retainIn(GameLightGrid grid) {
        if (next != 0 && !grid.holds(x, y, z)) {
            reset();
        }
    }

    /** Only the same section can reuse a prefix, even when the window reuses its slot. */
    int resume(int sectionX, int sectionY, int sectionZ) {
        int start = x == sectionX && y == sectionY && z == sectionZ ? next : 0;
        x = sectionX;
        y = sectionY;
        z = sectionZ;
        reset();
        return start;
    }

    /** Retry a layer missing a state, otherwise continue after the completed layer. */
    boolean pause(int layer, boolean waiting, boolean spent) {
        if (waiting || spent && layer + 1 < SectionSlots.SECTION_BLOCKS) {
            next = waiting ? layer : layer + 1;
            return true;
        }
        return false;
    }

    void changed(int sectionX, int sectionY, int sectionZ) {
        if (y == sectionY) {
            columnChanged(sectionX, sectionZ);
        }
    }

    void columnChanged(int sectionX, int sectionZ) {
        if (x == sectionX && z == sectionZ) {
            reset();
        }
    }

    void reset() {
        next = 0;
    }
}
