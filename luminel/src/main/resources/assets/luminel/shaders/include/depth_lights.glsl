// The depth renderer's light shader, the same on every version. Each tree's fragment shader imports lighting.glsl,
// light_inputs.glsl, depth_lights_inputs.glsl, occlusion.glsl, game_light_grid.glsl, stand_in.glsl and
// game_light.glsl, defines luminelLightmapColor and luminelFog, declares inverseProjection and fragColor, then imports
// light_blocks.glsl and this. MAX_LIGHTS is the room in the lights' block; LUMINEL_SHIP_SHADOWS with MAX_SHIP_SHADOWS
// reads Sable's ships' shadows; STAND_IN, for a frame with a light standing in for its block's game light, writes the
// finished color unblended (see main), the sky's light yielding to the lights (skyYielded) where its game light grid
// holds any; SKY_YIELD, the sky path, draws a frame with sky light in that grid and no light standing in as the
// stand-in variant draws a pixel no light stands in at, unblended too, reading the first grid alone; TRANSLUCENT is the
// second pass, over the translucent geometry drawn since the first, read with DepthBeforeSampler, and never comes with
// STAND_IN or SKY_YIELD; ITEMS lights a target of the items' own, where it holds them whole, as the first pass does.
// The stand-in variant works a pixel's surface out before the lights, for the first in reach, and keeps none of what it
// is worked out from through them, for a frame whose lights show on every surface alike
// (render.LightBlocks.surfacesAlike); SURFACE_PER_LIGHT, beside STAND_IN, works it out again for a light hanging in
// light that changes it (surfaceKey), as the other variants do, so it draws such a frame to the bit as without.
// A frame whose lights show alike only near the camera is split by distance: the once variant draws the pixels nearer
// than LUMINEL_SURFACE_ONCE_WITHIN, its quad's depth marking them in a depth of their own, then the per-light variant
// the rest, short of the marks (render.DepthGpu.Pass).
// HALF_LIGHT shades every 2nd pixel of every 2nd row, or every 3rd or 4th of each as the frame's spacing says
// (luminelSpacing), into a target as much smaller, keeping the light each adds over its surface's color;
// HALF_COMPOSITE then gives a kept pixel its own light and every other pixel its picture with the light of the kept
// pixels round it that lie on its own surface, the nearer the more, marking in the depth it writes a pixel where none
// does, which HALF_FILL shades whole, apart, so the composite holds none of shade()'s registers. Both take a pixel's
// normal as the full pass does (shadingNormal) and share light by a world axis only where the normal is taken wholly
// for it, so a pixel by a seam, whose normal may lie off both faces there, takes no kept pixel's light. Only a pixel
// on the plane of one face that all of the kept ones round it lie on takes theirs untried (sharedFace). OWN_SKIP,
// beside HALF_COMPOSITE in the first pass, lets go too a pixel the fill would write as shown (shownAsIs), for a frame
// whose table of own blocks holds any; any other frame's is drawn without that code, which slows it even where it lets
// nothing go. With TRANSLUCENT HALF_LIGHT and HALF_COMPOSITE draw the second pass so, screened as it is: its light owes
// nothing to the picture, which the blend shares it out by, so none is divided out; the composite counts a kept pixel
// no light reached only where it too lies on translucent geometry, lets go a pixel none of the kept ones round it was
// lit at as soon as one counts, and shades whole the pixels it cannot give itself.
//
// A pixel's view-space position comes back from its depth; it tries the lights its tile and its depth's bin both hold
// (luminelLightsAt), in the order of the lights' block, is let go if none reaches it, and otherwise rebuilds its normal
// once, taking the world axis for it where it lies within the depth's noise of one. Each light takes on the surface's
// color, grows by the headroom the surface had filled and is screened into the lights before it, as the blend (ONE,
// ONE_MINUS_SRC_COLOR) screens them into the scene; a light with shadows is first dimmed by its visibility volume.
//
// Veil rewrites 1.21.1's core shaders, so they and what they import keep to what its writer takes, as luminel-checks'
// ShaderChecks holds them (the veil- rules of `RepoChecks --rules`): every uniform block is rows of ints or floats,
// floats read from the ints' bits.

// The programs that shade or read the kept pixels, whose spacing the frame holds (luminelSpacing).
#ifdef HALF_LIGHT
#define LUMINEL_HALF
#endif
#ifdef HALF_COMPOSITE
#define LUMINEL_HALF
#endif
#ifdef HALF_FILL
#define LUMINEL_HALF
#endif

#ifdef TRANSLUCENT
// How much of a light a translucent surface takes, as the pass cannot tell how much of the picture there is the
// surface and how much the lit floor behind it.
const float LUMINEL_TRANSLUCENT_STRENGTH = 0.4;
// The least a translucent surface lies before what was drawn behind it, in blocks: nearer is a block's outline or a
// decal on it, drawn a hair before the surface, and keeps the surface's light.
const float LUMINEL_TRANSLUCENT_LEAST_GAP = 1.0 / 32.0;
#endif

vec2 screenSize() {
    return intBitsToFloat(Frame[0].xy);
}

// How far the game's fog hides a pixel for no light to be worked out there.
const float LUMINEL_FOGGED = 0.99;

// What a pixel showed before the game's fog, given the fog's color and how far it hides the pixel (luminelFog).
vec3 unfogged(vec3 shown, vec4 fog) {
    return clamp((shown - fog.rgb * fog.a) / (1.0 - fog.a), 0.0, 1.0);
}

// Whether a pixel on a light's own block skips the lights standing in, as players have it; the play tests'
// LUMINEL_OWN_SHADED shades it with them as before.
bool ownSkipped() {
    return (Frame[1].z & LUMINEL_OWN_SHADED) == 0;
}

// A word of a pixel's lights from the light `from` on (luminelWordFrom), less the lights standing in where `skip`.
int wordSkipping(LuminelLightWords lights, int word, int from, bool skip) {
    int bits = luminelWordFrom(lights, word, from);
    if (skip) {
        bits &= ~Frame[LUMINEL_STANDING_IN_ROW + word / 4][word - word / 4 * 4];
    }
    return bits;
}

// Whether a pixel lies on the face of a block a light standing in lies in (render.OwnBlocks): the block a face's step
// finds, or where a thin model's shorter step finds another, that one if such a light lies in it behind the face.
bool onLightsOwnBlock(vec3 position, vec3 normal, mat4 viewToWorld) {
    vec3 cameraFraction = intBitsToFloat(Frame[6].xyz);
    ivec3 block = luminelFaceBlock(position, normal, viewToWorld, cameraFraction, LUMINEL_FACE_BLOCK_STEP);
    if (luminelOwnBlock(block, LUMINEL_OWN_LIES_IN)) {
        return true;
    }
    ivec3 thin = luminelFaceBlock(position, normal, viewToWorld, cameraFraction, LUMINEL_SURFACE_BLOCK_STEP);
    return thin != block
        && luminelOwnBlock(thin, LUMINEL_OWN_BEHIND + luminelSideBehind(mat3(viewToWorld) * normal));
}

// A pixel as its lights are added to it one by one.
struct Lit {
    vec3 position;
    vec3 normal;
    // What the pixel showed before any light, the game's fog taken out, with what lights standing in aboard a ship add
    // as their blocks' game light would (added, addAboard).
    vec3 scene;
#ifdef LUMINEL_STAND_IN
    vec3 added;
#endif
    LuminelVolumePlace volumePlace;
    // The first lights of the lights' block that may be shadowed there, a bit each (luminelMayBeShadowed).
    int mayBeShadowed;
    // The game's light on the surface from the grid for no light and its light without the lightmap's flicker, the
    // grid's weight there and the face's shade, read once a pixel.
    vec4 fromGrid;
    vec3 steadyFromGrid;
    float near;
    float faceShade;
    // The own color of the pixel's block, read as its first light is added (blockOf).
    LuminelBlock block;
    // surfaceKey of the last light (below 0 before any) and luminelSurface for it, worked out again only as that
    // changes: lights crowding a pixel mostly hang in the same light.
    float hangsIn;
    vec3 surface;
    // luminelNearSource of that surface and its block.
    vec3 nearSource;
    // Whether a light worked the surface out again (onSurface); on a light's own block, whether one will (addStandIns).
    bool surfaceRedone;
    // What the lights are screened into: the scene, less stand-in blocks' game light as far as their lights cover it.
    vec3 base;
    // The lights so far, summed, and the sum of their fourth powers (luminelTogether).
    vec3 light;
    vec3 fourths;
    // How far the color of the surface the last light was shaded on follows the picture (luminelPictureShare).
    float pictureShare;
#ifdef HALF_LIGHT
    // How far the color of the surface last worked out follows the picture.
    float surfaceShare;
#endif
};

// What a pixel showed before any light, the game's fog taken out: its scene, less what lights standing in aboard a
// ship added to it (addAboard), which the picture never held.
vec3 shownScene(Lit lit) {
#ifdef LUMINEL_STAND_IN
    return lit.scene - lit.added;
#else
    return lit.scene;
#endif
}

// Whether the play tests have the pass read every block's texel of the game light's grids (LUMINEL_EVERY_TEXEL).
bool everyTexel() {
    return (Frame[1].z & LUMINEL_EVERY_TEXEL) != 0;
}

// Reads the game's light on a pixel's surface from the grid, once a pixel; each light takes its own from it
// (luminelGameLightUnder).
void readGameLight(inout Lit lit, mat4 viewToWorld) {
    vec3 worldNormal = mat3(viewToWorld) * lit.normal;
    vec3 gridPlace = luminelGridPlace(lit.position + lit.normal * LUMINEL_VOLUME_LIFT, viewToWorld,
        intBitsToFloat(Frame[6].xyz));
    vec2 faceShades = vec2(intBitsToFloat(Frame[6].w), intBitsToFloat(Frame[7].w));
    lit.fromGrid = luminelGameLightAt(lit.position, worldNormal, gridPlace, intBitsToFloat(Frame[7].xyz), vec3(0.0),
        vec3(0.0), false, faceShades, everyTexel(), lit.steadyFromGrid);
    lit.near = luminelGameLightNear(lit.position);
    lit.faceShade = luminelFaceShade(worldNormal, faceShades.x, faceShades.y);
}

// The steps of a 24-bit depth buffer, and the screen height at which the play tests' coarse depth reads it so.
const float LUMINEL_DEPTH_STEPS = 16777215.0;
const float LUMINEL_COARSE_DEPTH_HEIGHT = 2054.0;

// A depth as the pass reads it: as the buffer holds it, or with LUMINEL_DEPTH_COARSE in steps as coarse, against this
// screen's pixels, as a 24-bit buffer's at 3840 by 2054. A reversed depth, from 26.2, is first put on the steps of
// the standard 24-bit buffer it stands for, as 1.21.x's is, whose two roundings are what tilt its normals.
float readDepth(float depth) {
    if ((Frame[1].z & LUMINEL_DEPTH_COARSE) == 0) {
        return depth;
    }
    float steps = LUMINEL_DEPTH_STEPS * screenSize().y / LUMINEL_COARSE_DEPTH_HEIGHT;
    if (intBitsToFloat(Frame[1].x) == 0.0) {
        float standard = round((1.0 - depth) * LUMINEL_DEPTH_STEPS) / LUMINEL_DEPTH_STEPS;
        return 1.0 - round(standard * steps) / steps;
    }
    return round(depth * steps) / steps;
}

