// A spot light's mask (api.SpotMask), the same on every version: where a place falls in the image a light shines
// through, how much of the place the image covers, and the image's color there at a mip level. Imported once the
// frame's and the lights' blocks and MaskSampler are declared. What reads it picks the level by its own footprint.

// The masks' texture's slots a row and a slot's side in texels (render.MaskImages).
const int LUMINEL_MASK_SLOTS = 4;
const float LUMINEL_MASK_SLOT = 256.0;
// Its coarsest mip, where a slot is one texel.
const float LUMINEL_MASK_COARSEST = 8.0;

// A light's mask: the light's aim, the image's up and right in view space, square to it and over the tangent of the
// half-angle its longer side covers, the share let through past its edge, and its slot and size as its row packs them.
struct LuminelSpotMask {
    vec3 aim;
    vec3 up;
    vec3 right;
    vec3 outside;
    int image;
};

// The share of a light's beam that passes beside its mask's image.
float luminelMaskOutside(int light) {
    return float((Frame[LUMINEL_MASKS_ROW + light].w >> 6) & 255) / 255.0;
}

LuminelSpotMask luminelSpotMask(int light) {
    ivec4 row = Frame[LUMINEL_MASKS_ROW + light];
    vec3 aim = Lights[light * 4 + 3].xyz;
    vec3 up = intBitsToFloat(row.xyz);
    vec3 right = cross(aim, up);
    return LuminelSpotMask(aim, up, right, vec3(luminelMaskOutside(light)), row.w);
}

// The image's width and height in texels.
vec2 luminelMaskSize(LuminelSpotMask mask) {
    return vec2((ivec2(mask.image) >> ivec2(14, 22)) & 255) + 1.0;
}

// The texels a slope of 1 off the aim makes on the image, right and down it.
vec2 luminelMaskScale(vec2 size) {
    return vec2(0.5, -0.5) * max(size.x, size.y);
}

// How far off the aim a place lies to the image's right and up, over how far `along` the aim it lies, which must be
// ahead of the light; times luminelMaskScale, past the image's middle, it is the texel it falls on from the top left.
vec2 luminelMaskSlope(LuminelSpotMask mask, vec3 away, float along) {
    return vec2(dot(away, mask.right), dot(away, mask.up)) / along;
}

// How much of a footprint round a texel the image covers, 0 to 1, by the texels its two sides span.
float luminelMaskCovers(vec2 at, vec2 size, vec2 first, vec2 second) {
    vec2 inside = clamp(min(at, size - at) / max(vec2(abs(first) + abs(second)), vec2(1.0)) + 0.5, 0.0, 1.0);
    return inside.x * inside.y;
}

// The coarsest level an image that size holds anything apart at.
float luminelMaskCoarsest(vec2 size) {
    return min(log2(max(size.x, size.y)), LUMINEL_MASK_COARSEST);
}

// An image at a level: its slot's corner, and the texels it may be read between, half a texel of the level from its
// edges, so nothing beside it is mixed in.
struct LuminelMaskLevel {
    vec2 corner;
    vec2 lowest;
    vec2 highest;
    float level;
};

LuminelMaskLevel luminelMaskLevel(LuminelSpotMask mask, vec2 size, float level) {
    int slot = mask.image & 63;
    vec2 corner = vec2(ivec2(slot % LUMINEL_MASK_SLOTS, slot / LUMINEL_MASK_SLOTS)) * LUMINEL_MASK_SLOT;
    float margin = 0.5 * exp2(ceil(level));
    vec2 lowest = vec2(margin);
    return LuminelMaskLevel(corner, lowest, max(size - margin, lowest), level);
}

// The image's color at a texel, read between the level's texels and levels.
vec3 luminelMaskColor(LuminelMaskLevel image, vec2 at) {
    vec2 place = clamp(at, image.lowest, image.highest);
    return textureLod(MaskSampler, (image.corner + place) / (LUMINEL_MASK_SLOT * float(LUMINEL_MASK_SLOTS)),
        image.level).rgb;
}
