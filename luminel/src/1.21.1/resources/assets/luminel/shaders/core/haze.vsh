#version 330

// Places the quads of the lights' beams in the air on 1.21.1 (luminel:haze_quad.glsl) through the game's projection,
// view bobbing included, for each of their passes.

#moj_import <luminel:depth_lights_room.glsl>
#moj_import <luminel:lighting.glsl>
#moj_import <luminel:haze_quad.glsl>

uniform mat4 ProjMat;

flat out mat4 inverseProjection;

void main() {
    inverseProjection = luminelHazeView(gl_VertexID, ProjMat);
    gl_Position = luminelHazeCorner(gl_VertexID, ProjMat);
}
