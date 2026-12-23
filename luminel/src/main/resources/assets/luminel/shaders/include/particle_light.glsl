// The light Luminel's lights give a point lit from every side, the same on every version: a particle's vertex, which
// each tree's particle vertex shader multiplies by the game's light from its lightmap with this added, as the game
// lights a particle by the light where it is (render.ParticleLights), and the eye (hand_light.glsl). Imported after
// game_light_grid.glsl, stand_in.glsl and light_blocks.glsl, with LUMINEL_STAND_IN, luminelLightmapColor and
// luminelSteadyLightmapColor defined.

// How far a particle's own block light stands above its block's for it to glow wholly, in levels: the least step its
// light takes, as a flame's or a spark's rises with its age. A glowing particle keeps its color and takes no light.
const float LUMINEL_PARTICLE_GLOWS_BY = 1.0 / 16.0;
// The block light a particle glowing by its own light is drawn with, or rises to: past the game light's grid it counts
// as glowing from there.
const float LUMINEL_PARTICLE_GLOWS_FAR = 15.0;

// How far a particle glows by its own light, 0 to 1: its block light, own, above that of the block at place, as
// luminelGridPlace gives it, from the grid near the camera, and past the grid by its block light alone.
float luminelParticleGlow(float own, vec3 place, vec3 view) {
    vec3 inGrid = luminelInGrid(place, intBitsToFloat(Frame[7].xyz));
    float level = luminelGameLightLevels(luminelGameLightByte(ivec3(floor(inGrid)))).x;
    // The game reads whole levels where the particle's middle is, half a block off at most, so in one of the eight
    // blocks nearest this corner. A particle's own light adds parts of a level or is the brightest.
    if (own > level && own < LUMINEL_PARTICLE_GLOWS_FAR && fract(own) == 0.0) {
        ivec3 least = ivec3(floor(inGrid - 0.5));
        for (int at = 0; at < 8; at++) {
            ivec3 near = least + ivec3(at & 1, (at >> 1) & 1, at >> 2);
            level = max(level, luminelGameLightLevels(luminelGameLightByte(near)).x);
        }
    }
    float byGrid = clamp((own - level) / LUMINEL_PARTICLE_GLOWS_BY, 0.0, 1.0);
    return mix(step(LUMINEL_PARTICLE_GLOWS_FAR, own), byGrid, luminelGameLightNear(view));
}

// A point lit from every side, a particle's vertex or the eye, as its lights are added (addLightToPoint).
struct LitPoint {
    // The lights' sum and the sum of their fourth powers (luminelTogether).
    vec3 sum;
    vec3 fourths;
    // The game's light there from its lightmap and from the steady one, and its block in the grids (luminelInGrid).
    vec3 whole;
    vec3 steadyWhole;
    ivec3 inGrid;
    // Once a light standing in is added: the game's light without the blocks lights stand in for, from both
    // lightmaps, the hue those add there, and what the lights standing in deliver undimmed.
    bool standsIn;
    vec3 rest;
    vec3 steadyRest;
    vec4 gameHue;
    vec3 direct;
};

// Adds what one light counting as `count` lights (luminelCountsAs) gives a point to its sums.
void addToPoint(vec3 lit, float count, inout LitPoint point) {
    luminelAddCounted(lit, vec3(0.0), 0.0, count, point.sum, point.fourths);
}

// The game's light at a point as the stand-in math take it, with and without the blocks lights stand in for.
LuminelGameLights pointGameLights(LitPoint point) {
    return LuminelGameLights(vec4(0.0), point.whole, point.rest, point.steadyWhole, point.steadyRest);
}

// Reads the game's light at a point without the blocks lights stand in for, and the hue those blocks add: once, as
// its first light standing in is added.
void readStandIn(inout LitPoint point, vec3 view) {
    if (!point.standsIn) {
        vec2 levels = luminelGameLightLevels(luminelGameLightWithoutByte(point.inGrid));
        float near = luminelGameLightNear(view);
        point.rest = mix(point.whole, min(luminelLightmapColor(levels), point.whole), near);
        point.steadyRest = mix(point.steadyWhole, min(luminelSteadyLightmapColor(levels), point.steadyWhole), near);
        point.gameHue = luminelStandInGameHue(pointGameLights(point));
        point.standsIn = true;
    }
}