// The rotation and offset from the camera's view to the world, as the frame's block holds it.
mat4 luminelViewToWorld() {
    return mat4(intBitsToFloat(Frame[2]), intBitsToFloat(Frame[3]), intBitsToFloat(Frame[4]),
        intBitsToFloat(Frame[5]));
}

// A pixel's view-space position from its depth as the pass reads it (readDepth).
vec3 readPosition(ivec2 pixel, float depth) {
    return luminelViewPosition((vec2(pixel) + 0.5) / screenSize(), depth, inverseProjection, Frame[0].w != 0);
}

vec3 viewPosition(ivec2 pixel, float depth) {
    return readPosition(pixel, readDepth(depth));
}

#ifdef TRANSLUCENT
// Whether a pixel at that depth shows what was drawn nearer since the depth was copied, the second pass's to light: a
// translucent surface that wrote its depth, clear of what lies behind it. Most pixels leave at the first test.
bool drawnSince(ivec2 pixel, float depth) {
    float before = texelFetch(DepthBeforeSampler, pixel, 0).r;
    if (depth == before) {
        return false;
    }
    return distance(viewPosition(pixel, depth), viewPosition(pixel, before)) >= LUMINEL_TRANSLUCENT_LEAST_GAP;
}
#endif

// A pixel, or for one off the screen its nearest edge's.
ivec2 onScreen(ivec2 pixel) {
    return clamp(pixel, ivec2(0), ivec2(screenSize()) - 1);
}

// A pixel's depth as the pass reads it (readDepth); a pixel off the screen takes its nearest edge's.
float depthAt(ivec2 pixel) {
    return readDepth(texelFetch(DepthSampler, onScreen(pixel), 0).r);
}

// How far a plane's depths, as the pass reads them, miss a straight line at most where it does not slope
// (LUMINEL_PLANE_ROUNDING): in steps of a 24-bit depth, or of the play tests' coarse depth where those are coarser.
float planeRounding() {
    float steps = LUMINEL_DEPTH_STEPS;
    if ((Frame[1].z & LUMINEL_DEPTH_COARSE) != 0) {
        steps = min(steps, LUMINEL_DEPTH_STEPS * screenSize().y / LUMINEL_COARSE_DEPTH_HEIGHT);
    }
    return LUMINEL_PLANE_ROUNDING / steps;
}

// How far a plane's depths may miss a straight line for each step their depth slopes a pixel, across and up summed,
// by how finely the GPU snaps a quad's corners (render.GpuFacts.planeSnap).
float planeSnap() {
    return intBitsToFloat(Frame[79].x);
}

// The normal of a pixel on a crease of block faces, both its steps taken from one face: stepsAcross and stepsUp hold
// each step's two sides, the same twice off a crease. Of the ways taken wholly for a world axis (luminelFaceShare,
// reach as luminelFaceNormal's), the one whose sides' depths run straightest on to the pixel's (misses); else the way
// nearest an axis.
vec3 creaseNormal(vec3 position, mat2x3 stepsAcross, mat2x3 stepsUp, vec2 missesAcross, vec2 missesUp, mat3 toWorld,
    float reach, float bound) {
    vec3 normal = vec3(0.0);
    float best = -1.0;
    for (int way = 0; way < 4; way++) {
        bool afterAcross = way % 2 == 1;
        bool afterUp = way >= 2;
        vec3 candidate = luminelNormal(position, afterAcross ? stepsAcross[1] : stepsAcross[0],
            afterUp ? stepsUp[1] : stepsUp[0]);
        vec3 world = abs(toWorld * candidate);
        float missAcross = afterAcross ? missesAcross.y : missesAcross.x;
        float missUp = afterUp ? missesUp.y : missesUp.x;
        float miss = missAcross + missUp;
        float rank = max(max(world.x, world.y), world.z);
        if (luminelFaceShare(world, reach) >= 1.0) {
            rank = 2.0 - miss / (miss + bound);
        }
        if (rank > best) {
            best = rank;
            normal = candidate;
        }
    }
    return normal;
}

// The normal of the surface at a pixel, its depth as the buffer holds it, from its neighbors' positions, each step on
// the side continuing its plane (luminelPlaneStep) within the bound a plane's depths keep there, which grows with its
// slope, the smaller step either side across and up; on a crease of what blockFace says may be block faces both from
// one face (creaseNormal, toWorld and reach as its). A neighbor off the screen is taken as the mirror of the one
// across from it, so the step to it is never nothing.
vec3 normalAt(ivec2 pixel, float depth, vec3 position, mat3 toWorld, bool blockFace, float reach) {
    ivec2 last = ivec2(screenSize()) - 1;
    ivec2 x = ivec2(1, 0);
    ivec2 y = ivec2(0, 1);
    vec4 across = vec4(depthAt(pixel - 2 * x), depthAt(pixel - x), depthAt(pixel + x), depthAt(pixel + 2 * x));
    vec4 up = vec4(depthAt(pixel - 2 * y), depthAt(pixel - y), depthAt(pixel + y), depthAt(pixel + 2 * y));
    vec3 left = readPosition(onScreen(pixel - x), across.y);
    vec3 right = readPosition(onScreen(pixel + x), across.z);
    vec3 below = readPosition(onScreen(pixel - y), up.y);
    vec3 above = readPosition(onScreen(pixel + y), up.z);
    if (pixel.x == 0) {
        left = 2.0 * position - right;
    }
    if (pixel.x == last.x) {
        right = 2.0 * position - left;
    }
    if (pixel.y == 0) {
        below = 2.0 * position - above;
    }
    if (pixel.y == last.y) {
        above = 2.0 * position - below;
    }
    float read = readDepth(depth);
    float slope = min(abs(read - across.y), abs(across.z - read)) + min(abs(read - up.y), abs(up.z - read));
    float bound = planeRounding() + slope * planeSnap();
    vec2 missesAcross = luminelPlaneMisses(read, across);
    vec2 missesUp = luminelPlaneMisses(read, up);
    vec3 stepAcross = luminelPlaneStep(position, left, right, missesAcross, bound);
    vec3 stepUp = luminelPlaneStep(position, below, above, missesUp, bound);
    bool creaseAcross = luminelOnCrease(read, across, missesAcross, bound);
    bool creaseUp = luminelOnCrease(read, up, missesUp, bound);
    if (!blockFace || !(creaseAcross || creaseUp)) {
        return luminelNormal(position, stepAcross, stepUp);
    }
    mat2x3 stepsAcross = creaseAcross ? mat2x3(position - left, right - position) : mat2x3(stepAcross, stepAcross);
    mat2x3 stepsUp = creaseUp ? mat2x3(position - below, above - position) : mat2x3(stepUp, stepUp);
    return creaseNormal(position, stepsAcross, stepsUp, creaseAcross ? missesAcross : vec2(0.0),
        creaseUp ? missesUp : vec2(0.0), toWorld, reach, bound);
}

// The normal a pixel is shaded by: rebuilt from its neighbors (normalAt), turned to the world axis nearest it where
// blockFace says it may lie on a block's face (luminelFaceNormal), unless the play tests keep every normal rebuilt;
// facesAxis says whether the rebuilt one lies near enough that axis to be taken wholly for it.
vec3 shadingNormal(ivec2 pixel, float depth, vec3 position, mat4 viewToWorld, bool blockFace, out bool facesAxis) {
    float reach = length(position) * screenSize().y / inverseProjection[1][1];
    vec3 normal = normalAt(pixel, depth, position, mat3(viewToWorld), blockFace, reach);
    facesAxis = luminelFaceShare(mat3(viewToWorld) * normal, reach) >= 1.0;
    if (blockFace && (Frame[1].z & LUMINEL_NORMALS_REBUILT) == 0) {
        normal = luminelFaceNormal(normal, reach, mat3(viewToWorld));
    }
    return normal;
}

#ifdef STAND_IN
// Whether a light standing in recolors at a view-space position from its stand-in box, within its reach and cone; the
// reach grown by the lift its place is measured at (reachStandIn).
bool reachesFromBox(int light, vec3 position) {
    if (!luminelHasStandInBox(light)) {
        return false;
    }
    float reach = Lights[light * 4].w + LUMINEL_VOLUME_LIFT;
    vec3 place = luminelGridPlace(position, luminelViewToWorld(), intBitsToFloat(Frame[6].xyz));
    return luminelNearerBox(light, place, reach * reach) < reach * reach
        && luminelConeShare(position, Lights[light * 4], Lights[light * 4 + 1], Lights[light * 4 + 3]) > 0.0;
}
#endif

// Whether a light of the lights' block can add anything, or standing in recolor anything, at a view-space position.
bool reaches(int light, vec3 position) {
#ifdef STAND_IN
    if (luminelStandsIn(Lights[light * 4 + 2])) {
        return luminelStandInReaches(position, Lights[light * 4], Lights[light * 4 + 1], Lights[light * 4 + 3])
            || reachesFromBox(light, position);
    }
#endif
    return luminelReachesInCone(position, Lights[light * 4], Lights[light * 4 + 1], Lights[light * 4 + 3]);
}

// The first of a pixel's lights (luminelLightsAt) that reaches it, by its place in the lights' block; MAX_LIGHTS for
// none.
int firstInReach(LuminelLightWords lights, vec3 position) {
    for (int word = 0; word < luminelWords(); word++) {
        for (int bits = luminelLightWord(lights, word); bits != 0; bits &= bits - 1) {
            int light = word * LUMINEL_WORD_BITS + luminelLowestBit(bits);
            if (reaches(light, position)) {
                return light;
            }
        }
    }
    return MAX_LIGHTS;
}

// The way from a pixel to the nearest point of a light's stretch.
vec3 toNearest(int light, Lit lit) {
    vec3 toStart = Lights[light * 4].xyz - lit.position;
    vec3 along = Lights[light * 4 + 1].xyz - Lights[light * 4].xyz;
    return toStart + along * luminelAlongStretch(toStart, along, dot(along, along));
}

// Whether a pixel lies at or past a light's reach from its stretch's nearest point, distanceSquared given the squared
// distance: its falloff, and so all it delivers, is nothing there, so its shading need not be worked out.
bool pastReach(int light, Lit lit, out float distanceSquared) {
    vec3 toLight = toNearest(light, lit);
    distanceSquared = dot(toLight, toLight);
    return distanceSquared >= Lights[light * 4].w * Lights[light * 4].w;
}

// How much of each channel of its color, color at the pixel (colorAt), a light delivers to a pixel before the
// surface's color: its shading and cone, dimmed by its shadows and turned by glass, read only where it gives
// something, and nothing past its reach; distanceSquared is given the squared distance to its stretch.
vec3 delivery(int light, Lit lit, vec3 color, out float distanceSquared) {
    if (pastReach(light, lit, distanceSquared)) {
        return vec3(0.0);
    }
#ifdef TRANSLUCENT
    // Light passes through a translucent surface, so it is lit from behind as from before.
    vec3 normal = dot(lit.normal, toNearest(light, lit)) < 0.0 ? -lit.normal : lit.normal;
#else
    vec3 normal = lit.normal;
#endif
    float share = luminelShadeInConeMeasured(lit.position, normal, Lights[light * 4], Lights[light * 4 + 1],
        vec4(1.0), Lights[light * 4 + 3], distanceSquared).r;
    if (share <= 0.0) {
        return vec3(0.0);
    }
    return share * seenPastBlocks(light, lit.volumePlace, lit.mayBeShadowed, color * share);
}

