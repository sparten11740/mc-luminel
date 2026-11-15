package dev.luminel.render;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The quads a frame's lights are drawn with, each over the part of the screen its lights reach ({@link LightVolume}).
 * Where lights crowd the same part of the screen, one quad over all of them costs less than one each: a pixel's
 * position and normal, the dear part of lighting it, are rebuilt once for the quad rather than once for every light
 * on it, and only its cheap reach test is done for each. So the lights round the camera, which each cover the whole
 * screen, share one quad over it, and a light whose rectangle overlaps a quad's enough joins it, the quad growing to
 * hold both. A light joins a quad only where the pixels drawn, each weighed with its reach tests, come to no more
 * than the two quads apart would cost, and a quad takes at most {@link #MOST_LIGHTS_A_QUAD} lights, so that no pixel
 * tests more lights than that. Rectangles are measured as slopes, which the screen's pixels cover evenly as the
 * projection draws them, so an area of slopes stands for a count of pixels.
 */
public final class LightQuads {
    /** The most lights a quad not covering the whole screen takes, so that no pixel of it tests more for reach. */
    static final int MOST_LIGHTS_A_QUAD = 16;
    /**
     * What one light's reach test costs a pixel of a quad, against everything else the pixel costs before it is
     * lit (being drawn at all, its depth and its position), as the pass's time in game bore out.
     */
    static final float REACH_TEST_SHARE = 0.25F;

    private final List<Quad> quads = new ArrayList<>();
    /** The quad over the whole screen, holding the lights round the camera, or null while there are none. */
    private Quad wholeScreen;
    /** How many lights have been added, which numbers the next. */
    private int added;

    /**
     * Takes the next light by its volume, measured and drawn: it joins the quad over the whole screen, a quad it
     * overlaps enough, or a quad of its own. The lights are numbered from 0 in the order they are added.
     */
    public void add(LightVolume volume) {
        int light = added++;
        if (volume.wholeScreen()) {
            if (wholeScreen == null) {
                wholeScreen = new Quad();
                quads.add(0, wholeScreen);
            }
            wholeScreen.lights.add(light);
            return;
        }
        for (Quad quad : quads) {
            if (quad != wholeScreen && quad.takes(volume)) {
                quad.join(light, volume);
                return;
            }
        }
        Quad own = new Quad();
        own.join(light, volume);
        quads.add(own);
    }

    /** How many quads there are, the one over the whole screen first when there is one. */
    public int count() {
        return quads.size();
    }

    /** The numbers of the lights on that quad, in the order they were added. */
    public List<Integer> lights(int quad) {
        return Collections.unmodifiableList(quads.get(quad).lights);
    }

    /** Whether that quad covers the whole screen, as the lights round the camera do. */
    public boolean wholeScreen(int quad) {
        return quads.get(quad) == wholeScreen;
    }

    /** The least slope, x over the distance in front of the camera, that quad covers, unless it covers the screen. */
    public float leastX(int quad) {
        return quads.get(quad).leastX;
    }

    /** The least slope, y over the distance in front of the camera, that quad covers. */
    public float leastY(int quad) {
        return quads.get(quad).leastY;
    }

    /** The most slope, x over the distance in front of the camera, that quad covers. */
    public float mostX(int quad) {
        return quads.get(quad).mostX;
    }

    /** The most slope, y over the distance in front of the camera, that quad covers. */
    public float mostY(int quad) {
        return quads.get(quad).mostY;
    }

    /**
     * How far in front of the camera that quad is set up, in blocks: as far as its farthest light reaches, which keeps
     * it round all of them when the view bobbing moves the eye, as {@link LightVolume} says.
     */
    public float depth(int quad) {
        return quads.get(quad).depth;
    }

    /** One quad: its lights, and the rectangle and depth holding all of them. */
    private static final class Quad {
        final List<Integer> lights = new ArrayList<>(MOST_LIGHTS_A_QUAD);
        float leastX;
        float leastY;
        float mostX;
        float mostY;
        float depth;

        /**
         * Whether a light of that volume costs less on this quad than on its own: the grown quad's pixels, each
         * testing one light more, against this quad's and the light's own apart.
         */
        boolean takes(LightVolume volume) {
            if (lights.size() >= MOST_LIGHTS_A_QUAD) {
                return false;
            }
            float grown = (Math.max(mostX, volume.mostX()) - Math.min(leastX, volume.leastX()))
                * (Math.max(mostY, volume.mostY()) - Math.min(leastY, volume.leastY()));
            float own = (volume.mostX() - volume.leastX()) * (volume.mostY() - volume.leastY());
            float together = grown * pixelCost(lights.size() + 1);
            float apart = area() * pixelCost(lights.size()) + own * pixelCost(1);
            return together <= apart;
        }

        /** Takes a light of that volume, growing to hold it, or taking its rectangle and depth as the first. */
        void join(int light, LightVolume volume) {
            boolean first = lights.isEmpty();
            lights.add(light);
            leastX = first ? volume.leastX() : Math.min(leastX, volume.leastX());
            leastY = first ? volume.leastY() : Math.min(leastY, volume.leastY());
            mostX = first ? volume.mostX() : Math.max(mostX, volume.mostX());
            mostY = first ? volume.mostY() : Math.max(mostY, volume.mostY());
            depth = Math.max(depth, volume.depth());
        }

        private float area() {
            return (mostX - leastX) * (mostY - leastY);
        }

        /** What a pixel of a quad testing that many lights costs, against one drawn and tested for none. */
        private static float pixelCost(int lights) {
            return 1F + lights * REACH_TEST_SHARE;
        }
    }
}
