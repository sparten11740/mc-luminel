// What the depth tells of water and glass for the lights' beams in the air (render.Haze), the same on every version:
// a pixel seen through them has two depths. Imported after haze_quad.glsl.

// The depth once the level is drawn, water and glass in it, and as it was before them; read apart only in a frame with
// a beam in which the game draws any (luminelHazeThroughs).
uniform sampler2D DepthSampler;
uniform sampler2D DepthBeforeSampler;

// Whether the frame's two depths are told apart.
bool luminelHazeThroughs() {
    return Haze[0].w > 0.5;
}

// The depth, as the buffer holds it, of what lies behind the water or glass a pixel shows at `depth`: its own where it
// shows none. Told by one over how far each lies off, which a depth gives without a division.
float luminelHazeBehind(ivec2 pixel, float depth, vec2 line) {
    float before = texelFetch(DepthBeforeSampler, pixel, 0).r;
    float near = depth * line.x + line.y;
    float far = before * line.x + line.y;
    return near - far >= LUMINEL_TRANSLUCENT_LEAST_GAP * near * far ? before : depth;
}
