package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The two rules that make the light pass's read of the main color it draws into defined behind a texture barrier
 * ({@link TextureBarrier}): every read of the scene in the shaders is a texelFetch of the pixel's own texel, and a
 * lit frame readies the scene once, just before the one draw that reads it, each tree's barrier run before that draw,
 * and at half the resolution again before the draw filling in what the one putting the kept pixels together left; a
 * frame split by distance draws its near pixels and then the rest, apart, so no barrier parts the two; and the overlay
 * quads alone drawing against the depth's copy, through a view of the main color closed with it.
 * Read from the shaders this node's jar holds and from the sources, as no GPU is to be had here.
 */
class SceneReadTest {
    private static final String SHADERS = "/assets/luminel/shaders/";
    /** A line or block comment, whichever starts first. */
    private static final Pattern COMMENT = Pattern.compile("//[^\\n]*|/\\*.*?\\*/", Pattern.DOTALL);
    /** The scene's sampler, by its name. */
    private static final Pattern SCENE = Pattern.compile("\\b" + ShaderContract.SCENE_SAMPLER + "\\b");
    /** The one read of the scene allowed: its texel at the pixel's own coordinates, at the top level. */
    private static final String OWN_TEXEL_READ = "texelFetch(" + ShaderContract.SCENE_SAMPLER + ", pixel, 0)";
    /** What stands just before the sampler's name in its declaration, and in its entry in a 1.21.1 program. */
    private static final String DECLARED = "uniform sampler2D ";
    private static final String LISTED = "\"name\": \"";
    /** The pixel a fragment shades, its own, as the function reading the scene must take it. */
    private static final String OWN_PIXEL = "ivec2 pixel = ivec2(gl_FragCoord.xy);";
    private static final String FRAGMENT_PIXEL = "ivec2(gl_FragCoord.xy)";
    /** An assignment to the pixel, or to one of its components, by any operator: a declaration is one too. */
    private static final Pattern PIXEL_ASSIGNED = Pattern.compile("\\bpixel(\\.\\w+)?\\s*([-+*/]?=)(?!=)");
    /** A GLSL function's first line: its name. */
    private static final Pattern FUNCTION = Pattern.compile("^\\w[\\w\\s]*?\\s(\\w+)\\s*\\([^;{]*\\)\\s*\\{",
        Pattern.MULTILINE);

    //? if >=26.4 {
    /*@Test
    void renderPearlRequiresACopyEvenOnOpenGL() {
        assertNull(TextureBarrier.find());
    }
    *///?}

    @Test
    void everyReadOfTheSceneIsThePixelsOwnTexel() throws IOException, URISyntaxException {
        List<String> faults = new ArrayList<>();
        for (Path file : shaderFiles()) {
            addFaults(file, faults);
        }
        assertEquals(List.of(), faults, "reads of the scene other than a pixel's own texel");
    }

    /** Each read of the scene in a shader file other than its pixel's own texel, as file, line and fault. */
    private static void addFaults(Path file, List<String> faults) throws IOException {
        String text = COMMENT.matcher(Files.readString(file)).replaceAll(" ");
        Matcher use = SCENE.matcher(text);
        while (use.find()) {
            String fault = fault(text, use.start());
            if (fault != null) {
                faults.add(file.getFileName() + ":" + line(text, use.start()) + " " + fault);
            }
        }
    }

