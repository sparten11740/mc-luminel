package dev.luminel.checks;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The rules 1.21.1's core shaders keep, with every include of Luminel's they import, as Veil parses each, writes it
 * out again and links it: no function declared without its body, no while loop, no increment as a statement of its
 * own, no bracketed ?: inside another expression, and uniform blocks of arrays alone.
 */
final class ShaderChecks {
    /** 1.21.1's core shaders, which Veil reads. */
    private static final Pattern CORE = Pattern.compile(
        "^luminel/src/1\\.21\\.1/resources/assets/luminel/shaders/core/[^/]+\\.(fsh|vsh)$");
    /** Where an import of Luminel's is found on 1.21.1: its own tree's includes first, then the shared tree's. */
    private static final List<String> INCLUDES = List.of("luminel/src/1.21.1/resources/assets/luminel/shaders/include/",
        "luminel/src/main/resources/assets/luminel/shaders/include/");
    private static final Pattern IMPORT = Pattern.compile("^\\s*#\\s*moj_import\\s*<luminel:([\\w./]+)>",
        Pattern.MULTILINE);
    private static final Pattern DEFINE = Pattern.compile("^\\s*#\\s*define\\s+(\\w+)\\s+(\\S.*)$", Pattern.MULTILINE);
    private static final Pattern DIRECTIVE = Pattern.compile("^[ \\t]*#.*$", Pattern.MULTILINE);
    private static final Pattern WHILE = Pattern.compile("\\bwhile\\b");
    /** A statement at the top level declaring a function without its body: a type, a name and its parameters. */
    private static final Pattern PROTOTYPE = Pattern.compile("^(?:\\w+\\s+)*\\w+\\s+\\w+\\s*\\([^=]*\\)$");
    /** What a braceless body's statement may follow: an else, or an if's or loop's header. */
    private static final Pattern CONTROL = Pattern.compile("^(?:else\\b|(?:if|for)\\s*(?=\\())");
    private static final Pattern INCREMENT = Pattern.compile("^(?:(?:\\+\\+|--)\\s*[\\w.\\[\\]]+|[\\w.\\[\\]]+\\s*"
        + "(?:\\+\\+|--))$");
    private static final Pattern BLOCK = Pattern.compile("\\buniform\\s+(\\w+)\\s*\\{([^}]*)}");
    private static final Pattern MEMBER = Pattern.compile("^\\s*(\\w+)\\s+(\\w+)\\s*(?:\\[([^\\]]+)])?\\s*$");
    /** The types a uniform block's arrays may hold: ints, floats, their vectors and float matrices. */
    private static final Pattern ROW_TYPE = Pattern.compile("int|float|i?vec[234]|mat[234](?:x[234])?");
    /** The tokens just before a bracketed ?: that leave it a whole expression of its own once its brackets go. */
    private static final Set<String> ALONE_AFTER = Set.of("=", "+=", "-=", "*=", "/=", "%=", "&=", "|=", "^=", "<<=",
        ">>=", "return", "(", ",", "?", ":", "[");
    /** The characters just after a bracketed ?: that leave it a whole expression of its own. */
    private static final String ALONE_BEFORE = ";,):]";
    private static final String OPERATORS = "=!<>+-*/%&|^~";

    private ShaderChecks() {
    }

    static void check(Repo repo, List<Finding> findings) {
        Set<String> reached = reached(repo);
        Map<String, String> defines = new HashMap<>();
        for (String path : reached) {
            Matcher define = DEFINE.matcher(CodeText.of(repo.text(path)).code());
            while (define.find()) {
                defines.putIfAbsent(define.group(1), define.group(2).trim());
            }
        }
        for (String path : reached) {
            new Shader(path, CodeText.of(repo.text(path)), defines, findings).check();
        }
    }

    /** The core shaders and every include of Luminel's they reach, by path. */
    private static Set<String> reached(Repo repo) {
        Set<String> reached = new TreeSet<>();
        Deque<String> next = new ArrayDeque<>(repo.files().stream().filter(path -> CORE.matcher(path).matches())
            .toList());
        while (!next.isEmpty()) {
            String path = next.pop();
            if (reached.add(path)) {
                next.addAll(imports(repo, path));
            }
        }
        return reached;
    }

    private static List<String> imports(Repo repo, String path) {
        List<String> found = new ArrayList<>();
        Matcher imported = IMPORT.matcher(CodeText.of(repo.text(path)).code());
        while (imported.find()) {
            String name = imported.group(1);
            INCLUDES.stream().map(include -> include + name).filter(repo::has).findFirst().ifPresent(found::add);
        }
        return found;
    }

