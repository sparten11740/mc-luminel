package dev.luminel.lights;

import dev.luminel.api.Light;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Each frame's choice of the lights a backend draws, when more are placed than it can take. Lights farther from the
 * camera than the game draws the world, plus their reach, are left out; the rest are ranked those in sight first
 * (lights none of whose reach is in view, beside or behind the camera, take only the places left over, see {@link
 * Sight}), then by their group's priority, then by how much each adds to the picture: how bright it is, its colour's
 * luminance times its intensity, so a dim colour at full intensity ranks below white, times its reach squared over its
 * square distance, by the light as set rather than as eased between ticks, so the ranking moves only as a mod sets its
 * lights and not frame by frame as they ease, those drawn last frame favoured so that two lights near the cap do not
 * trade places frame after frame. The best are chosen, as many as the backend takes ({@link Ranking}), and the lights
 * an owner past its cap has set aside are not looked at ({@link InPlay}). A light of a kind the backend does not draw
 * (a spot light, for a backend drawing no cones) is never chosen, and one drawn when the backend changes is
 * dropped at once rather than faded out, so a mod reading the status draws its own fallback for it alone. A light given
 * in a ship's plot that no ship holds this frame is not placed, and so not chosen. Lights fade in and out over {@link
 * #FADE_TICKS}: one no longer chosen, hidden or removed fades out in its place, and a newly chosen one takes a place
 * only once one is free, so the backend never draws more than it takes and no light pops in or out; only a flash, lit
 * for a moment on purpose, takes its place at full strength at once.
 */
final class Selection {
    /** Ticks a light takes to fade fully in or out. */
    static final float FADE_TICKS = 3F;
    /** How many times more a light drawn last frame counts in the ranking than one that was not. */
    private static final double DRAWN_FAVOUR = 1.5;
    /** The least square distance the ranking divides by, in square blocks, so a light at the camera ranks finitely. */
    private static final double NEAREST_SQUARED = 1;
    /** How much each channel of a colour counts towards how bright it looks, as Rec. 709 weighs them. */
    private static final double RED_LUMINANCE = 0.2126;
    private static final double GREEN_LUMINANCE = 0.7152;
    private static final double BLUE_LUMINANCE = 0.0722;
    /** A channel's brightest value in a 0xRRGGBB colour, and the bits of one channel. */
    private static final double CHANNEL_MAX = 255;
    private static final int CHANNEL_BITS = 0xFF;
    /** The lights drawn, the most faded in first, as the faintest give up their places first. */
    private static final Comparator<PlacedLight> MOST_FADED_IN =
        Comparator.comparingDouble((PlacedLight light) -> light.fade).reversed();

    /** The lights that may be drawn this frame, in the order gathered. */
    private final List<PlacedLight> candidates = new ArrayList<>();
    private final Ranking ranking = new Ranking();
    /** The lights holding the backend's places, still placed or fading out. */
    private final List<PlacedLight> drawn = new ArrayList<>();
    /** The ships whose plots lights may be given in, which place them aboard. */
    private final Ships ships;

    Selection(Ships ships) {
        this.ships = ships;
    }

    /**
     * Chooses the frame's lights from the groups', each placed by its group's pose or aboard its ship first, for a
     * backend taking {@code maxLights} of the {@code kinds} given, fading them by the ticks gone since the last frame;
     * the lights to draw, each at its fade. A backend taking none, as none takes none, has no light placed or pose
     * asked, and every light drawn given up at once.
     */
    List<PlacedLight> choose(Collection<Group> groups, Viewpoint view, int maxLights,
        Set<Class<? extends Light>> kinds, float elapsedTicks) {
        for (int at = 0; at < drawn.size(); at++) {
            drawn.get(at).chosen = false;
        }
        candidates.clear();
        if (maxLights > 0) {
            gather(groups, view, kinds);
        }
        List<PlacedLight> best = ranking.best(candidates, maxLights);
        for (int at = 0; at < best.size(); at++) {
            best.get(at).chosen = true;
        }
        float step = elapsedTicks / FADE_TICKS;
        fade(step, kinds);
        admit(best, maxLights, step);
        trim(maxLights);
        return drawn;
    }

