// The samplers every shader of Luminel's lights reads on every version, the light shader's and the particles'
// (render.ShaderContract), and the texel readers occlusion.glsl and game_light_grid.glsl use; imported after
// lighting.glsl and before them.

// A texel a tile, then a texel an entry (render.TiledLights).
uniform sampler2D TileSampler;
// The lights' visibility volumes, two slices of cells a texel, filtered linearly (render.VisibilityVolumes).
uniform sampler2D VolumeSampler;
// The game's light round the camera, a byte a block (render.GameLightGrid).
uniform sampler2D GameLightSampler;

// The volumes' texture at a place in texels, filtered between the four texels round it.
vec4 luminelVolumeTexel(vec2 place) {
    return texture(VolumeSampler, place / vec2(textureSize(VolumeSampler, 0)));
}

// A texel of the volumes' texture as it is, where the mask lies in it (render.ShadowMask).
vec4 luminelMaskTexel(ivec2 texel) {
    return texelFetch(VolumeSampler, texel, 0);
}

vec4 luminelGameLightGridTexel(ivec2 texel) {
    return texelFetch(GameLightSampler, texel, 0);
}
