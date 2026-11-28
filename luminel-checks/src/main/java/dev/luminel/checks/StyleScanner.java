package dev.luminel.checks;

import com.sun.source.tree.BlockTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.ConditionalExpressionTree;
import com.sun.source.tree.DoWhileLoopTree;
import com.sun.source.tree.EnhancedForLoopTree;
import com.sun.source.tree.ForLoopTree;
import com.sun.source.tree.IfTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.StatementTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.TypeCastTree;
import com.sun.source.tree.WhileLoopTree;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * The code style a Java file keeps: javadoc on every class, loops and ifs nested at most two deep in a method, and no
 * lambda of several statements handed to a call.
 */
final class StyleScanner extends TreePathScanner<Void, Void> {
    /** How deep a method may nest its loops and ifs. */
    static final int MOST_NESTED = 2;

    private final JavaChecks.JavaFile file;
    /** How many loops and ifs enclose the code being read, counted from its method or class body. */
    private int depth;
    /** The if about to be read as another's else, level with it and reported with it. */
    private StatementTree elseIf;

    StyleScanner(JavaChecks.JavaFile file) {
        this.file = file;
    }

    @Override
    public Void visitClass(ClassTree node, Void unused) {
        boolean anonymous = node.getSimpleName().isEmpty();
        if (!anonymous && file.javadoc(getCurrentPath()) == null) {
            String kind = node.getKind().name().toLowerCase(Locale.ROOT);
            file.report(node, Rule.CLASS_JAVADOC, kind + " " + node.getSimpleName() + " has no javadoc");
        }
        return counted(() -> super.visitClass(node, unused));
    }

    @Override
    public Void visitMethod(MethodTree node, Void unused) {
        return counted(() -> super.visitMethod(node, unused));
    }

    @Override
    public Void visitIf(IfTree node, Void unused) {
        depth++;
        if (node != elseIf) {
            reportDepth(node);
        }
        scan(node.getCondition(), unused);
        scan(node.getThenStatement(), unused);
        StatementTree otherwise = node.getElseStatement();
        boolean chained = otherwise instanceof IfTree;
        elseIf = chained ? otherwise : null;
        depth -= chained ? 1 : 0;
        scan(otherwise, unused);
        depth -= chained ? 0 : 1;
        return null;
    }

    @Override
    public Void visitForLoop(ForLoopTree node, Void unused) {
        return nested(node, () -> super.visitForLoop(node, unused));
    }

    @Override
    public Void visitEnhancedForLoop(EnhancedForLoopTree node, Void unused) {
        return nested(node, () -> super.visitEnhancedForLoop(node, unused));
    }

    @Override
    public Void visitWhileLoop(WhileLoopTree node, Void unused) {
        return nested(node, () -> super.visitWhileLoop(node, unused));
    }

    @Override
    public Void visitDoWhileLoop(DoWhileLoopTree node, Void unused) {
        return nested(node, () -> super.visitDoWhileLoop(node, unused));
    }

    @Override
    public Void visitLambdaExpression(LambdaExpressionTree node, Void unused) {
        boolean statements = node.getBody() instanceof BlockTree block && block.getStatements().size() > 1;
        if (statements && handedToCall(getCurrentPath())) {
            file.report(node, Rule.LAMBDA_IN_CALL, "a lambda of " + ((BlockTree) node.getBody()).getStatements()
                .size() + " statements handed to a call: name it as a method");
        }
        return super.visitLambdaExpression(node, unused);
    }

    /** Reads what {@code inside} reads one loop or if deeper. */
    private Void nested(Tree node, Supplier<Void> inside) {
        enter(node);
        inside.get();
        depth--;
        return null;
    }

    /** Reads a method's or class's body counting from none, as its nesting is its own. */
    private Void counted(Supplier<Void> body) {
        int outer = depth;
        depth = 0;
        body.get();
        depth = outer;
        return null;
    }

    private void enter(Tree node) {
        depth++;
        reportDepth(node);
    }

    private void reportDepth(Tree node) {
        if (depth > MOST_NESTED) {
            file.report(node, Rule.NESTING, "loops and ifs nested " + depth + " deep, past " + MOST_NESTED);
        }
    }

    /** Whether a lambda is an argument of a call or constructor, through brackets, casts and ?: between. */
    private static boolean handedToCall(TreePath lambda) {
        TreePath parent = lambda.getParentPath();
        while (parent.getLeaf() instanceof ParenthesizedTree || parent.getLeaf() instanceof TypeCastTree
            || parent.getLeaf() instanceof ConditionalExpressionTree) {
            parent = parent.getParentPath();
        }
        return parent.getLeaf() instanceof MethodInvocationTree || parent.getLeaf() instanceof NewClassTree;
    }
}
