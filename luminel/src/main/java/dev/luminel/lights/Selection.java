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
 * Each frame's choice of the lights a backend draws. Lights of no reach, which light nothing, and lights beyond the
 * view distance plus their reach, out from any box they stand in for, are left out; the rest are ranked those in
 * {@link Sight} first, then by group priority, then by what each adds to the picture (luminance times intensity, any
 * share of its blocks' light and the lights it counts as, more for a gentler falloff, times reach squared over square
 * distance, the reach out from any box it stands in for, by the light as set rather than as eased), those drawn last
 * frame favored so lights near the cap do not trade places. A light left out that outranks the worst chosen,
 * unfavored, for {@link #DUE_TICKS} on end is favored too, so a still scene ends with the same lights whatever came
 * before. A light of a kind the backend does not draw is never chosen, and is dropped at once when the backend
 * changes, so a mod reading the status draws its fallback for it.
 *
 * <p>Lights fade in and out over {@link #FADE_TICKS}, and a newly chosen one takes a place only once one is free, so
 * the backend never draws more than it takes and no light pops in or out; only a flash starts at full strength. A light
 * placed lying just as one taken away and still drawn takes over its place and fade, and, where it eases, eases from
 * its color and intensity as a set would, so the two are drawn as one.
 */
final class Selection {
    /** Ticks a light takes to fade fully in or out. */
    static final float FADE_TICKS = 3F;
    /** How many times more a light drawn last frame, or due, counts in the ranking than one that was not. */
    static final double DRAWN_FAVOR = 1.5;
    /** How long a light left out must outrank the worst chosen before it is favored as if drawn, in ticks. */
    static final float DUE_TICKS = 20F;
    /** The least square distance the ranking divides by, in square blocks, so a light at the camera ranks finitely. */
    private static final double NEAREST_SQUARED = 1;
    /** How many times the usual falloff's light the gentlest counts as: about how much more it adds on a wall. */
    private static final double GENTLEST_ADDS = 3;
    /** How much each channel of a color counts towards how bright it looks, as Rec. 709 weighs them. */
    private static final double RED_LUMINANCE = 0.2126;
    private static final double GREEN_LUMINANCE = 0.7152;
    private static final double BLUE_LUMINANCE = 0.0722;
    /** A channel's brightest value in a 0xRRGGBB color, and the bits of one channel. */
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
    /** Told of a light taking over another's place whose color or intensity is on its way, to be keyframed. */
    private final Consumer<PlacedLight> easing;
    /** Whether the backend draws the shadows far lights need ({@link PlacedLight#reach}). */
    boolean drawsFar;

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
        Set<Class<? extends Light>> kinds, float elapsedTicks, long frame) {
        for (int at = 0; at < drawn.size(); at++) {
            drawn.get(at).chosen = false;
            drawn.get(at).tookOver = null;
        }
        candidates.clear();
        if (maxLights > 0) {
            gather(groups, view, kinds, frame);
        }
        List<PlacedLight> best = ranking.best(candidates, maxLights);
        for (int at = 0; at < best.size(); at++) {
            best.get(at).chosen = true;
        }
        press(best, maxLights, elapsedTicks, frame);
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

    /** The last frame's candidates, in the order gathered, kept until the next frame or until the level is left. */
    List<PlacedLight> candidates() {
        return candidates;
    }

    /** The lights the last frame chose, best first, kept until the next frame or until the level is left. */
    List<PlacedLight> chosen() {
        return ranking.lastBest();
    }

    /** Forgets every light drawn, as the level they lit is left. */
    void forget() {
        drawn.forEach(light -> light.drawn = false);
        drawn.clear();
        candidates.clear();
        ranking.forget();
    }

    /** Places every group's lights in play and gathers those the backend may draw. */
    private void gather(Collection<Group> groups, Viewpoint view, Set<Class<? extends Light>> kinds, long frame) {
        for (Group group : groups) {
            if (group.place(view.partialTick(), ships, frame, false)) {
                considerEach(group.playing, view, kinds, frame);
            }
        }
    }

    private void considerEach(List<PlacedLight> lights, Viewpoint view, Set<Class<? extends Light>> kinds,
        long frame) {
        for (int at = 0; at < lights.size(); at++) {
            consider(lights.get(at), view, kinds, frame);
        }
    }

    /**
     * Measures a light and gathers it unless it is unplaced, of a kind the backend does not draw, of no reach, or out
     * of reach.
     */
    private void consider(PlacedLight light, Viewpoint view, Set<Class<? extends Light>> kinds, long frame) {
        Light set = light.light();
        if (!light.placed || !kinds.contains(set.getClass()) || !reaches(set)) {
            return;
        }
        light.drawnFar = drawsFar;
        light.measure(view);
        light.chosen = false;
        double lit = light.rankedReach();
        double reach = lit + view.viewDistance();
        if (!(light.distanceSquared <= reach * reach)) {
            return;
        }
        light.look(view);
        light.merit = Math.max(luminance(set.color()), luminance(LightKind.of(set).endColor(set)))
            * PlacedLight.drawnIntensity(set) * (GENTLEST_ADDS - (GENTLEST_ADDS - 1) * LightKind.of(set).falloff(set))
            * lit * lit / Math.max(light.distanceSquared, NEAREST_SQUARED);
        light.contribution = light.merit * (light.drawn || due(light, frame) ? DRAWN_FAVOR : 1);
        light.gathered = candidates.size();
        candidates.add(light);
    }

    /** Whether a light left out outranked the worst chosen for {@link #DUE_TICKS} up to the frame before. */
    private static boolean due(PlacedLight light, long frame) {
        return light.pressedFrame == frame - 1 && light.pressedTicks >= DUE_TICKS;
    }

    /**
     * Times each light left out that outranks the worst of the {@code most} chosen, unfavored, or is chosen and waits
     * for a place: once it has for {@link #DUE_TICKS} on end it is favored as the lights drawn are, so it takes the
     * place of one it outranks and keeps it while that one fades out.
     */
    private void press(List<PlacedLight> best, int most, float elapsedTicks, long frame) {
        if (best.isEmpty() || best.size() < most) {
            return;
        }
        PlacedLight worst = best.get(best.size() - 1);
        for (int at = 0; at < candidates.size(); at++) {
            PlacedLight light = candidates.get(at);
            if (!light.drawn && (light.chosen || Ranking.outranks(light, worst))) {
                light.pressedTicks = (light.pressedFrame == frame - 1 ? light.pressedTicks : 0F) + elapsedTicks;
                light.pressedFrame = frame;
            }
        }
    }

    /** Whether a light reaches anywhere, so a backend may draw it: a reach of 0 never reaches the shader. */
    static boolean reaches(Light light) {
        return light.reach() > 0F;
    }

    /** How bright a color, 0xRRGGBB as it looks on a block, looks: from 0 for black to 1 for white. */
    static double luminance(int rgb) {
        return (RED_LUMINANCE * (rgb >> 16 & CHANNEL_BITS) + GREEN_LUMINANCE * (rgb >> 8 & CHANNEL_BITS)
            + BLUE_LUMINANCE * (rgb & CHANNEL_BITS)) / CHANNEL_MAX;
    }

    /**
     * Fades the lights drawn a step in when chosen and out when not; those faded out give up their places, and at once
     * those of a kind the backend no longer draws, which it would draw as another kind while they faded, and those set
     * to no reach, which light nothing from then on.
     */
    private void fade(float step, Set<Class<? extends Light>> kinds) {
        Iterator<PlacedLight> lights = drawn.iterator();
        while (lights.hasNext()) {
            PlacedLight light = lights.next();
            light.fade = faded(light.fade, light.chosen, step);
            Light set = light.light();
            if (!light.chosen && light.fade <= 0F || !kinds.contains(set.getClass()) || !reaches(set)) {
                light.drawn = false;
                lights.remove();
            }
        }
    }

    /**
     * Has each chosen light not drawn yet that lies just as a drawn light taken away ({@link PlacedLight#lying}) take
     * over that one's place, fade and showing, and its color and intensity to ease from, the one taken away dropped at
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

    /** Has a light that took over another's place ease from that one's color and intensity, if it eases. */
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
