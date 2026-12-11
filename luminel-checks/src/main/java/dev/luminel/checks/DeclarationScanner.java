package dev.luminel.checks;

import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ModifiersTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreePathScanner;
import java.util.Set;
import java.util.regex.Pattern;
import javax.lang.model.element.Modifier;

/**
 * What a Java file's declarations must be where they stand: a mixin in a platform's mixin package, and in the API its
 * public classes final or sealed, its interfaces PoseSource or Luminel's own side's, PoseSource with one abstract
 * method and each deprecation naming its replacement.
 */
final class DeclarationScanner extends TreePathScanner<Void, Void> {
    /** The API's sources, which mods compile against. */
    private static final String API = "luminel/src/main/java/dev/luminel/api/";
    /** Luminel's own side of the API, which mods never touch, so its interfaces may be open. */
    private static final String ENGINE = API + "engine/";
    /** The interface mods implement, which never gains an abstract method. */
    private static final String POSE_SOURCE = "PoseSource";
    /** Where a mixin lives: a loader's half of the platform package. */
    private static final Pattern MIXIN_PLACE = Pattern.compile("/dev/luminel/platform/[^/]+/mixin/[^/]+\\.java$");
    /** A deprecation's javadoc tag followed by a link to what replaces it. */
    private static final Pattern REPLACEMENT = Pattern.compile("@deprecated[\\s\\S]*\\{@link ");

    private final JavaChecks.JavaFile file;
    private final boolean api;
    private final boolean engine;

    DeclarationScanner(JavaChecks.JavaFile file) {
        this.file = file;
        this.api = file.path().startsWith(API);
        this.engine = file.path().startsWith(ENGINE);
    }

    @Override
    public Void visitClass(ClassTree node, Void unused) {
        boolean mixin = node.getModifiers().getAnnotations().stream().anyMatch(DeclarationScanner::isMixin);
        if (mixin && !MIXIN_PLACE.matcher(file.path()).find()) {
            file.report(node, Rule.MIXIN_PLACE, "mixin " + node.getSimpleName() + " outside platform/<loader>/mixin");
        }
        if (api) {
            apiType(node);
            deprecation(node, node.getModifiers());
        }
        return super.visitClass(node, unused);
    }

    @Override
    public Void visitMethod(MethodTree node, Void unused) {
        if (api) {
            deprecation(node, node.getModifiers());
        }
        return super.visitMethod(node, unused);
    }

    @Override
    public Void visitVariable(VariableTree node, Void unused) {
        if (api) {
            deprecation(node, node.getModifiers());
        }
        return super.visitVariable(node, unused);
    }

    /**
     * Holds a public API type final or sealed, an interface to PoseSource or the engine's, and PoseSource to one
     * abstract method.
     */
    private void apiType(ClassTree node) {
        Set<Modifier> modifiers = node.getModifiers().getFlags();
        boolean exposed = modifiers.contains(Modifier.PUBLIC) || modifiers.contains(Modifier.PROTECTED);
        boolean closed = modifiers.contains(Modifier.FINAL) || modifiers.contains(Modifier.SEALED);
        String name = node.getSimpleName().toString();
        boolean open = switch (node.getKind()) {
            case CLASS -> !closed;
            case INTERFACE -> !closed && !name.equals(POSE_SOURCE) && !engine;
            default -> false;
        };
        if (exposed && open) {
            file.report(node, Rule.API_TYPES, name + " is open to mods: make it final or sealed");
        }
        if (name.equals(POSE_SOURCE) && node.getKind() == Tree.Kind.INTERFACE) {
            poseSource(node);
        }
    }

    private void poseSource(ClassTree node) {
        long abstracts = node.getMembers().stream().filter(MethodTree.class::isInstance).map(MethodTree.class::cast)
            .filter(DeclarationScanner::isAbstract).count();
        if (abstracts != 1) {
            file.report(node, Rule.API_POSE_SOURCE, POSE_SOURCE + " declares " + abstracts
                + " abstract methods: a method mods need not write comes with a default");
        }
    }

    /** Holds a deprecation to saying since when and linking its replacement in its javadoc. */
    private void deprecation(Tree node, ModifiersTree modifiers) {
        AnnotationTree deprecated = modifiers.getAnnotations().stream()
            .filter(annotation -> named(annotation, "Deprecated")).findFirst().orElse(null);
        if (deprecated == null) {
            return;
        }
        String javadoc = file.javadoc(getCurrentPath());
        boolean since = deprecated.getArguments().stream().anyMatch(DeclarationScanner::isSince);
        if (!since || javadoc == null || !REPLACEMENT.matcher(javadoc).find()) {
            file.report(deprecated, Rule.API_DEPRECATION, "a deprecation gives its since and an @deprecated tag "
                + "linking what replaces it");
        }
    }

    private static boolean isMixin(AnnotationTree annotation) {
        return named(annotation, "Mixin");
    }

    private static boolean named(AnnotationTree annotation, String name) {
        String type = annotation.getAnnotationType().toString();
        return type.equals(name) || type.endsWith("." + name);
    }

    private static boolean isSince(Tree argument) {
        return argument instanceof AssignmentTree assignment && assignment.getVariable() instanceof IdentifierTree id
            && id.getName().contentEquals("since");
    }

    private static boolean isAbstract(MethodTree method) {
        Set<Modifier> flags = method.getModifiers().getFlags();
        return method.getBody() == null && !flags.contains(Modifier.DEFAULT) && !flags.contains(Modifier.STATIC)
            && !flags.contains(Modifier.PRIVATE);
    }
}
