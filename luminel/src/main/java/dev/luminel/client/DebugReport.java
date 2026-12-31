package dev.luminel.client;

import dev.luminel.LuminelClient;
import dev.luminel.api.LightPriority;
import dev.luminel.api.LightStatus;
import dev.luminel.backend.MaskState;
import dev.luminel.lights.DrawnLight;
import dev.luminel.lights.Inspection;
import dev.luminel.lights.LightReason;
import dev.luminel.lights.LightRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * What the debugging commands say, a chat line each, and the line on the debug screen: the lights near the camera or
 * ranked around the cap and why each is drawn or not, each owner's lights, and in one line what draws them and at what
 * cost.
 */
public final class DebugReport {
    /** How many lights {@code /luminel lights} lists, the nearest. */
    private static final int PAGE = 10;
    /** How many places {@code /luminel lights cap} lists each side of the cap. */
    private static final int AROUND_CAP = 10;

    private DebugReport() {
    }

    /** The lights near the camera, of one owner or of every owner for null, nearest first, a line each. */
    public static List<Component> lights(LuminelClient client, String owner) {
        Inspection.Listing listing = Inspection.lights(client.registry(), owner, PAGE);
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(String.format(Locale.ROOT, "Lights%s near the camera, %d of %d, backend %s:",
            owner == null ? "" : " of " + owner, listing.rows().size(), listing.total(), client.activeBackend().id())));
        listing.rows().forEach(row -> lines.add(lightLine(client, row)));
        int more = listing.total() - listing.rows().size();
        if (more > 0) {
            lines.add(Component.literal("... " + more + " more" + (owner == null
                ? "; /luminel lights <owner> lists one mod's" : "")));
        }
        for (Inspection.OwnerRow row : Inspection.owners(client.registry())) {
            if (row.refused() > 0 && (owner == null || owner.equals(row.owner()))) {
                lines.add(Component.literal(row.owner() + ": " + row.refused() + " lights refused past the "
                    + LightRegistry.MOST_KEPT_PER_OWNER + " one mod may keep").withStyle(ChatFormatting.RED));
            }
        }
        return lines;
    }

    /**
     * The last frame's ranking around the backend's cap, of one owner or of every owner for null, a line each, with a
     * line marking the cap.
     */
    public static List<Component> atCap(LuminelClient client, String owner) {
        Inspection.AtCap ranking = Inspection.atCap(client.registry(), owner, AROUND_CAP);
        String backend = client.activeBackend().id();
        if (ranking.cap() == 0) {
            return List.of(Component.literal("Nothing draws" + nothingDraws(client, client.registry().status())));
        }
        if (!ranking.reached()) {
            return List.of(Component.literal(String.format(Locale.ROOT, "Nothing is at the cap of %d: %d ranked last"
                + " frame%s, backend %s", ranking.cap(), ranking.ranked(),
                owner == null ? "" : ", " + ranking.asked() + " of them " + owner + "'s", backend)));
        }
        if (ranking.asked() == 0) {
            return List.of(Component.literal("No light of " + owner + " was ranked last frame, so none is near the cap"
                + " of " + ranking.cap()));
        }
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(String.format(Locale.ROOT, "Lights%s around the cap of %d, %d of %d ranked,"
            + " backend %s; lights drawn last frame, or better than the last inside for a second, count %s times:",
            owner == null ? "" : " of " + owner, ranking.cap(), ranking.inside().size() + ranking.past().size(),
            ranking.asked(), backend, ranking.drawnFavor())));
        ranking.inside().forEach(row -> lines.add(rankedLine(client, row)));
        lines.add(Component.literal("--- the backend's cap of " + ranking.cap() + " ---"));
        ranking.past().forEach(row -> lines.add(rankedLine(client, row)));
        return lines;
    }

    /** Each owner with lights: placed, drawn, waiting for shadows, standing in, set aside, refused, leased out. */
    public static List<Component> owners(LuminelClient client) {
        List<Component> lines = new ArrayList<>();
        List<Inspection.OwnerRow> rows = Inspection.owners(client.registry());
        lines.add(Component.literal(rows.isEmpty() ? "No owner has lights placed" : String.format(Locale.ROOT,
            "Owners, each with its nearest %d lights in play and at most %d kept:", LightRegistry.MOST_LIGHTS_PER_OWNER,
            LightRegistry.MOST_KEPT_PER_OWNER)));
        for (Inspection.OwnerRow row : rows) {
            lines.add(Component.literal(String.format(Locale.ROOT, "%s: %d placed, %d drawn, %d waiting for shadows,"
                + " %d standing in, %d set aside, %d refused%s", row.owner(), row.placed(), row.drawn(),
                row.waiting(), row.standingIn(), row.setAside(), row.refused(),
                row.leasedOut() == 0 ? "" : ", " + row.leasedOut() + " leased out")));
        }
        return lines;
    }

    /**
     * The debug screen's line: the backend, the lights it drew of those placed, and what it costs
     * ({@link dev.luminel.backend.Backend#debugSummary}), or null where the player's settings hide it. It never starts
     * macOS's pass timer, which stalls frames.
     */
    public static String debugScreenLine(LuminelClient client) {
        List<String> lines = debugScreenLines(client);
        return lines == null ? null : String.join(", ", lines);
    }

    /**
     * The debug screen's line cut into short lines, for the screen from 1.21.11 on, which may put Luminel's group in
     * its right-hand column, aligned right, where one long line would run over the left one's; null where hidden.
     */
    public static List<String> debugScreenLines(LuminelClient client) {
        if (!client.debugLine()) {
            return null;
        }
        List<String> lines = new ArrayList<>();
        lines.add(String.format(Locale.ROOT, "Luminel: %s, %d of %d lights drawn", client.activeBackend().id(),
            client.drawnLights(), client.registry().count()));
        String summary = client.activeBackend().debugSummary();
        if (summary != null) {
            lines.addAll(List.of(summary.split(", ")));
        }
        return lines;
    }

    /**
     * A light's line: whose it is, what and where, the lights it counts as and its falloff unless 1, whether it was
     * drawn or why not, and its place key, colored.
     */
    private static MutableComponent lightLine(LuminelClient client, Inspection.LightRow row) {
        DrawnLight light = row.light();
        String colors = String.format(Locale.ROOT, "%06x", light.color())
            + (light.colorsRun() ? String.format(Locale.ROOT, " to %06x", light.endColor()) : "");
        return line(client, row, "", String.format(Locale.ROOT, " %s, %s, reach %.1f%s%s, %.1f away, place %s",
            where(light), colors, light.reach(), counted(light.countsAs()), falloff(light), row.distance(),
            row.place()));
    }

    /** A ranked light's line: its place and row, with its ranked reach, contribution and priority. */
    private static MutableComponent rankedLine(LuminelClient client, Inspection.RankedRow ranked) {
        Inspection.LightRow row = ranked.row();
        DrawnLight light = row.light();
        String boxed = light.standInBox() == null ? ""
            : String.format(Locale.ROOT, ", %s, ranked reach %.1f", box(light), ranked.rankedReach());
        String priority = ranked.priority() == LightPriority.NORMAL ? ""
            : ", priority " + ranked.priority().name().toLowerCase(Locale.ROOT);
        return line(client, row, ranked.place() + ". ", String.format(Locale.ROOT, ", reach %.1f%s%s%s, %.1f away,"
            + " contribution %.3g%s", light.reach(), counted(light.countsAs()), falloff(light), boxed, row.distance(),
            ranked.contribution(), priority));
    }

    /** The lights a light counts as, as a line shows them, or nothing for 1. */
    static String counted(float count) {
        return count == 1F ? "" : String.format(Locale.ROOT, ", counts as %.1f", count);
    }

    /** A light's falloff, as a line shows it, or nothing for 1. */
    private static String falloff(DrawnLight light) {
        return light.falloff() == 1F ? "" : String.format(Locale.ROOT, ", falloff %.2f", light.falloff());
    }

    /**
     * A light's line, colored by how it stood: {@code before} it, whose and what it is, then {@code details}, then
     * whether it was drawn or why not, how its mask fares, and whether its beam is left out.
     */
    private static MutableComponent line(LuminelClient client, Inspection.LightRow row, String before,
        String details) {
        String text = String.format(Locale.ROOT, "%s%s #%d %s%s: %s%s%s", before, row.owner(), row.group(), row.kind(),
            details, outcome(client, row), mask(client, row), beam(client, row));
        return Component.literal(text).withStyle(style -> style.withColor(row.state().look().rgb()));
    }

    /** That a light's beam in the air is left out, or nothing. */
    private static String beam(LuminelClient client, Inspection.LightRow row) {
        return client.beamsDrawn() && client.depthLights().leavesBeamOut(row.light())
            ? ", no beam, as no room is left for its shadows" : "";
    }

    /** How a light's mask fares, or nothing for a light without one or not drawn though its image is up. */
    private static String mask(LuminelClient client, Inspection.LightRow row) {
        if (row.light().mask() == null) {
            return "";
        }
        MaskState state = client.activeBackend().maskState(row.light());
        return state == MaskState.SHOWN && !row.state().drawn() ? "" : ", mask " + state.word();
    }

    /** The stand-in box a light stands in for now, which it must have, in words. */
    private static String box(DrawnLight light) {
        return "standing in for box " + light.standInBox();
    }

    /**
     * Where a light lies: its point or its stretch's ends, its facing or a spot light's aim and cone, and the stand-in
     * box it stands in for now.
     */
    private static String where(DrawnLight light) {
        String at = String.format(Locale.ROOT, "%.1f %.1f %.1f", light.x1(), light.y1(), light.z1());
        if (light.x1() != light.x2() || light.y1() != light.y2() || light.z1() != light.z2()) {
            at += String.format(Locale.ROOT, " to %.1f %.1f %.1f", light.x2(), light.y2(), light.z2());
        }
        if (light.hasFacing()) {
            at += String.format(Locale.ROOT, " facing %.2f %.2f %.2f", light.facingX(), light.facingY(),
                light.facingZ());
        }
        if (light.hasCone()) {
            at += String.format(Locale.ROOT, " cone %.0f°", Math.toDegrees(light.coneOuter()));
        }
        if (light.standInBox() != null) {
            at += " " + box(light);
        }
        return at;
    }

    /** Whether the light was drawn and at what fade, or why not, with what of the backend explains it. */
    private static String outcome(LuminelClient client, Inspection.LightRow row) {
        LightReason state = row.state();
        float fade = row.light().fade();
        if (state == LightReason.DRAWN) {
            return state.description();
        }
        if (state == LightReason.FADING_IN) {
            return String.format(Locale.ROOT, "drawn, fading in at %.2f", fade);
        }
        String why = "not drawn, " + state.description() + context(client, state);
        return fade > 0F ? why + String.format(Locale.ROOT, ", fading out at %.2f", fade) : why;
    }

    /** What of the backend or the shader pack explains a reason, as a few words after it, or nothing. */
    private static String context(LuminelClient client, LightReason state) {
        LightStatus status = client.registry().status();
        return switch (state) {
            case PAST_CAP, OUT_OF_SIGHT_PAST_CAP, WAITING_FOR_PLACE -> " of " + status.maxLights().orElse(0);
            case SET_ASIDE -> " of " + LightRegistry.MOST_LIGHTS_PER_OWNER;
            case KIND_NOT_DRAWN -> " (" + status.backend() + ")";
            case NOTHING_DRAWS -> nothingDraws(client, status);
            default -> "";
        };
    }

    /** Why nothing draws: the pick held to none, a shader pack without Luminel's contract, or no backend here. */
    private static String nothingDraws(LuminelClient client, LightStatus status) {
        if (client.selector().held() != null) {
            return ": the backend is held to " + client.selector().held();
        }
        if (status.shaderPack()) {
            return ": the shader pack does not take Luminel's lights (drawUnderShaderPacks draws them over it)";
        }
        return ": no backend can draw here";
    }
}