#ifdef LUMINEL_STAND_IN
// delivery for a light within reach of a pixel (pastReach gave distanceSquared, which this gives again), that also
// gives what of white the light's volume lets reach the pixel (seenPastBlocks), read only where the light gives
// something; -1 where it was not read. Read for white, not the light's color: the volume's read takes a light fainter
// than a byte for seen, and such a light may still recolor its blocks' share (reachStandIn).
vec3 deliverySeen(int light, Lit lit, inout float distanceSquared, out vec3 seen) {
    seen = vec3(-1.0);
    float share = luminelShadeInConeMeasured(lit.position, lit.normal, Lights[light * 4], Lights[light * 4 + 1],
        vec4(1.0), Lights[light * 4 + 3], distanceSquared).r;
    vec3 delivered = vec3(0.0);
    if (share > 0.0) {
        seen = seenPastBlocks(light, lit.volumePlace, lit.mayBeShadowed, vec3(1.0));
        delivered = share * seen;
    }
    return delivered;
}
#endif

// How many pixels apart the kept pixels lie, across and up, 2 to 4: pixel p of theirs is the screen's p * spacing. Only
// where the program shades or reads them: the frame holds the spacing also where every pixel is shaded.
int luminelSpacing() {
    return Frame[1].z >> LUMINEL_SPACING_SHIFT & LUMINEL_SPACING_MASK;
}

#ifdef MASKS
// How much sharper than its footprint asks an image is read, in mip levels: less wanders less, more keeps gaps open.
const float LUMINEL_MASK_SHARPER = 0.5;
// The least cosine between a surface and the eye an image's footprint is worked out by, and the most reads along it.
const float LUMINEL_MASK_GRAZING = 0.05;
const float LUMINEL_MASK_READS = 4.0;

// What a light's mask lets through to a pixel, channel by channel (spot_mask.glsl): its image as projected from the
// light along its aim, right side up and unmirrored as seen from the light, past its edge the share the light holds.
// The image is read over the pixels' footprint on the surface: at the level its narrower side asks, at up to four
// places along its longer.
vec3 maskShare(int light, Lit lit) {
    LuminelSpotMask mask = luminelSpotMask(light);
    vec3 away = lit.position - Lights[light * 4].xyz;
    float along = dot(away, mask.aim);
    if (along <= 1e-3) {
        return mask.outside;
    }
    vec2 size = luminelMaskSize(mask);
    vec2 scale = luminelMaskScale(size);
    vec2 slope = luminelMaskSlope(mask, away, along);
    vec2 at = slope * scale + size * 0.5;
    float spacing = 1.0;
#ifdef LUMINEL_HALF
    spacing = float(luminelSpacing());
#endif
    float pixel = 2.0 * inverseProjection[1][1] / screenSize().y * spacing * -lit.position.z;
    float squarely = dot(lit.position, lit.normal);
    float least = LUMINEL_MASK_GRAZING * length(lit.position);
    squarely = squarely < 0.0 ? min(squarely, -least) : max(squarely, least);
    vec3 across = pixel * (vec3(1.0, 0.0, 0.0) - lit.position * (lit.normal.x / squarely));
    vec3 upward = pixel * (vec3(0.0, 1.0, 0.0) - lit.position * (lit.normal.y / squarely));
    vec2 first = (vec2(dot(across, mask.right), dot(across, mask.up)) - slope * dot(across, mask.aim)) / along * scale;
    vec2 second = (vec2(dot(upward, mask.right), dot(upward, mask.up)) - slope * dot(upward, mask.aim)) / along
        * scale;
    vec2 longer = dot(first, first) > dot(second, second) ? first : second;
    float most = max(length(longer), 1e-4);
    float narrow = max(abs(first.x * second.y - first.y * second.x) / most, 1.0);
    float reads = clamp(ceil(most / narrow), 1.0, LUMINEL_MASK_READS);
    float width = max(most / reads, narrow);
    float level = clamp(log2(width) - LUMINEL_MASK_SHARPER, 0.0, luminelMaskCoarsest(size));
    float covered = luminelMaskCovers(at, size, first, second);
    if (covered <= 0.0) {
        return mask.outside;
    }
    LuminelMaskLevel image = luminelMaskLevel(mask, size, level);
    vec3 color = vec3(0.0);
    for (float read = 0.5; read < reads; read += 1.0) {
        color += luminelMaskColor(image, at + longer * (read / reads - 0.5));
    }
    return mix(mask.outside, color / reads, covered);
}
#else
// Without masks no light shines through one, and the compiler drops what these are asked for.
vec3 maskShare(int light, Lit lit) {
    return vec3(1.0);
}

float luminelMaskOutside(int light) {
    return 1.0;
}
#endif

// What a light delivers to a pixel as its mask lets it through where `masked`, its image read only where the light
// delivers any: not outside its cone nor in full shadow.
vec3 throughMask(int light, bool masked, Lit lit, vec3 delivers) {
    if (masked && max(max(delivers.r, delivers.g), delivers.b) > 0.0) {
        delivers *= maskShare(light, lit);
    }
    return delivers;
}

// The light a light delivers to a pixel before the surface's color (delivery), through its mask where `masked`.
vec3 delivered(int light, bool masked, Lit lit, out float distanceSquared) {
    vec3 color = colorAt(light, lit.position).rgb;
    return throughMask(light, masked, lit, color * delivery(light, lit, color, distanceSquared));
}

#ifdef HALF_LIGHT
// How far a surface's color follows the picture, judged as luminelSurface judges it, by the steady light: from 0, the
// block's own color alone as in dim light, to 1, the picture over the light it was drawn in channel by channel.
float luminelPictureShare(vec3 scene, vec3 steadyLight, float shading, LuminelBlock block) {
    vec4 judged = luminelJudgedLight(steadyLight, shading, luminelGlows(scene, steadyLight * shading));
    vec3 lightOn = judged.xyz;
    float light = judged.w;
    float seen = smoothstep(LUMINEL_HUE_DIM, LUMINEL_HUE_LIT, light)
        * smoothstep(LUMINEL_SURFACE_UNSEEN, LUMINEL_SURFACE_SEEN, max(max(scene.r, scene.g), scene.b));
    float counts = mix(smoothstep(LUMINEL_SURFACE_DIM, LUMINEL_SURFACE_LIT, light),
        luminelPictureCounts(block, lightOn), block.counts);
    return seen * counts;
}
#endif

#ifndef TRANSLUCENT
// The own color of the block of a pixel at a view-space position, showing scene: read as its first light is added.
LuminelBlock blockOf(vec3 position, vec3 normal, vec3 scene) {
    mat4 viewToWorld = luminelViewToWorld();
    return luminelBlockColor(position, normal, scene, viewToWorld, intBitsToFloat(Frame[6].xyz),
        intBitsToFloat(Frame[7].xyz));
}

// Whether a light hangs in the light its ship's plot holds there (luminelGameLightUnder): one aboard a ship, but for
// one standing in on a block of the world's, which it lights as its blocks would round the ship (addAboard).
bool hangsInPlot(vec4 color, Lit lit) {
#ifdef STAND_IN
    if (luminelStandsIn(color) && lit.block.known > 0.0) {
        return false;
    }
#endif
    return luminelAboardShip(color);
}

// What of a light's color (w) its surface at a pixel depends on: the lightmap texel it hangs in and whether it hangs
// in its plot's light (hangsInPlot); nothing for one that does not where the grid's light is the pixel's whole.
float surfaceKey(vec4 color, Lit lit) {
    int hangs = luminelWritten(color) % LUMINEL_STANDS_IN;
    if (!hangsInPlot(color, lit)) {
        if (lit.near >= 1.0) {
            return 0.0;
        }
        hangs = hangs % LUMINEL_ABOARD_SHIP;
    }
    return float(hangs);
}

// Works out the surface a light hanging in its color's light (w) shows on (luminelSurface), with luminelNearSource of
// it and, at half the resolution, how far it follows the picture.
void surfaceUnder(vec4 color, inout Lit lit) {
    lit.hangsIn = surfaceKey(color, lit);
    ivec2 texel = luminelGameLightTexel(color);
    bool aboard = hangsInPlot(color, lit);
    vec4 gameLight = luminelGameLightUnder(lit.fromGrid, lit.near, lit.faceShade,
        texelFetch(LightmapSampler, texel, 0).rgb, aboard);
    vec3 steadyLight = luminelGameLightUnder(vec4(lit.steadyFromGrid, lit.fromGrid.a), lit.near, lit.faceShade,
        texelFetch(SteadyLightmapSampler, texel, 0).rgb, aboard).rgb;
    lit.surface = luminelSurface(lit.scene, gameLight.rgb, steadyLight, gameLight.a, lit.block);
    lit.nearSource = luminelNearSource(lit.surface, lit.block, lit.near);
#ifdef HALF_LIGHT
    lit.surfaceShare = luminelPictureShare(lit.scene, steadyLight, gameLight.a, lit.block);
#endif
}

// What a light shows on a pixel's surface before it grows by the headroom the surface had filled: color its color
// vec4, one what it delivers at distanceSquared.
vec3 onSurface(vec4 color, vec3 one, float distanceSquared, inout Lit lit) {
    if (surfaceKey(color, lit) != lit.hangsIn) {
#ifndef STAND_IN
        // The stand-in variant reads the block before its walk (addStandIns).
        if (lit.hangsIn < 0.0) {
            lit.block = blockOf(lit.position, lit.normal, lit.scene);
        }
#endif
        surfaceUnder(color, lit);
        lit.surfaceRedone = true;
    }
#ifdef HALF_LIGHT
    lit.pictureShare = lit.surfaceShare;
#endif
    return luminelOnSurface(one, lit.surface, lit.nearSource, distanceSquared);
}
#endif

// Adds what a light counting as `count` lights (luminelCountsAs) shows on a pixel's surface, on, to the pixel's sums,
// grown by the headroom its base had filled.
void addGrown(vec3 on, float count, inout Lit lit) {
    luminelAddCounted(on, lit.base, LUMINEL_HEADROOM_BOOST, count, lit.light, lit.fourths);
}

// Adds what a light counting as `count` lights gives a pixel's surface: color its color vec4, one what it delivers at
// distanceSquared.
void screenIn(vec4 color, float count, vec3 one, float distanceSquared, inout Lit lit) {
#ifdef TRANSLUCENT
    // The picture there is the surface over the lit floor behind it, so no surface color is read from it.
    luminelAddCounted(one * LUMINEL_TRANSLUCENT_STRENGTH, vec3(0.0), 0.0, count, lit.light, lit.fourths);
#else
    addGrown(onSurface(color, one, distanceSquared, lit), count, lit);
#endif
}

