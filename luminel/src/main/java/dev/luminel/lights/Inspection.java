package dev.luminel.lights;

import dev.luminel.api.LightKey;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LightPriority;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * What the registry and the last frame's choice say of each placed light and each owner, for the debugging commands
 * and overlay: read from what they keep already, so nothing is worked out unless asked.
 */
public final class Inspection {
    private Inspection() {
    }

    /**
     * One light as the last frame left it.
     *
     * @param light    the light as drawn: its ends, facing and cone in the world, color, reach and fade
     * @param owner    the mod id of its owner
     * @param group    its group's number among its owner's groups, from 1
     * @param kind     point, segment or spot, and whether it is a flash
     * @param state    drawn, or why not
     * @param distance from the last frame's camera to the nearest point of its stretch, in blocks
     * @param place    where it lies as given, as a mod keys it by place
     */
    public record LightRow(DrawnLight light, String owner, int group, String kind, LightReason state, double distance,
        LightKey place) {
    }

    /**
     * One owner's lights: placed, drawn, waiting for their first shadow volume, standing in and set aside now, and
     * since the start refused past its cap or cleared by a lease.
     */
    public record OwnerRow(String owner, int placed, int drawn, int waiting, int standingIn, int setAside,
        int refused, int leasedOut) {
    }

    /** The nearest of the lights asked for, and how many there are in all. */
    public record Listing(List<LightRow> rows, int total) {
    }

    /**
     * One light of the last frame's ranking: its place from 1, its row as {@link #lights} gives it, its group's
     * priority, how far it lit for ranking ({@link PlacedLight#rankedReach}) and the contribution it was ranked by.
     */
    public record RankedRow(int place, LightRow row, LightPriority priority, double rankedReach, double contribution) {
    }

    /**
     * The last frame's ranking around the backend's cap: the cap, how many lights were ranked and how many of them are
     * the owner's asked for (all for every owner), how many times more a light drawn the frame before counted, and the
     * rows listed just inside the cap and just past it.
     */
    public record AtCap(int cap, int ranked, int asked, double drawnFavor, List<RankedRow> inside,
        List<RankedRow> past) {
        /** Whether as many lights were ranked as the cap takes, so one sat at it. */
        public boolean reached() {
            return cap > 0 && ranked >= cap;
        }
    }

    /** A light placed, or fading out once taken away, with its square distance from the last frame's camera. */
    private record Near(PlacedLight light, boolean placed, double distanceSquared) {
    }

    /**
     * The lights placed, of that owner or of every owner for null, and those fading out once taken away, nearest the
     * last frame's camera first, at most {@code most}.
     */
    public static Listing lights(LightRegistry registry, String owner, int most) {
        Viewpoint view = registry.lastView();
        List<Near> near = new ArrayList<>();
        Set<PlacedLight> placed = new HashSet<>();
        for (Group group : registry.litGroups()) {
            if (owner == null || group.owner.modId().equals(owner)) {
                group.lights.forEach(light -> near.add(near(light, true, view)));
                group.flashes.forEach(flash -> near.add(near(flash, true, view)));
            }
        }
        near.forEach(seen -> placed.add(seen.light()));
        for (PlacedLight light : registry.drawnLights()) {
            if (!placed.contains(light) && (owner == null || light.group.owner.modId().equals(owner))) {
                near.add(near(light, false, view));
            }
        }
        near.sort(Comparator.comparingDouble(Near::distanceSquared));
        List<LightRow> rows = new ArrayList<>();
        for (Near seen : near.subList(0, Math.min(most, near.size()))) {
            rows.add(row(registry, seen));
        }
        return new Listing(rows, near.size());
    }

    /**
     * The last frame's ranking around the backend's cap: for every owner (null) the places from {@code around} below
     * the cap to {@code around} past it, for one owner up to {@code around} of its lights each side of the cap, nearest
     * it. Places up to the cap are the frame's own choice, in its order; only the rest are ranked here, by
     * {@link Ranking#compare}, so a frame pays nothing for it.
     */
    public static AtCap atCap(LightRegistry registry, String owner, int around) {
        List<PlacedLight> chosen = registry.chosenLights();
        Set<PlacedLight> taken = new HashSet<>(chosen);
        List<PlacedLight> order = new ArrayList<>(chosen);
        registry.rankedLights().stream().filter(light -> !taken.contains(light)).sorted(Ranking::compare)
            .forEach(order::add);
        Predicate<PlacedLight> asked = light -> owner == null || light.group.owner.modId().equals(owner);
        // Every owner's window holds the place at the cap and the `around` below it.
        int mostInside = owner == null ? around + 1 : around;
        List<RankedRow> inside = new ArrayList<>();
        for (int at = chosen.size() - 1; at >= 0 && inside.size() < mostInside; at--) {
            if (asked.test(order.get(at))) {
                inside.add(0, ranked(registry, order.get(at), at + 1));
            }
        }
        List<RankedRow> past = new ArrayList<>();
        for (int at = chosen.size(); at < order.size() && past.size() < around; at++) {
            if (asked.test(order.get(at))) {
                past.add(ranked(registry, order.get(at), at + 1));
            }
        }
        return new AtCap(registry.lastMaxLights(), order.size(), (int) order.stream().filter(asked).count(),
            Selection.DRAWN_FAVOR, inside, past);
    }