// Adds one light of the lights' block to a point, its own light times share. A light standing in is shaded once,
// shading being linear in the color: what it delivers undimmed goes to replace its blocks' share, its own light shows
// in the color it has there (luminelStandInColor), and how far it reaches goes to reach.
void addLightToPoint(int light, vec3 view, LuminelVolumePlace at, int mayBeShadowed, float share,
    inout LitPoint point, inout LuminelStandInReach reach) {
    vec4 color = colorAt(light, view);
    float count = luminelCountsAs(light, luminelCounted());
    if (!luminelStandsIn(color)) {
        addToPoint(shadeAroundPastBlocks(light, view, at, mayBeShadowed, vec4(color.rgb * share, color.w)), count,
            point);
    } else {
        readStandIn(point, view);
        vec3 delivered = shadeAroundPastBlocks(light, view, at, mayBeShadowed, vec4(vec3(share), color.w));
        float part = luminelCountedPart(light, count);
        point.direct += luminelStandInUndimmed(color, part) * delivered * luminelStandInShare(color);
        addToPoint(luminelStandInColor(color, point.gameHue) * delivered, count, point);
        vec3 toLight = luminelNearestOnStretch(view, Lights[light * 4].xyz, Lights[light * 4 + 1].xyz) - view;
        float distanceSquared = dot(toLight, toLight);
        float reached = luminelStandInReachedAt(view, luminelNearerBox(light, at.place, distanceSquared),
            Lights[light * 4], Lights[light * 4 + 1], luminelStandInShare(color), Lights[light * 4 + 3]);
        vec3 seen = seenPastBlocks(light, at, mayBeShadowed, vec3(1.0));
        luminelReachStandIn(reach, color, part, hueAt(light, luminelHue(color.rgb), seen), reached,
            luminelStandInProvenanceAt(distanceSquared, Lights[light * 4].w, luminelBrightest(seen)));
    }
}

// The game's light on a point with the blocks lights stand in for taken out as far as those lights replace it and
// the rest given back in their color (luminelStandInBase).
vec3 pointStandInBase(LitPoint point, LuminelStandInReach reach) {
    LuminelGameLights gameLight = pointGameLights(point);
    vec4 tint = LUMINEL_NO_TINT;
    float replaced = luminelStandInReplaced(gameLight, 1.0, point.direct);
    if (replaced < 1.0) {
        tint = luminelStandInTint(reach, point.gameHue);
    }
    return luminelStandInBase(point.whole, gameLight, 1.0, vec3(replaced), tint);
}

// A place from the camera the lights' blocks were written for, along the world's axes, in that frame's view space: for
// a particle drawn before the lights' pass, as from 26.1, which reads the blocks of the frame before.
vec3 luminelParticleView(vec3 fromCamera) {
    return transpose(mat3(intBitsToFloat(Frame[2].xyz), intBitsToFloat(Frame[3].xyz), intBitsToFloat(Frame[4].xyz)))
        * fromCamera;
}

// The color a particle's vertex color is multiplied by: gameLight, the game's light from its lightmap, with the
// lights reaching the vertex added together as the light shader adds them, no channel past white, and fewer of them
// as the particle glows by its own light (ownLight, its block light level). steadyLight is gameLight from the steady
// lightmap; fromCamera is the vertex's place from the camera along the world's axes, view the same in view space.
// past is what of the lights' plain sum that leaves out, by the cap or by luminelTogether easing several lights before
// it, which a block's piece shows as a wall does (piece_light.glsl).
vec4 luminelParticleLight(vec4 gameLight, vec3 steadyLight, vec3 fromCamera, vec3 view, float ownLight,
    out vec3 past) {
    mat4 viewToWorld = mat4(intBitsToFloat(Frame[2]), intBitsToFloat(Frame[3]), intBitsToFloat(Frame[4]),
        intBitsToFloat(Frame[5]));
    vec3 cameraFraction = intBitsToFloat(Frame[6].xyz);
    LuminelVolumePlace at = luminelVolumePlace(view, vec3(0.0), viewToWorld, cameraFraction);
    int mayBeShadowed = Frame[1].y != 0 ? luminelMayBeShadowed(at, Frame[11], Frame[1].w) : 0;
    vec3 place = fromCamera + cameraFraction;
    ivec3 inGrid = ivec3(floor(luminelInGrid(place, intBitsToFloat(Frame[7].xyz))));
    LitPoint particle = LitPoint(vec3(0.0), vec3(0.0), gameLight.rgb, steadyLight, inGrid, false, gameLight.rgb,
        steadyLight, vec4(0.0), vec3(0.0));
    LuminelStandInReach reach = luminelNoStandInReach();
    // Every light its tile holds: a vertex is cheap beside a pixel, so its depth bin is not asked.
    LuminelLightWords tried = luminelTileWords(view, -1);
    for (int word = 0; word < luminelWords(); word++) {
        for (int bits = luminelLightWord(tried, word); bits != 0; bits &= bits - 1) {
            addLightToPoint(word * LUMINEL_WORD_BITS + luminelLowestBit(bits), view, at, mayBeShadowed, 1.0, particle,
                reach);
        }
    }
    float glow = luminelParticleGlow(ownLight, place, view);
    vec3 base = gameLight.rgb;
    if (particle.standsIn) {
        // Lights standing in take their blocks' warm share of the particle's light over, as they do a surface's.
        base = mix(pointStandInBase(particle, reach), base, glow);
    }
    vec3 lights = luminelTogether(particle.sum, particle.fourths) * (1.0 - glow);
    vec3 light = min(base + lights, vec3(1.0));
    past = base + particle.sum * (1.0 - glow) - light;
    return vec4(light, gameLight.a);
}
