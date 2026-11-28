package dev.luminel.checks;

import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.Tree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePath;
import com.sun.source.util.Trees;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

/** The rules Java sources keep, read from the trees javac parses them into, without compiling them. */
final class JavaChecks {
    private JavaChecks() {
    }

    /** One parsed Java file, as each scanner reads it and reports on it. */
    record JavaFile(String path, CompilationUnitTree unit, Trees trees, List<Finding> findings) {
        /** The line, from 1, a tree starts on, its annotations and modifiers included. */
        int line(Tree tree) {
            long start = trees.getSourcePositions().getStartPosition(unit, tree);
            return (int) unit.getLineMap().getLineNumber(start);
        }

        void report(Tree tree, Rule rule, String message) {
            findings.add(new Finding(path, line(tree), rule, message));
        }

        /** The javadoc written before the tree at the end of {@code path}, or null. */
        String javadoc(TreePath path) {
            return trees.getDocComment(path);
        }
    }

    /** A Java file's text, handed to javac by its path from the repository's root. */
    private static final class Source extends SimpleJavaFileObject {
        private final String text;

        Source(String path, String text) {
            super(uri(path), Kind.SOURCE);
            this.text = text;
        }

        /** The path as a URI, any character in it escaped. */
        private static URI uri(String path) {
            try {
                return new URI("string", "", "/" + path, null);
            } catch (URISyntaxException e) {
                throw new IllegalArgumentException(path, e);
            }
        }

        @Override
        public CharSequence getCharContent(boolean ignoreEncodingErrors) {
            return text;
        }
    }

    static void check(Repo repo, List<Finding> findings) {
        List<Source> sources = repo.endingWith(".java").map(path -> new Source(path, repo.text(path))).toList();
        if (sources.isEmpty()) {
            return;
        }
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        JavacTask task = (JavacTask) compiler.getTask(null, null, diagnostics, List.of("-proc:none"), null, sources);
        Iterable<? extends CompilationUnitTree> units = parse(task);
        Trees trees = Trees.instance(task);
        for (Diagnostic<? extends JavaFileObject> diagnostic : diagnostics.getDiagnostics()) {
            syntax(diagnostic, findings);
        }
        for (CompilationUnitTree unit : units) {
            JavaFile file = new JavaFile(pathOf(unit.getSourceFile()), unit, trees, findings);
            new StyleScanner(file).scan(unit, null);
            new ReferenceScanner(file).scan(unit, null);
            new DeclarationScanner(file).scan(unit, null);
        }
    }

    private static Iterable<? extends CompilationUnitTree> parse(JavacTask task) {
        try {
            return task.parse();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A source's path from the repository's root, as its {@link Source} named it. */
    private static String pathOf(JavaFileObject source) {
        return source.toUri().getPath().substring(1);
    }

    private static void syntax(Diagnostic<? extends JavaFileObject> diagnostic, List<Finding> findings) {
        if (diagnostic.getKind() == Diagnostic.Kind.ERROR && diagnostic.getSource() != null) {
            findings.add(new Finding(pathOf(diagnostic.getSource()), (int) diagnostic.getLineNumber(),
                Rule.JAVA_SYNTAX, diagnostic.getMessage(Locale.ROOT)));
        }
    }
}
