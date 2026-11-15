package dev.luminel.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Where copies of the API lie beside Luminel's own: nothing to warn of when the API is found in Luminel's jar alone, or
 * in its classes folder in a development run; every jar holding it when a class loader finds it in more than one; and
 * Luminel's jar with the one the API was loaded from when they differ, however the loader spells its jars.
 */
class ApiCopiesTest {
    private static final String LUMINEL = "jar:file:/game/mods/luminel.jar!/";
    private static final String OTHER = "jar:file:/game/mods/othermod.jar!/";
    /** A handler for NeoForge's union scheme, which Java lacks; the tests only read the URLs back as text. */
    private static final URLStreamHandler UNION = new URLStreamHandler() {
        @Override
        protected URLConnection openConnection(URL url) {
            throw new UnsupportedOperationException(url.toString());
        }
    };

    @Test
    void theApiInLuminelsJarAloneIsNothingToWarnOf() throws MalformedURLException {
        assertEquals(List.of(), ApiCopies.places(List.of(api(LUMINEL)), own(LUMINEL), api(LUMINEL)));
    }

    @Test
    void theApiInADevelopmentRunsClassesFolderIsNothingToWarnOf() throws MalformedURLException {
        String classes = "file:/workspace/luminel/build/classes/java/main/";
        assertEquals(List.of(), ApiCopies.places(List.of(api(classes)), own(classes), api(classes)));
    }

    @Test
    void theApiFoundInTwoJarsIsWarnedOfNamingBoth() throws MalformedURLException {
        assertEquals(List.of(LUMINEL, OTHER),
            ApiCopies.places(List.of(api(LUMINEL), api(OTHER)), own(LUMINEL), api(LUMINEL)));
    }

    @Test
    void theApiLoadedFromAnotherJarIsWarnedOfThoughTheLoaderFindsOnlyOne() throws MalformedURLException {
        assertEquals(List.of(OTHER, LUMINEL), ApiCopies.places(List.of(api(OTHER)), own(LUMINEL), api(OTHER)));
    }

    @Test
    void oneJarSpeltTwoWaysByDifferentLookupsIsNothingToWarnOf() throws MalformedURLException {
        String union = "union:/game/mods/luminel.jar%2367!/";
        assertEquals(List.of(), ApiCopies.places(List.of(api(LUMINEL)), own(union), api(union)));
    }

    /** The API's entry class under that jar or folder. */
    private static URL api(String place) throws MalformedURLException {
        return url(place + ApiCopies.API_CLASS);
    }

    /** Luminel's own class under that jar or folder. */
    private static URL own(String place) throws MalformedURLException {
        return url(place + ApiCopies.OWN_CLASS);
    }

    private static URL url(String spelt) throws MalformedURLException {
        URI uri = URI.create(spelt);
        return "union".equals(uri.getScheme()) ? URL.of(uri, UNION) : uri.toURL();
    }
}