// Adds a light's delivery to a pixel, letting go one that delivers nothing there.
void addLight(int light, float count, vec3 one, float distanceSquared, inout Lit lit) {
    if (max(max(one.r, one.g), one.b) > 0.0) {
        screenIn(Lights[light * 4 + 2], count, one, distanceSquared, lit);
    }
}

// Adds what a light delivers to a pixel (delivered), letting go one that delivers nothing there.
void addDelivered(int light, float count, bool masked, inout Lit lit) {
    float distanceSquared;
    vec3 one = delivered(light, masked, lit, distanceSquared);
    addLight(light, count, one, distanceSquared, lit);
}

// Adds what each of a pixel's lights from the first in reach on (lights, first) delivers (addDelivered), counted where
// `counted`, each through its mask.
void addEachDelivered(inout Lit lit, LuminelLightWords lights, int first, bool counted) {
    for (int word = first / LUMINEL_WORD_BITS; word < luminelWords(); word++) {
        int masked = luminelMaskedWord(word);
        for (int bits = luminelWordFrom(lights, word, first); bits != 0; bits &= bits - 1) {
            int light = word * LUMINEL_WORD_BITS + luminelLowestBit(bits);
            addDelivered(light, luminelCountsAs(light, counted), (masked & bits & -bits) != 0, lit);
        }
    }
}

#ifdef LUMINEL_STAND_IN
// What the lights show on a pixel's surface before they grow by its base (grownWhole), summed as each is shaded, in the
// stand-in variant and the sky path: the sum, the sum of their fourth powers, and channel by channel the most and the
// next most.
struct Shown {
    vec3 sum;
    vec3 fourths;
    vec3 strongest;
    vec3 second;
};

// Adds what a light counting as `count` lights (luminelCountsAs) shows on a pixel's surface, on, to the sums, as
// `count` copies of on / count.
void sumShownOn(vec3 on, float count, inout Shown shown) {
    vec3 copy = on / count;
    vec3 squared = copy * copy;
    shown.sum += on;
    shown.fourths += squared * (squared * count);
    // Channel by channel, the next most: the lesser of a lone light and the most so far, or a copy, as copies are each
    // other's next most.
    shown.second = max(shown.second, count == 1.0 ? min(on, shown.strongest) : copy);
    shown.strongest = max(shown.strongest, copy);
}

// Adds what a light counting as `count` lights shows on a pixel's surface to the sums: color its color vec4, one what
// it delivers at distanceSquared; one delivering nothing shows nothing.
void sumShown(vec4 color, float count, vec3 one, float distanceSquared, inout Lit lit, inout Shown shown) {
    if (max(max(one.r, one.g), one.b) > 0.0) {
        sumShownOn(onSurface(color, one, distanceSquared, lit), count, shown);
    }
}

// Grows a pixel's summed lights by its base as luminelHeadroomBoost grows each, held to white, where in each channel
// only the light most in it may reach white; false, the pixel left unlit, where another might too.
bool grownWhole(inout Lit lit, Shown shown) {
    vec3 grow = 1.0 + LUMINEL_HEADROOM_BOOST * lit.base;
    if (any(greaterThan(shown.second * grow, vec3(1.0)))) {
        return false;
    }
    vec3 squared = grow * grow;
    vec3 strongest = shown.strongest * grow;
    vec3 strongestSquared = strongest * strongest;
    vec3 held = min(strongest, vec3(1.0));
    vec3 heldSquared = held * held;
    lit.light = shown.sum * grow - strongest + held;
    lit.fourths = shown.fourths * squared * squared - strongestSquared * strongestSquared + heldSquared * heldSquared;
    return true;
}

// Whether the frame has the sky's light yield to the lights (skyYielded): where the game light's grid holds any.
bool skyYields() {
    return (Frame[1].z & LUMINEL_MOON_YIELD) != 0;
}

// Whether the play tests keep the sky's light whole on that path, its sky part zeroed.
bool skyKept() {
    return (Frame[1].z & LUMINEL_SKY_KEPT) != 0;
}

// Reads the game's light on a pixel's surface once (luminelStandInLight), as readGameLight reads the first grid, the
// second too where a light stands in there (standIns); skyPart the sky's part of the scene where the sky yields, none
// of a pixel glowing by its own light; layer the face's layer of air.
LuminelGameLights readStandInLight(inout Lit lit, mat4 viewToWorld, bool standIns, out vec3 skyPart,
    out LuminelFaceLayer layer) {
    vec3 worldNormal = mat3(viewToWorld) * lit.normal;
    vec3 gridPlace = luminelGridPlace(lit.position + lit.normal * LUMINEL_VOLUME_LIFT, viewToWorld,
        intBitsToFloat(Frame[6].xyz));
    vec2 faceShades = vec2(intBitsToFloat(Frame[6].w), intBitsToFloat(Frame[7].w));
    vec3 sky;
    LuminelGameLights gameLight = luminelStandInLight(lit.position, worldNormal, gridPlace,
        intBitsToFloat(Frame[7].xyz), faceShades, standIns, skyYields(), everyTexel(), sky, lit.steadyFromGrid, layer);
    lit.fromGrid = gameLight.fromGrid;
    lit.near = luminelGameLightNear(lit.position);
    lit.faceShade = luminelFaceShade(worldNormal, faceShades.x, faceShades.y);
    skyPart = vec3(0.0);
    if (skyYields() && !skyKept()) {
        skyPart = lit.scene * clamp(sky / max(gameLight.whole, vec3(LUMINEL_SURFACE_LEAST_LIGHT)), 0.0, 1.0)
            * (1.0 - luminelGlows(lit.scene, gameLight.steady * lit.faceShade));
    }
    return gameLight;
}

// The display's gamma, taking a pixel's value to the light the screen gives off for it, and each channel's share of
// that light's luminance (Rec. 709).
const float LUMINEL_DISPLAY_GAMMA = 2.2;
const vec3 LUMINEL_LUMINANCE = vec3(0.2126, 0.7152, 0.0722);
// The least luminance the sky's light is weighed against, so a pixel with neither never divides by nothing.
const float LUMINEL_LEAST_LUMINANCE = 1e-6;

// The light the screen gives off for a pixel's value.
vec3 luminelDisplayed(vec3 shown) {
    return pow(max(shown, vec3(0.0)), vec3(LUMINEL_DISPLAY_GAMMA));
}

// A pixel's base, the sky's part of it (skyPart) yielding to the lights screened in (mixed) as an eye adapted to them
// sees it: by luminance in the light the screen gives off, the sky keeps sky^2 / (sky^2 + added^2) of its light. The
// guard: it yields no more than leaves the pixel's luma, the same weights on its encoded values, at least unlit's,
// whatever the lights' color: a share f lowers a channel by at most f skyPart, of which the lights give mixed back,
// against the mixed (1 - base) they add.
vec3 skyYielded(vec3 base, vec3 skyPart, vec3 mixed) {
    vec3 withSky = luminelDisplayed(base);
    vec3 withoutSky = luminelDisplayed(base - skyPart);
    float sky = dot(withSky - withoutSky, LUMINEL_LUMINANCE);
    float added = max(dot(luminelDisplayed(base + mixed * (1.0 - base)) - withSky, LUMINEL_LUMINANCE), 0.0);
    float yielding = added * added / max(sky * sky + added * added, LUMINEL_LEAST_LUMINANCE * LUMINEL_LEAST_LUMINANCE);
    float most = dot(mixed * (1.0 - base), LUMINEL_LUMINANCE)
        / max(dot((1.0 - mixed) * skyPart, LUMINEL_LUMINANCE), LUMINEL_LEAST_LUMINANCE);
    // Held as luminelReachStandIn's: yielding may come out a hair past 1.
    return pow(max(mix(withSky, withoutSky, min(yielding, most)), vec3(0.0)), vec3(1.0 / LUMINEL_DISPLAY_GAMMA));
}

// What a pixel written unblended finishes with: its base with the lights (mixed) screened in, as the blend would, the
// sky's part of it (skyPart) yielding to them where the sky yields, the change let through the fog (clear) over what
// it showed.
vec3 unblended(Lit lit, vec3 skyPart, vec3 mixed, vec3 shown, float clear) {
    vec3 lighted = lit.base + mixed * (1.0 - lit.base);
    if (skyYields() && any(greaterThan(skyPart, vec3(0.0)))) {
        vec3 yielded = skyYielded(lit.base, skyPart, mixed);
        lighted = yielded + mixed * (1.0 - yielded);
    }
    return shown + (lighted - shownScene(lit)) * clear;
}
#endif

#ifdef STAND_IN
// What a light shows on a stand-in pixel's surface as worked out before the walk (addStandIns), before it grows.
vec3 onFirstSurface(vec3 one, float distanceSquared, inout Lit lit) {
#ifdef HALF_LIGHT
    lit.pictureShare = lit.surfaceShare;
#endif
    return luminelOnSurface(one, lit.surface, lit.nearSource, distanceSquared);
}

// What a light shows on a stand-in pixel's surface before it grows: on the surface worked out before the walk, or with
// SURFACE_PER_LIGHT as onSurface gives it.
vec3 onStandInSurface(vec4 color, vec3 one, float distanceSquared, inout Lit lit) {
#ifdef SURFACE_PER_LIGHT
    return onSurface(color, one, distanceSquared, lit);
#else
    return onFirstSurface(one, distanceSquared, lit);
#endif
}

// A pixel of a stand-in frame as its lights are shaded: what its blocks' game light and the lights standing in give it,
// those faded in whole where some fades (STAND_IN_FADING), and what the lights show on its surface before they grow by
// the base (grownWhole).
struct StandIn {
    vec4 gameHue;
    vec3 direct;
    bool onLightsBlock;
    Shown shown;
    LuminelStandInReach reach;
    // The sky's part of the scene where the sky yields to the lights (skyYields), else none.
    vec3 skyPart;
    // The fades of the lights standing in, summed by how far each reaches there, and those weights.
    float faded;
    float weighed;
};

// Adds how far a light standing in reaches to the sums, by distance from it or its stand-in box and cone alone, as the
// game's light is there whatever stands between or faces, as far as it stands in, or where one fades as far as it has
// taken its blocks over, its fade summed by that reach: distanceSquared its distance squared, seen its volume's read
// if delivery read it.
void reachStandIn(int light, float count, bool masked, Lit lit, vec4 color, float distanceSquared, vec3 seen,
    inout StandIn sum) {
#ifdef STAND_IN_FADING
    float share = 1.0;
#else
    float share = luminelStandInShare(color);
#endif
    float reached = luminelStandInReachedAt(lit.position,
        luminelNearerBox(light, lit.volumePlace.place, distanceSquared), Lights[light * 4], Lights[light * 4 + 1],
        share, Lights[light * 4 + 3]);
    if (reached <= 0.0) {
        return;
    }
    if (seen.r < 0.0) {
        seen = seenPastBlocks(light, lit.volumePlace, lit.mayBeShadowed, vec3(1.0));
    }
    float provenance = luminelStandInProvenanceAt(distanceSquared, Lights[light * 4].w, luminelBrightest(seen));
#ifdef STAND_IN_FADING
    sum.faded += luminelStandInFade(color) * reached * provenance;
    sum.weighed += reached * provenance;
    reached *= luminelStandInTakenOver(color);
#endif
    // Its blocks' light takes a masked light's color only as far as its beam shows beside the image and hides the
    // cone's rim. Past the fade's sums, so a light switched on still fades in.
    if (masked) {
        reached *= luminelMaskOutside(light);
    }
    luminelReachStandIn(sum.reach, color, luminelCountedPart(light, count), hueAt(light, luminelHue(color.rgb), seen),
        reached, provenance);
}

