// The nearest and the farthest depth among the pixels a texel of the beams' targets stands for (render.Haze), the same
// on every version. Imported after haze_through.glsl, with LUMINEL_GATHERS defined where the driver reads four pixels
// at once.

// The least and the most depth of the four pixels round a place, as a share of the screen, or else of one pixel, by
// both depths where water and glass are told apart.
vec2 luminelHazeFour(vec2 place, ivec2 pixel, bool gathers) {
    vec4 shown = vec4(0.0);
    vec4 before = vec4(0.0);
#ifdef LUMINEL_GATHERS
    if (gathers) {
        shown = textureGather(DepthSampler, place);
        before = luminelHazeThroughs() ? textureGather(DepthBeforeSampler, place) : shown;
    }
#endif
    if (!gathers) {
        shown = vec4(texelFetch(DepthSampler, pixel, 0).r);
        before = luminelHazeThroughs() ? vec4(texelFetch(DepthBeforeSampler, pixel, 0).r) : shown;
    }
    vec4 low = min(shown, before);
    vec4 high = max(shown, before);
    vec2 least = min(low.xy, low.zw);
    vec2 most = max(high.xy, high.zw);
    return vec2(min(least.x, least.y), max(most.x, most.y));
}

// The nearest and the farthest a texel's pixels lie before the eye, in blocks (luminelHazeDepth): read four at a time
// where the driver can, a quarter of the reads.
vec2 luminelHazeDepths(ivec2 texel, vec2 line) {
    int spacing = int(luminelHazeSpacing());
    ivec2 size = textureSize(DepthSampler, 0);
    ivec2 least = min(texel * spacing, size - 1);
    ivec2 most = min(least + spacing - 1, size - 1);
    bool gathers = false;
#ifdef LUMINEL_GATHERS
    gathers = spacing > 1;
#endif
    int stride = gathers ? 2 : 1;
    vec2 range = vec2(1.0, 0.0);
    for (int y = least.y; y <= most.y; y += stride) {
        for (int x = least.x; x <= most.x; x += stride) {
            // The last four of an odd spacing's take in some twice.
            ivec2 pixel = gathers ? max(min(ivec2(x, y), most - 1), least) : ivec2(x, y);
            vec2 four = luminelHazeFour(vec2(pixel + 1) / vec2(size), pixel, gathers);
            range = vec2(min(range.x, four.x), max(range.y, four.y));
        }
    }
    vec2 ends = vec2(luminelHazeDepth(range.x, line), luminelHazeDepth(range.y, line));
    return vec2(min(ends.x, ends.y), max(ends.x, ends.y));
}
