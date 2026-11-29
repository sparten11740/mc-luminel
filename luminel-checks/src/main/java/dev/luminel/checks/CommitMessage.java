package dev.luminel.checks;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Holds a commit message to the repository's form, as the commit-msg hook hands it over: a Conventional Commits
 * subject, a blank line, a body saying what changed and why, every line at most 120 columns, and where Claude wrote it
 * the two lines naming the Claude session in the closing trailer block. Git's comments and all below its scissors line
 * are left out, as git leaves them out.
 */
public final class CommitMessage {
    /** The types a subject may start with: those of Conventional Commits the history uses. */
    static final List<String> TYPES = List.of("feat", "fix", "docs", "test", "perf", "refactor", "chore", "build",
        "revert", "style", "ci");

    /** A rule of the message's, by the name its findings carry and what it asks. */
    enum MessageRule {
        SUBJECT("subject", "The subject is a Conventional Commits one, type(scope)!: description, the scope and ! "
            + "optional, the type one of " + String.join(", ", TYPES) + ", or git's own for a merge or a revert."),
        BLANK_LINE("blank-line", "A blank line parts the subject from the body."),
        BODY("body", "A body says what changed and why, but under git's own subject."),
        WIDTH("message-width", "Every line but git's own subject is at most " + TextChecks.MOST_COLUMNS + " columns."),
        TRAILERS("trailers", "A message naming Claude holds both `Co-Authored-By: Claude <model> "
            + "<noreply@anthropic.com>` and `Claude-Session: https://claude.ai/code/session_<id>` in its closing "
            + "trailer block, beside any others.");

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
    /** The subjects git writes itself: a merge's, as git merge and git pull write them, and a revert's. */
    private static final List<Pattern> GITS_OWN = Stream.of(
        "Merge (HEAD, )?(branch|branches|remote-tracking branch|remote-tracking branches|tag|tags|commit|commits) '.+",
        "Merge ([a-z][a-z0-9+.-]*://\\S+|[^\\s:/']+:\\S+)( into \\S+)?", "Merge \\.{0,2}/.+",
        "(Revert|Reapply) \".+\"").map(Pattern::compile).toList();
    private static final Pattern CO_AUTHOR =
        Pattern.compile("^Co-Authored-By: Claude [^<>]+ <noreply@anthropic\\.com>$");
    private static final Pattern SESSION = Pattern.compile("^Claude-Session: https://claude\\.ai/code/session_\\w+$");
    /** A line naming Claude as a co-author, in form or not. */
    private static final Pattern NAMES_CO_AUTHOR =
        Pattern.compile("(?i)^co-authored-by\\s*:.*(\\bclaude\\b|anthropic\\.com).*$");
    /** A line naming a Claude session, in form or not. */
    private static final Pattern NAMES_SESSION = Pattern.compile("(?i)^claude-session\\s*:.*$");
    /** A line of a trailer block: a token and its value, a value carried on, or the line git cherry-pick -x adds. */
    private static final Pattern TRAILER =
        Pattern.compile("^([A-Za-z0-9][A-Za-z0-9-]*: .*|[ \\t]+\\S.*|\\(cherry picked from commit [0-9a-f]+\\))$");
    /** A trailer prose seldom starts a line with: a token of several words, as Signed-off-by, or git's own line. */
    private static final Pattern MARKS_TRAILERS =
        Pattern.compile("^([A-Za-z0-9]+(-[A-Za-z0-9]+)+: .*|\\(cherry picked from commit [0-9a-f]+\\))$");
    /** The line a body starts on, after the subject and the blank line. */
    private static final int BODY_LINE = 3;
    /** The characters git tries for its comments under {@code core.commentChar=auto}, in its order. */
    private static final String AUTO_COMMENTS = "#;@!$%^&|:";

    private CommitMessage() {
    }

    /** Checks the message in the file given, git's core.commentChar or core.commentString second where one is set. */
    public static void main(String[] args) throws IOException {
        String text = Files.readString(Path.of(args[0]), StandardCharsets.UTF_8);
        List<Broken> broken = check(text, comment(args.length > 1 ? args[1] : "", text));
        for (Broken finding : broken) {
            System.out.println("commit message line " + finding.line() + ": " + finding.rule().id() + ": "
                + finding.rule().asks());
        }
        if (!broken.isEmpty()) {
            System.exit(1);
        }
    }

