// The level's fog as 1.21.1 works it out, for the lights and their beams.

// The game's fog as it drew the level with it, by the names its shaders take it by.
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;
uniform int FogShape;

// The game's fog at a place counted from the camera along the world's axes, as 1.21.1's terrain shader works it out:
// its color, and how far it hides the place.
vec4 luminelFog(vec3 fromCamera) {
    float away = FogShape == 0 ? length(fromCamera) : max(length(fromCamera.xz), abs(fromCamera.y));
    float hidden = away < FogEnd ? smoothstep(FogStart, FogEnd, away) : 1.0;
    return vec4(FogColor.rgb, away <= FogStart ? 0.0 : FogColor.a * hidden);
}