    /** Notes which of the lights handed to the backend in the frame it last drew it showed. */
    void noteShown(Predicate<DrawnLight> showed) {
        for (int at = 0; at < drawn.size(); at++) {
            drawn.get(at).shown = showed.test(drawn.get(at));
        }
    }

    /** The lights holding the backend's places, still placed or fading out. */
    List<PlacedLight> drawn() {
        return drawn;
    }

    /** Forgets every light drawn, as the level they lit is left. */
    void forget() {
        drawn.forEach(light -> light.drawn = false);
        drawn.clear();
        candidates.clear();
    }

    /**
     * Places every group's lights in play and gathers those shown, placed, of the kinds the backend draws and in reach
     * of anything drawn.
     */
    private void gather(Collection<Group> groups, Viewpoint view, Set<Class<? extends Light>> kinds) {
        for (Group group : groups) {
            if (group.place(view.partialTick(), ships)) {
                considerEach(group.playing, view, kinds);
            }
        }
    }

    private void considerEach(List<PlacedLight> lights, Viewpoint view, Set<Class<? extends Light>> kinds) {
        for (int at = 0; at < lights.size(); at++) {
            consider(lights.get(at), view, kinds);
        }
    }

    /**
     * Measures a light and gathers it, with what it adds to the picture and whether it may be in sight, unless it is
     * not placed this frame, of a kind the backend does not draw, or out of reach, as is one a pose puts nowhere.
     */
    private void consider(PlacedLight light, Viewpoint view, Set<Class<? extends Light>> kinds) {
        Light set = light.light();
        if (!light.placed || !kinds.contains(set.getClass())) {
            return;
        }
        light.measure(view);
        light.chosen = false;
        double reach = light.reach() + view.viewDistance();
        if (!(light.distanceSquared <= reach * reach)) {
            return;
        }
        light.look(view);
        double favour = light.drawn ? DRAWN_FAVOUR : 1;
        light.contribution = luminance(set.colour()) * set.intensity() * set.reach() * set.reach()
            / Math.max(light.distanceSquared, NEAREST_SQUARED) * favour;
        light.gathered = candidates.size();
        candidates.add(light);
    }

    /** How bright a colour, 0xRRGGBB as it looks on a block, looks: from 0 for black to 1 for white. */
    static double luminance(int rgb) {
        return (RED_LUMINANCE * (rgb >> 16 & CHANNEL_BITS) + GREEN_LUMINANCE * (rgb >> 8 & CHANNEL_BITS)
            + BLUE_LUMINANCE * (rgb & CHANNEL_BITS)) / CHANNEL_MAX;
    }

    /**
     * Fades the lights drawn a step in when chosen and out when not; those faded out give up their places, and so at
     * once do those of a kind the backend does not draw, which it would draw as another kind while they faded.
     */
    private void fade(float step, Set<Class<? extends Light>> kinds) {
        Iterator<PlacedLight> lights = drawn.iterator();
        while (lights.hasNext()) {
            PlacedLight light = lights.next();
            light.fade = faded(light.fade, light.chosen, step);
            if (!light.chosen && light.fade <= 0F || !kinds.contains(light.light().getClass())) {
                light.drawn = false;
                lights.remove();
            }
        }
    }

    /** A fade taken a step in, or out, from 0 to 1 and no further. */
    static float faded(float fade, boolean in, float step) {
        return Math.min(Math.max(fade + (in ? step : -step), 0F), 1F);
    }

    /**
     * Gives free places to the chosen lights not drawn yet, {@code best} first, each starting its fade in, or, a
     * flash, at full strength at once.
     */
    private void admit(List<PlacedLight> best, int maxLights, float step) {
        for (int at = 0; at < best.size() && drawn.size() < maxLights; at++) {
            PlacedLight light = best.get(at);
            if (!light.drawn) {
                light.drawn = true;
                light.fade = light.flashTicks > 0 ? 1F : Math.min(step, 1F);
                drawn.add(light);
            }
        }
    }

    /** Gives up the places beyond the cap, the faintest first, when the backend now takes fewer lights. */
    private void trim(int maxLights) {
        if (drawn.size() <= maxLights) {
            return;
        }
        drawn.sort(MOST_FADED_IN);
        List<PlacedLight> beyond = drawn.subList(maxLights, drawn.size());
        for (int at = 0; at < beyond.size(); at++) {
            beyond.get(at).drawn = false;
        }
        beyond.clear();
    }
}
