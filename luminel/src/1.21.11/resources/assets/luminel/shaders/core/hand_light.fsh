#version 330
//? if >=26.3
/*#extension GL_ARB_separate_shader_objects : require*/

// Draws the lightmap the first-person hand is drawn by (render.HandLight): a texel for each of the game's lightmap,
// with the lights reaching the eye added (luminel:hand_light.glsl), after the game's vertex shader for a triangle over
// the whole target. The pipeline defines MAX_LIGHTS; on 26.3 Stonecutter renames the imports to #include.

#moj_import <luminel:lighting.glsl>
#moj_import <luminel:light_inputs.glsl>
#moj_import <luminel:occlusion.glsl>
#moj_import <luminel:light_blocks.glsl>
#moj_import <luminel:hand_light.glsl>

// The game's lightmap this frame, a texel a block light level across and a sky light level up.
uniform sampler2D LightmapSampler;

//? if <26.3 {
out vec4 fragColor;
//?} else
/*layout(location = 0) out vec4 fragColor;*/

void main() {
    ivec2 texel = ivec2(gl_FragCoord.xy);
    fragColor = luminelHandLight(texelFetch(LightmapSampler, texel, 0), float(texel.x));
}
