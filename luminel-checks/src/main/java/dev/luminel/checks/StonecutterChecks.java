package dev.luminel.checks;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The rules Stonecutter's versions keep: the node the sources are checked in for, every conditional block closed, and
 * each condition in a version tree splitting that tree's own nodes.
 */
final class StonecutterChecks {
    private static final String STONECUTTER = "luminel/stonecutter.gradle.kts";
    private static final String SETTINGS = "settings.gradle.kts";
    private static final Pattern ACTIVE = Pattern.compile("^\\s*stonecutter active \"([^\"]+)\"");
    private static final Pattern VCS = Pattern.compile("^\\s*vcsVersion\\s*=\\s*\"([^\"]+)\"");
    /** A node's own properties: its Minecraft version and the tree it is built from. */
    private static final Pattern NODE_PROPERTIES = Pattern.compile("^luminel/versions/[^/]+/gradle\\.properties$");
    /** A source tree's files: the tree, then the path within it. */
    private static final Pattern TREE = Pattern.compile("^luminel/src/([^/]+)/");
    /** The trees every node builds from. */
    private static final List<String> SHARED_TREES = List.of("main", "test", "playtest");
    /** A version compared in a condition, as {@code >=26.1}; a bare version asks for equality. */
    private static final Pattern COMPARISON = Pattern.compile("(>=|<=|>|<|=)?\\s*(\\d+(?:\\.\\d+)+)");

    private StonecutterChecks() {
    }

    static void check(Repo repo, List<Finding> findings) {
        active(repo, findings);
        Map<String, List<String>> trees = treeVersions(repo);
        repo.endingWith(".java", ".fsh", ".vsh").forEach(path -> conditions(repo, path, trees, findings));
    }

    /** Holds the active node to the one settings.gradle.kts names as checked in. */
    private static void active(Repo repo, List<Finding> findings) {
        if (!repo.has(STONECUTTER) || !repo.has(SETTINGS)) {
            return;
        }
        Line active = first(repo, STONECUTTER, ACTIVE);
        Line vcs = first(repo, SETTINGS, VCS);
        if (active == null || vcs == null) {
            findings.add(new Finding(active == null ? STONECUTTER : SETTINGS, 1, Rule.STONECUTTER_ACTIVE,
                "names no node: `stonecutter active` and `vcsVersion` name the node checked in"));
        } else if (!active.value().equals(vcs.value())) {
            findings.add(new Finding(STONECUTTER, active.line(), Rule.STONECUTTER_ACTIVE, "active node "
                + active.value() + " is not " + vcs.value() + ", the one checked in: switch back before committing"));
        }
    }

    /** A value read off a line, from 1. */
    private record Line(int line, String value) {
    }

    private static Line first(Repo repo, String path, Pattern pattern) {
        List<String> lines = repo.lines(path);
        for (int line = 1; line <= lines.size(); line++) {
            Matcher found = pattern.matcher(lines.get(line - 1));
            if (found.find()) {
                return new Line(line, found.group(1));
            }
        }
        return null;
    }

    /** Each version tree's Minecraft versions, from its nodes' properties; the shared trees take every node's. */
    private static Map<String, List<String>> treeVersions(Repo repo) {
        Map<String, List<String>> trees = new HashMap<>();
        List<String> every = new ArrayList<>();
        for (String path : repo.files().stream().filter(file -> NODE_PROPERTIES.matcher(file).matches()).toList()) {
            Map<String, String> properties = properties(repo, path);
            String version = properties.get("minecraft_version");
            every.add(version);
            trees.computeIfAbsent(properties.get("version_sources"), tree -> new ArrayList<>()).add(version);
        }
        SHARED_TREES.forEach(tree -> trees.put(tree, every));
        return trees;
    }

    private static Map<String, String> properties(Repo repo, String path) {
        Map<String, String> properties = new HashMap<>();
        for (String line : repo.lines(path)) {
            int equals = line.indexOf('=');
            if (equals > 0 && !line.startsWith("#")) {
                properties.put(line.substring(0, equals).trim(), line.substring(equals + 1).trim());
            }
        }
        return properties;
    }

    /** Holds a file's conditional blocks closed and each condition's versions within its tree's range. */
    private static void conditions(Repo repo, String path, Map<String, List<String>> trees, List<Finding> findings) {
        Matcher tree = TREE.matcher(path);
        List<String> versions = tree.find() ? trees.getOrDefault(tree.group(1), List.of()) : List.of();
        Deque<Integer> open = new ArrayDeque<>();
        for (CodeText.Comment comment : CodeText.of(repo.text(path)).comments()) {
            if (comment.text().startsWith("?")) {
                directive(path, comment, versions, open, findings);
            }
        }
        for (int line : open) {
            findings.add(new Finding(path, line, Rule.STONECUTTER_BLOCKS, "a block opened here is never closed"));
        }
    }

    /** One of Stonecutter's comments: a block closed, opened, or both, and the condition it asks. */
    private static void directive(String path, CodeText.Comment comment, List<String> versions, Deque<Integer> open,
        List<Finding> findings) {
        String body = comment.text().substring(1).trim();
        if (body.startsWith("}") && open.poll() == null) {
            findings.add(new Finding(path, comment.line(), Rule.STONECUTTER_BLOCKS, "closes a block none opened"));
        }
        body = body.startsWith("}") ? body.substring(1).trim() : body;
        if (body.endsWith("{")) {
            open.push(comment.line());
        }
        Matcher compared = COMPARISON.matcher(body);
        while (compared.find() && !versions.isEmpty()) {
            splits(path, comment.line(), compared, versions, findings);
        }
    }

    /** Reports a comparison every one of the tree's nodes answers alike. */
    private static void splits(String path, int line, Matcher compared, List<String> versions, List<Finding> findings) {
        String operator = compared.group(1) == null ? "=" : compared.group(1);
        long holding = versions.stream().filter(version -> holds(version, operator, compared.group(2))).count();
        if (holding == 0 || holding == versions.size()) {
            findings.add(new Finding(path, line, Rule.STONECUTTER_RANGE, operator + compared.group(2) + " is "
                + (holding == 0 ? "false" : "true") + " for every node this tree builds"));
        }
    }

    private static boolean holds(String version, String operator, String bound) {
        int order = compare(version, bound);
        return switch (operator) {
            case ">=" -> order >= 0;
            case "<=" -> order <= 0;
            case ">" -> order > 0;
            case "<" -> order < 0;
            default -> order == 0;
        };
    }

    /** Orders two versions part by part, a missing part counting as 0. */
    static int compare(String first, String second) {
        String[] a = first.split("\\.");
        String[] b = second.split("\\.");
        for (int part = 0; part < Math.max(a.length, b.length); part++) {
            int order = Integer.compare(part < a.length ? Integer.parseInt(a[part]) : 0,
                part < b.length ? Integer.parseInt(b[part]) : 0);
            if (order != 0) {
                return order;
            }
        }
        return 0;
    }
}