    /** One shader's code, its comments and preprocessor lines blanked, as the rules read it. */
    private static final class Shader {
        private final String path;
        private final CodeText text;
        private final String code;
        private final Map<String, String> defines;
        private final List<Finding> findings;

        Shader(String path, CodeText text, Map<String, String> defines, List<Finding> findings) {
            this.path = path;
            this.text = text;
            this.code = DIRECTIVE.matcher(text.code()).replaceAll(ShaderChecks::spaces);
            this.defines = defines;
            this.findings = findings;
        }

        void check() {
            Matcher loop = WHILE.matcher(code);
            while (loop.find()) {
                report(loop.start(), Rule.VEIL_WHILE, "a while loop, which Veil writes out without its semicolons: "
                    + "write it as a for loop");
            }
            statements();
            ternaries();
            uniformBlocks();
        }

        /** Reads each statement, ended by a semicolon outside brackets, with how deep in braces it lies. */
        private void statements() {
            int braces = 0;
            int parens = 0;
            int start = 0;
            for (int at = 0; at < code.length(); at++) {
                char next = code.charAt(at);
                parens += next == '(' ? 1 : next == ')' ? -1 : 0;
                boolean ends = next == '{' || next == '}' || next == ';' && parens == 0;
                if (next == ';' && parens == 0) {
                    statement(start, at, braces);
                }
                braces += next == '{' ? 1 : next == '}' ? -1 : 0;
                start = ends ? at + 1 : start;
            }
        }

        private void statement(int start, int end, int braces) {
            String written = code.substring(start, end);
            String statement = written.strip().replaceAll("\\s+", " ");
            int at = start + written.length() - written.stripLeading().length();
            if (braces == 0 && PROTOTYPE.matcher(statement).matches()) {
                report(at, Rule.VEIL_PROTOTYPE, "a function declared without its body, which Veil's writer refuses: "
                    + "define it before its first call");
            }
            if (braces > 0 && INCREMENT.matcher(withoutControl(statement)).matches()) {
                report(at, Rule.VEIL_INCREMENT, "an increment as a statement of its own, which Veil writes out "
                    + "without its semicolon: write `+= 1`");
            }
        }

        /** Holds each ?: within brackets to a whole expression of its own, as it reads once Veil drops them. */
        private void ternaries() {
            Deque<Bracket> open = new ArrayDeque<>();
            for (int at = 0; at < code.length(); at++) {
                char next = code.charAt(at);
                if ("([{".indexOf(next) >= 0) {
                    open.push(new Bracket(at, next == '(' && grouping(at), new ArrayList<>()));
                } else if (")]}".indexOf(next) >= 0 && !open.isEmpty()) {
                    closed(open.pop(), at);
                } else if (next == '?' && !open.isEmpty()) {
                    open.peek().questions().add(at);
                }
            }
        }

        /** A bracket open, whether it only groups, and the ?: directly within it. */
        private record Bracket(int at, boolean grouping, List<Integer> questions) {
        }

        private void closed(Bracket bracket, int close) {
            if (!bracket.grouping() || bracket.questions().isEmpty() || alone(bracket.at(), close)) {
                return;
            }
            for (int question : bracket.questions()) {
                report(question, Rule.VEIL_TERNARY, "a bracketed ?: inside another expression, which Veil writes "
                    + "out without its brackets: give it a variable of its own");
            }
        }

        /** Whether the bracket at {@code open} only groups, rather than calling or following a keyword's header. */
        private boolean grouping(int open) {
            int before = lastBefore(open);
            if (before < 0 || !isWordPart(code.charAt(before))) {
                return before < 0 || ")]".indexOf(code.charAt(before)) < 0;
            }
            return wordEndingAt(before).equals("return");
        }

        /** Whether brackets from {@code open} to {@code close} hold a whole expression: an assignment's, say. */
        private boolean alone(int open, int close) {
            int after = close + 1;
            while (after < code.length() && Character.isWhitespace(code.charAt(after))) {
                after++;
            }
            boolean endsAlone = after < code.length() && ALONE_BEFORE.indexOf(code.charAt(after)) >= 0;
            return endsAlone && ALONE_AFTER.contains(tokenBefore(open));
        }

        /** The token just before {@code at}: a word, a run of operator characters, or one other character. */
        private String tokenBefore(int at) {
            int end = lastBefore(at);
            if (end < 0) {
                return "";
            }
            if (isWordPart(code.charAt(end))) {
                return wordEndingAt(end);
            }
            int start = end;
            boolean operator = OPERATORS.indexOf(code.charAt(end)) >= 0;
            while (operator && start > 0 && OPERATORS.indexOf(code.charAt(start - 1)) >= 0) {
                start--;
            }
            return code.substring(start, end + 1);
        }

