#version 330
//? if >=26.3
/*#extension GL_ARB_separate_shader_objects : require*/

// Screens the lights' beams in the air, added up, into the picture (luminel:haze_composite.glsl).

#moj_import <luminel:lighting.glsl>
#moj_import <luminel:haze_quad.glsl>
#moj_import <luminel:haze_through.glsl>
#moj_import <luminel:haze_composite.glsl>

//? if <26.3 {
flat in mat4 inverseProjection;

out vec4 fragColor;
//?} else {
/*layout(location = 0) flat in mat4 inverseProjection;

layout(location = 0) out vec4 fragColor;
*///?}

void main() {
    fragColor = vec4(luminelHazeWritten(gl_FragCoord.xy, luminelHazeDepthLine(inverseProjection)), 1.0);
}
