package dev.luminel.compat;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The versions of other mods as their metadata gives them, read for whether Luminel works with them: Veil's, whose
 * lights draw Luminel's, and Sable's companion, through which Luminel reads Sable's ships.
 */
final class ModVersions {
    /** The major and minor version at the start of a version string such as {@code 4.5.2} or {@code 4.3.2+mc1.21.1}. */
    private static final Pattern MAJOR_MINOR = Pattern.compile("^(\\d{1,6})\\.(\\d{1,6})");

    private ModVersions() {
    }

    /**
     * Whether a version is from {@code fromMajor.fromMinor} up to, not including, {@code beforeMajor}; false for null
     * and for a version that does not start with a major and a minor number.
     */
    static boolean between(String version, int fromMajor, int fromMinor, int beforeMajor) {
        if (version == null) {
            return false;
        }
        Matcher matcher = MAJOR_MINOR.matcher(version);
        if (!matcher.find()) {
            return false;
        }
        int major = Integer.parseInt(matcher.group(1));
        int minor = Integer.parseInt(matcher.group(2));
        boolean fromFirst = major > fromMajor || major == fromMajor && minor >= fromMinor;
        return fromFirst && major < beforeMajor;
    }
}
