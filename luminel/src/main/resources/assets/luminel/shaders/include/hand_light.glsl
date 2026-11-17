// The lightmap the first-person hand and what it holds are drawn by, the same on every version: each texel of the
// game's, its light at a block and a sky light level, with the lights reaching the eye added, as the game lights the
// hand by the light where the player stands (render.HandLight). Imported after light_blocks.glsl.

// The block light level the game draws a glowing thing at, whose texels keep the game's light alone.
const float LUMINEL_HAND_GLOWS_AT = 15.0;
// How far behind the eye the player's back lies, in blocks.
const float LUMINEL_HAND_BACK = 0.3;
// The cosine, between where the player faces and the way from their back to a light, below which their body starts
// to shadow the hand from it, and the one from which it shadows it wholly.
const float LUMINEL_HAND_SHADOWED_FROM = 0.0;
const float LUMINEL_HAND_SHADOWED_WHOLLY = -0.7;

// How much of a light reaching the eye reaches the hand: all of one before, beside or over the player, none of one
// behind them. facing is where the player faces, level, in view space.
float luminelHandShare(int light, vec3 facing) {
    vec3 back = -LUMINEL_HAND_BACK * facing;
    vec3 toLight = luminelNearestOnStretch(back, Lights[light * 4].xyz, Lights[light * 4 + 1].xyz) - back;
    float along = dot(facing, toLight) * inversesqrt(max(dot(toLight, toLight), 1e-6));
    return smoothstep(LUMINEL_HAND_SHADOWED_WHOLLY, LUMINEL_HAND_SHADOWED_FROM, along);
}

// Where the player faces, level, in view space: the view's forward along the ground, or the view's up turned a quarter
// about its x where they look straight up or down. up is the world's up in view space.
vec3 luminelHandFacing(vec3 up) {
    vec3 ahead = vec3(0.0, 0.0, -1.0) + up * up.z;
    return normalize(dot(ahead, ahead) > 1e-4 ? ahead : vec3(0.0, up.z, -up.y));
}

// A texel of the hand's lightmap: gameLight, the game's own there, with the lights reaching the eye added together as
// the light shader adds them, each dimmed by its shadows and the player's body, no channel past white; the game's
// alone at the block light level, blockLevel, of a glowing thing.
vec4 luminelHandLight(vec4 gameLight, float blockLevel) {
    if (blockLevel >= LUMINEL_HAND_GLOWS_AT) {
        return gameLight;
    }
    mat4 viewToWorld = mat4(intBitsToFloat(Frame[2]), intBitsToFloat(Frame[3]), intBitsToFloat(Frame[4]),
        intBitsToFloat(Frame[5]));
    vec3 eye = vec3(0.0);
    vec3 facing = luminelHandFacing(vec3(viewToWorld[0].y, viewToWorld[1].y, viewToWorld[2].y));
    LuminelVolumePlace at = luminelVolumePlace(eye, vec3(0.0), viewToWorld, intBitsToFloat(Frame[6].xyz));
    int mayBeShadowed = Frame[1].y != 0 ? luminelMayBeShadowed(at, Frame[11], Frame[1].w) : 0;
    vec3 sum = vec3(0.0);
    vec3 fourths = vec3(0.0);
    // Only the lights reaching round the camera, the first in the block, reach the eye.
    for (int light = 0; light < Frame[10].z; light++) {
        vec4 colour = Lights[light * 4 + 2];
        vec3 lit = shadeAroundPastBlocks(light, eye, at, mayBeShadowed,
            vec4(colour.rgb * luminelHandShare(light, facing), colour.w));
        vec3 squared = lit * lit;
        sum += lit;
        fourths += squared * squared;
    }
    return vec4(min(gameLight.rgb + luminelTogether(sum, fourths), vec3(1.0)), gameLight.a);
}