// A light standing in at a pixel: its color there at its strength as it stands in now (luminelStandInColor), or
// where one fades faded in whole, in the hue luminelStandInColorAt gives as far as it has taken its blocks over.
vec3 colorStandingIn(vec4 color, vec4 gameHue) {
#ifdef STAND_IN_FADING
    return luminelStandInColorAt(luminelStandInWhole(color), luminelStandInTakenOver(color), gameHue);
#else
    return luminelStandInColor(color, gameHue);
#endif
}

// Shades a light once for a stand-in pixel's sums, one past its reach giving nothing but what its stand-in box
// reaches: one standing in in its color there (colorStandingIn), adding its undimmed delivery to the direct sum and
// how far it reaches to the reach sums.
void sumStandIn(int light, float count, bool masked, inout Lit lit, inout StandIn sum) {
    float distanceSquared;
    if (pastReach(light, lit, distanceSquared)) {
        vec4 color = colorAt(light, lit.position);
        if (luminelHasStandInBox(light) && luminelStandsIn(color)) {
            reachStandIn(light, count, masked, lit, color, distanceSquared, vec3(-1.0), sum);
        }
    } else {
        vec4 color = colorAt(light, lit.position);
        vec3 seen;
        vec3 delivers = throughMask(light, masked, lit, deliverySeen(light, lit, distanceSquared, seen));
        vec3 one = color.rgb * delivers;
        if (luminelStandsIn(color)) {
#ifdef STAND_IN_FADING
            sum.direct += luminelStandInUndimmed(color, luminelCountedPart(light, count)) * delivers
                * luminelStandInTakenOver(color);
#else
            sum.direct += luminelStandInUndimmed(color, luminelCountedPart(light, count)) * delivers
                * luminelStandInShare(color);
#endif
            one = colorStandingIn(color, sum.gameHue) * delivers;
            reachStandIn(light, count, masked, lit, color, distanceSquared, seen, sum);
        }
        if (max(max(one.r, one.g), one.b) > 0.0) {
            sumShownOn(onStandInSurface(color, one, distanceSquared, lit), count, sum.shown);
        }
    }
}

// Adds a light to a stand-in pixel grown by its base, as the plain path does: one standing in in its color there
// (colorStandingIn), or nothing on a face of a block a light standing in lies in, or anywhere where only those not
// standing in are added (plainOnly).
void growStandIn(int light, float count, bool masked, inout Lit lit, StandIn sum, bool plainOnly, bool perLight) {
    vec4 color = colorAt(light, lit.position);
    float distanceSquared = 0.0;
    vec3 one = vec3(0.0);
    bool standsIn = luminelStandsIn(color);
    // One delivery for both, so the compiler copies it once.
    if (!standsIn || !sum.onLightsBlock && !plainOnly) {
        vec3 delivers = throughMask(light, masked, lit, delivery(light, lit, color.rgb, distanceSquared));
        vec3 tint = standsIn ? colorStandingIn(color, sum.gameHue) : color.rgb;
        one = tint * delivers;
    }
    if (max(max(one.r, one.g), one.b) > 0.0) {
        vec3 on;
        if (perLight) {
            on = onStandInSurface(color, one, distanceSquared, lit);
        } else {
            on = onFirstSurface(one, distanceSquared, lit);
        }
        addGrown(on, count, lit);
    }
}

// Adds each of a stand-in pixel's lights from the first in reach on (lights, first) grown by its base (growStandIn).
// Where no light worked the surface out again, by the stand-in variant's own code in a loop that never writes it, as
// the compiler rounds a product with a surface the loop may write a bit apart from one with a surface it cannot.
void growEach(inout Lit lit, StandIn sum, LuminelLightWords lights, int first, bool plainOnly) {
    bool counted = luminelCounted();
    // On a light's own block the lights standing in add nothing.
    bool skip = sum.onLightsBlock && ownSkipped();
#ifdef SURFACE_PER_LIGHT
    if (lit.surfaceRedone) {
        for (int word = first / LUMINEL_WORD_BITS; word < luminelWords(); word++) {
            int masked = luminelMaskedWord(word);
            for (int bits = wordSkipping(lights, word, first, skip); bits != 0; bits &= bits - 1) {
                int light = word * LUMINEL_WORD_BITS + luminelLowestBit(bits);
                growStandIn(light, luminelCountsAs(light, counted), (masked & bits & -bits) != 0, lit, sum,
                    plainOnly, true);
            }
        }
        return;
    }
#endif
    for (int word = first / LUMINEL_WORD_BITS; word < luminelWords(); word++) {
        int masked = luminelMaskedWord(word);
        for (int bits = wordSkipping(lights, word, first, skip); bits != 0; bits &= bits - 1) {
            int light = word * LUMINEL_WORD_BITS + luminelLowestBit(bits);
            growStandIn(light, luminelCountsAs(light, counted), (masked & bits & -bits) != 0, lit, sum, plainOnly,
                false);
        }
    }
}

#ifdef SURFACE_PER_LIGHT
// Whether a light growEach adds on a light's own block (not standing in, delivering) hangs in other light than the
// first (surfaceKey).
bool ownBlockSurfaceRedone(Lit lit, LuminelLightWords lights, int first) {
    for (int word = first / LUMINEL_WORD_BITS; word < luminelWords(); word++) {
        for (int bits = wordSkipping(lights, word, first, ownSkipped()); bits != 0; bits &= bits - 1) {
            int light = word * LUMINEL_WORD_BITS + luminelLowestBit(bits);
            vec4 color = Lights[light * 4 + 2];
            if (luminelStandsIn(color) || surfaceKey(color, lit) == lit.hangsIn) {
                continue;
            }
            float distanceSquared;
            // Unmasked: at worst the slower loop is taken where a mask's dark leaves nothing.
            vec3 one = delivered(light, false, lit, distanceSquared);
            if (max(max(one.r, one.g), one.b) > 0.0) {
                return true;
            }
        }
    }
    return false;
}
#endif

// Shades each of a stand-in pixel's lights from the first in reach on (lights, first) once for its sums (sumStandIn),
// counted where `counted`, each through its mask; each caller passes a literal, so any other frame's counts fold to 1.
void sumEachStandIn(inout Lit lit, inout StandIn sum, LuminelLightWords lights, int first, bool counted) {
    for (int word = first / LUMINEL_WORD_BITS; word < luminelWords(); word++) {
        int masked = luminelMaskedWord(word);
        for (int bits = luminelWordFrom(lights, word, first); bits != 0; bits &= bits - 1) {
            int light = word * LUMINEL_WORD_BITS + luminelLowestBit(bits);
            sumStandIn(light, luminelCountsAs(light, counted), (masked & bits & -bits) != 0, lit, sum);
        }
    }
}

// The base a stand-in pixel's lights are screened into (luminelStandInBase), once every light in reach is shaded:
// where those standing in leave more than a byte of their blocks' light, it turns to their hue by the reach sums.
vec3 standInBase(Lit lit, StandIn sum, LuminelGameLights gameLight) {
    vec3 replaced = luminelStandInScreenedReplaced(lit.scene, gameLight, lit.faceShade, sum.direct);
    vec4 tint = LUMINEL_NO_TINT;
    if (luminelStandInLeft(lit.scene, gameLight, replaced) > LUMINEL_STAND_IN_LEFT_LEAST) {
        tint = luminelStandInTint(sum.reach, sum.gameHue);
    }
    return luminelStandInBase(lit.scene, gameLight, lit.faceShade, replaced, tint);
}

#ifdef SURFACE_PER_LIGHT
// The steps from a place to the nearest point of a stretch from `start` to `end` along the world's axes, as the game's
// light falls a level a step: the least at the stretch's ends and where it crosses each axis's plane through the place.
float aboardSteps(vec3 start, vec3 end, vec3 place) {
    vec3 from = start - place;
    vec3 along = end - start;
    float steps = min(dot(abs(from), vec3(1.0)), dot(abs(from + along), vec3(1.0)));
    for (int axis = 0; axis < 3; axis++) {
        if (along[axis] != 0.0) {
            float at = clamp(-from[axis] / along[axis], 0.0, 1.0);
            steps = min(steps, dot(abs(from + along * at), vec3(1.0)));
        }
    }
    return steps;
}

// The block light levels a light standing in aboard a ship gives the nine blocks of a face's layer, by
// luminelRaisedWhole's columns and rows: its blocks' level less each block's steps from them (luminelAboardEnds), as
// their game light falls where the ship shows them.
mat3 aboardLevels(int light, LuminelFaceLayer layer) {
    vec3 start;
    vec3 end;
    luminelAboardEnds(light, start, end);
    float level = float(luminelAboardLevel(light));
    mat3 levels = mat3(0.0);
    for (int across = 0; across < 3; across++) {
        for (int down = 0; down < 3; down++) {
            vec3 middle = layer.block + 0.5 + layer.across * float(across - 1) + layer.down * float(down - 1);
            levels[across][down] = level - aboardSteps(start, end, middle);
        }
    }
    return levels;
}

// Adds what the lights standing in aboard a ship from the first in reach on (lights, first) give a pixel on a block of
// the world's: each lights the world round its ship as its blocks' game light would where the ship shows them, the
// face's layer raised by their levels (aboardLevels, luminelRaisedWhole), as far as standing in reaches there
// (luminelStandInReachedAt) and its shadows let it; the brightest where several do, as the game's light is its
// brightest source's. That light joins the game's (gameLight's whole and steady, lit's fromGrid), nothing of it in the
// rest, so the stand-in math takes it over as its blocks' on the ground; and the scene, on the surface's own color as
// the picture would show it, held to white (lit.added).
void addAboard(inout Lit lit, inout LuminelGameLights gameLight, LuminelFaceLayer layer, LuminelLightWords lights,
    int first) {
    if (!luminelAboardSources() || lit.block.known <= 0.0) {
        return;
    }
    vec3 added = vec3(0.0);
    vec3 addedSteady = vec3(0.0);
    for (int word = first / LUMINEL_WORD_BITS; word < luminelWords(); word++) {
        for (int bits = luminelWordFrom(lights, word, first); bits != 0; bits &= bits - 1) {
            int light = word * LUMINEL_WORD_BITS + luminelLowestBit(bits);
            vec4 color = Lights[light * 4 + 2];
            float distanceSquared;
            if (luminelAboardShip(color) && luminelStandsIn(color) && luminelAboardLevel(light) > 0
                && !pastReach(light, lit, distanceSquared)) {
                float share = luminelStandInReachedAt(lit.position, distanceSquared, Lights[light * 4],
                    Lights[light * 4 + 1], 1.0, Lights[light * 4 + 3])
                    * luminelBrightest(seenPastBlocks(light, lit.volumePlace, lit.mayBeShadowed, vec3(1.0)));
                vec3 steady;
                vec3 raised = luminelRaisedWhole(layer, aboardLevels(light, layer), steady);
                added = max(added, (raised - gameLight.whole) * share);
                addedSteady = max(addedSteady, (steady - gameLight.steady) * share);
            }
        }
    }
    if (luminelBrightest(max(added, addedSteady)) <= 0.0) {
        return;
    }
    vec3 own = luminelOwnColor(lit.scene, lit.fromGrid.rgb, lit.steadyFromGrid, lit.fromGrid.a, lit.block);
    added *= lit.near;
    addedSteady *= lit.near;
    gameLight.whole += added;
    gameLight.steady += addedSteady;
    gameLight.fromGrid.rgb += added * (lit.near / layer.shade);
    lit.fromGrid = gameLight.fromGrid;
    lit.steadyFromGrid += addedSteady * (lit.near / layer.shade);
    vec3 scene = min(lit.scene + own * lit.faceShade * added, vec3(1.0));
    lit.added = scene - lit.scene;
    lit.scene = scene;
    lit.block.counts = luminelBlockCounts(lit.block.known, scene);
}
#endif

