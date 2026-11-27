package dev.luminel.lights;

import dev.luminel.api.Light;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Each frame's choice of the lights a backend draws. Lights beyond the view distance plus their reach are left out;
 * the rest are ranked those in {@link Sight} first, then by group priority, then by what each adds to the picture
 * (luminance times intensity times reach squared over square distance, by the light as set rather than as eased),
 * those drawn last frame favoured so lights near the cap do not trade places. A light of a kind the backend does not
 * draw is never chosen, and is dropped at once when the backend changes, so a mod reading the status draws its
 * fallback for it.
 *
 * <p>Lights fade in and out over {@link #FADE_TICKS}, and a newly chosen one takes a place only once one is free, so
 * the backend never draws more than it takes and no light pops in or out; only a flash starts at full strength. A light
 * placed lying just as one taken away and still drawn takes over its place and fade, and in a smooth group eases from
 * its colour and intensity as a set would, so the two are drawn as one.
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
    /** The places among those of the lights drawn taken away, by where each lies, for the frame's take-overs. */
    private final Map<PlacedLight.Lying, Integer> takenAway = new HashMap<>();
    /** The ships whose plots lights may be given in, which place them aboard. */
    private final Ships ships;
    /** Told of a light taking over another's place whose colour or intensity is on its way, to be keyframed. */
    private final Consumer<PlacedLight> easing;

    Selection(Ships ships, Consumer<PlacedLight> easing) {
        this.ships = ships;
        this.easing = easing;
    }

    /**
     * Chooses the frame's lights for a backend taking {@code maxLights} of {@code kinds}, fading them by the ticks
     * since the last frame. For a backend taking none no light is placed or pose asked, and every light drawn is
     * dropped.
     */
    List<PlacedLight> choose(Collection<Group> groups, Viewpoint view, int maxLights,
        Set<Class<? extends Light>> kinds, float elapsedTicks) {
        for (int at = 0; at < drawn.size(); at++) {
            drawn.get(at).chosen = false;
            drawn.get(at).tookOver = null;
        }
        candidates.clear();
        if (maxLights > 0) {
            gather(groups, view, kinds);
        }
        List<PlacedLight> best = ranking.best(candidates, maxLights);
        for (int at = 0; at < best.size(); at++) {
            best.get(at).chosen = true;
        }
        takeOver(best, view.partialTick());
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

    /** Places every group's lights in play and gathers those the backend may draw. */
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

    /** Measures a light and gathers it unless it is unplaced, of a kind the backend does not draw, or out of reach. */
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
        light.contribution = Math.max(luminance(set.colour()), luminance(LightKind.of(set).endColour(set)))
            * set.intensity() * set.reach() * set.reach()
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
     * Fades the lights drawn a step in when chosen and out when not; those faded out give up their places, and at once
     * those of a kind the backend no longer draws, which it would draw as another kind while they faded.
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

    /**
     * Has each chosen light not drawn yet that lies just as a drawn light taken away ({@link PlacedLight#lying}) take
     * over that one's place, fade and showing, and its colour and intensity to ease from, the one taken away dropped at
     * once.
     */
    private void takeOver(List<PlacedLight> best, float partialTick) {
        takenAway.clear();
        for (int at = 0; at < drawn.size(); at++) {
            PlacedLight light = drawn.get(at);
            if (light.ownerAt < 0) {
                takenAway.putIfAbsent(light.lying(), at);
            }
        }
        for (int at = 0; at < best.size() && !takenAway.isEmpty(); at++) {
            PlacedLight light = best.get(at);
            Integer place = light.drawn || light.flashTicks > 0 ? null : takenAway.remove(light.lying());
            if (place != null) {
                PlacedLight gone = drawn.set(place, light);
                gone.drawn = false;
                light.drawn = true;
                light.fade = gone.fade;
                light.shown = gone.shown;
                light.tookOver = gone;
                easeOn(light, gone, partialTick);
            }
        }
    }

    /** Has a light that took over another's place ease from that one's colour and intensity, if its group eases. */
    private void easeOn(PlacedLight light, PlacedLight gone, float partialTick) {
        if (light.easeOnFrom(gone, partialTick)) {
            easing.accept(light);
        }
    }

    /** A fade taken a step in, or out, from 0 to 1 and no further. */
    static float faded(float fade, boolean in, float step) {
        return Math.min(Math.max(fade + (in ? step : -step), 0F), 1F);
    }

    /** Gives free places to the chosen lights not drawn yet, best first, each fading in, a flash at full strength. */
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
