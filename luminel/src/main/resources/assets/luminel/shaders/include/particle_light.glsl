// The light Luminel's lights give a particle, the same on every version: each tree's particle vertex shader multiplies
// the particle's colour by the game's light from its lightmap with this added, as the game lights a particle by the
// light where it is, from every side (render.ParticleLights). Imported after game_light_grid.glsl and
// light_blocks.glsl.

// How far a particle's own block light stands above its block's for it to glow wholly, in levels: the least step its
// light takes, as a flame's or a spark's rises with its age. A glowing particle keeps its colour and takes no light.
const float LUMINEL_PARTICLE_GLOWS_BY = 1.0 / 16.0;
// The block light from which a particle past the game light's grid counts as glowing.
const float LUMINEL_PARTICLE_GLOWS_FAR = 15.0;

// How far a particle glows by its own light, 0 to 1: its block light, own, above that of the block at place, as
// luminelGridPlace gives it, from the grid near the camera, and past the grid by its block light alone.
float luminelParticleGlow(float own, vec3 place, vec3 view) {
    vec3 inGrid = place + intBitsToFloat(Frame[7].xyz) + float(LUMINEL_GAME_LIGHT_WINDOW * 4);
    float level = luminelGameLightLevels(luminelGameLightByte(ivec3(floor(inGrid)))).x;
    float byGrid = clamp((own - level) / LUMINEL_PARTICLE_GLOWS_BY, 0.0, 1.0);
    return mix(step(LUMINEL_PARTICLE_GLOWS_FAR, own), byGrid, luminelGameLightNear(view));
}

// Adds what one light of the lights' block gives a particle at a view-space position, dimmed by its shadows, to the
// sum of the lights so far and the sum of their fourth powers (luminelTogether).
void addParticleLight(int light, vec3 view, LuminelVolumePlace at, int mayBeShadowed, inout vec3 sum,
    inout vec3 fourths) {
    vec3 lit = luminelShadeAround(view, Lights[light * 4], Lights[light * 4 + 1], Lights[light * 4 + 2],
        Lights[light * 4 + 3]);
    if (max(max(lit.r, lit.g), lit.b) > 0.0) {
        lit *= seenPastBlocks(light, at, mayBeShadowed, lit);
    }
    vec3 squared = lit * lit;
    sum += lit;
    fourths += squared * squared;
}

// A place from the camera the lights' blocks were written for, along the world's axes, in that frame's view space: for
// a particle drawn before the lights' pass, as from 26.1, which reads the blocks of the frame before.
vec3 luminelParticleView(vec3 fromCamera) {
    return transpose(mat3(intBitsToFloat(Frame[2].xyz), intBitsToFloat(Frame[3].xyz), intBitsToFloat(Frame[4].xyz)))
        * fromCamera;
}

// The colour a particle's vertex colour is multiplied by: gameLight, the game's light from its lightmap, with the
// lights reaching the vertex added together as the light shader adds them, no channel past white, and fewer of them
// as the particle glows by its own light (ownLight, its block light level). fromCamera is the vertex's place from the
// camera along the world's axes, view the same in view space.
vec4 luminelParticleLight(vec4 gameLight, vec3 fromCamera, vec3 view, float ownLight) {
    mat4 viewToWorld = mat4(intBitsToFloat(Frame[2]), intBitsToFloat(Frame[3]), intBitsToFloat(Frame[4]),
        intBitsToFloat(Frame[5]));
    vec3 cameraFraction = intBitsToFloat(Frame[6].xyz);
    LuminelVolumePlace at = luminelVolumePlace(view, vec3(0.0), viewToWorld, cameraFraction);
    int mayBeShadowed = Frame[1].y != 0 ? luminelMayBeShadowed(at, Frame[11], Frame[1].w) : 0;
    vec3 sum = vec3(0.0);
    vec3 fourths = vec3(0.0);
    for (int light = 0; light < Frame[10].z; light++) {
        addParticleLight(light, view, at, mayBeShadowed, sum, fourths);
    }
    if (luminelInSlopes(view, intBitsToFloat(Frame[9]))) {
        int tile = luminelTile(view, intBitsToFloat(Frame[8]), Frame[10].xy);
        ivec2 listed = luminelTileList(texelFetch(TileSampler, luminelTileTexel(tile), 0), Frame[10].w);
        for (int entry = listed.x; entry < listed.y; entry++) {
            addParticleLight(listedLight(entry), view, at, mayBeShadowed, sum, fourths);
        }
    }
    float glow = luminelParticleGlow(ownLight, fromCamera + cameraFraction, view);
    vec3 lights = luminelTogether(sum, fourths) * (1.0 - glow);
    return vec4(min(gameLight.rgb + lights, vec3(1.0)), gameLight.a);
}
