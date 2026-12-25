// Puts the lights' beams in the air into the picture (render.Haze), the same on every version: their sum read between
// its texels by a pixel's own depth, eased, and laid out in a fine pattern so that a faint beam fades without rings.
// Imported after haze_through.glsl.

// The beams of every light added up as far as each texel's farthest depth, in alpha its channels' sum as far as its
// nearest; and those depths (luminelHazeDepths).
uniform sampler2D HazeSampler;
uniform sampler2D HazeDepthSampler;
#ifdef HAZE_ALPHA
// The picture so far, in alpha how opaque what is clear at each pixel is (HazeGpu.emptyAlpha).
uniform sampler2D PictureSampler;
#endif

// The most of white the beams come to together, by their brightest channel.
const float LUMINEL_HAZE_MOST = 0.5;
// How far off a pixel's depth a texel's may lie, as a share of it, for the texel to count no more: a neighbor on the
// same slope still does, one that shows only what lies behind a post does not.
const float LUMINEL_HAZE_APART = 0.05;
// How far off a pixel's depth both of its four texels' mean depths may lie, as a share of it, for them to lie on its
// own surface, as nearly every pixel's do: their sums then need no telling apart.
const float LUMINEL_HAZE_FLAT = 0.01;

#ifdef HAZE_ALPHA
// How far beyond a pixel's depth its neighbors' must lie, as a share of it, to lie behind and not on the same thing.
const float LUMINEL_HAZE_BEHIND = 0.1;
// The nearest neighbors looked at lie the screen's height over this aside: 4 pixels at 1080, the farthest 32.
const int LUMINEL_HAZE_ASIDE = 270;

// The pixel so far to the side, on the screen.
ivec2 luminelHazeAside(ivec2 pixel, int off) {
    return ivec2(clamp(pixel.x + off, 0, textureSize(DepthSampler, 0).x - 1), pixel.y);
}

// How much a pixel shows of what lies behind the nearest clear thing at `depth`. The alpha counts in what is clear
// behind the beams too, clouds and water, which is all that the pixels either side of a rain drop show: it is taken out
// by theirs, the nearest two both lying behind. As both depths are held to where the beams reach, two things before
// them stay counted together.
float luminelHazeClear(ivec2 pixel, float depth, vec2 line) {
    float clear = 1.0 - texelFetch(PictureSampler, pixel, 0).a;
    // Opaque, or a rounding step short of it, which dividing by its neighbors' would undo.
    if (clear < 1.5 / 255.0) {
        return 0.0;
    }
    int least = max(textureSize(DepthSampler, 0).y / LUMINEL_HAZE_ASIDE, 1);
    for (int off = least; off <= 8 * least; off *= 2) {
        ivec2 left = luminelHazeAside(pixel, -off);
        ivec2 right = luminelHazeAside(pixel, off);
        float nearer = min(luminelHazeDepth(texelFetch(DepthSampler, left, 0).r, line),
            luminelHazeDepth(texelFetch(DepthSampler, right, 0).r, line));
        if (nearer > depth * (1.0 + LUMINEL_HAZE_BEHIND)) {
            float past = 1.0 - (texelFetch(PictureSampler, left, 0).a + texelFetch(PictureSampler, right, 0).a) / 2.0;
            return min(clear / max(past, 1.0 / 255.0), 1.0);
        }
    }
    return clear;
}
#else
// How much a pixel shows of what lies behind its water or glass: as much as they take of a light, since the pass cannot
// tell how clear they are.
float luminelHazeClear(ivec2 pixel, float depth, vec2 line) {
    return LUMINEL_TRANSLUCENT_STRENGTH;
}
#endif

// What a pixel shows of a texel's sum by how far it lies, 0 to 1, from the texel's nearest depth to its farthest, and
// what lies behind its water or glass does, both the same without any: all before the first, and what follows as far
// as those are clear.
vec3 luminelHazeSeen(vec4 sum, vec2 parts, float clear) {
    float total = sum.r + sum.g + sum.b;
    float before = total > 0.0 ? min(sum.a / total, 1.0) : 1.0;
    vec2 shares = mix(vec2(before), vec2(1.0), parts);
    return sum.rgb * (shares.x + clear * (shares.y - shares.x));
}