// Shades each of a stand-in pixel's lights from the first in reach on (lights, first) once for its sums, sets its base
// from them where one stands in (standIns, standInBase) and grows them by it; false where they cannot be (grownWhole).
bool grownFromSums(inout Lit lit, inout StandIn sum, bool standIns, LuminelGameLights gameLight,
    LuminelLightWords lights, int first) {
    if (luminelCounted()) {
        sumEachStandIn(lit, sum, lights, first, true);
    } else {
        sumEachStandIn(lit, sum, lights, first, false);
    }
    if (standIns) {
        lit.base = standInBase(lit, sum, gameLight);
    }
    return grownWhole(lit, sum.shown);
}

// Lights a pixel of a stand-in frame from the first of its lights in reach on (lights, first), standIns whether one
// stands in: each light shaded once for the sums, and again where they cannot be grown whole; on a light's own block,
// which is told first where one stands in, only the second time. Where the sky yields every pixel reads the game's
// light that way, for the sky's part of its scene.
void addStandIns(inout Lit lit, inout StandIn sum, bool standIns, LuminelLightWords lights, int first,
    mat4 viewToWorld) {
    LuminelGameLights gameLight = LuminelGameLights(vec4(0.0), vec3(0.0), vec3(0.0), vec3(0.0), vec3(0.0));
    LuminelFaceLayer layer;
    if (standIns || skyYields()) {
        vec3 skyPart;
        gameLight = readStandInLight(lit, viewToWorld, standIns, skyPart, layer);
        sum.skyPart = skyPart;
    } else {
        readGameLight(lit, viewToWorld);
    }
    lit.block = blockOf(lit.position, lit.normal, lit.scene);
#ifdef SURFACE_PER_LIGHT
    if (standIns) {
        addAboard(lit, gameLight, layer, lights, first);
    }
#endif
    if (standIns) {
        sum.gameHue = luminelStandInGameHue(gameLight);
        sum.onLightsBlock = onLightsOwnBlock(lit.position, lit.normal, viewToWorld);
    }
    // Worked out for the first light in reach. Without SURFACE_PER_LIGHT the frame holds no light aboard a ship and
    // every light reaching where the grid's light fades hangs in the same light, so every light shows on it alike.
    surfaceUnder(Lights[first * 4 + 2], lit);
    // On a light's own block the sums go unused; with SURFACE_PER_LIGHT a walk of the keys picks growEach's loop.
#ifdef SURFACE_PER_LIGHT
    if (sum.onLightsBlock) {
        lit.surfaceRedone = ownBlockSurfaceRedone(lit, lights, first);
    }
#endif
    bool grown = false;
    if (!sum.onLightsBlock) {
        grown = grownFromSums(lit, sum, standIns, gameLight, lights, first);
    }
    if (!grown) {
        growEach(lit, sum, lights, first, false);
    }
}

#ifdef STAND_IN_FADING
// How far the lights standing in at a pixel have faded in, their fades weighed by how far each reaches there; 1 where
// none reaches, as a pixel on a light's own block, which takes no light standing in.
float standInFade(StandIn sum) {
    return sum.weighed > 0.0 && !sum.onLightsBlock ? sum.faded / sum.weighed : 1.0;
}

// What a pixel of a stand-in frame finishes with: the lights standing in faded in whole (written, with their base),
// crossed by their fade with the pixel lit by the others alone over its scene, shaded again one by one there only, so
// a light standing in shows as far between its blocks' light and itself as it has faded in, and a mod's own glow
// fading out as it is shown sums level.
vec3 standInWritten(Lit lit, StandIn sum, vec3 written, vec3 shown, float clear, LuminelLightWords lights, int first) {
    float fade = standInFade(sum);
    if (fade >= 1.0) {
        return written;
    }
    Lit plain = lit;
    plain.base = shownScene(lit);
    plain.light = vec3(0.0);
    plain.fourths = vec3(0.0);
    growEach(plain, sum, lights, first, true);
    vec3 without = unblended(plain, sum.skyPart, luminelTogether(plain.light, plain.fourths), shown, clear);
    return mix(without, written, fade);
}
#endif
#endif

#ifdef SKY_YIELD
// Shades a light once for a pixel of the sky path's sums, as the stand-in variant sums one not standing in.
void sumSkyLight(int light, float count, bool masked, inout Lit lit, inout Shown shown) {
    float distanceSquared;
    if (!pastReach(light, lit, distanceSquared)) {
        vec4 color = colorAt(light, lit.position);
        vec3 seen;
        vec3 delivers = throughMask(light, masked, lit, deliverySeen(light, lit, distanceSquared, seen));
        sumShown(color, count, color.rgb * delivers, distanceSquared, lit, shown);
    }
}

// Shades each of a sky path pixel's lights from the first in reach on (lights, first) once for its sums
// (sumSkyLight), counted where `counted`, each through its mask; each caller passes a literal, so any other frame's
// counts fold to 1.
void sumEachSky(inout Lit lit, inout Shown shown, LuminelLightWords lights, int first, bool counted) {
    for (int word = first / LUMINEL_WORD_BITS; word < luminelWords(); word++) {
        int masked = luminelMaskedWord(word);
        for (int bits = luminelWordFrom(lights, word, first); bits != 0; bits &= bits - 1) {
            int light = word * LUMINEL_WORD_BITS + luminelLowestBit(bits);
            sumSkyLight(light, luminelCountsAs(light, counted), (masked & bits & -bits) != 0, lit, shown);
        }
    }
}

// Lights a pixel of the sky path from the first of its lights in reach on (lights, first), no light of its frame
// standing in, as the stand-in variant lights a pixel none stands in at, so a frame flipping between the two draws it
// alike: the game's light read as that variant reads it, for the sky's part of the scene (skyPart), then each light
// shaded once, or again one by one where the sums cannot be grown whole.
void addSkyLights(inout Lit lit, out vec3 skyPart, LuminelLightWords lights, int first, mat4 viewToWorld) {
    LuminelFaceLayer layer;
    readStandInLight(lit, viewToWorld, false, skyPart, layer);
    Shown shown = Shown(vec3(0.0), vec3(0.0), vec3(0.0), vec3(0.0));
    if (luminelCounted()) {
        sumEachSky(lit, shown, lights, first, true);
    } else {
        sumEachSky(lit, shown, lights, first, false);
    }
    if (!grownWhole(lit, shown)) {
        addEachDelivered(lit, lights, first, luminelCounted());
    }
}
#endif

// A pixel as its lights leave it: what the pass writes there, the picture before them and, for HALF_LIGHT, its normal,
// whether that is taken wholly for a world axis, how far its surface's color follows the picture and whether it lies
// on the face of a light's own block.
struct Shaded {
    vec3 written;
    vec3 shown;
    vec3 normal;
    bool facesAxis;
    float pictureShare;
    bool onLightsBlock;
};

// Shades a pixel by its lights, letting it go where none changes it.
Shaded shade(ivec2 pixel) {
#ifdef ITEMS
    // A pixel the items' target leaves empty, or only partly covers, is the main target's to light.
    if (texelFetch(SceneSampler, pixel, 0).a < 1.0) {
        discard;
    }
#endif
    float depth = texelFetch(DepthSampler, pixel, 0).r;
#ifdef TRANSLUCENT
    // Only what was drawn nearer since the depth was copied is lit: a translucent surface that wrote its depth.
    float before = texelFetch(DepthBeforeSampler, pixel, 0).r;
    if (depth == before) {
        discard;
    }
    vec3 position = viewPosition(pixel, depth);
    if (distance(position, viewPosition(pixel, before)) < LUMINEL_TRANSLUCENT_LEAST_GAP) {
        discard;
    }
#else
    if (depth == intBitsToFloat(Frame[1].x)) {
        discard;
    }
    vec3 position = viewPosition(pixel, depth);
#ifdef LUMINEL_SPLIT_NEAR
    // A frame split by distance leaves the pixels this far off to the per-light variant.
    if ((Frame[1].z & LUMINEL_SURFACES_SPLIT) != 0 && length(position) >= LUMINEL_SURFACE_ONCE_WITHIN) {
        discard;
    }
#endif
#endif
    // The lights the pixel's tile and depth's bin hold, and the first of them in reach.
    LuminelLightWords lights = luminelLightsAt(position);
    int first = firstInReach(lights, position);
    if (first == MAX_LIGHTS) {
        discard;
    }
    mat4 viewToWorld = luminelViewToWorld();
    // The game fogged the surface with whatever light it showed, so the lights are worked out on the scene without
    // its fog and fogged as the surface was; a pixel the fog hides takes none.
    vec4 fog = vec4(0.0);
    if ((Frame[1].z & LUMINEL_SCENE_FOGGED) != 0) {
        fog = luminelFog(mat3(viewToWorld) * position);
        if (fog.a >= LUMINEL_FOGGED) {
            discard;
        }
    }
#ifdef TRANSLUCENT
    vec3 shown = vec3(0.0);
#else
    vec4 seen = texelFetch(SceneSampler, pixel, 0);
    if (luminelLeftAsDrawn(seen)) {
        discard;
    }
    vec3 shown = seen.rgb;
#endif
    Lit lit;
    lit.position = position;
    bool facesAxis;
#ifdef TRANSLUCENT
    lit.normal = shadingNormal(pixel, depth, position, viewToWorld, false, facesAxis);
#else
    lit.normal = shadingNormal(pixel, depth, position, viewToWorld, luminelMayBeBlockFace(position, viewToWorld,
        intBitsToFloat(Frame[6].xyz), intBitsToFloat(Frame[7].xyz)), facesAxis);
#endif
    lit.scene = fog.a > 0.0 ? unfogged(shown, fog) : shown;
    lit.volumePlace = luminelVolumePlace(position, lit.normal, viewToWorld, intBitsToFloat(Frame[6].xyz));
    lit.mayBeShadowed = Frame[1].y != 0 ? luminelMayBeShadowed(lit.volumePlace, Frame[11], Frame[1].w) : 0;
    lit.hangsIn = -1.0;
    lit.surface = vec3(1.0);
    lit.nearSource = vec3(0.0, 1.0, 0.0);
    lit.surfaceRedone = false;
    lit.light = vec3(0.0);
    lit.fourths = vec3(0.0);
    lit.pictureShare = 0.0;
    lit.base = lit.scene;
#ifdef LUMINEL_STAND_IN
    lit.added = vec3(0.0);
#endif
#ifdef STAND_IN
    // A pixel with a light standing in among those its tile holds from the first in reach on reads both grids; each
    // light is shaded once where it can be.
    StandIn sum;
    sum.gameHue = vec4(0.0);
    sum.direct = vec3(0.0);
    sum.onLightsBlock = false;
    sum.shown = Shown(vec3(0.0), vec3(0.0), vec3(0.0), vec3(0.0));
    sum.reach = luminelNoStandInReach();
    sum.skyPart = vec3(0.0);
    sum.faded = 0.0;
    sum.weighed = 0.0;
    bool standIns = luminelAnyLight(luminelTileWords(position, LUMINEL_STANDING_IN_ROW), first);
    addStandIns(lit, sum, standIns, lights, first, viewToWorld);
#else
#ifdef SKY_YIELD
    vec3 skyPart;
    addSkyLights(lit, skyPart, lights, first, viewToWorld);
#else
#ifndef TRANSLUCENT
    readGameLight(lit, viewToWorld);
#endif
    if (luminelCounted()) {
        addEachDelivered(lit, lights, first, true);
    } else {
        addEachDelivered(lit, lights, first, false);
    }
#endif
#endif

    vec3 mixed = luminelTogether(lit.light, lit.fourths);
    float clear = 1.0 - fog.a;
    Shaded shaded;
    shaded.shown = shown;
    shaded.normal = lit.normal;
    shaded.facesAxis = facesAxis;
    shaded.pictureShare = lit.pictureShare;
    shaded.onLightsBlock = false;
#ifdef STAND_IN
    shaded.onLightsBlock = sum.onLightsBlock;
    shaded.written = unblended(lit, sum.skyPart, mixed, shown, clear);
#ifdef STAND_IN_FADING
    shaded.written = standInWritten(lit, sum, shaded.written, shown, clear, lights, first);
#endif
#else
#ifdef SKY_YIELD
    shaded.written = unblended(lit, skyPart, mixed, shown, clear);
#else
#ifdef TRANSLUCENT
    // Screened into the picture as it is, as far as the fog lets the surface through.
    shaded.written = mixed * clear;
#else
    // Screened into what the fog left of the scene, the lights add what they add to it unfogged, let through the fog.
    vec3 screened = mixed * (1.0 - lit.scene) * clear / max(1.0 - shown, vec3(1e-4));
    shaded.written = fog.a > 0.0 ? min(mixed, screened) : mixed;
#endif
#endif
#endif
    return shaded;
}

