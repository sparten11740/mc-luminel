#version 330

// Screens the lights' beams in the air, added up, into the picture on 1.21.1 (luminel:haze_composite.glsl).

#moj_import <luminel:depth_lights_room.glsl>
#moj_import <luminel:lighting.glsl>
#moj_import <luminel:haze_quad.glsl>
#moj_import <luminel:haze_through.glsl>
#moj_import <luminel:haze_composite.glsl>

flat in mat4 inverseProjection;

out vec4 fragColor;

void main() {
    fragColor = vec4(luminelHazeWritten(gl_FragCoord.xy, luminelHazeDepthLine(inverseProjection)), 1.0);
}
