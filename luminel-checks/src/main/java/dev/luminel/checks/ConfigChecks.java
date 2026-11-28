package dev.luminel.checks;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The rules configuration files keep: CI started by hand alone, and no mixin config required. */
final class ConfigChecks {
    private static final Pattern WORKFLOW = Pattern.compile("^\\.github/workflows/[^/]+\\.ya?ml$");
    /** The trigger CI may have: started by hand, as the repository's Actions minutes are limited. */
    private static final String BY_HAND = "workflow_dispatch";
    /** A workflow's triggers: {@code on:}, and what follows on its line. */
    private static final Pattern ON = Pattern.compile("^[\"']?on[\"']?:\\s*(.*)$");
    /** A trigger under {@code on:}, as a key or a list item: its indent and name. */
    private static final Pattern TRIGGER = Pattern.compile("^(\\s+)(?:-\\s*)?([\\w-]+)");
    private static final Pattern REQUIRED = Pattern.compile("\"required\"\\s*:\\s*true");

    private ConfigChecks() {
    }

    static void check(Repo repo, List<Finding> findings) {
        repo.files().stream().filter(path -> WORKFLOW.matcher(path).matches())
            .forEach(path -> workflow(repo, path, findings));
        repo.endingWith(".mixins.json").forEach(path -> mixinConfig(repo, path, findings));
    }

    /** Holds a workflow to the one trigger, inline ({@code on: workflow_dispatch}) or as the keys under {@code on:}. */
    private static void workflow(Repo repo, String path, List<Finding> findings) {
        List<String> lines = repo.lines(path);
        for (int line = 1; line <= lines.size(); line++) {
            Matcher on = ON.matcher(lines.get(line - 1));
            if (on.matches()) {
                triggers(path, lines, line, on.group(1).replaceAll("#.*", "").trim(), findings);
                return;
            }
        }
        findings.add(new Finding(path, 1, Rule.CI_MANUAL, "names no trigger: `on: " + BY_HAND + "`"));
    }

    private static void triggers(String path, List<String> lines, int onLine, String inline, List<Finding> findings) {
        if (!inline.isEmpty()) {
            for (String trigger : inline.replaceAll("[\\[\\]{}]", "").split(",")) {
                byHand(path, onLine, trigger.replaceAll(":.*", "").trim(), findings);
            }
            return;
        }
        String indent = null;
        for (int line = onLine + 1; line <= lines.size() && !ends(lines.get(line - 1)); line++) {
            Matcher trigger = TRIGGER.matcher(lines.get(line - 1));
            if (!trigger.find()) {
                continue;
            }
            indent = indent == null ? trigger.group(1) : indent;
            if (trigger.group(1).equals(indent)) {
                byHand(path, line, trigger.group(2), findings);
            }
        }
    }

    /** Whether a line ends the block under {@code on:}: the next key at the top level. */
    private static boolean ends(String line) {
        return !line.isEmpty() && !Character.isWhitespace(line.charAt(0)) && !line.startsWith("#");
    }

    private static void byHand(String path, int line, String trigger, List<Finding> findings) {
        if (!trigger.equals(BY_HAND)) {
            findings.add(new Finding(path, line, Rule.CI_MANUAL, "started by " + trigger + ": CI runs only when "
                + "started by hand (" + BY_HAND + ")"));
        }
    }

    private static void mixinConfig(Repo repo, String path, List<Finding> findings) {
        List<String> lines = repo.lines(path);
        for (int line = 1; line <= lines.size(); line++) {
            if (REQUIRED.matcher(lines.get(line - 1)).find()) {
                findings.add(new Finding(path, line, Rule.MIXIN_CONFIG, "a mixin config is not required, so a "
                    + "mixin that no longer applies leaves the game running"));
            }
        }
    }
}
