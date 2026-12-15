package dev.luminel.checks;

import java.util.List;
import java.util.regex.Pattern;

/** The rule configuration files keep: no mixin config required. */
final class ConfigChecks {
    private static final Pattern REQUIRED = Pattern.compile("\"required\"\\s*:\\s*true");

    private ConfigChecks() {
    }

    static void check(Repo repo, List<Finding> findings) {
        repo.endingWith(".mixins.json").forEach(path -> mixinConfig(repo, path, findings));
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
