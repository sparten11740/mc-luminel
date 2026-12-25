// Where the lights' beams in the air are drawn (render.HazeBlock), the same on every version; imported after
// lighting.glsl, with MAX_LIGHTS defined.

layout(std140) uniform LuminelHaze {
    // Rows of four floats: 0 how many pixels apart, across and up, the texels of the targets lie, how much of a
    // target's width and height the screen takes, and 1 where water and glass are told apart from what lies behind
    // them; 1 the nearest and the farthest any beam reaches before the eye, in blocks, and 1 for zero-to-one depth;
    // then two a quad: its rectangle of view slopes, least x, least y, most x, most y; how far off that is set up, in
    // blocks, 0 for the whole screen, its light's place in the lights' block, how strong its beam is, and 1 where it is
    // drawn on the screen, not in a target. The first two quads hold every beam, for the depths and for the picture.
    vec4 Haze[2 + 2 * (2 + MAX_LIGHTS)];
};

// How many pixels apart the targets' texels lie.
float luminelHazeSpacing() {
    return Haze[0].x;
}

// The rows of the quad a vertex belongs to, six each: its rectangle's, and the one after.
int luminelHazeQuad(int vertex) {
    return 2 + vertex / 6 * 2;
}

// The clip-space position of a vertex of its quad: on the screen, or as it lies in the targets, whose last texels may
// reach past the screen.
vec4 luminelHazeCorner(int vertex, mat4 projection) {
    int quad = luminelHazeQuad(vertex);
    vec4 placing = vec4(Haze[quad + 1].x, float(Haze[quad + 1].x <= 0.0), 1.0, 0.0);
    vec4 at = luminelQuadCorner(vertex % 6, Haze[quad], placing, projection);
    if (Haze[quad + 1].w > 0.5) {
        return at;
    }
    return vec4((at.xy + at.w) * Haze[0].yz - at.w, at.zw);
}

// What a vertex hands its fragments: the game's projection undone, and in the last rows of its first two columns, which
// nothing reads, its beam's light's place in the lights' block and how strong the beam is. In one, as a matrix must be
// handed on alone: on Vulkan 26.2 lays the next output inside it.
mat4 luminelHazeView(int vertex, mat4 projection) {
    mat4 view = inverse(projection);
    vec2 beam = Haze[luminelHazeQuad(vertex) + 1].yz;
    view[0].w = beam.x;
    view[1].w = beam.y;
    return view;
}

// What a depth as the buffer holds it is timed by, then what is added, for one over how far before the eye it lies: a
// projection moves it so, and view bobbing before it does not touch it.
vec2 luminelHazeDepthLine(mat4 inverseProjection) {
    float slope = inverseProjection[2].w;
    float start = inverseProjection[3].w;
    return Haze[1].z > 0.5 ? vec2(slope, start) : vec2(2.0 * slope, start - slope);
}

// How far before the eye a depth lies, in blocks, held to where the beams reach: past them it makes no difference.
float luminelHazeDepth(float depth, vec2 line) {
    return clamp(1.0 / max(depth * line.x + line.y, 1e-6), Haze[1].x, Haze[1].y);
}