    @Test
    void aLitFrameReadiesTheSceneOnceJustBeforeTheOneDrawReadingIt() throws IOException {
        String lights = Files.readString(sources().resolve("main/java/dev/luminel/render/DepthLights.java"));
        assertEquals(1, count(lights, "gpu.readyScene("), "DepthLights readies the scene once a lit frame");
        assertEquals(1, count(lights, "gpu.draw("), "DepthLights draws the first pass once a lit frame");
        int readied = lights.indexOf("gpu.readyScene(");
        assertEquals(lights.indexOf("gpu.draw("), lights.indexOf("gpu.", readied + 1),
            "nothing reaches the GPU between readying the scene and drawing the pass");
        String renderer = Files.readString(sources().resolve("1.21.1/java/dev/luminel/render/DepthLightRenderer.java"));
        String firstPass = body(renderer, "public Drawn draw(Frame frame, Pass pass) {");
        String ready = body(renderer, "public boolean ready(Frame frame) {");
        String surfaces = body(renderer, "private void readSurfaces(");
        String half = body(renderer, "private void drawHalf(");
        String drawnBy = body(renderer, "public DepthGpu.Shading drawnBy(");
        for (String shader : List.of("LightShaders.firstPass(", "LightShaders.half(")) {
            assertEquals(count(renderer, shader), count(firstPass, shader) + count(ready, shader)
                + count(drawnBy, shader), "1.21.1 draws by " + shader + ") in its first pass alone, the sampler kept"
                + " with the shader");
        }
        assertEquals(0, count(drawnBy, "setSampler("), "drawnBy asks only whether a shader loaded, binding nothing");
        String offShader = "setSampler(ShaderContract.SCENE_SAMPLER, 0);";
        int drawn = firstPass.indexOf("draw(frame.target(), pass, shader,");
        assertTrue(drawn >= 0 && firstPass.indexOf("shader." + offShader) > drawn,
            "1.21.1 takes the scene off the shader once its quad is drawn, so a stray draw by it reads none");
        int together = half.indexOf("markFramebuffer, Written.MARKING");
        int filled = half.indexOf("markFramebuffer, Written.FILLING");
        assertTrue(together >= 0 && filled > together && half.indexOf("kept." + offShader) > filled
            && half.indexOf("together." + offShader) > filled && half.indexOf("fill." + offShader) > filled,
            "and off every shader at half the resolution");
        assertEquals(count(renderer, "SCENE_SAMPLER"), count(surfaces, "SCENE_SAMPLER") + count(firstPass, offShader)
            + count(half, offShader), "1.21.1 binds the scene for its first pass alone");
        assertEquals(count(renderer, "readSurfaces("), 1 + count(firstPass, "readSurfaces(")
            + count(half, "readSurfaces("), "1.21.1 binds the scene for its first pass alone");
        assertEquals(count(renderer, "textureBarrier.run()"), count(firstPass, "textureBarrier.run()")
            + count(half, "textureBarrier.run()"), "1.21.1 runs the barrier before its first pass alone, not before"
            + " the second, whole or at half the resolution, which reads no scene");
        int refilled = half.indexOf("textureBarrier.run()");
        assertTrue(count(half, "textureBarrier.run()") == 1 && refilled > together && refilled < filled,
            "and at half the resolution again between the draw putting the kept pixels together and the fill");
        int barrier = firstPass.indexOf("textureBarrier.run()");
        assertTrue(barrier >= 0 && barrier < firstPass.indexOf("drawHalf(") && barrier < drawn,
            "1.21.1 runs the barrier before either way of drawing the pass");
        assertEquals(1, count(firstPass, "draw(frame.target(), pass, shader,"),
            "1.21.1's first pass at full resolution draws the quad once");
        int near = firstPass.indexOf("draw(frame.target(), pass, near, markFramebuffer, Written.NEAR)");
        assertTrue(count(firstPass, "draw(frame.target(), pass, near,") == 1 && near > barrier && near < drawn
            && firstPass.indexOf("near." + offShader) > near && firstPass.indexOf("near." + offShader) < drawn,
            "or a frame split by distance its near pixels first, the scene taken off that shader too");
        assertTrue(count(half, "lightTarget") == 0 && count(half, "Written.MARKING") == 1
            && count(half, "Written.FILLING") == 1, "at half the resolution two draws write the scene, in turn");
        int keptAt = half.indexOf("drawKept(target, pass, kept,");
        int keptNear = half.indexOf("drawKept(target, pass, half.keptNear(), Written.KEPT_NEAR)");
        assertTrue(keptAt >= 0 && keptAt < together && keptNear >= 0 && keptNear < keptAt
            && body(renderer, "private void drawKept(").contains("halfFramebuffer, written"),
            "at half the resolution the kept pixels, which write no scene, come before the draws writing it, those near"
                + " the camera first in a frame split by distance");
        String newer = Files.readString(sources().resolve("1.21.11/java/dev/luminel/render/DepthLightRenderer.java"));
        String newerFirstPass = body(newer, "public Drawn draw(Frame frame, Pass pass) {");
        String drawFirstPass = body(newer, "private boolean drawFirstPass(Frame frame, Pass pass) {");
        assertEquals(1 + count(drawFirstPass, "barrierIfInPlace();"), count(newer, "barrierIfInPlace();"),
            "1.21.11 runs the barrier before its first pass alone");
        assertTrue(count(drawFirstPass, "barrierIfInPlace();") == 1 && drawFirstPass.indexOf(
            "if (LightPipelines.fillsHalf(pipeline)) {") < drawFirstPass.indexOf("barrierIfInPlace();"),
            "and again before the fill at half the resolution");
        int newerBarrier = newerFirstPass.indexOf("barrierIfInPlace();");
        assertTrue(newerBarrier >= 0 && newerBarrier < newerFirstPass.indexOf("drawAtHalf(frame, pass);")
            && newerBarrier < newerFirstPass.indexOf("drawFirstPass(frame, pass)"),
            "1.21.11 runs the barrier before the draws reading the scene, at half the resolution or at full");
        assertEquals(1, count(newer, ", sceneView)"), "1.21.11 hands the scene to its first pass alone");
        assertEquals(1, count(drawFirstPass, ", sceneView)"),
            "1.21.11 hands it over where it draws its first pass, either way");
        assertEquals(1, count(newer, "ShaderContract.SCENE_SAMPLER"), "1.21.11 binds the scene in one place alone");
        String order = body(newer, "private List<RenderPipeline> firstPass(Pass pass) {");
        int keeping = order.indexOf("pass.reads(), DepthGpu.HalfStep.KEEP)");
        int splitting = order.indexOf("LightPipelines.split(pass.shading(), pass.reads(), half)");
        int putting = order.indexOf("pass.reads(), pass.composite())");
        int filling = order.indexOf("pass.reads(), DepthGpu.HalfStep.FILL)");
        assertTrue(keeping >= 0 && splitting >= 0 && keeping < putting && splitting < putting && putting < filling,
            "at half the resolution 1.21.11's kept pixels, a frame split by distance's too, come before the draws"
                + " writing the scene, the fill last");
        String passes = body(newer, "private void draw(RenderTarget target, Pass pass, RenderPipeline pipeline,");
        String lightsPass = body(newer, "private RenderPass lightsPass(");
        assertTrue(passes.contains("lightsPass(encoder, target, pipeline)")
            && lightsPass.contains("if (LightPipelines.keepsHalf(pipeline)) {")
            && lightsPass.contains("\"Luminel depth lights\", halfView,"),
            "and are drawn into a target of their own, writing none of the scene");
        assertTrue(!ShaderContract.translucentSamplers().contains(ShaderContract.SCENE_SAMPLER),
            "the second pass, drawn once the first has written the scene, reads none of it");
        String hand = body(newer, "public boolean lightHand(Pass pass) {");
        String unread = body(newer, "private void bindUnread(RenderPass drawn, RenderPipeline pipeline) {");
        assertTrue(passes.contains("bindUnread(drawn, pipeline);") && hand.contains("bindUnread(drawn,"),
            "every pass of 1.21.11's binds the samplers its pipeline declares unread");
        assertTrue(unread.contains("whiteTexture") && !unread.contains("sceneView") && !unread.contains("target"),
            "from 26.2 a sampler declared unread, the second pass's scene among them, is bound the white texel alone");
    }

