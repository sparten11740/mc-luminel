package dev.luminel.compat;

import dev.luminel.Luminel;
import dev.luminel.api.LuminelApi;
import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Copies of Luminel's API classes in other mods' jars. A mod should compile against {@code luminel-api} and never ship
 * it; one that bundles it, or shades it without moving its package, puts a second {@code dev.luminel.api} beside
 * Luminel's own, and whichever copy the game loads first serves every mod, perhaps an older one lacking what Luminel
 * and the other mods call. Luminel looks once as it starts and warns, naming every place the API lies, so the player
 * knows which mod to report: when its class loader finds the API in more than one place (Fabric's sees every mod's
 * jar), or when the API it runs with came from somewhere other than its own jar.
 */
public final class ApiCopies {
    /** The API's entry class as a resource, which every copy of the API holds. */
    static final String API_CLASS = "dev/luminel/api/LuminelApi.class";
    /** Luminel's own class as a resource, which marks Luminel's jar. */
    static final String OWN_CLASS = "dev/luminel/Luminel.class";

    private ApiCopies() {
    }

    /** Looks for copies of the API beside Luminel's own, once as Luminel starts, and warns if there are any. */
    public static void warnOfCopies() {
        List<String> places;
        try {
            places = places(Collections.list(Luminel.class.getClassLoader().getResources(API_CLASS)),
                Luminel.class.getResource("/" + OWN_CLASS), LuminelApi.class.getResource("/" + API_CLASS));
        } catch (IOException | RuntimeException failure) {
            Luminel.LOGGER.debug("Could not look for other copies of Luminel's API", failure);
            return;
        }
        if (!places.isEmpty()) {
            Luminel.LOGGER.warn("Luminel's API (dev.luminel.api) is in more than one jar: {}. A mod ships luminel-api,"
                + " which it should only compile against; whichever copy loads first serves every mod, and an older"
                + " one breaks the mods using Luminel. Report it to the author of the mod whose jar is named.", places);
        }
    }

    /**
     * The places to warn of, each jar or folder once: every place the API was {@code found} and the places of Luminel's
     * {@code own} class and of the API class {@code loaded}, when the API was found in more than one place or was not
     * loaded from Luminel's own; none when the API is Luminel's alone. Places found are compared only with one another
     * and the own and loaded ones only with each other, as a class loader may spell one jar two ways.
     */
    static List<String> places(List<URL> found, URL own, URL loaded) {
        Set<String> foundPlaces = new LinkedHashSet<>();
        found.forEach(url -> foundPlaces.add(place(url, API_CLASS)));
        String ownPlace = own == null ? null : place(own, OWN_CLASS);
        String loadedPlace = loaded == null ? null : place(loaded, API_CLASS);
        boolean loadedElsewhere = ownPlace != null && loadedPlace != null && !ownPlace.equals(loadedPlace);
        if (foundPlaces.size() <= 1 && !loadedElsewhere) {
            return List.of();
        }
        Set<String> places = new LinkedHashSet<>(foundPlaces);
        if (loadedElsewhere) {
            places.add(ownPlace);
            places.add(loadedPlace);
        }
        return new ArrayList<>(places);
    }

    /** The jar or folder a resource lies in: its URL without the resource's own path. */
    private static String place(URL resource, String path) {
        String url = resource.toString();
        return url.endsWith(path) ? url.substring(0, url.length() - path.length()) : url;
    }
}
