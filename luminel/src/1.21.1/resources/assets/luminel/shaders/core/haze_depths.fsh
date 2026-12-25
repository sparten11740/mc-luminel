#version 330

// The nearest and the farthest depth among the pixels each texel of the beams' targets stands for on 1.21.1
// (luminel:haze_depths.glsl), read one by one.

#moj_import <luminel:depth_lights_room.glsl>
#moj_import <luminel:lighting.glsl>
#moj_import <luminel:haze_quad.glsl>
#moj_import <luminel:haze_through.glsl>
#moj_import <luminel:haze_depths.glsl>

flat in mat4 inverseProjection;

out vec4 fragColor;

void main() {
    fragColor = vec4(luminelHazeDepths(ivec2(gl_FragCoord.xy), luminelHazeDepthLine(inverseProjection)), 0.0, 1.0);
}
