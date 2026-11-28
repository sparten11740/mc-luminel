package dev.luminel.checks;

import java.util.List;

/** The rules a file's lines keep as text: their width, and Java's indents. */
final class TextChecks {
    /** The most columns a line takes. */
    static final int MOST_COLUMNS = 120;
    /** The spaces an indent level takes in Java. */
    private static final int INDENT = 4;

    private TextChecks() {
    }

    static void check(Repo repo, List<Finding> findings) {
        repo.endingWith(".java", ".kts", ".mjs").forEach(path -> width(repo, path, findings));
        repo.endingWith(".java").forEach(path -> indents(repo, path, findings));
    }

    private static void width(Repo repo, String path, List<Finding> findings) {
        List<String> lines = repo.lines(path);
        for (int line = 1; line <= lines.size(); line++) {
            int columns = lines.get(line - 1).codePointCount(0, lines.get(line - 1).length());
            if (columns > MOST_COLUMNS) {
                findings.add(new Finding(path, line, Rule.LINE_WIDTH, columns + " columns, past " + MOST_COLUMNS));
            }
        }
    }

    private static void indents(Repo repo, String path, List<Finding> findings) {
        List<String> lines = repo.lines(path);
        CodeText text = CodeText.of(repo.text(path));
        for (int line = 1; line <= lines.size(); line++) {
            String problem = indentProblem(lines.get(line - 1), text.startsInCode(line));
            if (problem != null) {
                findings.add(new Finding(path, line, Rule.INDENT, problem));
            }
        }
    }

    /** What is wrong with a line's indent, or null: a tab anywhere, or code indented off the four-space levels. */
    private static String indentProblem(String line, boolean inCode) {
        if (line.indexOf('\t') >= 0) {
            return "a tab, where Java takes spaces";
        }
        int spaces = line.length() - line.stripLeading().length();
        boolean blank = line.isBlank();
        return inCode && !blank && spaces % INDENT != 0 ? "indented " + spaces + " spaces, off the levels of "
            + INDENT : null;
    }
}