    /** Every owner with lights placed, refused or leased out, most lights placed first. */
    public static List<OwnerRow> owners(LightRegistry registry) {
        List<OwnerRow> rows = new ArrayList<>();
        for (Map.Entry<LightOwner, LightRegistry.Tally> entry : registry.tallies().entrySet()) {
            LightRegistry.Tally tally = entry.getValue();
            if (!tally.placed.isEmpty() || tally.refused > 0 || tally.leasedOut > 0) {
                rows.add(owner(registry, entry.getKey(), tally));
            }
        }
        rows.sort(Comparator.comparingInt(OwnerRow::placed).reversed().thenComparing(OwnerRow::owner));
        return rows;
    }

    private static OwnerRow owner(LightRegistry registry, LightOwner owner, LightRegistry.Tally tally) {
        int drawn = 0;
        int waiting = 0;
        for (PlacedLight light : registry.drawnLights()) {
            if (light.group.owner == owner) {
                drawn += light.shown ? 1 : 0;
                waiting += light.shown ? 0 : 1;
            }
        }
        int standingIn = 0;
        int setAside = 0;
        for (PlacedLight light : tally.placed) {
            standingIn += light.standInBlocks().length > 0 || light.aboardBlocks().length > 0 ? 1 : 0;
            setAside += light.setAside ? 1 : 0;
        }
        return new OwnerRow(owner.modId(), tally.placed.size(), drawn, waiting, standingIn, setAside, tally.refused,
            tally.leasedOut);
    }

    private static Near near(PlacedLight light, boolean placed, Viewpoint view) {
        return new Near(light, placed, view == null ? 0 : light.distanceSquaredTo(view.x(), view.y(), view.z()));
    }

    /** A light the last frame ranked, at that place; taken away since if no longer among its owner's. */
    private static RankedRow ranked(LightRegistry registry, PlacedLight light, int place) {
        LightRow row = row(registry, near(light, light.ownerAt >= 0, registry.lastView()));
        return new RankedRow(place, row, light.group.priority, light.rankedReach(), light.contribution);
    }

    private static LightRow row(LightRegistry registry, Near seen) {
        PlacedLight light = seen.light();
        String kind = LightKind.of(light.light()).name().toLowerCase(Locale.ROOT)
            + (light.flashTicks > 0 ? " flash" : "");
        LightReason state = seen.placed() ? stateOf(registry, light) : LightReason.TAKEN_AWAY;
        return new LightRow(light, light.group.owner.modId(), light.group.number, kind, state,
            Math.sqrt(seen.distanceSquared()), LightKey.at(light.light()));
    }

    /**
     * How a placed light stood in the last frame: the checks follow those {@link Selection} makes, in its order, then
     * how far its choice got.
     */
    static LightReason stateOf(LightRegistry registry, PlacedLight light) {
        LightReason passedOver = passedOver(registry, light);
        return passedOver != null ? passedOver : chosenState(light);
    }

    /** Whether the last frame weighed the light against the others and found the box round its reach in sight. */
    static boolean inSight(LightRegistry registry, PlacedLight light) {
        return light.inSight && passedOver(registry, light) == null;
    }

    /** Why the last frame passed the light over before weighing it, or null where it weighed it. */
    private static LightReason passedOver(LightRegistry registry, PlacedLight light) {
        Viewpoint view = registry.lastView();
        if (view == null || registry.lastMaxLights() == 0) {
            return LightReason.NOTHING_DRAWS;
        }
        if (light.setAside) {
            return LightReason.SET_ASIDE;
        }
        if (!registry.lastKinds().contains(light.light().getClass())) {
            return LightReason.KIND_NOT_DRAWN;
        }
        if (!light.group.shown) {
            return LightReason.HIDDEN_BY_POSE;
        }
        if (!light.placed) {
            return LightReason.NO_SHIP;
        }
        if (!Selection.reaches(light.light())) {
            return LightReason.NO_REACH;
        }
        double reach = light.rankedReach() + view.viewDistance();
        if (!(light.distanceSquared <= reach * reach)) {
            return LightReason.OUT_OF_REACH;
        }
        return null;
    }

    /** How far a light that was a candidate in the last frame got: drawn, waiting, or ranked below the cap. */
    private static LightReason chosenState(PlacedLight light) {
        if (light.chosen && light.drawn) {
            if (!light.shown) {
                return LightReason.WAITING_FOR_SHADOWS;
            }
            return light.fade < 1F ? LightReason.FADING_IN : LightReason.DRAWN;
        }
        if (light.chosen) {
            return LightReason.WAITING_FOR_PLACE;
        }
        return light.inSight ? LightReason.PAST_CAP : LightReason.OUT_OF_SIGHT_PAST_CAP;
    }
}
