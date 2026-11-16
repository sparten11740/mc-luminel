// The depth renderer's light shader, the same on every version: each tree's fragment shader imports
// luminel:lighting.glsl, luminel:depth_lights_inputs.glsl, luminel:occlusion.glsl and luminel:game_light.glsl, defines
// luminelLightmapColour as its version reads the lightmap, declares inverseProjection (in) and fragColor (out), and
// imports this. MAX_LIGHTS is the room in the lights' block; LUMINEL_SHIP_SHADOWS, with MAX_SHIP_SHADOWS, has the
// shadows of Sable's ships read too; STAND_IN is the shader for a frame with a light standing in for its block's game
// light, which writes the finished colour unblended (see main).
//
// It lights the world from its depth alone, with one quad over the part of the screen the lights reach: each pixel's
// view-space position comes back from its depth and the game's projection, inverted in the vertex shader, and tells
// which lights to try: those reaching round the camera, the first in the lights' block, and those its tile lists
// (render.TiledLights). A pixel none of them reaches is let go before anything more is done; the rest take their
// normal from their neighbours' positions, once however many lights crowd them. Each light takes on the surface's own
// colour, found by taking the game's own light on the surface out of the scene (luminel:game_light.glsl), is grown by
// the share of the headroom the surface had filled and screened into the lights before it, as the blend (ONE,
// ONE_MINUS_SRC_COLOR) screens them all into the scene. A light with shadows is first dimmed by its visibility volume
// (luminel:occlusion.glsl).
//
// It is written for Veil, which reads every core shader of 1.21.1's, writes it out again and links it (AGENTS.md,
// Veil and the 1.21.1 shaders): no function is declared without its body, no while loop, no increment as a statement
// of its own, no early return from a function without a value, and every uniform block is rows of ints or floats, in
// the bytes LightBlocks and VisibilityVolumes write, their floats taken from the ints' bits.

// How many rows of four ints the frame's block holds, a light's entry in the shadows' block, and in the ships'.
#define FRAME_ROWS 11
#define SHADOW_ROWS 3
#define SHIP_SHADOW_ROWS 6

layout(std140) uniform LuminelFrame {
    // Row 0: the screen's size in pixels, two floats; how many lights the lights' block holds; and 1 when the depth
    // buffer holds clip-space depth as it is (zero-to-one depth), 0 when OpenGL moved it from -1..1. Row 1: the depth
    // where nothing was drawn and nothing is lit, a float: 1, or 0 where the game draws depth reversed; then 1 when a
    // light of the frame has shadows, 0 when none has and no entry of the shadows' blocks is read. Rows 2 to 5: the
    // columns of the matrix taking view space back to world positions relative to the camera, and row 6 where in its
    // block the camera is, floats, for reading the visibility volumes, whose places are counted from that block, then
    // how the dimension shades a face facing down. Row 7: the camera's block modulo the game light grid's edge, for
    // finding a place's block in the grid, then how the dimension shades a face facing up, floats. Rows 8 to 10, the
    // tiles a pixel looks its lights up by (render.TiledLights): the rectangle of view slopes the grid is laid over,
    // floats; the rectangle holding every listed light's part of the screen, outside which a pixel looks nothing up,
    // floats; and the grid's columns and rows, how many lights reach round the camera, the first in the lights' block,
    // and the texel of the tiles' texture its entries start at.
    ivec4 Frame[FRAME_ROWS];
};

layout(std140) uniform LuminelLights {
    // Four vec4s a light, packed as luminel:lighting.glsl says.
    vec4 Lights[MAX_LIGHTS * 4];
};

layout(std140) uniform LuminelShadows {
    // Three rows a light, in the light's place: a LuminelShadow's two vec4s and its ivec4 (render.VisibilityVolumes).
    ivec4 Shadows[MAX_LIGHTS * SHADOW_ROWS];
};

#ifdef LUMINEL_SHIP_SHADOWS
layout(std140) uniform LuminelShipShadows {
    // Six rows for each light a ship may shadow, numbered from 1 in the last int of its entry in the shadows' block: a
    // LuminelShipShadow's five vec4s and its ivec4 (render.VisibilityVolumes).
    ivec4 ShipShadows[MAX_SHIP_SHADOWS * SHIP_SHADOW_ROWS];
};
#endif

// The screen's size in pixels, from the frame's block.
vec2 screenSize() {
    return intBitsToFloat(Frame[0].xy);
}

