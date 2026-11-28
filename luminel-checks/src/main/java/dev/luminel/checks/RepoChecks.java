package dev.luminel.checks;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Holds the repository to its rules (see {@link Rule}, or run with {@code --rules}): run by the build on the
 * repository, and by the pre-commit hook on what is staged. Prints each finding as {@code path:line: rule: message}
 * and exits 1 when there is any.
 */
public final class RepoChecks {
    private RepoChecks() {
    }

    /** Checks the repository at the path given, or the working directory; {@code --rules} lists the rules. */
    public static void main(String[] args) {
        if (args.length > 0 && args[0].equals("--rules")) {
            for (Rule rule : Rule.values()) {
                System.out.println(rule.id() + ": " + rule.asks());
            }
            return;
        }
        Repo repo = Repo.at(Path.of(args.length > 0 ? args[0] : ".").toAbsolutePath().normalize());
        List<Finding> findings = check(repo);
        findings.forEach(finding -> System.out.println(finding.text()));
        if (!findings.isEmpty()) {
            System.out.println(findings.size() + " broken in " + repo.files().size() + " files; `RepoChecks "
                + "--rules` says what each rule asks.");
            System.exit(1);
        }
    }

    /** Every rule broken in the repository, in order of path and line. */
    static List<Finding> check(Repo repo) {
        List<Finding> findings = new ArrayList<>();
        TextChecks.check(repo, findings);
        JavaChecks.check(repo, findings);
        StonecutterChecks.check(repo, findings);
        ShaderChecks.check(repo, findings);
        ConfigChecks.check(repo, findings);
        return findings.stream().distinct().sorted().toList();
    }
}
