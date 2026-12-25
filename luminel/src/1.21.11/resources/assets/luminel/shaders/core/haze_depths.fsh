#version 330
//? if >=26.3
/*#extension GL_ARB_separate_shader_objects : require*/
#extension GL_ARB_texture_gather : enable
#ifdef GL_ARB_texture_gather
#define LUMINEL_GATHERS
#endif

// The nearest and the farthest depth among the pixels each texel of the beams' target stands for
// (luminel:haze_depths.glsl).

#moj_import <luminel:lighting.glsl>
#moj_import <luminel:haze_quad.glsl>
#moj_import <luminel:haze_through.glsl>
#moj_import <luminel:haze_depths.glsl>

//? if <26.3 {
flat in mat4 inverseProjection;

out vec4 fragColor;
//?} else {
/*layout(location = 0) flat in mat4 inverseProjection;

layout(location = 0) out vec4 fragColor;
*///?}

void main() {
    fragColor = vec4(luminelHazeDepths(ivec2(gl_FragCoord.xy), luminelHazeDepthLine(inverseProjection)), 0.0, 1.0);
}