// A light's entry in the shadows' block.
LuminelShadow shadowOf(int light) {
    int row = light * SHADOW_ROWS;
    return LuminelShadow(intBitsToFloat(Shadows[row]), intBitsToFloat(Shadows[row + 1]), Shadows[row + 2]);
}

#ifdef LUMINEL_SHIP_SHADOWS
// A light's entry in the ships' shadows' block, by its number counted from 1.
LuminelShipShadow shipShadowOf(int entry) {
    int row = (entry - 1) * SHIP_SHADOW_ROWS;
    return LuminelShipShadow(intBitsToFloat(ShipShadows[row]), intBitsToFloat(ShipShadows[row + 1]),
        intBitsToFloat(ShipShadows[row + 2]), intBitsToFloat(ShipShadows[row + 3]),
        intBitsToFloat(ShipShadows[row + 4]), ShipShadows[row + 5]);
}

// How much of a light a ship's blocks let reach a pixel, by its ship entry's number counted from 1: all of it for a
// light without one.
float shipVisibility(LuminelVolumePlace at, vec3 lit, int entry) {
    return entry > 0 ? luminelShipVisibility(at, lit, shipShadowOf(entry)) : 1.0;
}
#endif

// A pixel as its lights are added to it one by one.
struct Lit {
    vec3 position;
    vec3 normal;
    // What the pixel showed before any light.
    vec3 scene;
    LuminelVolumePlace volumePlace;
    // The game's own light on the pixel's surface as the grid round the camera gives it for no light at all, how much
    // the grid counts there and how the game shades the face (luminel:game_light.glsl), read once for the pixel.
    vec4 fromGrid;
    float near;
    float faceShade;
    // The game's light the last light added hung in, as its colour's w packs it (below zero before any), and what
    // light hanging there is multiplied by on this surface (luminelSurface): lights crowding a pixel mostly hang in
    // the same light, so it is worked out again only as that changes.
    float hangsIn;
    vec3 surface;
    // How that surface grows a light near the light's source (luminelNearSource), worked out with it.
    vec2 nearSource;
    // What the lights are screened into: the scene, or, under lights standing in for their blocks' game light, the
    // scene with that light taken out as far as those lights cover the pixel.
    vec3 base;
    // The light added so far.
    vec3 light;
};

// Reads the game's own light on a pixel's surface from the grid round the camera, once for the pixel: what each of its
// lights then takes its own from (luminelGameLightUnder), by where it hangs and whether it lies aboard a ship.
// viewToWorld is the frame's.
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

// The view-space position of a pixel at that depth.
vec3 viewPosition(ivec2 pixel, float depth) {
    return luminelViewPosition((vec2(pixel) + 0.5) / screenSize(), depth, inverseProjection, Frame[0].w != 0);
}

// The view-space position of a pixel, from its depth; a pixel off the screen takes its nearest edge's.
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

// How much of its colour a light of the lights' block delivers to a pixel, before the surface's colour, giving
// distanceSquared the distance from the pixel to the nearest point of its stretch, squared: as much as its falloff, the
// way the surface faces it and its cone let through, dimmed by its shadow and a ship's, which are not read where it
// gives nothing.
float delivery(int light, Lit lit, out float distanceSquared) {
    float share = luminelShadeInConeMeasured(lit.position, lit.normal, Lights[light * 4], Lights[light * 4 + 1],
        vec4(1.0), Lights[light * 4 + 3], distanceSquared).r;
    if (Frame[1].y != 0 && share > 0.0) {
        vec3 delivered = Lights[light * 4 + 2].rgb * share;
        float seen = luminelVolumeVisibility(lit.volumePlace, delivered, shadowOf(light));
#ifdef LUMINEL_SHIP_SHADOWS
        seen *= shipVisibility(lit.volumePlace, delivered, Shadows[light * SHADOW_ROWS + 2].w);
#endif
        share *= seen;
    }
    return share;
}

// The light a light of the lights' block delivers to a pixel before the surface's colour, and its distance squared
// (delivery).
vec3 delivered(int light, Lit lit, out float distanceSquared) {
    return Lights[light * 4 + 2].rgb * delivery(light, lit, distanceSquared);
}