// A sum of beams eased toward LUMINEL_HAZE_MOST by its brightest channel, its hue kept.
vec3 luminelHazeEased(vec3 sum) {
    float most = max(max(sum.r, sum.g), sum.b);
    return most > 0.0 ? sum * (LUMINEL_HAZE_MOST * (1.0 - exp(-most / LUMINEL_HAZE_MOST)) / most) : vec3(0.0);
}

// What a texel says a pixel shows of the beams, eased, and how much it counts, by how far before the eye the pixel lies
// and what lies behind its water or glass does: between the texel's two depths the sum runs from the part before the
// nearest to all of it, so both ends read as if worked out for the pixel.
vec4 luminelHazeFrom(ivec2 texel, vec2 depths, float clear) {
    vec4 sum = texelFetch(HazeSampler, texel, 0);
    vec2 range = texelFetch(HazeDepthSampler, texel, 0).rg;
    vec2 parts = clamp((depths - range.x) / max(range.y - range.x, 1e-4), 0.0, 1.0);
    vec2 apart = max(max(range.x - depths, depths - range.y), 0.0) / (LUMINEL_HAZE_APART * depths);
    return vec4(luminelHazeEased(luminelHazeSeen(sum, parts, clear)), max(1.0 - max(apart.x, apart.y), 0.0));
}

// What a pixel shows of the beams by each texel: between the four texels round it, one of which is its own and always
// counts, each eased first, so a lamp's bright heart does not spread over its neighbors.
vec3 luminelHazeApart(vec2 at, vec2 depths, float clear) {
    vec2 between = at / luminelHazeSpacing() - 0.5;
    ivec2 low = ivec2(floor(between));
    vec2 past = between - vec2(low);
    ivec2 last = textureSize(HazeSampler, 0) - 1;
    vec4 shown = vec4(0.0);
    for (int corner = 0; corner < 4; corner++) {
        vec2 weight = mix(1.0 - past, past, vec2(corner & 1, corner >> 1));
        vec4 from = luminelHazeFrom(clamp(low + ivec2(corner & 1, corner >> 1), ivec2(0), last), depths, clear);
        shown += vec4(from.rgb, 1.0) * (from.a * weight.x * weight.y);
    }
    return shown.a > 0.0 ? shown.rgb / shown.a : vec3(0.0);
}

// What a pixel shows of the beams, by gl_FragCoord: on one surface, or through one before another, the four texels
// round it as the sampler filters them, else each told apart by its depths.
vec3 luminelHazeShown(vec2 at, vec2 line) {
    vec2 place = at / (luminelHazeSpacing() * vec2(textureSize(HazeSampler, 0)));
    vec4 sum = textureLod(HazeSampler, place, 0.0);
    if (sum.rgb == vec3(0.0)) {
        return vec3(0.0);
    }
    float shows = texelFetch(DepthSampler, ivec2(at), 0).r;
    vec2 depths = vec2(luminelHazeDepth(shows, line));
    if (luminelHazeThroughs()) {
        depths.y = luminelHazeDepth(luminelHazeBehind(ivec2(at), shows, line), line);
    }
    float clear = depths.x < depths.y ? luminelHazeClear(ivec2(at), depths.x, line) : 1.0;
    vec2 range = textureLod(HazeDepthSampler, place, 0.0).rg;
    if (all(lessThan(abs(depths - range), LUMINEL_HAZE_FLAT * depths))) {
        return luminelHazeEased(luminelHazeSeen(sum, vec2(float(depths.x >= depths.y), 1.0), clear));
    }
    return luminelHazeApart(at, depths, clear);
}

// A pixel's place in Bayer's 8 by 8 matrix, from -0.5 to 0.5 and 0 in the mean: every pixel of a square of 64 another.
float luminelHazePattern(ivec2 pixel) {
    int row = pixel.y & 7;
    int apart = (pixel.x & 7) ^ row;
    int place = 0;
    for (int bit = 0; bit < 3; bit++) {
        place = place << 2 | (apart >> bit & 1) << 1 | row >> bit & 1;
    }
    return (float(place) + 0.5) / 64.0 - 0.5;
}

// The beams at a pixel as the 8-bit picture takes them: a step up or down by the pattern, the same for every channel.
vec3 luminelHazeWritten(vec2 at, vec2 line) {
    vec3 shown = luminelHazeShown(at, line);
    if (shown == vec3(0.0)) {
        discard;
    }
    return max(shown + luminelHazePattern(ivec2(at)) / 255.0, 0.0);
}
