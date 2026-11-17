// The depth renderer's light shader, the same on every version. Each tree's fragment shader imports lighting.glsl,
// depth_lights_inputs.glsl, occlusion.glsl and game_light.glsl, defines luminelLightmapColour and luminelFog, declares
// inverseProjection and fragColor, then imports this. MAX_LIGHTS is the room in the lights' block; LUMINEL_SHIP_SHADOWS
// with MAX_SHIP_SHADOWS reads Sable's ships' shadows; STAND_IN, for a frame with a light standing in for its block's
// game light, writes the finished colour unblended (see main); TRANSLUCENT is the second pass, over the translucent
// geometry drawn since the first, read with DepthBeforeSampler.
//
// A pixel's view-space position comes back from its depth; it tries the lights reaching round the camera and those its
// tile lists, is let go if none reaches it, and otherwise rebuilds its normal once. Each light takes on the surface's
// colour, grows by the headroom the surface had filled and is screened into the lights before it, as the blend (ONE,
// ONE_MINUS_SRC_COLOR) screens them into the scene; a light with shadows is first dimmed by its visibility volume.
//
// Veil rewrites 1.21.1's core shaders (AGENTS.md): no function declared without its body, no while loop, no increment
// as a statement of its own, no early return from a void function, and every uniform block rows of ints or floats,
// floats read from the ints' bits.

// Rows of four ints in the frame's block, in a light's shadow entry and in a ship entry.
#define FRAME_ROWS 12
#define SHADOW_ROWS 3
#define SHIP_SHADOW_ROWS 6