// The way from a pixel to the nearest point of a light's stretch, as luminelShadeMeasured finds it.
vec3 toNearest(int light, Lit lit) {
    vec3 toStart = Lights[light * 4].xyz - lit.position;
    vec3 along = Lights[light * 4 + 1].xyz - Lights[light * 4].xyz;
    return toStart + along * luminelAlongStretch(toStart, along, dot(along, along));
}

// The distance from a pixel to the nearest point of a light's stretch, squared.
float distanceSquaredTo(int light, Lit lit) {
    vec3 toLight = toNearest(light, lit);
    return dot(toLight, toLight);
}

// Adds to a pixel what a light gives it on the pixel's surface: colour the light's colour vec4, and one what it
// delivers there at distanceSquared from its stretch (delivered).
void screenIn(vec4 colour, vec3 one, float distanceSquared, inout Lit lit) {
    if (colour.w != lit.hangsIn) {
        lit.hangsIn = colour.w;
        vec3 hanging = texelFetch(LightmapSampler, luminelGameLightTexel(colour), 0).rgb;
        vec4 gameLight = luminelGameLightUnder(lit.fromGrid, lit.near, lit.faceShade, hanging,
            luminelAboardShip(colour));
        lit.surface = luminelSurface(lit.scene, gameLight.rgb, gameLight.a);
        lit.nearSource = luminelNearSource(lit.surface);
    }
    // Taking on the surface's colour, near its source as far as the surface's brightness lets it, and grown by what
    // the surface showed, then screened into what the lights before it left, as the blend screens them all into the
    // scene. No light grows past 1 in a channel, so nothing passes white.
    vec3 onSurface = luminelOnSurface(one, lit.surface, lit.nearSource, distanceSquared);
    lit.light += luminelHeadroomBoost(onSurface, lit.base, LUMINEL_HEADROOM_BOOST) * (1.0 - lit.light);
}

// Adds to a pixel what a light of the lights' block delivers there, one at distanceSquared from its stretch
// (delivered). A light the pixel takes nothing from, out of its reach, behind the surface or in shadow, is let go
// there, nothing screened in.
void addLight(int light, vec3 one, float distanceSquared, inout Lit lit) {
    if (max(max(one.r, one.g), one.b) > 0.0) {
        screenIn(Lights[light * 4 + 2], one, distanceSquared, lit);
    }
}

#ifdef STAND_IN
// How many of the lights standing in at a pixel keep how much of their colour they deliver there once shaded for the
// sum, so that adding them to the pixel shades none of them a second time; any beyond are shaded again. They are kept
// four to a vector and picked by comparing their place: kept in an array indexed by a number known only as the shader
// runs, which the GPU holds in slower memory, they cost more than shading them twice.
const int STAND_IN_KEPT = 16;

// What the lights standing in for their blocks' game light do at a pixel, summed over them: the colour to recolour the
// game's light to, each light's hue by how far it reaches the pixel, with those weights' sum, and the share of the
// game's light no light recolours; how far those hues are the game's block light's, and that light's hue at the pixel;
// what they deliver, shaded until it replaces the blocks' light; what each of the first shaded delivers, kept; and
// where the pixel lies in the block its surface belongs to (luminelFromFaceBlock), and whether a light standing in lies
// in that block.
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