    /** The white texel untextured quads sample is written before their pass opens, as no texture may be inside one. */
    @Test
    void theQuadsWhiteTexelIsWrittenBeforeTheirPassOpens() throws IOException {
        String renderer = Files.readString(
            sources().resolve("1.21.11/java/dev/luminel/render/DepthLightRenderer.java"));
        String drawQuads = body(renderer, "public void drawQuads(");
        int white = drawQuads.indexOf("whiteTexel()");
        assertTrue(white >= 0 && white < drawQuads.indexOf("quadsPass(color, depth)")
            && !body(renderer, "private static void drawRun(").contains(".write("),
            "the texel is made before the quads' pass, and a run writes no texture");
    }

    /**
     * The overlay quads alone draw against the depth's copy, and into a view of the main color of Luminel's own,
     * closed before the copy and as soon as the target's color changes, so the framebuffer 1.21.11's view keeps for
     * the copy's GL name goes with it; the marks, the one other depth attachment, are drawn against through a view of
     * their own closed with them likewise: the target's, and the half target's, closed with its own view.
     */
    @Test
    void theOverlayAloneDrawsAgainstTheDepthCopyThroughAViewClosedWithIt() throws IOException {
        String renderer = Files.readString(
            sources().resolve("1.21.11/java/dev/luminel/render/DepthLightRenderer.java"));
        String quadsPass = body(renderer, "private static RenderPass quadsPass(");
        String lightsPass = body(renderer, "private RenderPass lightsPass(");
        assertEquals(count(renderer, "OptionalDouble."), count(quadsPass, "OptionalDouble.")
            + count(lightsPass, "OptionalDouble."), "the quads' pass and the marks' alone have a depth attachment");
        assertEquals(count(lightsPass, ", marksCleared)"), count(lightsPass, "fillMarks.marks(target), marksCleared)")
            + count(lightsPass, "halfLight.marks(target), marksCleared)"),
            "the marks' passes draw against the marks alone");
        assertEquals(count(lightsPass, "fillMarks.marks(target)"), count(lightsPass, "fillMarks.color(target)"),
            "through their own view of the main color");
        String marks = Files.readString(sources().resolve("1.21.11/java/dev/luminel/render/HalfFillMarks.java"));
        String closeMarks = body(marks, "void close() {");
        int marksView = closeMarks.indexOf("closeColor();");
        assertTrue(marksView >= 0 && marksView < closeMarks.indexOf("texture.close()")
            && body(marks, "GpuTextureView marks(RenderTarget target) {").contains("close();")
            && body(renderer, "public void releaseCopies() {").contains("fillMarks.close();"),
            "that view is closed before the marks, as they are made again and as the copies are freed");
        String half = Files.readString(sources().resolve("1.21.11/java/dev/luminel/render/HalfLightTarget.java"));
        String closeHalf = body(half, "void close() {");
        assertTrue(closeHalf.contains("marksView.close();") && closeHalf.contains("view.close();")
            && body(half, "GpuTextureView view(RenderTarget target, int spacing) {").contains("marks.getFormat()")
            && !body(half, "GpuTextureView marks(RenderTarget target) {").contains("close"),
            "the half target's marks are closed with its view, never made again while it lives");
        assertEquals(2, count(renderer, "quadsPass("), "the quads' pass is drawn from one place");
        String drawQuads = body(renderer, "public void drawQuads(");
        assertTrue(drawQuads.contains("depth == depthCopyView ? overlayColor(frame.target())")
            && drawQuads.contains("quadsPass(color, depth)"),
            "quads drawn against the depth's copy draw into Luminel's own view of the main color");
        String close = body(renderer, "private void closeDepthCopy() {");
        int view = close.indexOf("closeOverlayColor();");
        assertTrue(view >= 0 && view < close.indexOf("depthCopy.close()"), "that view is closed before the copy");
        assertTrue(body(renderer, "public void readyScene(Frame frame) {").contains("dropStaleOverlayColor(")
            && body(renderer, "public void keepTranslucentDepth(Frame frame) {").contains("dropStaleOverlayColor("),
            "and as soon as the target's color is another texture, on a lit frame or one with overlay quads");
    }

