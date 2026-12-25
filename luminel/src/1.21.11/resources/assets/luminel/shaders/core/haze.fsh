#version 330
//? if >=26.3
/*#extension GL_ARB_separate_shader_objects : require*/

// One light's beam in the air (luminel:haze.glsl), added to the others' in a target of their own.

#moj_import <luminel:lighting.glsl>
#moj_import <luminel:light_inputs.glsl>
#moj_import <luminel:occlusion.glsl>
#moj_import <luminel:light_blocks.glsl>

#ifdef MASKS
// The images lights shine through, a slot each (render.MaskImages).
uniform sampler2D MaskSampler;

#moj_import <luminel:spot_mask.glsl>
#moj_import <luminel:haze_mask.glsl>
#endif
#moj_import <minecraft:fog.glsl>
#moj_import <luminel:level_fog.glsl>
#moj_import <luminel:haze_quad.glsl>
#moj_import <luminel:haze.glsl>

//? if <26.3 {
flat in mat4 inverseProjection;

out vec4 fragColor;
//?} else {
/*layout(location = 0) flat in mat4 inverseProjection;

layout(location = 0) out vec4 fragColor;
*///?}

void main() {
    fragColor = luminelHazeTexel(gl_FragCoord.xy, inverseProjection);
}