layout(std140) uniform LuminelFrame {
    // Rows, floats unless marked: 0 the screen's size in pixels, the light count (int), 1 for zero-to-one depth (int);
    // 1 the depth where nothing was drawn (1, or 0 reversed), 1 when a light has shadows, 1 when the game's fog lies
    // over the scene, the mask's place in the volumes' texture, x | y << 16 (ints); 2-5 the columns of the matrix
    // from view space to world relative to the camera; 6 the camera within its block, the dimension's down-facing shade; 7 the camera's block modulo the game light grid's
    // edge, the up-facing shade; 8 the tiles' rectangle of view slopes; 9 the rectangle holding every listed light;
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

vec2 screenSize() {
    return intBitsToFloat(Frame[0].xy);
}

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

#ifdef TRANSLUCENT
// How much of a light a translucent surface takes, as the pass cannot tell how much of the picture there is the
// surface and how much the lit floor behind it.
const float LUMINEL_TRANSLUCENT_STRENGTH = 0.4;
// The least a translucent surface lies before what was drawn behind it, in blocks: nearer is a block's outline or a
// decal on it, drawn a hair before the surface, and keeps the surface's light.
const float LUMINEL_TRANSLUCENT_LEAST_GAP = 1.0 / 32.0;
#endif

// How far the game's fog hides a pixel for no light to be worked out there.
const float LUMINEL_FOGGED = 0.99;

// What a pixel showed before the game's fog, given the fog's colour and how far it hides the pixel (luminelFog).
vec3 unfogged(vec3 shown, vec4 fog) {
    return clamp((shown - fog.rgb * fog.a) / (1.0 - fog.a), 0.0, 1.0);
}

// A pixel as its lights are added to it one by one.
struct Lit {
    vec3 position;
    vec3 normal;
    // What the pixel showed before any light, the game's fog taken out.
    vec3 scene;
    LuminelVolumePlace volumePlace;
    // The first lights of the lights' block that may be shadowed there, a bit each (luminelMayBeShadowed).
    int mayBeShadowed;
    // The game's light on the surface from the grid for no light, the grid's weight there and the face's shade, read
    // once a pixel.
    vec4 fromGrid;
    float near;
    float faceShade;
    // The own colour of the pixel's block, read as its first light is added (blockOf).
    LuminelBlock block;
    // The game's light the last light hung in (its colour's w, below 0 before any) and luminelSurface for it, worked
    // out again only as that changes: lights crowding a pixel mostly hang in the same light.
    float hangsIn;
    vec3 surface;
    // luminelNearSource of that surface.
    vec2 nearSource;
    // What the lights are screened into: the scene, less stand-in blocks' game light as far as their lights cover it.
    vec3 base;
    // The lights so far, summed, and the sum of their fourth powers (luminelTogether).
    vec3 light;
    vec3 fourths;
};

// Reads the game's light on a pixel's surface from the grid, once a pixel; each light takes its own from it
// (luminelGameLightUnder).
void readGameLight(inout Lit lit, mat4 viewToWorld) {
    vec3 worldNormal = mat3(viewToWorld) * lit.normal;
    vec3 gridPlace = luminelGridPlace(lit.position + lit.normal * LUMINEL_GAME_LIGHT_LIFT, viewToWorld,
        intBitsToFloat(Frame[6].xyz));
    vec2 faceShades = vec2(intBitsToFloat(Frame[6].w), intBitsToFloat(Frame[7].w));
    lit.fromGrid = luminelGameLightAt(lit.position, worldNormal, gridPlace, intBitsToFloat(Frame[7].xyz), vec3(0.0),
        false, faceShades);
    lit.near = luminelGameLightNear(lit.position);
    lit.faceShade = luminelFaceShade(worldNormal, faceShades.x, faceShades.y);
}

vec3 viewPosition(ivec2 pixel, float depth) {
    return luminelViewPosition((vec2(pixel) + 0.5) / screenSize(), depth, inverseProjection, Frame[0].w != 0);
}

// A pixel's view-space position from its depth; a pixel off the screen takes its nearest edge's.
vec3 viewPosition(ivec2 pixel) {
    ivec2 clamped = clamp(pixel, ivec2(0), ivec2(screenSize()) - 1);
    return viewPosition(clamped, texelFetch(DepthSampler, clamped, 0).r);
}

// The normal of the surface at a pixel, from its neighbours' positions.
vec3 normalAt(ivec2 pixel, vec3 position) {
    return luminelNormal(position, viewPosition(pixel + ivec2(-1, 0)), viewPosition(pixel + ivec2(1, 0)),
        viewPosition(pixel + ivec2(0, -1)), viewPosition(pixel + ivec2(0, 1)));
}

// Whether a light of the lights' block can add anything, or standing in recolour anything, at a view-space position.
bool reaches(int light, vec3 position) {
#ifdef STAND_IN
    if (luminelStandsIn(Lights[light * 4 + 2])) {
        return luminelStandInReaches(position, Lights[light * 4], Lights[light * 4 + 1], Lights[light * 4 + 3]);
    }
#endif
    return luminelReachesInCone(position, Lights[light * 4], Lights[light * 4 + 1], Lights[light * 4 + 3]);
}

// The light a tile's entry names, by its place in the lights' block.
int listedLight(int entry) {
    return luminelListedLight(texelFetch(TileSampler, luminelTileTexel(entry), 0));
}

// The way from a pixel to the nearest point of a light's stretch.
vec3 toNearest(int light, Lit lit) {
    vec3 toStart = Lights[light * 4].xyz - lit.position;
    vec3 along = Lights[light * 4 + 1].xyz - Lights[light * 4].xyz;
    return toStart + along * luminelAlongStretch(toStart, along, dot(along, along));
}

// How much of its colour a light delivers to a pixel before the surface's colour: its shading and cone, dimmed by its
// shadows, read only where it gives something; distanceSquared is given the squared distance to its stretch.
float delivery(int light, Lit lit, out float distanceSquared) {
#ifdef TRANSLUCENT
    // Light passes through a translucent surface, so it is lit from behind as from before.
    vec3 normal = dot(lit.normal, toNearest(light, lit)) < 0.0 ? -lit.normal : lit.normal;
#else
    vec3 normal = lit.normal;
#endif
    float share = luminelShadeInConeMeasured(lit.position, normal, Lights[light * 4], Lights[light * 4 + 1],
        vec4(1.0), Lights[light * 4 + 3], distanceSquared).r;
    if (Frame[1].y != 0 && share > 0.0
        && (light >= LUMINEL_MASK_LIGHTS || ((lit.mayBeShadowed >> light) & 1) != 0)) {
        vec3 delivered = Lights[light * 4 + 2].rgb * share;
        float seen = luminelVolumeVisibility(lit.volumePlace, delivered, shadowOf(light));
#ifdef LUMINEL_SHIP_SHADOWS
        seen *= shipVisibility(lit.volumePlace, delivered, Shadows[light * SHADOW_ROWS + 2].w);
#endif
        share *= seen;
    }
    return share;
}

// The light a light delivers to a pixel before the surface's colour (delivery).
vec3 delivered(int light, Lit lit, out float distanceSquared) {
    return Lights[light * 4 + 2].rgb * delivery(light, lit, distanceSquared);
}

float distanceSquaredTo(int light, Lit lit) {
    vec3 toLight = toNearest(light, lit);
    return dot(toLight, toLight);
}

#ifndef TRANSLUCENT
// The own colour of the block of a pixel at a view-space position, showing scene: read as its first light is added.
LuminelBlock blockOf(vec3 position, vec3 normal, vec3 scene) {
    mat4 viewToWorld = mat4(intBitsToFloat(Frame[2]), intBitsToFloat(Frame[3]), intBitsToFloat(Frame[4]),
        intBitsToFloat(Frame[5]));
    return luminelBlockColour(position, normal, scene, viewToWorld, intBitsToFloat(Frame[6].xyz),
        intBitsToFloat(Frame[7].xyz));
}
#endif

// Adds what a light gives a pixel's surface: colour its colour vec4, one what it delivers at distanceSquared.
void screenIn(vec4 colour, vec3 one, float distanceSquared, inout Lit lit) {
#ifdef TRANSLUCENT
    // The picture there is the surface over the lit floor behind it, so no surface colour is read from it.
    vec3 grown = min(one * LUMINEL_TRANSLUCENT_STRENGTH, vec3(1.0));
#else
    if (colour.w != lit.hangsIn) {
        if (lit.hangsIn < 0.0) {
            lit.block = blockOf(lit.position, lit.normal, lit.scene);
        }
        lit.hangsIn = colour.w;
        vec3 hanging = texelFetch(LightmapSampler, luminelGameLightTexel(colour), 0).rgb;
        vec4 gameLight = luminelGameLightUnder(lit.fromGrid, lit.near, lit.faceShade, hanging,
            luminelAboardShip(colour));
        lit.surface = luminelSurface(lit.scene, gameLight.rgb, gameLight.a, lit.block);
        lit.nearSource = luminelNearSource(lit.surface);
    }
    vec3 onSurface = luminelOnSurface(one, lit.surface, lit.nearSource, distanceSquared);
    vec3 grown = luminelHeadroomBoost(onSurface, lit.base, LUMINEL_HEADROOM_BOOST);
#endif
    vec3 squared = grown * grown;
    lit.light += grown;
    lit.fourths += squared * squared;
}

// Adds a light's delivery to a pixel, letting go one that delivers nothing there.
void addLight(int light, vec3 one, float distanceSquared, inout Lit lit) {
    if (max(max(one.r, one.g), one.b) > 0.0) {
        screenIn(Lights[light * 4 + 2], one, distanceSquared, lit);
    }
}

#ifdef STAND_IN
// How many lights standing in keep their delivery once shaded for the sum, so adding them shades none twice; any
// beyond are shaded again. Kept four to a vector: an array indexed at run time sits in slower memory and costs more
// than shading twice.
const int STAND_IN_KEPT = 16;
// The square of a distance, in blocks, that no light in a pixel's own block lies beyond: two blocks.
const float IN_BLOCK_SQUARED = 4.0;

// The lights standing in at a pixel, summed: each hue by how far it reaches, with the weights' sum, and the share of
// the game's light none recolours; how far those hues are the game's block light's, and that light's hue; what they
// deliver, shaded until it replaces the blocks' light, the first STAND_IN_KEPT kept; where the pixel lies in its
// surface's block (luminelFromFaceBlock), and whether a light standing in was found to lie in it.
struct StandIn {
    vec3 tint;
    float weight;
    float unrecoloured;
    float like;
    vec4 gameHue;
    vec3 direct;
    vec4 kept0;
    vec4 kept1;
    vec4 kept2;
    vec4 kept3;
    int shaded;
    vec3 fromFaceBlock;
    bool onLightsBlock;
};

// Adds how far a light reaches to the sum, as far as it stands in: by distance and cone alone, as the game's light is
// there whatever stands between or faces.
void reachStandIn(int light, Lit lit, inout StandIn sum) {
    vec4 colour = Lights[light * 4 + 2];
    if (luminelStandsIn(colour)) {
        vec3 toLight = toNearest(light, lit);
        float strength = max(max(colour.r, colour.g), colour.b);
        float reached = min(1.0, LUMINEL_STAND_IN_REACHED
            * luminelFalloff(dot(toLight, toLight), Lights[light * 4].w))
            * min(1.0, LUMINEL_STAND_IN_STRENGTH * strength) * luminelStandInShare(colour)
            * luminelConeShare(lit.position, Lights[light * 4], Lights[light * 4 + 1], Lights[light * 4 + 3]);
        vec3 hue = colour.rgb / max(strength, 1e-4);
        sum.tint += hue * reached;
        sum.weight += reached;
        sum.like += luminelLikeGameLight(hue) * reached;
        sum.unrecoloured *= 1.0 - reached;
    }
}

// Keeps the delivery of the light shaded next, among the first STAND_IN_KEPT.
void keepShaded(inout StandIn sum, float delivers) {
    int at = sum.shaded;
    if (at < 4) {
        sum.kept0[at] = delivers;
    } else if (at < 8) {
        sum.kept1[at - 4] = delivers;
    } else if (at < 12) {
        sum.kept2[at - 8] = delivers;
    } else if (at < STAND_IN_KEPT) {
        sum.kept3[at - 12] = delivers;
    }
}

// The delivery kept for the light shaded at `at`, counted from 0.
float keptDelivery(StandIn sum, int at) {
    if (at < 4) {
        return sum.kept0[at];
    }
    if (at < 8) {
        return sum.kept1[at - 4];
    }
    return at < 12 ? sum.kept2[at - 8] : sum.kept3[at - 12];
}

// Adds a standing-in light's own delivery to the sum, as far as it stands in: facing, cone and shadow counted.
void shadeStandIn(int light, Lit lit, inout StandIn sum) {
    vec4 colour = Lights[light * 4 + 2];
    if (luminelStandsIn(colour)) {
        float distanceSquared;
        float delivers = delivery(light, lit, distanceSquared);
        sum.direct += colour.rgb * delivers * luminelStandInShare(colour);
        keepShaded(sum, delivers);
        sum.shaded += 1;
    }
}

// delivered, but a light standing in shows in its colour there (luminelStandInColour), reuses its kept delivery, and
// gives nothing on a face of a block a light standing in lies in.
vec3 deliveredOnce(int light, Lit lit, StandIn sum, inout int at, out float distanceSquared) {
    vec4 colour = Lights[light * 4 + 2];
    if (!luminelStandsIn(colour)) {
        return delivered(light, lit, distanceSquared);
    }
    if (sum.onLightsBlock) {
        distanceSquared = 0.0;
        return vec3(0.0);
    }
    at += 1;
    vec3 shown = luminelStandInColour(colour, sum.gameHue);
    if (at > sum.shaded || at > STAND_IN_KEPT) {
        return shown * delivery(light, lit, distanceSquared);
    }
    distanceSquared = distanceSquaredTo(light, lit);
    return shown * keptDelivery(sum, at - 1);
}

// Reads both grids once (luminelStandInLight), shades the lights standing in from the first in reach until they deliver
// enough to replace their blocks' light, then sets the base the lights are screened into (luminelStandInBase). Only
// where they deliver too little is each light's reach summed (reachStandIn), to recolour what is left of that light.
void standInBase(inout Lit lit, inout StandIn sum, int nearby, int roundCamera, int entry, int lastEntry,
    mat4 viewToWorld) {
    vec3 worldNormal = mat3(viewToWorld) * lit.normal;
    vec3 gridPlace = luminelGridPlace(lit.position + lit.normal * LUMINEL_GAME_LIGHT_LIFT, viewToWorld,
        intBitsToFloat(Frame[6].xyz));
    vec2 faceShades = vec2(intBitsToFloat(Frame[6].w), intBitsToFloat(Frame[7].w));
    LuminelGameLights gameLight = luminelStandInLight(lit.position, worldNormal, gridPlace,
        intBitsToFloat(Frame[7].xyz), faceShades);
    lit.fromGrid = gameLight.fromGrid;
    lit.near = luminelGameLightNear(lit.position);
    lit.faceShade = luminelFaceShade(worldNormal, faceShades.x, faceShades.y);
    float enough = luminelStandInEnough(gameLight, lit.faceShade);
    for (int at = nearby; at < roundCamera && luminelBrightest(sum.direct) < enough; at++) {
        shadeStandIn(at, lit, sum);
    }
    for (int at = entry; at < lastEntry && luminelBrightest(sum.direct) < enough; at++) {
        shadeStandIn(listedLight(at), lit, sum);
    }
    sum.gameHue = luminelStandInGameHue(gameLight);
    vec3 tint = vec3(1.0);
    float recoloured = 0.0;
    if (luminelBrightest(sum.direct) < enough) {
        for (int at = nearby; at < roundCamera; at++) {
            reachStandIn(at, lit, sum);
        }
        for (int at = entry; at < lastEntry; at++) {
            reachStandIn(listedLight(at), lit, sum);
        }
        if (sum.weight > 0.0) {
            tint = luminelStandInHue(sum.tint / sum.weight, sum.like / sum.weight, sum.gameHue);
            recoloured = 1.0 - sum.unrecoloured;
        }
    }
    lit.base = luminelStandInBase(lit.scene, gameLight, lit.faceShade, sum.direct, tint, recoloured);
}

// Whether a light of the lights' block, standing in, lies in the block of the pixel's surface, distanceSquared from
// the pixel as deliveredOnce gave it; toWorld turns view space to world axes.
bool inLightsBlock(int light, Lit lit, StandIn sum, float distanceSquared, mat3 toWorld) {
    return !sum.onLightsBlock && distanceSquared < IN_BLOCK_SQUARED && luminelStandsIn(Lights[light * 4 + 2])
        && luminelInFaceBlock(sum.fromFaceBlock, toNearest(light, lit), toWorld);
}

// Adds every light from the first in reach on (nearby, entry) to a pixel, unless one standing in turns out to lie in
// the block of the pixel's surface: true then, the pixel left part done.
bool addLights(inout Lit lit, StandIn sum, int nearby, int roundCamera, int entry, int lastEntry, mat3 toWorld) {
    int kept = 0;
    float distanceSquared;
    for (; nearby < roundCamera; nearby++) {
        vec3 one = deliveredOnce(nearby, lit, sum, kept, distanceSquared);
        if (inLightsBlock(nearby, lit, sum, distanceSquared, toWorld)) {
            return true;
        }
        addLight(nearby, one, distanceSquared, lit);
    }
    for (; entry < lastEntry; entry++) {
        int light = listedLight(entry);
        vec3 one = deliveredOnce(light, lit, sum, kept, distanceSquared);
        if (inLightsBlock(light, lit, sum, distanceSquared, toWorld)) {
            return true;
        }
        addLight(light, one, distanceSquared, lit);
    }
    return false;
}
#endif

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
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
#endif
    // The pixel's tile's entries, the first to one before the second: none outside the listed lights.
    ivec2 listed = ivec2(0);
    if (luminelInSlopes(position, intBitsToFloat(Frame[9]))) {
        int tile = luminelTile(position, intBitsToFloat(Frame[8]), Frame[10].xy);
        listed = luminelTileList(texelFetch(TileSampler, luminelTileTexel(tile), 0), Frame[10].w);
    }
    // The first light in reach, round the camera and then listed.
    int roundCamera = Frame[10].z;
    int nearby = 0;
    for (; nearby < roundCamera; nearby++) {
        if (reaches(nearby, position)) {
            break;
        }
    }
    int entry = listed.x;
    if (nearby == roundCamera) {
        for (; entry < listed.y; entry++) {
            if (reaches(listedLight(entry), position)) {
                break;
            }
        }
        if (entry == listed.y) {
            discard;
        }
    }
    mat4 viewToWorld = mat4(intBitsToFloat(Frame[2]), intBitsToFloat(Frame[3]), intBitsToFloat(Frame[4]),
        intBitsToFloat(Frame[5]));
    // The game fogged the surface with whatever light it showed, so the lights are worked out on the scene without
    // its fog and fogged as the surface was; a pixel the fog hides takes none.
    vec4 fog = vec4(0.0);
    if (Frame[1].z != 0) {
        fog = luminelFog(mat3(viewToWorld) * position);
        if (fog.a >= LUMINEL_FOGGED) {
            discard;
        }
    }
#ifdef TRANSLUCENT
    vec3 shown = vec3(0.0);
#else
    vec3 shown = texelFetch(SceneSampler, pixel, 0).rgb;
#endif
    Lit lit;
    lit.position = position;
    lit.normal = normalAt(pixel, position);
    lit.scene = fog.a > 0.0 ? unfogged(shown, fog) : shown;
    lit.volumePlace = luminelVolumePlace(position, lit.normal, viewToWorld, intBitsToFloat(Frame[6].xyz));
    lit.mayBeShadowed = Frame[1].y != 0 ? luminelMayBeShadowed(lit.volumePlace, Frame[11], Frame[1].w) : 0;
    lit.hangsIn = -1.0;
    lit.surface = vec3(1.0);
    lit.nearSource = vec2(0.0, 1.0);
    lit.light = vec3(0.0);
    lit.fourths = vec3(0.0);
    lit.base = lit.scene;
#ifdef STAND_IN
    // A pixel with a light standing in among its lights reads both grids and shades those lights, each once unless
    // more than STAND_IN_KEPT were.
    StandIn sum;
    sum.tint = vec3(0.0);
    sum.weight = 0.0;
    sum.unrecoloured = 1.0;
    sum.like = 0.0;
    sum.gameHue = vec4(0.0);
    sum.direct = vec3(0.0);
    sum.shaded = 0;
    sum.fromFaceBlock = luminelFromFaceBlock(position, lit.normal, viewToWorld, intBitsToFloat(Frame[6].xyz));
    sum.onLightsBlock = false;
    mat3 toWorld = mat3(viewToWorld);
    bool standIns = false;
    for (int at = nearby; at < roundCamera && !standIns; at++) {
        standIns = luminelStandsIn(Lights[at * 4 + 2]);
    }
    for (int at = entry; at < listed.y && !standIns; at++) {
        standIns = luminelStandsIn(Lights[listedLight(at) * 4 + 2]);
    }
    Lit unlit = lit;
    if (standIns) {
        standInBase(lit, sum, nearby, roundCamera, entry, listed.y, viewToWorld);
    } else {
        readGameLight(lit, viewToWorld);
    }
    // A face of a block a light standing in lies in shows the block's own glow, which no light standing in changes:
    // found as the lights are added, such a pixel is lit again from the start without them.
    if (addLights(lit, sum, nearby, roundCamera, entry, listed.y, toWorld)) {
        lit = unlit;
        readGameLight(lit, viewToWorld);
        sum.onLightsBlock = true;
        addLights(lit, sum, nearby, roundCamera, entry, listed.y, toWorld);
    }
#else
#ifndef TRANSLUCENT
    readGameLight(lit, viewToWorld);
#endif
    float distanceSquared;
    for (; nearby < roundCamera; nearby++) {
        vec3 one = delivered(nearby, lit, distanceSquared);
        addLight(nearby, one, distanceSquared, lit);
    }
    for (; entry < listed.y; entry++) {
        int light = listedLight(entry);
        vec3 one = delivered(light, lit, distanceSquared);
        addLight(light, one, distanceSquared, lit);
    }
#endif

    vec3 mixed = luminelTogether(lit.light, lit.fourths);
    float clear = 1.0 - fog.a;
#ifdef STAND_IN
    // Unblended: the base with the lights screened in, as the blend would, the change let through the fog.
    vec3 lighted = lit.base + mixed * (1.0 - lit.base);
    fragColor = vec4(shown + (lighted - lit.scene) * clear, 1.0);
#else
#ifdef TRANSLUCENT
    // Screened into the picture as it is, as far as the fog lets the surface through.
    fragColor = vec4(mixed * clear, 1.0);
#else
    // Screened into what the fog left of the scene, the lights add what they add to it unfogged, let through the fog.
    vec3 screened = mixed * (1.0 - lit.scene) * clear / max(1.0 - shown, vec3(1e-4));
    fragColor = vec4(fog.a > 0.0 ? min(mixed, screened) : mixed, 1.0);
#endif
#endif
}