    /** What is wrong with a use of the scene's sampler at {@code at}, or null for a read of the pixel's own texel. */
    private static String fault(String text, int at) {
        if (text.startsWith(DECLARED, at - DECLARED.length()) || text.startsWith(LISTED, at - LISTED.length())) {
            return null;
        }
        if (!text.startsWith(OWN_TEXEL_READ, at - "texelFetch(".length())) {
            String around = text.substring(Math.max(0, at - 32), Math.min(text.length(), at + 64));
            return "reads it otherwise: " + around.replaceAll("\\s+", " ").trim();
        }
        return ownPixel(text, at) ? null : "reads it in a function whose pixel is not the fragment's own";
    }

    /**
     * Whether the function holding {@code at} shades the fragment's own pixel and changes it nowhere after: declared
     * from the fragment's coordinates, its declaration the one assignment to it, or a parameter assigned nowhere that
     * every call hands the fragment's own, or its own such pixel; a call kept at half the resolution, drawing into a
     * target of its own and none of the scene, hands it what it will.
     */
    private static boolean ownPixel(String text, int at) {
        Matcher function = FUNCTION.matcher(text);
        int start = -1;
        String name = null;
        int nameAt = -1;
        while (function.find() && function.start() < at) {
            start = function.start();
            name = function.group(1);
            nameAt = function.start(1);
        }
        if (start < 0) {
            return false;
        }
        String header = text.substring(start, text.indexOf('{', start));
        String held = body(text.substring(start), "{");
        int assigned = 0;
        for (Matcher assignment = PIXEL_ASSIGNED.matcher(held); assignment.find(); ) {
            assigned++;
        }
        if (held.replaceAll("\\s+", " ").contains(OWN_PIXEL)) {
            return assigned == 1;
        }
        return header.contains("ivec2 pixel") && assigned == 0 && everyCallHandsOwnPixel(text, name, nameAt);
    }