#ifdef LUMINEL_HALF
// The least a channel of a surface's picture counts for where the light a kept pixel adds is shared out by it.
const float LUMINEL_HALF_LEAST_SHOWN = 1.0 / 255.0;
// The steps in which a kept pixel's picture share is coded, the most its code's bits for them hold.
const int LUMINEL_HALF_SHARE_MOST = 31;
const float LUMINEL_HALF_SHARE_STEPS = float(LUMINEL_HALF_SHARE_MOST);
// Where a kept pixel's code holds its picture share's steps, above its axis's bits; what it adds for each step, and
// for lying on a light's own block.
const int LUMINEL_HALF_SHARE_SHIFT = 3;
const int LUMINEL_HALF_SHARE_CODE = 1 << LUMINEL_HALF_SHARE_SHIFT;
const int LUMINEL_HALF_OWN_BLOCK_CODE = 256;
// The code of a kept pixel the pass leaves as drawn (luminelLeftAsDrawn), past every other: it counts for no pixel
// round it, so a wall beside a marked panel takes its light from the wall.
const int LUMINEL_HALF_LEFT_CODE = 512;

// Whether the pass leaves a pixel as drawn (luminelLeftAsDrawn); never in the second pass, which reads no scene.
bool halfLeftAsDrawn(ivec2 pixel) {
#ifdef TRANSLUCENT
    return false;
#else
    return luminelLeftAsDrawn(texelFetch(SceneSampler, pixel, 0));
#endif
}

// The color a pixel finishes with: what the pass writes, or for the lights screened in by the blend, what that gives;
// in the second pass, which reads no picture, its light alone, for the blend to screen in.
vec3 finishedColor(Shaded shaded) {
#ifdef LUMINEL_STAND_IN
    return shaded.written;
#else
    return shaded.written + shaded.shown * (1.0 - shaded.written);
#endif
}

// What the light a pixel adds is divided by to be kept at half the resolution, and multiplied by again at each pixel
// taking it: its picture as far as its surface's color follows the picture (luminelPictureShare).
vec3 luminelHalfShare(vec3 shown, float pictureShare) {
    return mix(vec3(1.0), max(shown, vec3(LUMINEL_HALF_LEAST_SHOWN)), pictureShare);
}

// A world axis's number, 1 to 6 for +x, -x, +y, -y, +z and -z, for a normal turned to the world's axes and taken
// wholly for the one nearest it (facesAxis); else 0.
int luminelAxisOf(vec3 worldNormal, bool facesAxis) {
    if (!facesAxis) {
        return 0;
    }
    vec3 extent = abs(worldNormal);
    int axis = 5;
    if (extent.x >= extent.y && extent.x >= extent.z) {
        axis = 1;
    } else if (extent.y >= extent.z) {
        axis = 3;
    }
    if (worldNormal[(axis - 1) / 2] < 0.0) {
        axis += 1;
    }
    return axis;
}

#endif

#ifdef HALF_COMPOSITE
// What HALF_LIGHT kept of every spacing-th pixel of every spacing-th row: the light it adds over luminelHalfShare,
// and in alpha 1 + its axis + its picture share's steps times LUMINEL_HALF_SHARE_CODE + LUMINEL_HALF_OWN_BLOCK_CODE
// on a light's own block; 0 where no light reached it, LUMINEL_HALF_LEFT_CODE where the pass leaves it as drawn.
uniform sampler2D HalfLightSampler;

// How far a pixel may lie off the plane of a kept pixel and still take its light, in blocks, and that much more for
// each block away: clear of a stair's riser, a layer of snow and an item frame on a wall.
const float LUMINEL_HALF_PLANE_LEAST = 0.01;
const float LUMINEL_HALF_PLANE_SHARE = 0.001;
// How far a pixel may lie off the plane of the kept ones round it and take their light with no normal of its own to try
// (sharedFace), in blocks: less than half as high as a carpet, so its side, however few pixels high, takes neither the
// floor's light nor its top's; and how much more by the depth's rounding, for each block away and each the plane passes
// the camera by. Two steps of a 24-bit depth, the game's nearest at 0.05 blocks, move a pixel by 2.4e-6 of its distance
// squared along its line of sight, and off the plane by as much of that as the line leans to it.
const float LUMINEL_SHARED_FACE_LEAST = 0.004;
const float LUMINEL_SHARED_FACE_ROUNDING = 2.5e-6;
// What halfWeight gives for a kept pixel the pixel is shaded whole beside: one on a light's own block, whose faces keep
// their own glow, or one on the pixel's plane facing another axis, a seam running between them.
const float LUMINEL_HALF_WHOLE = -1.0;
// Whether the composite's plane test takes a face near a world axis for a block's, as shade() does where the surface
// grid says so: every one in the first pass, without asking the grid, as an entity's face that near an axis hardly
// moves the plane test; none in the second pass, as shade() takes none there.
#ifdef TRANSLUCENT
const bool LUMINEL_HALF_BLOCK_FACES = false;
#else
const bool LUMINEL_HALF_BLOCK_FACES = true;
#endif
// The depth the composite writes where it leaves a pixel to be shaded whole, and everywhere else it writes, the marks'
// clear: HALF_FILL is drawn only where its quad lies past the first.
const float LUMINEL_HALF_FILL_MARK = 0.0;
const float LUMINEL_HALF_NO_MARK = 1.0;

// How much a kept pixel counts for a pixel at a view-space position with that normal, facing along an axis (0 for
// none, luminelAxisOf): 1 where the kept pixel lies within tolerance of the pixel's plane, facing the same axis or none
// alike, or no light reached it; 0 off that plane; LUMINEL_HALF_WHOLE on a light's own block, or on that plane facing
// another axis. kept is its texel, at its pixel keptPixel. In the second pass one no light reached counts only on
// translucent geometry, as a wall a pane is set in lies in its plane.
float halfWeight(vec4 kept, ivec2 keptPixel, vec3 position, vec3 normal, int axis, float tolerance) {
    int code = int(kept.a + 0.5);
    if (code == LUMINEL_HALF_LEFT_CODE) {
        return 0.0;
    }
    float keptDepth = texelFetch(DepthSampler, keptPixel, 0).r;
    if (keptDepth == intBitsToFloat(Frame[1].x)) {
        return 0.0;
    }
    float offPlane = abs(dot(viewPosition(keptPixel, keptDepth) - position, normal));
    float onPlane = offPlane <= tolerance ? 1.0 : 0.0;
    if (code == 0) {
#ifdef TRANSLUCENT
        if (onPlane > 0.0 && !drawnSince(keptPixel, keptDepth)) {
            return 0.0;
        }
#endif
        return onPlane;
    }
    code -= 1;
    if (code >= LUMINEL_HALF_OWN_BLOCK_CODE) {
        return LUMINEL_HALF_WHOLE;
    }
    if ((code & (LUMINEL_HALF_SHARE_CODE - 1)) != axis) {
        return onPlane > 0.0 ? LUMINEL_HALF_WHOLE : 0.0;
    }
    return onPlane;
}

// A kept pixel's picture share, from its code.
float keptShare(int code) {
    return float(((code - 1) >> LUMINEL_HALF_SHARE_SHIFT) & LUMINEL_HALF_SHARE_MOST) / LUMINEL_HALF_SHARE_STEPS;
}

// The picture a pixel's light at half the resolution is added to, or none in the second pass, screened in by the blend.
vec3 halfShown(ivec2 pixel) {
#ifdef TRANSLUCENT
    return vec3(0.0);
#else
    return texelFetch(SceneSampler, pixel, 0).rgb;
#endif
}

// The finished color of a pixel kept at half the resolution, from its own texel, which holds its light as shaded; let
// go where no light reached it or it is left as drawn.
vec4 keptColor(ivec2 pixel, vec4 kept) {
    int code = int(kept.a + 0.5);
    if (code == 0 || code == LUMINEL_HALF_LEFT_CODE) {
        discard;
    }
    vec3 shown = halfShown(pixel);
    return vec4(shown + kept.rgb * luminelHalfShare(shown, keptShare(code)), 1.0);
}

// How much a kept pixel round a pixel counts, by how near it lies: bilinear, in whole numbers, so at a spacing of 2 all
// round a pixel weigh alike, by a power of two, exactly. It is offset from the pixel's base, past from it, in pixels.
float keptNear(ivec2 offset, ivec2 past) {
    int spacing = luminelSpacing();
    ivec2 near = abs(spacing * (1 - offset) - past);
    return float(near.x * near.y);
}

