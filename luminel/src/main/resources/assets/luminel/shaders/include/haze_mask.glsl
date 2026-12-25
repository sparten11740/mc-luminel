// What a light's mask (api.SpotMask) lets through to the steps of a view ray through its beam in the air (render.Haze),
// the same on every version. Imported after spot_mask.glsl.

// The places a step reads the image at. The cone, the falloff and the shadows change slowly along a view ray, the image
// does not: the ray crosses it on a straight line, so one step may sweep over all of it.
const int LUMINEL_HAZE_MASK_READS = 6;
// How wide each reads, a share of its own part of the step: a mip blurs across the ray as far as along it, and a whole
// part would soften the edges the ray runs beside.
const float LUMINEL_HAZE_MASK_WIDTH = 0.25;
// The least a place counts as lying ahead of the light, in blocks, for its place in the image to stay a number.
const float LUMINEL_HAZE_MASK_LEAST = 1e-3;

// Whether a light of this frame shines through a mask.
bool luminelHazeMasked(int light) {
    return (luminelMaskedWord(light / LUMINEL_WORD_BITS) >> light % LUMINEL_WORD_BITS & 1) != 0;
}

// The cosine of the angle off the aim past which a mask lets nothing through: its image's corners', and half a texel
// more, as its edge fades over one; -1 where light passes beside it.
float luminelHazeMaskCosine(LuminelSpotMask mask, vec2 size) {
    if (mask.outside.r > 0.0) {
        return -1.0;
    }
    float corner = length(size + 1.0) / max(size.x, size.y);
    return inversesqrt(1.0 + corner * corner / dot(mask.up, mask.up));
}

// The texel of the image, from its top left, the light passes on its way to a place so far from it.
vec2 luminelHazeMaskPlace(LuminelSpotMask mask, vec2 size, vec3 away) {
    float along = max(dot(away, mask.aim), LUMINEL_HAZE_MASK_LEAST);
    return luminelMaskSlope(mask, away, along) * luminelMaskScale(size) + size * 0.5;
}

// What the mask lets through on average between two places of its image, read between them at the level of a read's
// width; what passes beside the image where both lie past the same side of it.
vec3 luminelHazeMaskShare(LuminelSpotMask mask, vec2 size, vec2 from, vec2 to) {
    vec2 step = (to - from) / float(LUMINEL_HAZE_MASK_READS);
    vec2 wide = step * LUMINEL_HAZE_MASK_WIDTH;
    vec2 edge = 0.5 * max(abs(wide), vec2(1.0));
    if (any(lessThan(max(from, to), -edge)) || any(greaterThan(min(from, to), size + edge))) {
        return mask.outside;
    }
    float level = clamp(log2(max(length(wide), 1.0)), 0.0, luminelMaskCoarsest(size));
    LuminelMaskLevel image = luminelMaskLevel(mask, size, level);
    vec3 share = vec3(0.0);
    for (int read = 0; read < LUMINEL_HAZE_MASK_READS; read++) {
        vec2 at = from + step * (float(read) + 0.5);
        share += mix(mask.outside, luminelMaskColor(image, at), luminelMaskCovers(at, size, wide, vec2(0.0)));
    }
    return share / float(LUMINEL_HAZE_MASK_READS);
}