    /** Whether every call of a function hands it the fragment's own pixel, or is kept at half the resolution. */
    private static boolean everyCallHandsOwnPixel(String text, String name, int definition) {
        Matcher call = Pattern.compile("\\b" + name + "\\s*\\(").matcher(text);
        while (call.find()) {
            String argument = firstArgument(text, call.end());
            boolean own = call.start() == definition || argument.equals(FRAGMENT_PIXEL)
                || keptAtHalf(text, call.start()) || argument.equals("pixel") && ownPixel(text, call.start());
            if (!own) {
                return false;
            }
        }
        return true;
    }

    /** The first argument of a call whose brackets open just before {@code start}, its spaces taken out. */
    private static String firstArgument(String text, int start) {
        int depth = 0;
        int at = start;
        while (at < text.length() && !(depth == 0 && (text.charAt(at) == ',' || text.charAt(at) == ')'))) {
            depth += text.charAt(at) == '(' ? 1 : text.charAt(at) == ')' ? -1 : 0;
            at++;
        }
        return text.substring(start, at).replaceAll("\\s+", "");
    }

    /** Whether a place lies in an {@code #ifdef HALF_LIGHT} block of its file, the pass keeping pixels at half. */
    private static boolean keptAtHalf(String text, int at) {
        Deque<Boolean> open = new ArrayDeque<>();
        for (String line : text.substring(0, at).split("\n")) {
            String directive = line.trim();
            if (directive.startsWith("#ifdef") || directive.startsWith("#ifndef")) {
                open.push(directive.equals("#ifdef " + ShaderContract.HALF_LIGHT_DEFINE));
            } else if (directive.startsWith("#else") && !open.isEmpty()) {
                open.pop();
                open.push(Boolean.FALSE);
            } else if (directive.startsWith("#endif") && !open.isEmpty()) {
                open.pop();
            }
        }
        return open.contains(Boolean.TRUE);
    }

    /**
     * The body of the first block opening at {@code header}, to its closing brace; braces in comments, such as
     * Stonecutter's commented-out lines, and in literals don't count. BlocksDrawnFromTest's too.
     */
    static String body(String text, String header) {
        int open = text.indexOf(header);
        assertTrue(open >= 0, "no " + header);
        int depth = 0;
        for (int at = text.indexOf('{', open); at < text.length(); at = skipped(text, at) + 1) {
            depth += text.charAt(at) == '{' ? 1 : text.charAt(at) == '}' ? -1 : 0;
            if (depth == 0) {
                return text.substring(open, at + 1);
            }
        }
        return text.substring(open);
    }

    /** The last character of the comment or literal starting at {@code at}, or {@code at} where none starts. */
    private static int skipped(String text, int at) {
        if (text.startsWith("//", at)) {
            int end = text.indexOf('\n', at);
            return end < 0 ? text.length() : end;
        }
        if (text.startsWith("/*", at)) {
            int end = text.indexOf("*/", at + 2);
            return end < 0 ? text.length() : end + 1;
        }
        char quote = text.charAt(at);
        if (quote != '"' && quote != '\'') {
            return at;
        }
        int end = at + 1;
        while (end < text.length() && text.charAt(end) != quote) {
            end += text.charAt(end) == '\\' ? 2 : 1;
        }
        return end;
    }

    private static int count(String text, String part) {
        int found = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) {
            found++;
        }
        return found;
    }

    private static int line(String text, int at) {
        return (int) text.substring(0, at).chars().filter(c -> c == '\n').count() + 1;
    }

    /** Every shader file and 1.21.1 program this node's jar holds: the shared includes and the tree's core. */
    private static List<Path> shaderFiles() throws IOException, URISyntaxException {
        List<Path> files = new ArrayList<>();
        for (String folder : List.of("include", "core")) {
            URL found = SceneReadTest.class.getResource(SHADERS + folder);
            assertTrue(found != null, "no shaders under " + folder);
            try (Stream<Path> walked = Files.walk(Path.of(found.toURI()))) {
                walked.filter(Files::isRegularFile).forEach(files::add);
            }
        }
        return files;
    }

    /** The trees' sources, as the build hands them over. */
    private static Path sources() {
        return Path.of(System.getProperty("luminel.sources"));
    }
}
