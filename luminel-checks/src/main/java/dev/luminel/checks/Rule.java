package dev.luminel.checks;

/** A rule of the repository's that a machine holds, by the name its findings carry and what it asks. */
enum Rule {
    LINE_WIDTH("line-width", "Java, Kotlin script and JavaScript lines are at most 120 columns."),
    INDENT("indent", "Java is indented by spaces alone, its code lines by a multiple of four."),
    CLASS_JAVADOC("class-javadoc", "Every Java class, interface, enum and record has javadoc."),
    NESTING("nesting", "A method nests loops and ifs at most two deep; an else-if stands level with its if."),
    LAMBDA_IN_CALL("lambda-in-call", "A lambda handed to a call or constructor holds at most one statement."),
    LOADER_NAMES("loader-names", "Only the platform packages name NeoForge's or Fabric's classes."),
    VEIL_NAMES("veil-names", "Only 1.21.1's render/VeilLights names Veil's classes."),
    BLOCKPILOT_NAMES("blockpilot-names", "Only the play tests' source set names Blockpilot's classes."),
    REFLECTED_NAMES("reflected-names", "No code names Iris's, Sable's or Create's classes: they are reached by "
        + "reflection alone."),
    LAYERS("layers", "Luminel's packages depend one way: api, lights, backend/compat/lightfiles, render, the client "
        + "(the root package and client), platform; lights names nothing but the API; Luminel serves every package."),
    MIXIN_PLACE("mixin-place", "A mixin lives in platform/<loader>/mixin."),
    MIXIN_CONFIG("mixin-config", "No mixin config is required."),
    API_TYPES("api-types", "The API's public classes are final or sealed; its interfaces are PoseSource, which mods "
        + "implement, and those of dev.luminel.api.engine, Luminel's own side."),
    API_POSE_SOURCE("api-pose-source", "PoseSource declares one abstract method; any other comes with a default."),
    API_DEPRECATION("api-deprecation", "A deprecation in the API says since when and links its replacement."),
    STONECUTTER_ACTIVE("stonecutter-active", "The active node checked in is the one settings.gradle.kts names "
        + "vcsVersion."),
    STONECUTTER_BLOCKS("stonecutter-blocks", "Every Stonecutter block opened is closed, and none is closed unopened."),
    STONECUTTER_RANGE("stonecutter-range", "A Stonecutter condition in a source tree compares only versions that "
        + "split the tree's own nodes."),
    CI_MANUAL("ci-manual", "Every GitHub workflow is started by hand (workflow_dispatch) and by nothing else."),
    VEIL_PROTOTYPE("veil-prototype", "1.21.1's shaders and what they import declare no function without its body."),
    VEIL_WHILE("veil-while", "1.21.1's shaders and what they import hold no while loop."),
    VEIL_INCREMENT("veil-increment", "1.21.1's shaders and what they import hold no increment or decrement as a "
        + "statement of its own."),
    VEIL_TERNARY("veil-ternary", "1.21.1's shaders and what they import put no bracketed ?: inside another "
        + "expression, as Veil writes it out without its brackets."),
    VEIL_UNIFORM_BLOCK("veil-uniform-block", "1.21.1's shaders' uniform blocks hold only arrays of two or more ints, "
        + "floats, their vectors or float matrices."),
    JAVA_SYNTAX("java-syntax", "Every Java file parses.");

    private final String id;
    private final String asks;

    Rule(String id, String asks) {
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
