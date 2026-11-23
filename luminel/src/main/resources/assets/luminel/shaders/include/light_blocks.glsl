// The uniform blocks every shader of Luminel's lights reads on every version, as render.LightBlocks and
// render.VisibilityVolumes write them, and what reads a light out of them. Imported after
// light_inputs.glsl and occlusion.glsl, with MAX_LIGHTS defined, and LUMINEL_SHIP_SHADOWS with MAX_SHIP_SHADOWS where a
// version reads Sable's ships' shadows.

// Rows of four ints in the frame's block, in a light's shadow entry and in a ship entry.
#define FRAME_ROWS 12
#define SHADOW_ROWS 3
#define SHIP_SHADOW_ROWS 6

// The bits of what the scene holds, in the frame's block: the game's fog over it, and opaque particles drawn before
// this frame's pass carrying LUMINEL_PARTICLE_MARK.
#define LUMINEL_SCENE_FOGGED 1
#define LUMINEL_SCENE_MARKED 2
// The play tests' bits keeping every normal as rebuilt from the depth, and having the pass read the depth as a 24-bit
// buffer holds it at 3840 by 2054 pixels; the bit having the sky's light yield to the lights (depth_lights.glsl's
// skyYielded), for the stand-in variant alone, and the play tests' bit keeping it whole there, its sky part zeroed.
#define LUMINEL_NORMALS_REBUILT 4
#define LUMINEL_DEPTH_COARSE 8
#define LUMINEL_MOON_YIELD 16
#define LUMINEL_SKY_KEPT 32

// The alpha Luminel's particle shader gives an opaque particle drawn before the lights' pass, as from 26.1 or under
// Iris without a pack, which that pass then leaves alone: 254 of 255, where the game's opaque geometry writes 255.
const float LUMINEL_PARTICLE_MARK = 254.0 / 255.0;

layout(std140) uniform LuminelFrame {
    // Rows, floats unless marked: 0 the screen's size in pixels, the light count (int), 1 for zero-to-one depth (int);
    // 1 the depth where nothing was drawn (1, or 0 reversed), 1 when a light has shadows, what the scene holds
    // (LUMINEL_SCENE_ and play-test bits), the mask's place in the volumes' texture, x | y << 16 (ints); 2-5 the
    // columns of the matrix from view space to world relative to the camera; 6 the camera within its block, the
    // dimension's down-facing shade; 7 the camera's block modulo the game light grid's edge, the up-facing shade; 8 the
    // tiles' rectangle of view slopes; 9 the rectangle holding every listed light;
    // 10 the tiles' columns and rows, the lights reaching round the camera and the texel the entries start at (ints);
    // 11 the mask's window's least block from the camera's block and the lights whose bits hold good (ints).
    ivec4 Frame[FRAME_ROWS];
};

layout(std140) uniform LuminelLights {
    // Four vec4s a light, packed as luminel:lighting.glsl says.
    vec4 Lights[MAX_LIGHTS * 4];
};

layout(std140) uniform LuminelShadows {
    // Three rows a light: a LuminelShadow's two vec4s and its ivec4 (render.VisibilityVolumes).
    ivec4 Shadows[MAX_LIGHTS * SHADOW_ROWS];
};

#ifdef LUMINEL_SHIP_SHADOWS
layout(std140) uniform LuminelShipShadows {
    // Six rows a ship entry, numbered from 1 in the last int of the light's shadow entry: a LuminelShipShadow's five
    // vec4s and its ivec4.
    ivec4 ShipShadows[MAX_SHIP_SHADOWS * SHIP_SHADOW_ROWS];
};
#endif

LuminelShadow shadowOf(int light) {
    int row = light * SHADOW_ROWS;
    return LuminelShadow(intBitsToFloat(Shadows[row]), intBitsToFloat(Shadows[row + 1]), Shadows[row + 2]);
}

#ifdef LUMINEL_SHIP_SHADOWS
// A ship entry, by its number counted from 1.
LuminelShipShadow shipShadowOf(int entry) {
    int row = (entry - 1) * SHIP_SHADOW_ROWS;
    return LuminelShipShadow(intBitsToFloat(ShipShadows[row]), intBitsToFloat(ShipShadows[row + 1]),
        intBitsToFloat(ShipShadows[row + 2]), intBitsToFloat(ShipShadows[row + 3]),
        intBitsToFloat(ShipShadows[row + 4]), ShipShadows[row + 5]);
}

// How much of a light a ship's blocks let reach a pixel, by its ship entry's number: all of it without one (0).
float shipVisibility(LuminelVolumePlace at, vec3 lit, int entry) {
    return entry > 0 ? luminelShipVisibility(at, lit, shipShadowOf(entry)) : 1.0;
}
#endif

// Whether a pixel of the scene is a particle Luminel's particle shader has lit already: marked, in a frame that drew
// any.
bool luminelMarkedParticle(vec4 seen) {
    return (Frame[1].z & LUMINEL_SCENE_MARKED) != 0 && abs(seen.a - LUMINEL_PARTICLE_MARK) < 0.5 / 255.0;
}

// A light's colour vec4 at a view-space position: at the nearest point of a segment whose colour runs, else as written
// (luminelColourAlong).
vec4 colourAt(int light, vec3 position) {
    return luminelColourAlong(position, Lights[light * 4], Lights[light * 4 + 1], Lights[light * 4 + 2]);
}

// The light a tile's entry names, by its place in the lights' block.
int listedLight(int entry) {
    return luminelListedLight(texelFetch(TileSampler, luminelTileTexel(entry), 0));
}

// How much of each channel of a light the blocks let reach a place, lit what the light gives it there: all without
// shadows, or where the mask (mayBeShadowed, luminelMayBeShadowed) says the light is seen whole; a light past the
// mask's may be shadowed. Glass on the way lets through its own colour.
vec3 seenPastBlocks(int light, LuminelVolumePlace at, int mayBeShadowed, vec3 lit) {
    if (Frame[1].y == 0 || light < LUMINEL_MASK_LIGHTS && ((mayBeShadowed >> light) & 1) == 0) {
        return vec3(1.0);
    }
    vec3 seen = luminelVolumeVisibility(at, lit, shadowOf(light));
#ifdef LUMINEL_SHIP_SHADOWS
    seen *= shipVisibility(at, lit, Shadows[light * SHADOW_ROWS + 2].w);
#endif
    return seen;
}

// A standing-in light's hue at a place, full in its brightest channel: its own, turned by any glass on the way, so
// the game light its blocks give past that glass, which passes it untinted, is recoloured as the light shows there;
// seen what of white the light's volume lets reach the place (seenPastBlocks).
vec3 hueAt(int light, vec3 hue, vec3 seen) {
    if ((Shadows[light * SHADOW_ROWS + 2].x & LUMINEL_VOLUME_COLOURED) == 0) {
        return hue;
    }
    vec3 turned = hue * seen;
    float brightest = max(max(turned.r, turned.g), turned.b);
    return brightest > LUMINEL_FAINTEST ? turned / brightest : hue;
}

// One light's colour reaching a view-space position with no surface to face it, a particle's or the eye, dimmed by
// its shadows.
vec3 shadeAroundPastBlocks(int light, vec3 view, LuminelVolumePlace at, int mayBeShadowed, vec4 colour) {
    vec3 lit = luminelShadeAround(view, Lights[light * 4], Lights[light * 4 + 1], colour, Lights[light * 4 + 3]);
    if (max(max(lit.r, lit.g), lit.b) > 0.0) {
        lit *= seenPastBlocks(light, at, mayBeShadowed, lit);
    }
    return lit;
}
