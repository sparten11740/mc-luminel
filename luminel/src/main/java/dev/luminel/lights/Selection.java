package dev.luminel.lights;

import dev.luminel.api.Light;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * Each frame's choice of the lights a backend draws, when more are placed than it can take. Lights farther from the
 * camera than the game draws the world, plus their reach, are left out; the rest are ranked those in sight first
 * (lights none of whose reach is in view, beside or behind the camera, take only the places left over, see
 * {@link Sight}), then by their group's priority, then by how much each adds to the picture, its intensity times its
 * reach squared over its square distance, those drawn last frame favoured so that two lights near the cap do not trade
 * places frame after frame. The best are chosen, as many as the backend takes. A light of a kind the backend does not
 * draw (a spot light, for a backend drawing no cones) is never chosen, so a mod reading the status draws its own
 * fallback for it alone. A light given in a ship's plot that no ship holds this frame is not placed, and so not
 * chosen. Lights fade in and out over {@link #FADE_TICKS}: one no longer chosen, hidden or removed fades out in its
 * place, and a newly chosen one takes a place only once one is free, so the backend never draws more than it takes and
 * no light pops in or out; only a flash, lit for a moment on purpose, takes its place at full strength at once.
 */
final class Selection {
    /** Ticks a light takes to fade fully in or out. */
    static final float FADE_TICKS = 3F;
    /** How many times more a light drawn last frame counts in the ranking than one that was not. */
    private static final double DRAWN_FAVOUR = 1.5;
    /** The least square distance the ranking divides by, in square blocks, so a light at the camera ranks finitely. */
    private static final double NEAREST_SQUARED = 1;
    /** The ranking: the lights in sight first, then higher priority, then the larger contribution. */
    private static final Comparator<PlacedLight> RANK =
        Comparator.comparing((PlacedLight light) -> light.inSight).reversed()
            .thenComparing(Comparator.comparing((PlacedLight light) -> light.group.priority).reversed())
            .thenComparing(Comparator.comparingDouble((PlacedLight light) -> light.contribution).reversed());

    /** The lights that may be drawn this frame, best first once ranked. */
    private final List<PlacedLight> candidates = new ArrayList<>();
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
     * the lights to draw, each at its fade.
     */
    List<PlacedLight> choose(Collection<Group> groups, Viewpoint view, int maxLights,
        Set<Class<? extends Light>> kinds, float elapsedTicks) {
        drawn.forEach(light -> light.chosen = false);
        gather(groups, view, kinds);
        candidates.sort(RANK);
        candidates.subList(0, Math.min(maxLights, candidates.size())).forEach(light -> light.chosen = true);
        float step = elapsedTicks / FADE_TICKS;
        fade(step);
        admit(maxLights, step);
        trim(maxLights);
        return drawn;
    }

    /** Forgets every light drawn, as the level they lit is left. */
    void forget() {
        drawn.forEach(light -> light.drawn = false);
        drawn.clear();
        candidates.clear();
    }

    /**
     * Places every group's lights and gathers those shown, placed, of the kinds the backend draws and in reach of
     * anything drawn.
     */
    private void gather(Collection<Group> groups, Viewpoint view, Set<Class<? extends Light>> kinds) {
        candidates.clear();
        for (Group group : groups) {
            if (group.place(view.partialTick(), ships)) {
                group.lights.forEach(light -> consider(light, view, kinds));
                group.flashes.forEach(flash -> consider(flash, view, kinds));
            }
        }
    }

    /**
     * Measures a light and gathers it, with what it adds to the picture, unless it is not placed this frame, of a kind
     * the backend does not draw, or out of reach.
     */
    private void consider(PlacedLight light, Viewpoint view, Set<Class<? extends Light>> kinds) {
        if (!light.placed || !kinds.contains(light.light().getClass())) {
            return;
        }
        light.measure(view);
        light.chosen = false;
        double reach = light.reach() + view.viewDistance();
        if (light.distanceSquared > reach * reach) {
            return;
        }
        double favour = light.drawn ? DRAWN_FAVOUR : 1;
        light.contribution = light.intensity() * light.reach() * light.reach()
            / Math.max(light.distanceSquared, NEAREST_SQUARED) * favour;
        candidates.add(light);
    }

    /** Fades the lights drawn a step in when chosen and out when not; those faded out give up their places. */
    private void fade(float step) {
        Iterator<PlacedLight> lights = drawn.iterator();
        while (lights.hasNext()) {
            PlacedLight light = lights.next();
            light.fade = Math.min(Math.max(light.fade + (light.chosen ? step : -step), 0F), 1F);
            if (!light.chosen && light.fade <= 0F) {
                light.drawn = false;
                lights.remove();
            }
        }
    }

    /**
     * Gives free places to the chosen lights not drawn yet, best first, each starting its fade in, or, a flash, at
     * full strength at once.
     */
    private void admit(int maxLights, float step) {
        for (PlacedLight light : candidates) {
            if (!light.chosen || drawn.size() >= maxLights) {
                return;
            }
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
        drawn.sort(Comparator.comparingDouble((PlacedLight light) -> light.fade).reversed());
        List<PlacedLight> beyond = drawn.subList(maxLights, drawn.size());
        beyond.forEach(light -> light.drawn = false);
        beyond.clear();
    }
}