#ifndef TRANSLUCENT
// Whether every kept pixel round a pixel was lit facing one world axis, none on a light's own block, and lies on that
// face's plane through the pixel (LUMINEL_SHARED_FACE_LEAST), as on most of a wall or floor: light is then what they
// give it, shown its picture, and its normal is not rebuilt from the depths round it. So a pixel of something else that
// close to the plane, at the foot of a stem or a post or by an edge, takes the face's light. Not on the screen's
// border, where a rebuilt normal mirrors the neighbor missing (normalAt). base, past and keptSize are as for keptLit.
bool sharedFace(ivec2 pixel, ivec2 base, ivec2 past, ivec2 keptSize, vec3 position, out vec3 shown, out vec3 light) {
    shown = vec3(0.0);
    light = vec3(0.0);
    // The one at base is always there.
    int first = int(texelFetch(HalfLightSampler, base, 0).a + 0.5) - 1;
    int axis = first & (LUMINEL_HALF_SHARE_CODE - 1);
    if (first < 0 || first >= LUMINEL_HALF_OWN_BLOCK_CODE || axis == 0 || any(equal(pixel, ivec2(0)))
        || any(equal(pixel, ivec2(screenSize()) - 1))) {
        return false;
    }
    vec3 face = vec3(0.0);
    face[(axis - 1) / 2] = 1.0;
    vec3 normal = face * mat3(luminelViewToWorld());
    float tolerance = LUMINEL_SHARED_FACE_LEAST
        + LUMINEL_SHARED_FACE_ROUNDING * length(position) * abs(dot(position, normal));
    shown = halfShown(pixel);
    float weight = 0.0;
    for (int at = 0; at < 4; at++) {
        ivec2 offset = ivec2(at % 2, at / 2);
        ivec2 kept = base + offset;
        if (all(lessThanEqual(offset, past))) {
            // Past the target's last ones a seam may run with none kept beyond it to tell.
            if (any(greaterThanEqual(kept, keptSize))) {
                return false;
            }
            vec4 texel = texelFetch(HalfLightSampler, kept, 0);
            int code = int(texel.a + 0.5) - 1;
            ivec2 keptPixel = kept * luminelSpacing();
            vec3 apart = viewPosition(keptPixel, texelFetch(DepthSampler, keptPixel, 0).r) - position;
            if (code < 0 || code >= LUMINEL_HALF_OWN_BLOCK_CODE || (code & (LUMINEL_HALF_SHARE_CODE - 1)) != axis
                || abs(dot(apart, normal)) > tolerance) {
                return false;
            }
            float counts = keptNear(offset, past);
            light += counts * texel.rgb * luminelHalfShare(shown, keptShare(code + 1));
            weight += counts;
        }
    }
    light /= weight;
    return true;
}
#endif

// Whether a kept pixel round a pixel was lit; where none was, nothing adds. Those round it are base and, on an axis the
// pixel lies past base on, the next; past, in pixels, is how far. The target's last ones may have none after them.
bool keptLit(ivec2 base, ivec2 past, ivec2 keptSize) {
    for (int at = 0; at < 4; at++) {
        ivec2 offset = ivec2(at % 2, at / 2);
        if (all(lessThanEqual(offset, past)) && all(lessThan(base + offset, keptSize))) {
            int code = int(texelFetch(HalfLightSampler, base + offset, 0).a + 0.5);
            if (code != 0 && code != LUMINEL_HALF_LEFT_CODE) {
                return true;
            }
        }
    }
    return false;
}

#ifdef TRANSLUCENT
// Whether any of those kept pixels counts for a pixel at a view-space position with that normal, facing along an
// axis (halfWeight), none lit: the pixel is then let go, as nothing adds, rather than shaded whole.
bool keptCounts(ivec2 base, ivec2 past, ivec2 keptSize, vec3 position, vec3 normal, int axis, float tolerance) {
    for (int at = 0; at < 4; at++) {
        ivec2 offset = ivec2(at % 2, at / 2);
        if (all(lessThanEqual(offset, past)) && all(lessThan(base + offset, keptSize))) {
            if (halfWeight(vec4(0.0), (base + offset) * luminelSpacing(), position, normal, axis, tolerance) > 0.0) {
                return true;
            }
        }
    }
    return false;
}
#endif

#ifdef OWN_SKIP
// Whether shade() writes a pixel as shown: on a light's own block, by shade()'s normal, where every light its cell
// holds stands in, none aboard a ship, so none adds. The words go first and fail at the first light not standing in.
bool shownAsIs(ivec2 pixel, float depth, vec3 position, mat4 viewToWorld) {
    if (!ownSkipped() || luminelAboardSources()) {
        return false;
    }
    LuminelLightWords lights = luminelLightsAt(position);
    for (int word = 0; word < luminelWords(); word++) {
        if (wordSkipping(lights, word, 0, true) != 0) {
            return false;
        }
    }
    bool facesAxis;
    vec3 normal = shadingNormal(pixel, depth, position, viewToWorld, luminelMayBeBlockFace(position, viewToWorld,
        intBitsToFloat(Frame[6].xyz), intBitsToFloat(Frame[7].xyz)), facesAxis);
    return onLightsOwnBlock(position, normal, viewToWorld);
}
#endif

// A pixel's finished color, or in the second pass the light screened into it: a kept pixel's from its own texel, any
// other's from the kept pixels round it on its own surface, each one's light shared out by its picture; its picture as
// it is, left to the fill (fill), where none lies on its surface or one makes it shade whole (halfWeight); let go where
// none adds, with OWN_SKIP where the fill would write it as shown (shownAsIs), or in the second pass where nothing was
// drawn since the depth's copy.
vec4 composite(ivec2 pixel, out bool fill) {
    fill = false;
    float depth = texelFetch(DepthSampler, pixel, 0).r;
    if (depth == intBitsToFloat(Frame[1].x)) {
        discard;
    }
#ifdef TRANSLUCENT
    if (!drawnSince(pixel, depth)) {
        discard;
    }
#endif
    // Divided in floats, as a GPU is slow at dividing ints: a pixel's middle lies clear of every whole number.
    int spacing = luminelSpacing();
    ivec2 base = ivec2((vec2(pixel) + 0.5) * (1.0 / float(spacing)));
    ivec2 past = pixel - base * spacing;
    if (all(equal(past, ivec2(0)))) {
        return keptColor(pixel, texelFetch(HalfLightSampler, base, 0));
    }
    vec3 position = viewPosition(pixel, depth);
    ivec2 keptSize = textureSize(HalfLightSampler, 0);
#ifndef TRANSLUCENT
    vec3 faceShown;
    vec3 faceLight;
    if (sharedFace(pixel, base, past, keptSize, position, faceShown, faceLight)) {
        if (all(equal(faceLight, vec3(0.0))) || halfLeftAsDrawn(pixel)) {
            discard;
        }
        return vec4(faceShown + faceLight, 1.0);
    }
#endif
    bool lit = keptLit(base, past, keptSize);
    // Before the normal: with no kept pixel round it lit nothing adds, and with no light in its tile and bin, or its
    // cell where cut, the fill finds none.
    if (!lit && !luminelAnyLight(luminelLightsAt(position), 0) || halfLeftAsDrawn(pixel)) {
        discard;
    }
    mat4 viewToWorld = luminelViewToWorld();
    bool facesAxis;
    vec3 normal = shadingNormal(pixel, depth, position, viewToWorld, LUMINEL_HALF_BLOCK_FACES, facesAxis);
    int axis = luminelAxisOf(mat3(viewToWorld) * normal, facesAxis);
    float tolerance = LUMINEL_HALF_PLANE_LEAST + LUMINEL_HALF_PLANE_SHARE * length(position);
#ifdef TRANSLUCENT
    if (!lit) {
        fill = !keptCounts(base, past, keptSize, position, normal, axis, tolerance);
        if (!fill) {
            discard;
        }
        return vec4(0.0, 0.0, 0.0, 1.0);
    }
#endif
    vec3 shown = halfShown(pixel);
    vec3 light = vec3(0.0);
    float weight = 0.0;
    bool whole = false;
    for (int at = 0; at < 4; at++) {
        ivec2 offset = ivec2(at % 2, at / 2);
        ivec2 kept = base + offset;
        if (all(lessThanEqual(offset, past)) && all(lessThan(kept, keptSize))) {
            vec4 texel = texelFetch(HalfLightSampler, kept, 0);
            float counts = halfWeight(texel, kept * spacing, position, normal, axis, tolerance);
            whole = whole || counts < 0.0;
            counts = max(counts, 0.0) * keptNear(offset, past);
            light += counts * texel.rgb * luminelHalfShare(shown, keptShare(int(texel.a + 0.5)));
            weight += counts;
        }
    }
    if (whole || weight <= 0.0) {
#ifdef OWN_SKIP
        if (shownAsIs(pixel, depth, position, viewToWorld)) {
            discard;
        }
#endif
        // Left as shown for the fill, which reads the scene again: the composite writes color alone, so a particle's
        // alpha mark survives and the fill does not light it twice.
        fill = true;
        return vec4(shown, 1.0);
    }
    if (all(equal(light, vec3(0.0)))) {
        discard;
    }
    return vec4(shown + light / weight, 1.0);
}
#endif

void main() {
#ifdef HALF_COMPOSITE
    bool fill;
    fragColor = composite(ivec2(gl_FragCoord.xy), fill);
#ifdef TRANSLUCENT
    // The second pass's shading holds few enough registers to fill its own pixels in, in the one pass.
    if (fill) {
        fragColor = vec4(shade(ivec2(gl_FragCoord.xy)).written, 1.0);
    }
#else
    gl_FragDepth = fill ? LUMINEL_HALF_FILL_MARK : LUMINEL_HALF_NO_MARK;
#endif
#else
#ifdef HALF_FILL
    fragColor = vec4(finishedColor(shade(ivec2(gl_FragCoord.xy))), 1.0);
#else
#ifdef HALF_LIGHT
    ivec2 pixel = ivec2(gl_FragCoord.xy) * luminelSpacing();
    if (halfLeftAsDrawn(pixel)) {
        fragColor = vec4(0.0, 0.0, 0.0, float(LUMINEL_HALF_LEFT_CODE));
        return;
    }
    Shaded shaded = shade(pixel);
    int shareSteps = int(round(shaded.pictureShare * LUMINEL_HALF_SHARE_STEPS));
    float roundedShare = float(shareSteps) / LUMINEL_HALF_SHARE_STEPS;
    vec3 light = (finishedColor(shaded) - shaded.shown) / luminelHalfShare(shaded.shown, roundedShare);
    int axis = luminelAxisOf(mat3(luminelViewToWorld()) * shaded.normal, shaded.facesAxis);
    int ownBlock = 0;
    if (shaded.onLightsBlock) {
        ownBlock = LUMINEL_HALF_OWN_BLOCK_CODE;
    }
    int code = 1 + axis + LUMINEL_HALF_SHARE_CODE * shareSteps + ownBlock;
    fragColor = vec4(light, float(code));
#else
    fragColor = vec4(shade(ivec2(gl_FragCoord.xy)).written, 1.0);
#endif
#endif
#endif
}
