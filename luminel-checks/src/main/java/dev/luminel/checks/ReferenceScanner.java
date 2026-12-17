package dev.luminel.checks;

import com.sun.source.tree.ImportTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.PackageTree;
import com.sun.source.tree.Tree;
import com.sun.source.util.TreePathScanner;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a Java file names of other code, by import or in full: loaders only from the platform packages, Veil only from
 * 1.21.1's VeilLights, Blockpilot only from the play tests, the mods reached by reflection nowhere, and Luminel's own
 * packages only below the file's own.
 */
final class ReferenceScanner extends TreePathScanner<Void, Void> {
    /** The loaders' packages, which only a platform package names. */
    private static final List<String> LOADERS = List.of("net.neoforged.", "net.minecraftforge.", "net.fabricmc.");
    private static final String VEIL = "foundry.veil.";
    /** The one class that calls Veil. */
    private static final String VEIL_LIGHTS = "luminel/src/1.21.1/java/dev/luminel/render/VeilLights.java";
    private static final String BLOCKPILOT = "dev.blockpilot.";
    /** The play tests' source set, the one that calls Blockpilot. */
    private static final String PLAY_TESTS = "luminel/src/playtest/";
    /** Iris's, Sable's and Create's packages, which Luminel reaches by reflection alone. */
    private static final List<String> REFLECTED = List.of("net.irisshaders.", "dev.ryanhcode.sable.",
        "com.simibubi.create.");
    private static final String LUMINEL = "dev.luminel";
    /**
     * How low each of Luminel's packages lies: a package names only those at or below its own. The root package is
     * the client's.
     */
    private static final Map<String, Integer> LAYERS = Map.of("api", 0, "lights", 1, "backend", 2, "compat", 2,
        "lightfiles", 2, "render", 3, "client", 4, "platform", 5);
    private static final int ROOT_LAYER = 4;
    /** The class at the root every package may name: Luminel's id and log. */
    private static final String SHARED = "Luminel";
    /** A source tree the mod's jar is built from, its tests and play tests aside. */
    private static final Pattern SHIPPED = Pattern.compile("^luminel/src/(?!test/|playtest/)[^/]+/java/");
    /** A name in Luminel's packages: the first part after dev.luminel. */
    private static final Pattern LUMINEL_NAME = Pattern.compile("^dev\\.luminel\\.(\\w+)");

    private final JavaChecks.JavaFile file;
    /** How low the file's own package lies, or null where the layers do not hold for it. */
    private final Integer layer;

    ReferenceScanner(JavaChecks.JavaFile file) {
        this.file = file;
        this.layer = SHIPPED.matcher(file.path()).find() ? ownLayer(file) : null;
    }

    @Override
    public Void visitPackage(PackageTree node, Void unused) {
        return null;
    }

    @Override
    public Void visitImport(ImportTree node, Void unused) {
        named(node, node.getQualifiedIdentifier().toString());
        return null;
    }

    @Override
    public Void visitMemberSelect(MemberSelectTree node, Void unused) {
        if (!(getCurrentPath().getParentPath().getLeaf() instanceof MemberSelectTree)) {
            named(node, node.toString());
        }
        return super.visitMemberSelect(node, unused);
    }

    /** Checks a name the file gives in full. */
    private void named(Tree node, String name) {
        String path = file.path();
        if (LOADERS.stream().anyMatch(name::startsWith) && !path.contains("/platform/")) {
            file.report(node, Rule.LOADER_NAMES, name + ": only a platform package names a loader");
        }
        if (name.startsWith(VEIL) && !path.equals(VEIL_LIGHTS)) {
            file.report(node, Rule.VEIL_NAMES, name + ": only " + VEIL_LIGHTS + " names Veil");
        }
        if (name.startsWith(BLOCKPILOT) && !path.startsWith(PLAY_TESTS)) {
            file.report(node, Rule.BLOCKPILOT_NAMES, name + ": only the play tests name Blockpilot");
        }
        if (REFLECTED.stream().anyMatch(name::startsWith)) {
            file.report(node, Rule.REFLECTED_NAMES, name + ": reached by reflection, never compiled against");
        }
        Integer named = layer == null ? null : layerOf(name);
        if (named != null && named > layer) {
            file.report(node, Rule.LAYERS, name + " lies above " + file.unit().getPackageName());
        }
    }

    /** How low a named class lies, or null for none of Luminel's own, or {@link #SHARED}. */
    private static Integer layerOf(String name) {
        Matcher part = LUMINEL_NAME.matcher(name);
        if (!part.find() || part.group(1).equals(SHARED)) {
            return null;
        }
        return Character.isUpperCase(part.group(1).charAt(0)) ? ROOT_LAYER : LAYERS.get(part.group(1));
    }

    /** How low the file's own package lies, reporting one the layers do not name; null for a file of no code. */
    private static Integer ownLayer(JavaChecks.JavaFile file) {
        if (file.unit().getPackageName() == null) {
            return null;
        }
        String name = file.unit().getPackageName().toString();
        if (name.equals(LUMINEL)) {
            return ROOT_LAYER;
        }
        Matcher part = LUMINEL_NAME.matcher(name);
        Integer found = part.find() ? LAYERS.get(part.group(1)) : null;
        if (found == null) {
            file.findings().add(new Finding(file.path(), 1, Rule.LAYERS, "package " + name
                + " is none the layers name: give it its place among them"));
        }
        return found;
    }
}