// Adds how far a light of the lights' block reaches to the sum, as far as it stands in for its block's game light
// (luminelStandInShare): by its distance and cone alone, whatever stands between and whichever way it or the surface
// faces, as the game's own light is there all the same; and notes whether it lies in the block of the pixel's surface,
// toWorld turning view space to world axes.
void reachStandIn(int light, Lit lit, mat3 toWorld, inout StandIn sum) {
    vec4 colour = Lights[light * 4 + 2];
    if (luminelStandsIn(colour)) {
        vec3 toLight = toNearest(light, lit);
        sum.onLightsBlock = sum.onLightsBlock || luminelInFaceBlock(sum.fromFaceBlock, toLight, toWorld);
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

// Keeps how much of its colour the light shaded next delivers (delivery), among the first STAND_IN_KEPT.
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

// How much of its colour the light shaded at that place, counted from 0, delivers, as kept.
float keptDelivery(StandIn sum, int at) {
    if (at < 4) {
        return sum.kept0[at];
    }
    if (at < 8) {
        return sum.kept1[at - 4];
    }
    return at < 12 ? sum.kept2[at - 8] : sum.kept3[at - 12];
}

// Adds what a light of the lights' block delivers itself to the sum, as far as it stands in, if it stands in: its
// facing, cone and shadow counted.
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

// The light a light of the lights' block delivers to a pixel and its distance squared, as delivered gives them: for
// one standing in, in its colour there (luminelStandInColour), as the sum kept it if shaded for it, and none on a face
// of a block a light standing in lies in.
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

// Reads the game's light on a pixel's surface from both grids at once (luminelStandInLight), sums what the lights
// standing in deliver there, from the first in reach (nearby, entry) on, until it is enough to replace their blocks'
// light wholly, as more would change nothing, and has the lights screened into the scene with that light changed for
// them (luminelStandInBase); viewToWorld is the frame's.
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
    for (; nearby < roundCamera && luminelBrightest(sum.direct) < enough; nearby++) {
        shadeStandIn(nearby, lit, sum);
    }
    for (; entry < lastEntry && luminelBrightest(sum.direct) < enough; entry++) {
        shadeStandIn(listedLight(entry), lit, sum);
    }
    sum.gameHue = luminelStandInGameHue(gameLight);
    vec3 tint = luminelStandInHue(sum.tint / sum.weight, sum.like / sum.weight, sum.gameHue);
    lit.base = luminelStandInBase(lit.scene, gameLight, lit.faceShade, sum.direct, tint, 1.0 - sum.unrecoloured);
}
#endif

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    float depth = texelFetch(DepthSampler, pixel, 0).r;
    if (depth == intBitsToFloat(Frame[1].x)) {
        discard;
    }
    vec3 position = viewPosition(pixel, depth);
    // The entries the pixel's tile lists, from the first to one before the second: none outside the listed lights.
    ivec2 listed = ivec2(0);
    if (luminelInSlopes(position, intBitsToFloat(Frame[9]))) {
        int tile = luminelTile(position, intBitsToFloat(Frame[8]), Frame[10].xy);
        listed = luminelTileList(texelFetch(TileSampler, luminelTileTexel(tile), 0), Frame[10].w);
    }
    // The first light in reach, among those round the camera and then those listed.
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
    Lit lit;
    lit.position = position;
    lit.normal = normalAt(pixel, position);
    lit.scene = texelFetch(SceneSampler, pixel, 0).rgb;
    mat4 viewToWorld = mat4(intBitsToFloat(Frame[2]), intBitsToFloat(Frame[3]), intBitsToFloat(Frame[4]),
        intBitsToFloat(Frame[5]));
    lit.volumePlace = luminelVolumePlace(position, lit.normal, viewToWorld, intBitsToFloat(Frame[6].xyz));
    lit.hangsIn = -1.0;
    lit.surface = vec3(1.0);
    lit.nearSource = vec2(0.0, 1.0);
    lit.light = vec3(0.0);
    lit.base = lit.scene;
#ifdef STAND_IN
    // How far the lights standing in reach is summed first; a pixel any of them reaches reads both grids and shades
    // them, each light then shaded no second time as it is added, unless more than STAND_IN_KEPT were shaded.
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
    for (int at = nearby; at < roundCamera; at++) {
        reachStandIn(at, lit, toWorld, sum);
    }
    for (int at = entry; at < listed.y; at++) {
        reachStandIn(listedLight(at), lit, toWorld, sum);
    }
    // A face of a block a light standing in lies in shows the block's own glow, which no light standing in changes.
    if (sum.weight > 0.0 && !sum.onLightsBlock) {
        standInBase(lit, sum, nearby, roundCamera, entry, listed.y, viewToWorld);
    } else {
        readGameLight(lit, viewToWorld);
    }
    int kept = 0;
    float distanceSquared;
    for (; nearby < roundCamera; nearby++) {
        vec3 one = deliveredOnce(nearby, lit, sum, kept, distanceSquared);
        addLight(nearby, one, distanceSquared, lit);
    }
    for (; entry < listed.y; entry++) {
        int light = listedLight(entry);
        vec3 one = deliveredOnce(light, lit, sum, kept, distanceSquared);
        addLight(light, one, distanceSquared, lit);
    }
#else
    readGameLight(lit, viewToWorld);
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

#ifdef STAND_IN
    // Unblended: the base with the lights screened into it, as the blend screens them into the scene.
    fragColor = vec4(lit.base + lit.light * (1.0 - lit.base), 1.0);
#else
    fragColor = vec4(lit.light, 1.0);
#endif
}
