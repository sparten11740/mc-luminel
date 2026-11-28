package dev.luminel.checks;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Holds a commit message to the repository's form, as the commit-msg hook hands it over: a Conventional Commits
 * subject, a blank line, a body saying what changed and why, every line at most 120 columns, and the two lines naming
 * the Claude session last. Git's comments and all below its scissors line are left out, as git leaves them out.
 */
public final class CommitMessage {
    /** The types a subject may start with: those of Conventional Commits the history uses. */
    static final List<String> TYPES = List.of("feat", "fix", "docs", "test", "perf", "refactor", "chore", "build",
        "revert", "style", "ci");

    /** A rule of the message's, by the name its findings carry and what it asks. */
    enum MessageRule {
        SUBJECT("subject", "The subject is a Conventional Commits one, type(scope)!: description, the scope and ! "
            + "optional, the type one of " + String.join(", ", TYPES) + "."),
        BLANK_LINE("blank-line", "A blank line parts the subject from the body."),
        BODY("body", "A body says what changed and why."),
        WIDTH("message-width", "Every line is at most " + TextChecks.MOST_COLUMNS + " columns."),
        TRAILERS("trailers", "The message ends with a blank line, `Co-Authored-By: Claude <model> "
            + "<noreply@anthropic.com>` and `Claude-Session: https://claude.ai/code/session_<id>`.");

        private final String id;
        private final String asks;

        MessageRule(String id, String asks) {
            this.id = id;
            this.asks = asks;
        }

        /** The name a finding carries. */
        String id() {
            return id;
        }

        /** What the rule asks, in a sentence. */
        String asks() {
            return asks;
        }
    }

    /** A rule broken at a line of the message as it will be committed, from 1. */
    record Broken(int line, MessageRule rule) {
        /** The finding as the tests list it: {@code line: rule}. */
        String where() {
            return line + ": " + rule.id();
        }
    }

    private static final Pattern SUBJECT = Pattern.compile("^(" + String.join("|", TYPES)
        + ")(\\([a-z0-9][a-z0-9./,-]*\\))?!?: \\S.*$");
    private static final Pattern CO_AUTHOR =
        Pattern.compile("^Co-Authored-By: Claude [^<>]+ <noreply@anthropic\\.com>$");
    private static final Pattern SESSION = Pattern.compile("^Claude-Session: https://claude\\.ai/code/session_\\w+$");
    /** The lines the trailers take at the end: the co-author and the session. */
    private static final int TRAILER_LINES = 2;
    /** The line a body starts on, after the subject and the blank line. */
    private static final int BODY_LINE = 3;

    private CommitMessage() {
    }

    /** Checks the message in the file given, git's comment character second where it is not {@code #}. */
    public static void main(String[] args) throws IOException {
        String text = Files.readString(Path.of(args[0]), StandardCharsets.UTF_8);
        char comment = args.length > 1 && args[1].length() == 1 ? args[1].charAt(0) : '#';
        List<Broken> broken = check(text, comment);
        for (Broken finding : broken) {
            System.out.println("commit message line " + finding.line() + ": " + finding.rule().id() + ": "
                + finding.rule().asks());
        }
        if (!broken.isEmpty()) {
            System.exit(1);
        }
    }

    /** Every rule the message breaks, by line; none for an empty message, which git refuses itself. */
    static List<Broken> check(String text, char comment) {
        List<String> lines = committed(text, comment);
        List<Broken> broken = new ArrayList<>();
        if (lines.isEmpty()) {
            return broken;
        }
        if (!SUBJECT.matcher(lines.get(0)).matches()) {
            broken.add(new Broken(1, MessageRule.SUBJECT));
        }
        if (lines.size() > 1 && !lines.get(1).isEmpty()) {
            broken.add(new Broken(2, MessageRule.BLANK_LINE));
        }
        boolean trailed = trailed(lines);
        int bodyEnd = trailed ? lines.size() - TRAILER_LINES : lines.size();
        if (lines.subList(Math.min(1, bodyEnd), bodyEnd).stream().allMatch(String::isBlank)) {
            broken.add(new Broken(Math.min(BODY_LINE, lines.size()), MessageRule.BODY));
        }
        for (int line = 1; line <= lines.size(); line++) {
            String written = lines.get(line - 1);
            if (written.codePointCount(0, written.length()) > TextChecks.MOST_COLUMNS) {
                broken.add(new Broken(line, MessageRule.WIDTH));
            }
        }
        if (!trailed) {
            broken.add(new Broken(lines.size(), MessageRule.TRAILERS));
        }
        return broken;
    }

    /** Whether the message ends with a blank line and the two trailers, after a subject. */
    private static boolean trailed(List<String> lines) {
        int size = lines.size();
        return size > TRAILER_LINES + 1 && lines.get(size - TRAILER_LINES - 1).isEmpty()
            && CO_AUTHOR.matcher(lines.get(size - 2)).matches() && SESSION.matcher(lines.get(size - 1)).matches();
    }

    /**
     * The message as git commits it: cut at the scissors line, without comment lines, trailing spaces, or blank lines
     * before or after it.
     */
    static List<String> committed(String text, char comment) {
        Pattern scissors = Pattern.compile("^" + Pattern.quote(String.valueOf(comment)) + " -+ >8 -+$");
        List<String> lines = new ArrayList<>();
        for (String line : text.replace("\r\n", "\n").split("\n", -1)) {
            if (scissors.matcher(line).matches()) {
                break;
            }
            if (line.isEmpty() || line.charAt(0) != comment) {
                lines.add(line.stripTrailing());
            }
        }
        while (!lines.isEmpty() && lines.get(0).isEmpty()) {
            lines.remove(0);
        }
        while (!lines.isEmpty() && lines.get(lines.size() - 1).isEmpty()) {
            lines.remove(lines.size() - 1);
        }
        return lines;
    }
}