        private int lastBefore(int at) {
            int before = at - 1;
            while (before >= 0 && Character.isWhitespace(code.charAt(before))) {
                before--;
            }
            return before;
        }

        private String wordEndingAt(int end) {
            int start = end;
            while (start > 0 && isWordPart(code.charAt(start - 1))) {
                start--;
            }
            return code.substring(start, end + 1);
        }

        /** Holds each uniform block to arrays of two or more rows of ints or floats. */
        private void uniformBlocks() {
            Matcher block = BLOCK.matcher(code);
            while (block.find()) {
                int start = block.start(2);
                for (String member : block.group(2).split(";", -1)) {
                    member(block.group(1), member, start);
                    start += member.length() + 1;
                }
            }
        }

        private void member(String block, String member, int start) {
            if (member.isBlank()) {
                return;
            }
            int at = start + member.length() - member.stripLeading().length();
            Matcher row = MEMBER.matcher(member);
            Integer size = row.matches() && row.group(3) != null ? new Size(row.group(3), defines).value() : null;
            if (!row.matches() || !ROW_TYPE.matcher(row.group(1)).matches() || size == null || size < 2) {
                report(at, Rule.VEIL_UNIFORM_BLOCK, block + " holds `" + member.strip() + "`, where Veil takes only "
                    + "arrays of two or more ints, floats, their vectors or float matrices, its size readable");
            }
        }

        private void report(int at, Rule rule, String message) {
            findings.add(new Finding(path, text.lineOf(at), rule, message));
        }
    }

    /** What a statement is once the else or if, for or while header it follows is taken off. */
    private static String withoutControl(String statement) {
        String rest = statement;
        Matcher control = CONTROL.matcher(rest);
        while (control.find()) {
            rest = rest.substring(control.end()).stripLeading();
            rest = rest.startsWith("(") ? rest.substring(closingBracket(rest) + 1).stripLeading() : rest;
            control = CONTROL.matcher(rest);
        }
        return rest;
    }

    /** Where the bracket opening {@code text} closes. */
    private static int closingBracket(String text) {
        int depth = 0;
        for (int at = 0; at < text.length(); at++) {
            depth += text.charAt(at) == '(' ? 1 : text.charAt(at) == ')' ? -1 : 0;
            if (depth == 0) {
                return at;
            }
        }
        return text.length() - 1;
    }

    private static boolean isWordPart(char character) {
        return Character.isLetterOrDigit(character) || character == '_';
    }

    private static String spaces(MatchResult directive) {
        return " ".repeat(directive.group().length());
    }

    /** An array's size as written, worked out through the shaders' integer defines; null where it cannot be. */
    private static final class Size {
        /** How deep defines may name other defines before the size counts as unreadable. */
        private static final int MOST_DEFINES_DEEP = 8;
        private static final Pattern TOKEN = Pattern.compile("\\d+|\\w+|\\S");

        private final List<String> tokens = new ArrayList<>();
        private final Map<String, String> defines;
        private final int depth;
        private int at;

        Size(String written, Map<String, String> defines) {
            this(written, defines, 0);
        }

        private Size(String written, Map<String, String> defines, int depth) {
            Matcher token = TOKEN.matcher(written);
            while (token.find()) {
                tokens.add(token.group());
            }
            this.defines = defines;
            this.depth = depth;
        }

        Integer value() {
            Integer value = sum();
            return at == tokens.size() ? value : null;
        }

        private Integer sum() {
            Integer value = product();
            while (value != null && at < tokens.size() && "+-".contains(tokens.get(at))) {
                boolean adds = tokens.get(at++).equals("+");
                Integer next = product();
                value = next == null ? null : adds ? value + next : value - next;
            }
            return value;
        }

        private Integer product() {
            Integer value = factor();
            while (value != null && at < tokens.size() && tokens.get(at).equals("*")) {
                at++;
                Integer next = factor();
                value = next == null ? null : value * next;
            }
            return value;
        }

        private Integer factor() {
            String token = at < tokens.size() ? tokens.get(at++) : "";
            if (token.equals("(")) {
                Integer value = sum();
                return at < tokens.size() && tokens.get(at++).equals(")") ? value : null;
            }
            if (token.matches("\\d+")) {
                return Integer.parseInt(token);
            }
            String defined = defines.get(token);
            return defined == null || depth >= MOST_DEFINES_DEEP ? null : new Size(defined, defines, depth + 1).value();
        }
    }
}
