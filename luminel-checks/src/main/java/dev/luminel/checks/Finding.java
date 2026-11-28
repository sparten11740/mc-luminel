package dev.luminel.checks;

import java.util.Comparator;

/** A rule broken at a line of a file, the file by its path from the repository's root. */
record Finding(String path, int line, Rule rule, String message) implements Comparable<Finding> {
    private static final Comparator<Finding> ORDER = Comparator.comparing(Finding::path)
        .thenComparingInt(Finding::line).thenComparing(Finding::rule);

    /** The finding as a compiler prints an error, so an editor can follow it: {@code path:line: rule: message}. */
    String text() {
        return path + ":" + line + ": " + rule.id() + ": " + message;
    }

    /** The finding without its message, as the tests list what they plant: {@code path:line: rule}. */
    String where() {
        return path + ":" + line + ": " + rule.id();
    }

    @Override
    public int compareTo(Finding other) {
        return ORDER.compare(this, other);
    }
}
