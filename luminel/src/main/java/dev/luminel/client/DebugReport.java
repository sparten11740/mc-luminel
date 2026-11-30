package dev.luminel.client;

import dev.luminel.LuminelClient;
import dev.luminel.api.LightStatus;
import dev.luminel.lights.DrawnLight;
import dev.luminel.lights.Inspection;
import dev.luminel.lights.LightReason;
import dev.luminel.lights.LightRegistry;
import dev.luminel.render.PassTiming;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * What the debugging commands say, a chat line each, and the line on the debug screen: the lights near the camera and
 * why each is drawn or not, each owner's lights, and in one line what draws them and at what cost.
 */
public final class DebugReport {
    /** How many lights {@code /luminel lights} lists, the nearest. */
    private static final int PAGE = 10;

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

    /** Each owner with lights: placed, drawn, waiting for shadows, standing in, set aside, refused and leased out. */
    public static List<Component> owners(LuminelClient client) {
        List<Component> lines = new ArrayList<>();
        List<Inspection.OwnerRow> rows = Inspection.owners(client.registry());
        lines.add(Component.literal(rows.isEmpty() ? "No owner has lights placed" : String.format(Locale.ROOT,
            "Owners, each with its nearest %d lights in play and at most %d kept:", LightRegistry.MOST_LIGHTS_PER_OWNER,
            LightRegistry.MOST_KEPT_PER_OWNER)));
        for (Inspection.OwnerRow row : rows) {
            lines.add(Component.literal(String.format(Locale.ROOT, "%s: %d placed, %d drawn, %d waiting for shadows,"
                + " %d standing in, %d set aside, %d refused%s", row.owner(), row.placed(), row.drawn(), row.waiting(),
                row.standingIn(), row.setAside(), row.refused(),
                row.leasedOut() == 0 ? "" : ", " + row.leasedOut() + " leased out")));
        }
        return lines;
    }

    /**
     * The debug screen's line: the backend, the lights it drew of those placed, and what it costs
     * ({@link dev.luminel.backend.Backend#debugSummary}).
     */
    public static String debugScreenLine(LuminelClient client) {
        PassTiming.GAME.read(System.nanoTime());
        String summary = client.activeBackend().debugSummary();
        return String.format(Locale.ROOT, "Luminel: %s, %d of %d lights drawn%s", client.activeBackend().id(),
            client.drawnLights(), client.registry().count(), summary == null ? "" : ", " + summary);
    }

    /** A light's line: whose it is, what and where, whether it was drawn or why not, and its place key, coloured. */
    private static MutableComponent lightLine(LuminelClient client, Inspection.LightRow row) {
        DrawnLight light = row.light();
        String colours = String.format(Locale.ROOT, "%06x", light.colour())
            + (light.coloursRun() ? String.format(Locale.ROOT, " to %06x", light.endColour()) : "");
        String text = String.format(Locale.ROOT, "%s #%d %s %s, %s, reach %.1f, %.1f away, place %s: %s", row.owner(),
            row.group(), row.kind(), where(light), colours, light.reach(), row.distance(), row.place(),
            outcome(client, row));
        return Component.literal(text).withColor(row.state().look().rgb());
    }

    /** Where a light lies: its point or its stretch's ends, and its facing or a spot light's aim and cone. */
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
            case PAST_CAP, OUT_OF_SIGHT_PAST_CAP, WAITING_FOR_PLACE -> " of " + status.maxLights();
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
