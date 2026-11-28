package dev.luminel.checks;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A Java or GLSL file's text told apart: its code with every comment and literal blanked out, line breaks kept, its
 * comments, and which lines start in code rather than inside a block comment or a text block.
 */
final class CodeText {
    /** What the text is in at a character. */
    private enum State { CODE, LINE_COMMENT, BLOCK_COMMENT, STRING, CHARACTER, TEXT_BLOCK }

    /** A comment: the line it starts on, from 1, and its text between its delimiters. */
    record Comment(int line, String text) {
    }

    private final String text;
    private final StringBuilder code;
    private final int[] lineStarts;
    private final List<Comment> comments = new ArrayList<>();
    private final List<Boolean> linesInCode = new ArrayList<>();
    /** Where the literal or comment open now starts. */
    private int opened;

    private CodeText(String text) {
        this.text = text;
        this.code = new StringBuilder(text);
        this.lineStarts = lineStarts(text);
    }

    /** The text told apart. */
    static CodeText of(String text) {
        CodeText read = new CodeText(text);
        read.scan();
        return read;
    }

    /** The code, every comment and literal (its delimiters too) turned to spaces, line breaks kept. */
    String code() {
        return code.toString();
    }

    /** The comments, in order. */
    List<Comment> comments() {
        return comments;
    }

    /** Whether a line, from 1, starts in code rather than inside a block comment or a text block. */
    boolean startsInCode(int line) {
        return linesInCode.get(line - 1);
    }

    /** The line, from 1, a character is on. */
    int lineOf(int offset) {
        int found = Arrays.binarySearch(lineStarts, offset);
        return found >= 0 ? found + 1 : -found - 1;
    }

    private void scan() {
        State state = State.CODE;
        linesInCode.add(true);
        for (int at = 0; at < text.length(); at++) {
            State was = state;
            state = was == State.CODE ? opening(at) : closing(was, at);
            if (state != State.CODE || was != State.CODE) {
                blank(at);
            }
            if (was != State.CODE && state == State.CODE) {
                closed(was, at);
            }
            if (text.charAt(at) == '\n') {
                linesInCode.add(state == State.CODE);
            }
        }
        if (state == State.LINE_COMMENT) {
            comments.add(new Comment(lineOf(opened), text.substring(opened + 2)));
        }
    }

    /** What the character at {@code at}, read in code, opens, noting where. */
    private State opening(int at) {
        opened = at;
        if (text.startsWith("//", at)) {
            return State.LINE_COMMENT;
        }
        if (text.startsWith("/*", at)) {
            return State.BLOCK_COMMENT;
        }
        if (text.startsWith("\"\"\"", at)) {
            return State.TEXT_BLOCK;
        }
        return switch (text.charAt(at)) {
            case '"' -> State.STRING;
            case '\'' -> State.CHARACTER;
            default -> State.CODE;
        };
    }

    /** Whether the character at {@code at} closes what {@code state} opened: code again, or still {@code state}. */
    private State closing(State state, int at) {
        boolean closes = switch (state) {
            case LINE_COMMENT -> text.charAt(at) == '\n';
            case BLOCK_COMMENT -> at >= opened + 3 && text.startsWith("*/", at - 1);
            case STRING -> ends(at, "\"");
            case CHARACTER -> ends(at, "'");
            case TEXT_BLOCK -> at >= opened + 5 && ends(at, "\"\"\"");
            case CODE -> true;
        };
        return closes ? State.CODE : state;
    }

    /** Notes a comment as the character at {@code at} closes it. */
    private void closed(State was, int at) {
        if (was == State.LINE_COMMENT) {
            comments.add(new Comment(lineOf(opened), text.substring(opened + 2, at)));
        } else if (was == State.BLOCK_COMMENT) {
            comments.add(new Comment(lineOf(opened), text.substring(opened + 2, at - 1)));
        }
    }

    /** Whether {@code quote} ends at {@code at}, not escaped by a backslash before it. */
    private boolean ends(int at, String quote) {
        int from = at - quote.length() + 1;
        if (from <= opened || !text.startsWith(quote, from)) {
            return false;
        }
        int backslashes = 0;
        for (int before = from - 1; before > opened && text.charAt(before) == '\\'; before--) {
            backslashes++;
        }
        return backslashes % 2 == 0;
    }

    private void blank(int at) {
        if (code.charAt(at) != '\n') {
            code.setCharAt(at, ' ');
        }
    }

    private static int[] lineStarts(String text) {
        List<Integer> starts = new ArrayList<>(List.of(0));
        for (int at = text.indexOf('\n'); at >= 0; at = text.indexOf('\n', at + 1)) {
            starts.add(at + 1);
        }
        return starts.stream().mapToInt(Integer::intValue).toArray();
    }
}