    /** Every rule the message breaks, by line; none for an empty message, which git refuses itself. */
    static List<Broken> check(String text, String comment) {
        List<String> lines = committed(text, comment);
        List<Broken> broken = new ArrayList<>();
        if (lines.isEmpty()) {
            return broken;
        }
        String subject = lines.get(0);
        boolean gitsOwn = GITS_OWN.stream().anyMatch(form -> form.matcher(subject).matches());
        if (!gitsOwn && !SUBJECT.matcher(subject).matches()) {
            broken.add(new Broken(1, MessageRule.SUBJECT));
        }
        if (lines.size() > 1 && !lines.get(1).isEmpty()) {
            broken.add(new Broken(2, MessageRule.BLANK_LINE));
        }
        int trailers = trailerBlock(lines);
        if (!gitsOwn && lines.subList(Math.min(1, trailers), trailers).stream().allMatch(String::isBlank)) {
            broken.add(new Broken(Math.min(BODY_LINE, lines.size()), MessageRule.BODY));
        }
        for (int line = gitsOwn ? 2 : 1; line <= lines.size(); line++) {
            String written = lines.get(line - 1);
            if (written.codePointCount(0, written.length()) > TextChecks.MOST_COLUMNS) {
                broken.add(new Broken(line, MessageRule.WIDTH));
            }
        }
        checkTrailers(lines, trailers, broken);
        return broken;
    }

    /**
     * Where the closing trailer block starts, from 0: the last paragraph after the subject's, where each of its lines
     * is a trailer and, if it is the body's only paragraph, one marks it as trailers, so that a lone "Note: ..." stays
     * the body; the message's end where there is none.
     */
    private static int trailerBlock(List<String> lines) {
        int start = lines.size();
        while (start > 0 && !lines.get(start - 1).isEmpty()) {
            start--;
        }
        List<String> paragraph = lines.subList(start, lines.size());
        if (start < 2 || Character.isWhitespace(paragraph.get(0).charAt(0))
            || !paragraph.stream().allMatch(line -> TRAILER.matcher(line).matches())) {
            return lines.size();
        }
        boolean marked = lines.subList(1, start).stream().anyMatch(line -> !line.isBlank())
            || paragraph.stream().anyMatch(line -> MARKS_TRAILERS.matcher(line).matches());
        return marked ? start : lines.size();
    }

    /**
     * Finds each line naming Claude as co-author or its session that is out of form, outside the closing trailer
     * block or without the other; a message naming neither, as one written by hand, is not held to them.
     */
    private static void checkTrailers(List<String> lines, int block, List<Broken> broken) {
        List<String> afterSubject = lines.subList(1, lines.size());
        boolean coAuthored = afterSubject.stream().anyMatch(line -> NAMES_CO_AUTHOR.matcher(line).matches());
        boolean inSession = afterSubject.stream().anyMatch(line -> NAMES_SESSION.matcher(line).matches());
        for (int at = 1; at < lines.size(); at++) {
            String line = lines.get(at);
            boolean coAuthor = NAMES_CO_AUTHOR.matcher(line).matches();
            if (!coAuthor && !NAMES_SESSION.matcher(line).matches()) {
                continue;
            }
            boolean kept = at >= block && coAuthored && inSession
                && (coAuthor ? CO_AUTHOR : SESSION).matcher(line).matches();
            if (!kept) {
                broken.add(new Broken(at + 1, MessageRule.TRAILERS));
            }
        }
    }

    /**
     * The comment string git edits the message with: as configured, {@code #} where nothing is, and for {@code auto},
     * in any case, the character git chose: the one its help or its scissors line in the message names, or where it
     * wrote neither, the first no line of the message starts with, as git chooses it.
     */
    static String comment(String configured, String text) {
        if (!configured.equalsIgnoreCase("auto")) {
            return configured.isEmpty() ? "#" : configured;
        }
        List<String> lines = text.lines().toList();
        for (char candidate : AUTO_COMMENTS.toCharArray()) {
            String chosen = String.valueOf(candidate);
            if (lines.stream().anyMatch(line -> line.startsWith(chosen + " ") && (line.contains("'" + chosen + "'")
                || scissors(chosen).matcher(line).matches()))) {
                return chosen;
            }
        }
        for (char candidate : AUTO_COMMENTS.toCharArray()) {
            String chosen = String.valueOf(candidate);
            if (lines.stream().noneMatch(line -> line.startsWith(chosen))) {
                return chosen;
            }
        }
        return "#";
    }

    /** Git's scissors line, below which it commits nothing. */
    private static Pattern scissors(String comment) {
        return Pattern.compile("^" + Pattern.quote(comment) + " -+ >8 -+$");
    }

    /**
     * The message as git commits it: cut at the scissors line, without comment lines, trailing spaces, or blank lines
     * before or after it.
     */
    static List<String> committed(String text, String comment) {
        Pattern scissors = scissors(comment);
        List<String> lines = new ArrayList<>();
        for (String line : text.replace("\r\n", "\n").split("\n", -1)) {
            if (scissors.matcher(line).matches()) {
                break;
            }
            if (!line.startsWith(comment)) {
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
