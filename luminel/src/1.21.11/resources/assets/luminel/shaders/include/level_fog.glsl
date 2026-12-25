// The level's fog as 1.21.11 and later work it out, for the lights and their beams. Imported after the game's fog.glsl,
// which no include may import itself: from 26.3 the game reads an import by another name, written so in core shaders.

// The game's fog at a place counted from the camera along the world's axes, as its terrain shader works it out: its
// color, and how far it hides the place.
vec4 luminelFog(vec3 fromCamera) {
    return vec4(FogColor.rgb, FogColor.a * total_fog_value(fog_spherical_distance(fromCamera),
        fog_cylindrical_distance(fromCamera), FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart,
        FogRenderDistanceEnd));
}
